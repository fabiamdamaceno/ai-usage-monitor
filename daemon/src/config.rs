//! Runtime configuration, read once from environment variables.

use std::net::SocketAddr;
use std::path::PathBuf;
use std::time::Duration;

use crate::upstream::UpstreamClient;

const DEFAULT_BIND: &str = "127.0.0.1:8787";
const DEFAULT_POLL_SECS: u64 = 120;
const MIN_POLL_SECS: u64 = 30;

pub struct Config {
    pub codex_bin: PathBuf,
    pub agy_bin: PathBuf,
    pub claude_bin: PathBuf,
    pub claude_work_dir: PathBuf,
    pub db_path: PathBuf,
    pub token_path: PathBuf,
    pub state_path: PathBuf,
    pub bind_addr: SocketAddr,
    pub poll_interval: Duration,
    /// When set, this daemon mirrors another one instead of running the provider CLIs.
    pub upstream: Option<UpstreamClient>,
}

impl Config {
    pub fn from_env() -> Result<Self, String> {
        let home = std::env::var("HOME")
            .map(PathBuf::from)
            .map_err(|_| "HOME não está definido".to_string())?;
        let data_dir = home.join(".local/share/ai-usage-monitor");
        let config_dir = home.join(".config/ai-usage-monitor");

        let bind = env_text("AI_USAGE_BIND").unwrap_or_else(|| DEFAULT_BIND.into());
        let poll_secs = match env_text("AI_USAGE_POLL_SECS") {
            Some(raw) => raw
                .parse::<u64>()
                .map_err(|_| format!("AI_USAGE_POLL_SECS inválido: {raw}"))?
                .max(MIN_POLL_SECS),
            None => DEFAULT_POLL_SECS,
        };
        let upstream = match env_text("AI_USAGE_UPSTREAM_URL") {
            Some(url) => {
                let token_path = env_path("AI_USAGE_UPSTREAM_TOKEN_PATH")
                    .unwrap_or_else(|| config_dir.join("upstream.token"));
                Some(UpstreamClient::from_token_file(&url, &token_path)?)
            }
            None => None,
        };

        let cli = |var: &str, name: &str| {
            env_path(var).unwrap_or_else(|| {
                let local = home.join(".local/bin").join(name);
                if local.exists() {
                    local
                } else {
                    PathBuf::from(name)
                }
            })
        };

        Ok(Self {
            codex_bin: cli("CODEX_BIN", "codex"),
            agy_bin: cli("AGY_BIN", "agy"),
            claude_bin: cli("CLAUDE_BIN", "claude"),
            claude_work_dir: data_dir.join("claude-cwd"),
            db_path: env_path("AI_USAGE_DB_PATH").unwrap_or_else(|| data_dir.join("history.db")),
            token_path: env_path("AI_USAGE_TOKEN_PATH")
                .unwrap_or_else(|| config_dir.join("api.token")),
            // Never a shared directory such as /tmp: the desktop clients read the same location
            state_path: env_path("XDG_RUNTIME_DIR")
                .unwrap_or_else(|| home.join(".cache"))
                .join("ai-usage-monitor/state.json"),
            bind_addr: bind
                .parse()
                .map_err(|_| format!("AI_USAGE_BIND inválido: {bind}"))?,
            poll_interval: Duration::from_secs(poll_secs),
            upstream,
        })
    }
}

fn env_text(name: &str) -> Option<String> {
    std::env::var(name).ok().filter(|v| !v.trim().is_empty())
}

fn env_path(name: &str) -> Option<PathBuf> {
    env_text(name).map(PathBuf::from)
}
