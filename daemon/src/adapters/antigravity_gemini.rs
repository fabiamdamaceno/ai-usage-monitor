use std::path::PathBuf;
use std::process::Stdio;
use std::time::Duration;

use chrono::{DateTime, Utc};
use serde::Deserialize;
use tokio::process::Command;
use tokio::time::timeout;

use crate::adapters::{shorten, AdapterError};
use crate::domain::{
    build_quota_window, is_plausible_reset, mark_binding_window, window_id, AuthMode,
    ProviderQuotaSnapshot, QuotaBucket, QuotaWindow,
};

const UNTOUCHED_FRACTION: f64 = 0.995;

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
                    "Rode `agy` no computador e entre na conta".into(),
                ));
            }
            return Err(AdapterError::Protocol(format!(
                "agy usage exited with {}: {}",
                output.status,
                shorten(&stderr)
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

fn window_minutes(raw_window: &str) -> Option<u32> {
    match raw_window.to_lowercase().as_str() {
        "5h" | "five_hour" => Some(300),
        "weekly" | "7d" => Some(10_080),
        "daily" | "24h" => Some(1_440),
        _ => None,
    }
}

impl AgyQuotaGroup {
    fn is_gemini(&self) -> bool {
        self.name.to_lowercase().contains("gemini")
            || self.buckets.iter().any(|b| b.id.as_deref().is_some_and(|id| id.starts_with("gemini")))
    }

    fn windows(&self, now_epoch: i64) -> Result<Vec<QuotaWindow>, AdapterError> {
        let mut windows = Vec::new();
        for b in &self.buckets {
            let unusable = |what: &str| AdapterError::Protocol(format!("agy {what} in {:?}", b.window));
            let duration = window_minutes(&b.window).ok_or_else(|| unusable("unknown window"))?;
            if !(0.0..=1.0).contains(&b.remaining_fraction) {
                return Err(unusable("fraction out of range"));
            }
            let resets_at = match &b.reset_time {
                Some(raw) => DateTime::parse_from_rfc3339(raw)
                    .map(|dt| dt.timestamp())
                    .ok()
                    .filter(|at| is_plausible_reset(*at, duration, now_epoch))
                    .ok_or_else(|| unusable("unusable reset time"))?,
                // The CLI leaves the reset out only while the quota is untouched
                None if b.remaining_fraction >= UNTOUCHED_FRACTION => {
                    now_epoch + i64::from(duration) * 60
                }
                None => return Err(unusable("missing reset time")),
            };
            let used = (1.0 - b.remaining_fraction) * 100.0;
            windows.push(build_quota_window(window_id(duration), used, duration, resets_at, now_epoch));
        }
        windows.sort_by_key(|w| w.duration_mins);
        mark_binding_window(&mut windows);
        Ok(windows)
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

    let (gemini, others): (Vec<_>, Vec<_>) = data.groups.into_iter().partition(AgyQuotaGroup::is_gemini);
    let mut buckets: Vec<QuotaBucket> = Vec::new();
    for (idx, group) in gemini.into_iter().enumerate() {
        // The first one is on screen, so a doubt about it is an error instead of a missing window
        let windows = group.windows(now_epoch)?;
        if !windows.is_empty() {
            buckets.push(QuotaBucket {
                id: if idx == 0 { "gemini_models".into() } else { format!("gemini_models_{}", idx + 1) },
                name: Some(group.name),
                windows,
            });
        }
    }
    if buckets.is_empty() {
        return Err(AdapterError::Protocol("agy usage returned no Gemini quota".into()));
    }
    for group in others {
        if let Some(windows) = group.windows(now_epoch).ok().filter(|w| !w.is_empty()) {
            buckets.push(QuotaBucket { id: "antigravity_3p".into(), name: Some(group.name), windows });
        }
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

    fn usage(name: &str, buckets: &str) -> String {
        format!(
            r#"{{"status":"SUCCESS","command":{{"data":{{"groups":[
                {{"name":"Claude and GPT models","buckets":[{{"id":"3p-5h","window":"5h","remaining_fraction":1}}]}},
                {{"name":"{name}","buckets":[{buckets}]}}]}}}}}}"#
        )
    }

    fn now() -> i64 {
        DateTime::parse_from_rfc3339("2026-12-20T05:30:00Z").unwrap().timestamp()
    }

    #[test]
    fn a_renamed_group_is_still_found_by_its_bucket_id() {
        let raw = usage(
            "Google Models",
            r#"{"id":"gemini-5h","window":"5h","remaining_fraction":0.05,"reset_time":"2026-12-20T06:32:46Z"}"#,
        );
        let snap = parse_agy_usage_json(&raw, now()).unwrap();
        assert_eq!(snap.buckets[0].id, "gemini_models");
        assert_eq!(snap.buckets[0].windows[0].remaining_percent, 5.0);
    }

    #[test]
    fn never_guesses_when_the_gemini_quota_is_unreadable() {
        for buckets in [
            // Used, but without a readable reset
            r#"{"window":"5h","remaining_fraction":0.3}"#,
            r#"{"window":"5h","remaining_fraction":0.3,"reset_time":"in 2 hours"}"#,
            r#"{"window":"5h","remaining_fraction":0.3,"reset_time":"2027-12-20T06:32:46Z"}"#,
            // A percentage where a fraction was expected
            r#"{"window":"5h","remaining_fraction":41.3,"reset_time":"2026-12-20T06:32:46Z"}"#,
            // An unknown window could be the spent one
            r#"{"window":"5h","remaining_fraction":1},{"window":"7 days","remaining_fraction":0}"#,
            "",
        ] {
            let res = parse_agy_usage_json(&usage("Gemini Models", buckets), now());
            assert!(matches!(res, Err(AdapterError::Protocol(_))), "{buckets}");
        }
        let without_gemini = usage("Other", r#"{"window":"5h","remaining_fraction":1}"#);
        assert!(parse_agy_usage_json(&without_gemini, now()).is_err());
    }

    #[test]
    fn two_gemini_groups_keep_separate_ids() {
        let raw = r#"{"command":{"data":{"groups":[
            {"name":"Gemini Pro","buckets":[{"window":"5h","remaining_fraction":1}]},
            {"name":"Gemini Flash","buckets":[{"window":"5h","remaining_fraction":1}]}]}}}"#;
        let ids: Vec<_> = parse_agy_usage_json(raw, now()).unwrap().buckets.into_iter().map(|b| b.id).collect();
        assert_eq!(ids, ["gemini_models", "gemini_models_2"]);
    }
}
