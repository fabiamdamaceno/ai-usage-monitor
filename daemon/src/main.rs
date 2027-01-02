mod adapters;
mod analytics;
mod api;
mod cli;
mod collector;
mod config;
mod domain;
mod i18n;
mod ipc;
mod private_fs;
mod storage;
mod upstream;

use std::path::PathBuf;
use std::process::ExitCode;
use std::sync::Arc;
use std::time::Duration;

use rand::Rng;
use tracing::{error, info};

use crate::api::{build_router, load_or_create_token, ApiState};
use crate::collector::{first_reading_pending, Collector};
use crate::config::Config;
use crate::domain::SyncState;
use crate::i18n::Lang;
use crate::ipc::read_state;

const MAX_JITTER_SECS: u64 = 15;
/// Longest wait while every provider keeps failing, such as without internet or memory.
const MAX_FAILURE_WAIT: Duration = Duration::from_secs(600);

#[tokio::main]
async fn main() -> ExitCode {
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| "ai_usage_daemon=info".into()),
        )
        .with_writer(std::io::stderr)
        .init();

    let explicit_lang = std::env::var("AI_USAGE_LANG").ok();
    let config_dir = std::env::var("HOME")
        .ok()
        .map(|h| PathBuf::from(h).join(".config/ai-usage-monitor"));
    let cli_lang = Lang::for_cli(explicit_lang.as_deref(), config_dir.as_deref());

    match run(cli_lang).await {
        Ok(code) => code,
        Err(e) => {
            eprintln!("{}: {e}", i18n::error_prefix(cli_lang));
            ExitCode::FAILURE
        }
    }
}

async fn run(cli_lang: Lang) -> Result<ExitCode, String> {
    let mut args = std::env::args().skip(1);
    let command = args.next();
    match command.as_deref() {
        Some("--help" | "-h" | "help") => {
            print!("{}", i18n::help(cli_lang));
            return Ok(ExitCode::SUCCESS);
        }
        Some("--version" | "-V") => {
            println!("ai-usage-daemon {}", env!("CARGO_PKG_VERSION"));
            return Ok(ExitCode::SUCCESS);
        }
        _ => {}
    }

    // These answer for the service, so they must see what systemd gives it
    if matches!(command.as_deref(), Some("doctor" | "pair" | "--once")) {
        config::load_service_env();
    }
    let cfg = Config::from_env(cli_lang)?;
    match command.as_deref() {
        None => serve(cfg).await.map(|()| ExitCode::SUCCESS),
        Some("--once") => {
            let previous = read_state(&cfg.state_path);
            let payload = Collector::new(&cfg)
                .collect_with_lang(previous.as_ref(), true, cli_lang)
                .await;
            let json = serde_json::to_string_pretty(&payload).map_err(|e| e.to_string())?;
            println!("{json}");
            Ok(ExitCode::SUCCESS)
        }
        Some("doctor") => Ok(if cli::doctor(&cfg, cli_lang).await {
            ExitCode::SUCCESS
        } else {
            ExitCode::FAILURE
        }),
        Some("pair") => {
            let token = load_or_create_token(&cfg.token_path).map_err(|e| e.to_string())?;
            cli::pair(args.next(), &token, cfg.bind_addr, cli_lang).await?;
            Ok(ExitCode::SUCCESS)
        }
        Some(other) => Err(i18n::unknown_command(cli_lang, other)),
    }
}

async fn serve(cfg: Config) -> Result<(), String> {
    let lang = cfg.service_lang();
    let token = load_or_create_token(&cfg.token_path)
        .map_err(|e| format!("token {}: {e}", cfg.token_path.display()))?;
    let listener = tokio::net::TcpListener::bind(cfg.bind_addr)
        .await
        .map_err(|e| i18n::cannot_bind(lang, cfg.bind_addr, &e))?;

    let collector = Collector::new(&cfg);
    // Answer right away with the last run's data, whose age is known; the poller reads new data now
    let initial = read_state(&cfg.state_path).unwrap_or_else(|| first_reading_pending(lang));
    let state = Arc::new(ApiState::new(
        token,
        initial,
        cfg.db_path.clone(),
        cfg.config_dir.clone(),
    ));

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
            Err(i18n::collector_stopped(lang).into())
        }
    }
}

async fn poll_forever(collector: Collector, state: Arc<ApiState>, interval: Duration) {
    let mut manual = false;
    let mut failures = 0;
    loop {
        let previous = state.latest.read().await.clone();
        let updated = collector.collect(Some(&previous), manual).await;
        failures = failures_in_a_row(failures, updated.snapshot.sync_state);
        *state.latest.write().await = updated;
        state.finish_collection();

        let jitter = Duration::from_secs(rand::rng().random_range(0..=MAX_JITTER_SECS));
        manual = tokio::select! {
            _ = tokio::time::sleep(next_wait(failures, interval) + jitter) => false,
            _ = state.refresh_notify.notified() => {
                info!("manual refresh requested via API");
                true
            }
        };
    }
}

/// A missing login does not count: whoever just signed in is looking at the screen.
fn failures_in_a_row(so_far: u32, sync_state: SyncState) -> u32 {
    if sync_state == SyncState::Offline {
        so_far + 1
    } else {
        0
    }
}

/// Doubles the interval on every failure in a row, so a machine in trouble is not made worse.
fn next_wait(failures: u32, interval: Duration) -> Duration {
    let factor = 1 << failures.min(8);
    (interval * factor).min(MAX_FAILURE_WAIT.max(interval))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn waits_longer_while_everything_fails() {
        let interval = Duration::from_secs(120);
        let secs = |failures| next_wait(failures, interval).as_secs();
        assert_eq!([0, 1, 2, 3, 50].map(secs), [120, 240, 480, 600, 600]);
        assert_eq!(next_wait(5, Duration::from_secs(1_800)).as_secs(), 1_800);
    }

    #[test]
    fn a_missing_login_does_not_slow_the_next_reads() {
        assert_eq!(failures_in_a_row(3, SyncState::Offline), 4);
        assert_eq!(failures_in_a_row(3, SyncState::AuthExpired), 0);
        assert_eq!(failures_in_a_row(3, SyncState::Fresh), 0);
    }
}
