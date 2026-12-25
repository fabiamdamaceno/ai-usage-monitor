use std::path::PathBuf;
use std::process::Stdio;
use std::time::Duration;

use chrono::{DateTime, Utc};
use serde::Deserialize;
use tokio::process::Command;
use tokio::time::timeout;

use crate::adapters::AdapterError;
use crate::domain::{
    build_quota_window, mark_binding_window, AuthMode, ProviderQuotaSnapshot, QuotaBucket,
    QuotaWindow,
};

pub struct AntigravityGeminiAdapter {
    agy_bin: PathBuf,
    rpc_timeout: Duration,
}

#[derive(Debug, Deserialize)]
struct AgyUsageEnvelope {
    status: Option<String>,
    command: Option<AgyCommandPayload>,
}

#[derive(Debug, Deserialize)]
struct AgyCommandPayload {
    data: Option<AgyUsageData>,
}

#[derive(Debug, Deserialize)]
struct AgyUsageData {
    #[serde(default)]
    groups: Vec<AgyQuotaGroup>,
}

#[derive(Debug, Deserialize)]
struct AgyQuotaGroup {
    name: String,
    #[serde(default)]
    buckets: Vec<AgyQuotaBucket>,
}

#[derive(Debug, Deserialize)]
struct AgyQuotaBucket {
    #[allow(dead_code)]
    id: Option<String>,
    window: String,
    remaining_fraction: f64,
    reset_time: Option<String>,
}

impl AntigravityGeminiAdapter {
    pub fn new(agy_bin: PathBuf, rpc_timeout: Duration) -> Self {
        Self {
            agy_bin,
            rpc_timeout,
        }
    }

    pub async fn fetch_snapshot(&self) -> Result<ProviderQuotaSnapshot, AdapterError> {
        let output = timeout(
            self.rpc_timeout,
            Command::new(&self.agy_bin)
                .args(["usage", "--json"])
                .stdin(Stdio::null())
                .stdout(Stdio::piped())
                .stderr(Stdio::piped())
                .kill_on_drop(true)
                .output(),
        )
        .await
        .map_err(|_| AdapterError::Timeout(self.rpc_timeout.as_secs()))?
        .map_err(|e| {
            if e.kind() == std::io::ErrorKind::NotFound {
                AdapterError::BinaryNotFound(self.agy_bin.display().to_string())
            } else {
                AdapterError::Protocol(format!("failed to run agy usage: {e}"))
            }
        })?;

        let stdout = String::from_utf8_lossy(&output.stdout);
        let stderr = String::from_utf8_lossy(&output.stderr);

        if !output.status.success() {
            let combined = format!("{stdout} {stderr}").to_lowercase();
            if combined.contains("login")
                || combined.contains("unauthenticated")
                || combined.contains("401")
                || combined.contains("not signed in")
                || combined.contains("sign in")
            {
                return Err(AdapterError::AuthExpired(
                    "Antigravity session expired or signed out — run `agy` to sign in".into(),
                ));
            }
            return Err(AdapterError::Protocol(format!(
                "agy usage exited with {}: {}",
                output.status,
                stderr.trim()
            )));
        }

        parse_agy_usage_json(&stdout, Utc::now().timestamp())
    }
}

fn extract_json_slice(raw: &str) -> &str {
    let trimmed = raw.trim();
    if trimmed.starts_with('{') && trimmed.ends_with('}') {
        return trimmed;
    }
    if let (Some(start), Some(end)) = (trimmed.find('{'), trimmed.rfind('}')) {
        if start < end {
            return &trimmed[start..=end];
        }
    }
    trimmed
}

fn window_meta(raw_window: &str) -> (&'static str, u32) {
    match raw_window.to_lowercase().as_str() {
        "5h" | "five_hour" => ("5h", 300),
        "weekly" | "7d" => ("7d", 10080),
        "daily" | "24h" => ("24h", 1440),
        _ => ("other", 300),
    }
}

pub fn parse_agy_usage_json(raw: &str, now_epoch: i64) -> Result<ProviderQuotaSnapshot, AdapterError> {
    let slice = extract_json_slice(raw);
    let env: AgyUsageEnvelope = serde_json::from_str(slice)
        .map_err(|e| AdapterError::Protocol(format!("invalid agy usage JSON: {e}")))?;

    if let Some(status) = &env.status {
        if !status.eq_ignore_ascii_case("SUCCESS") {
            return Err(AdapterError::Protocol(format!(
                "agy usage returned status={status}"
            )));
        }
    }

    let data = env
        .command
        .and_then(|c| c.data)
        .ok_or_else(|| AdapterError::Protocol("missing command.data in agy usage response".into()))?;

    let mut buckets: Vec<QuotaBucket> = Vec::new();
    for group in data.groups {
        let bucket_id = if group.name.to_lowercase().contains("gemini") {
            "gemini_models".to_string()
        } else {
            "antigravity_3p".to_string()
        };

        let mut windows: Vec<QuotaWindow> = Vec::new();
        for b in group.buckets {
            let (win_id, duration_mins) = window_meta(&b.window);
            if win_id == "other" {
                continue;
            }
            let remaining = (b.remaining_fraction.clamp(0.0, 1.0)) * 100.0;
            let used = (100.0 - remaining).clamp(0.0, 100.0);
            let resets_at = b
                .reset_time
                .as_deref()
                .and_then(|s| DateTime::parse_from_rfc3339(s).ok())
                .map(|dt| dt.timestamp())
                .unwrap_or_else(|| now_epoch + (duration_mins as i64) * 60);

            windows.push(build_quota_window(
                win_id,
                used,
                duration_mins,
                resets_at,
                now_epoch,
            ));
        }

        // Canonical display order: 5h first, then 7d
        windows.sort_by_key(|w| match w.id.as_str() {
            "5h" => 0,
            "24h" => 1,
            "7d" => 2,
            _ => 3,
        });
        mark_binding_window(&mut windows);

        if !windows.is_empty() {
            buckets.push(QuotaBucket {
                id: bucket_id,
                name: Some(group.name),
                windows,
            });
        }
    }

    // Ensure Gemini Models is always first bucket
    buckets.sort_by_key(|b| if b.id == "gemini_models" { 0 } else { 1 });

    if buckets.is_empty() {
        return Err(AdapterError::Protocol(
            "agy usage returned no quota buckets".into(),
        ));
    }

    Ok(ProviderQuotaSnapshot {
        id: "google_antigravity".to_string(),
        display_name: "Google Antigravity / Gemini".to_string(),
        plan_label: Some("Antigravity".to_string()),
        auth_mode: AuthMode::Subscription,
        ordinary_usage_allowed: Some(true),
        buckets,
        credits: None,
        estimate: None,
        fetched_at: now_epoch,
        stale: false,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::PaceStatus;

    #[test]
    fn parses_real_agy_usage_json_shape() {
        let raw = r#"{
            "status": "SUCCESS",
            "command": {
                "name": "usage",
                "data": {
                    "groups": [
                        {
                            "name": "Gemini Models",
                            "buckets": [
                                {
                                    "id": "gemini-weekly",
                                    "window": "weekly",
                                    "remaining_fraction": 0.8479,
                                    "reset_time": "2026-12-27T01:32:46Z"
                                },
                                {
                                    "id": "gemini-5h",
                                    "window": "5h",
                                    "remaining_fraction": 0.4132,
                                    "reset_time": "2026-12-20T06:32:46Z"
                                }
                            ]
                        },
                        {
                            "name": "Claude and GPT models",
                            "buckets": [
                                {
                                    "id": "3p-weekly",
                                    "window": "weekly",
                                    "remaining_fraction": 1
                                },
                                {
                                    "id": "3p-5h",
                                    "window": "5h",
                                    "remaining_fraction": 1
                                }
                            ]
                        }
                    ]
                }
            }
        }"#;
        // 2026-12-20T05:30:00Z -> 1h02m46s left on 5h (~20.9% time left) -> 41.3% rem is OK!
        let now = DateTime::parse_from_rfc3339("2026-12-20T05:30:00Z")
            .unwrap()
            .timestamp();
        let snap = parse_agy_usage_json(raw, now).expect("should parse");
        assert_eq!(snap.id, "google_antigravity");
        assert_eq!(snap.buckets.len(), 2);
        assert_eq!(snap.buckets[0].id, "gemini_models");
        assert_eq!(snap.buckets[0].windows[0].id, "5h");
        assert_eq!(snap.buckets[0].windows[1].id, "7d");
        assert!((snap.buckets[0].windows[0].remaining_percent - 41.3).abs() < 0.2);
        assert!((snap.buckets[0].windows[1].remaining_percent - 84.8).abs() < 0.2);
        assert_eq!(snap.buckets[0].windows[0].pace_status, PaceStatus::Ok);
        assert!(snap.buckets[0].windows[0].is_binding);
        // 3p bucket handles missing reset_time gracefully at 100%
        assert_eq!(snap.buckets[1].windows[0].remaining_percent, 100.0);
    }
}
