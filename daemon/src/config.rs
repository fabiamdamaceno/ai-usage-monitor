//! Runtime configuration, read once from environment variables.

use std::net::SocketAddr;
use std::path::PathBuf;
use std::time::Duration;

use crate::i18n::{self, Lang};
use crate::upstream::UpstreamClient;

const DEFAULT_BIND: &str = "127.0.0.1:8787";
const DEFAULT_POLL_SECS: u64 = 120;
const MIN_POLL_SECS: u64 = 30;

pub struct Config {
    pub codex_bin: PathBuf,
    pub agy_bin: PathBuf,
    pub claude_bin: PathBuf,
    pub claude_work_dir: PathBuf,
    pub config_dir: PathBuf,
    pub db_path: PathBuf,
    pub token_path: PathBuf,
    pub state_path: PathBuf,
    pub bind_addr: SocketAddr,
    pub poll_interval: Duration,
    /// When set, this daemon mirrors another one instead of running the provider CLIs.
    pub upstream: Option<UpstreamClient>,
}

impl Config {
    pub fn from_env(lang: Lang) -> Result<Self, String> {
        let home = std::env::var("HOME")
            .map(PathBuf::from)
            .map_err(|_| i18n::home_not_set(lang).to_string())?;
        let data_dir = home.join(".local/share/ai-usage-monitor");
        let config_dir = home.join(".config/ai-usage-monitor");

        let bind = env_text("AI_USAGE_BIND").unwrap_or_else(|| DEFAULT_BIND.into());
        let poll_secs = match env_text("AI_USAGE_POLL_SECS") {
            Some(raw) => raw
                .parse::<u64>()
                .map_err(|_| i18n::invalid_poll_secs(lang, &raw))?
                .max(MIN_POLL_SECS),
            None => DEFAULT_POLL_SECS,
        };
        let upstream = match env_text("AI_USAGE_UPSTREAM_URL") {
            Some(url) => {
                let token_path = env_path("AI_USAGE_UPSTREAM_TOKEN_PATH")
                    .unwrap_or_else(|| config_dir.join("upstream.token"));
                Some(UpstreamClient::from_token_file(&url, &token_path, lang)?)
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
            config_dir,
            // Never a shared directory such as /tmp: the desktop clients read the same location
            state_path: env_path("XDG_RUNTIME_DIR")
                .unwrap_or_else(|| home.join(".cache"))
                .join("ai-usage-monitor/state.json"),
            bind_addr: bind
                .parse()
                .map_err(|_| i18n::invalid_bind(lang, &bind))?,
            poll_interval: Duration::from_secs(poll_secs),
            upstream,
        })
    }

    /// Reads the active language for the running service (picks up edits to `daemon.local.env`).
    pub fn service_lang(&self) -> Lang {
        let fallback = env_text("AI_USAGE_LANG");
        Lang::from_config_dir(Some(&self.config_dir), fallback.as_deref())
    }
}

/// Loads the files the systemd unit reads, in the same order, so commands typed in a terminal
/// check the same CLIs and the same server as the running service.
pub fn load_service_env() {
    let Some(home) = env_path("HOME") else { return };
    for name in ["daemon.env", "daemon.local.env"] {
        let path = home.join(".config/ai-usage-monitor").join(name);
        for (key, value) in parse_env(&std::fs::read_to_string(path).unwrap_or_default()) {
            std::env::set_var(key, value);
        }
    }
}

pub(crate) fn parse_env(text: &str) -> Vec<(&str, &str)> {
    text.lines()
        .map(str::trim)
        .filter(|line| !line.starts_with(['#', ';']))
        .filter_map(|line| line.split_once('='))
        .map(|(key, value)| (key.trim(), unquote(value.trim())))
        .filter(|(key, _)| !key.is_empty())
        .collect()
}

fn unquote(value: &str) -> &str {
    ['"', '\'']
        .iter()
        .find_map(|q| value.strip_prefix(*q)?.strip_suffix(*q))
        .unwrap_or(value)
}

fn env_text(name: &str) -> Option<String> {
    std::env::var(name).ok().filter(|v| !v.trim().is_empty())
}

fn env_path(name: &str) -> Option<PathBuf> {
    env_text(name).map(PathBuf::from)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_env_files_like_systemd() {
        let text = "# comment\n\nPATH=/a b:/c\nCODEX_BIN=\"/opt/my codex\"\n URL = https://x.ts.net?a=b \nbroken\n";
        assert_eq!(
            parse_env(text),
            [("PATH", "/a b:/c"), ("CODEX_BIN", "/opt/my codex"), ("URL", "https://x.ts.net?a=b")]
        );
    }
}
