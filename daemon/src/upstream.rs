//! Client for another ai-usage-daemon, so a PC can mirror a server such as a Raspberry Pi.

use std::path::Path;
use std::process::Stdio;

use tokio::io::AsyncWriteExt;
use tokio::process::Command;

use crate::adapters::AdapterError;
use crate::ipc::ClientStatePayload;

const TIMEOUT_SECS: &str = "20";

#[derive(Clone)]
pub struct UpstreamClient {
    base_url: String,
    token: String,
}

impl UpstreamClient {
    pub fn from_token_file(url: &str, token_path: &Path) -> Result<Self, String> {
        let token = std::fs::read_to_string(token_path)
            .map_err(|e| format!("não consegui ler {}: {e}", token_path.display()))?;
        Self::new(url, token.trim())
    }

    fn new(url: &str, token: &str) -> Result<Self, String> {
        let base_url = url.trim().trim_end_matches('/');
        // The token travels in a header, so plain HTTP is only accepted on this machine
        let host = base_url.strip_prefix("http://").map(|rest| {
            rest.split(['/', ':']).next().unwrap_or_default()
        });
        let safe = base_url.starts_with("https://") || matches!(host, Some("127.0.0.1" | "localhost"));
        if !safe || base_url.contains(['"', '\\', '\n', '@']) {
            return Err(format!("AI_USAGE_UPSTREAM_URL precisa ser https://: {base_url}"));
        }
        if token.is_empty() || !token.chars().all(|c| c.is_ascii_alphanumeric()) {
            return Err("token do servidor vazio ou inválido".into());
        }
        Ok(Self {
            base_url: base_url.to_string(),
            token: token.to_string(),
        })
    }

    pub fn base_url(&self) -> &str {
        &self.base_url
    }

    pub async fn refresh(&self) -> Result<(), AdapterError> {
        self.request("POST", "/v1/refresh").await.map(|_| ())
    }

    pub async fn fetch(&self) -> Result<ClientStatePayload, AdapterError> {
        let body = self.request("GET", "/v1/snapshot").await?;
        serde_json::from_str(&body)
            .map_err(|e| AdapterError::Protocol(format!("invalid upstream snapshot: {e}")))
    }

    async fn request(&self, method: &str, path: &str) -> Result<String, AdapterError> {
        // curl reads the token from stdin: command lines are visible to every user of the machine
        let mut child = Command::new("curl")
            .args(["-sS", "-m", TIMEOUT_SECS, "-w", "\n%{http_code}", "--config", "-"])
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .kill_on_drop(true)
            .spawn()
            .map_err(|e| AdapterError::Protocol(format!("failed to run curl: {e}")))?;
        let config = format!(
            "url = \"{}{path}\"\nrequest = \"{method}\"\nheader = \"Authorization: Bearer {}\"\n",
            self.base_url, self.token
        );
        if let Some(mut stdin) = child.stdin.take() {
            stdin
                .write_all(config.as_bytes())
                .await
                .map_err(|e| AdapterError::Protocol(e.to_string()))?;
        }
        let output = child
            .wait_with_output()
            .await
            .map_err(|e| AdapterError::Protocol(e.to_string()))?;
        if !output.status.success() {
            return Err(AdapterError::Protocol(
                String::from_utf8_lossy(&output.stderr).trim().to_string(),
            ));
        }
        let text = String::from_utf8_lossy(&output.stdout);
        let (body, status) = text.rsplit_once('\n').unwrap_or(("", &text));
        match status {
            "200" => Ok(body.to_string()),
            "401" | "403" => Err(AdapterError::AuthExpired(
                "O servidor recusou a senha: copie de novo o upstream.token".into(),
            )),
            other => Err(AdapterError::Protocol(format!("upstream returned HTTP {other}"))),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn token_is_never_sent_over_plain_http_to_another_host() {
        assert!(UpstreamClient::new("https://pi.example.ts.net/", "abc123").is_ok());
        assert!(UpstreamClient::new("http://127.0.0.1:8787", "abc123").is_ok());
        assert!(UpstreamClient::new("http://192.0.2.10:8787", "abc123").is_err());
        assert!(UpstreamClient::new("http://127.0.0.1.example.com", "abc123").is_err());
        assert!(UpstreamClient::new("http://127.0.0.1:x@example.com", "abc123").is_err());
        assert!(UpstreamClient::new("https://pi.example.ts.net", "abc\"\nurl=x").is_err());
    }
}
