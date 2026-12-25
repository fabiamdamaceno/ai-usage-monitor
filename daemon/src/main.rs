mod adapters;
mod analytics;
mod api;
mod cli;
mod collector;
mod config;
mod domain;
mod ipc;
mod private_fs;
mod storage;
mod upstream;

use std::process::ExitCode;
use std::sync::Arc;
use std::time::Duration;

use rand::Rng;
use tracing::{error, info};

use crate::api::{build_router, load_or_create_token, ApiState};
use crate::collector::Collector;
use crate::config::Config;
use crate::domain::SyncState;
use crate::ipc::{read_state, ClientStatePayload};

/// A signed-out CLI only recovers after a person logs in, so there is no point in asking often.
const AUTH_EXPIRED_WAIT: Duration = Duration::from_secs(600);
const MAX_JITTER_SECS: u64 = 15;

#[tokio::main]
async fn main() -> ExitCode {
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| "ai_usage_daemon=info".into()),
        )
        .with_writer(std::io::stderr)
        .init();

    match run().await {
        Ok(code) => code,
        Err(e) => {
            eprintln!("erro: {e}");
            ExitCode::FAILURE
        }
    }
}

async fn run() -> Result<ExitCode, String> {
    let mut args = std::env::args().skip(1);
    let command = args.next();
    match command.as_deref() {
        Some("--help" | "-h" | "help") => {
            print!("{}", cli::HELP);
            return Ok(ExitCode::SUCCESS);
        }
        Some("--version" | "-V") => {
            println!("ai-usage-daemon {}", env!("CARGO_PKG_VERSION"));
            return Ok(ExitCode::SUCCESS);
        }
        _ => {}
    }

    let cfg = Config::from_env()?;
    match command.as_deref() {
        None => serve(cfg).await.map(|()| ExitCode::SUCCESS),
        Some("--once") => {
            let previous = read_state(&cfg.state_path);
            let payload = Collector::new(&cfg).collect(previous.as_ref(), true).await;
            let json = serde_json::to_string_pretty(&payload).map_err(|e| e.to_string())?;
            println!("{json}");
            Ok(ExitCode::SUCCESS)
        }
        Some("doctor") => Ok(if cli::doctor(&cfg).await {
            ExitCode::SUCCESS
        } else {
            ExitCode::FAILURE
        }),
        Some("pair") => {
            let token = load_or_create_token(&cfg.token_path).map_err(|e| e.to_string())?;
            cli::pair(args.next(), &token).await?;
            Ok(ExitCode::SUCCESS)
        }
        Some(other) => Err(format!("comando desconhecido: {other}\n\n{}", cli::HELP)),
    }
}

async fn serve(cfg: Config) -> Result<(), String> {
    let token = load_or_create_token(&cfg.token_path)
        .map_err(|e| format!("token {}: {e}", cfg.token_path.display()))?;
    let listener = tokio::net::TcpListener::bind(cfg.bind_addr)
        .await
        .map_err(|e| format!("não consegui abrir {}: {e}", cfg.bind_addr))?;

    let collector = Collector::new(&cfg);
    let last_run = read_state(&cfg.state_path);
    let initial = collector.collect(last_run.as_ref(), false).await;
    let state = Arc::new(ApiState::new(token, initial, cfg.db_path.clone()));

    let poller = tokio::spawn(poll_forever(collector, Arc::clone(&state), cfg.poll_interval));
    info!(
        "ai-usage-daemon {} listening on http://{} (state file: {})",
        env!("CARGO_PKG_VERSION"),
        cfg.bind_addr,
        cfg.state_path.display()
    );

    // If collecting ever dies, exit so systemd restarts everything instead of serving old data
    tokio::select! {
        served = axum::serve(listener, build_router(state)) => served.map_err(|e| e.to_string()),
        ended = poller => {
            error!("collector stopped: {ended:?}");
            Err("o coletor parou".into())
        }
    }
}

async fn poll_forever(collector: Collector, state: Arc<ApiState>, interval: Duration) {
    loop {
        let wait = next_wait(&*state.latest.read().await, interval);
        let manual = tokio::select! {
            _ = tokio::time::sleep(wait) => false,
            _ = state.refresh_notify.notified() => {
                info!("manual refresh requested via API");
                true
            }
        };
        let previous = state.latest.read().await.clone();
        let updated = collector.collect(Some(&previous), manual).await;
        *state.latest.write().await = updated;
        state.collections.send_modify(|n| *n += 1);
    }
}

fn next_wait(current: &ClientStatePayload, interval: Duration) -> Duration {
    if current.snapshot.sync_state == SyncState::AuthExpired {
        return AUTH_EXPIRED_WAIT;
    }
    interval + Duration::from_secs(rand::rng().random_range(0..=MAX_JITTER_SECS))
}
