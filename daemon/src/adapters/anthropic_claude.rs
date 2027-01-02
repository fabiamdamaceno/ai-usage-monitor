use std::path::PathBuf;
use std::process::Stdio;
use std::time::Duration;

use chrono::{Datelike, NaiveDateTime, NaiveTime, TimeZone, Utc};
use serde::Deserialize;
use tokio::process::Command;
use tokio::time::timeout;

use crate::adapters::{shorten, AdapterError};
use crate::i18n::AuthAction;
use crate::domain::{
    build_quota_window, is_plausible_reset, mark_binding_window, window_id, AuthMode,
    ProviderQuotaSnapshot, QuotaBucket, QuotaWindow,
};

/// Reads Claude subscription quotas through the official CLI (`claude -p "/usage"`).
///
/// `/usage` is a local command: it runs no model turn and consumes no quota. The adapter never
/// touches the CLI's OAuth credentials.
pub struct AnthropicClaudeAdapter {
    claude_bin: PathBuf,
    work_dir: PathBuf,
    rpc_timeout: Duration,
}

#[derive(Debug, Deserialize)]
struct ClaudeResultEnvelope {
    #[serde(default)]
    is_error: bool,
    result: Option<String>,
}

impl AnthropicClaudeAdapter {
    /// `work_dir` should be a directory without project files, so no project context is loaded.
    pub fn new(claude_bin: PathBuf, work_dir: PathBuf, rpc_timeout: Duration) -> Self {
        Self {
            claude_bin,
            work_dir,
            rpc_timeout,
        }
    }

    pub async fn fetch_snapshot(&self) -> Result<ProviderQuotaSnapshot, AdapterError> {
        // A missing cwd also surfaces as NotFound on spawn, which would look like a missing binary.
        std::fs::create_dir_all(&self.work_dir)
            .map_err(|e| AdapterError::Protocol(format!("failed to create work dir: {e}")))?;

        let output = timeout(
            self.rpc_timeout,
            Command::new(&self.claude_bin)
                .args([
                    "-p",
                    "/usage",
                    "--output-format",
                    "json",
                    // Polled every ~2 min: leave no transcripts and load no hooks or MCP servers
                    "--no-session-persistence",
                    "--strict-mcp-config",
                    "--setting-sources",
                    "",
                ])
                // The CLI prints reset times in local time; UTC keeps parsing unambiguous
                .env("TZ", "UTC")
                .current_dir(&self.work_dir)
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
                AdapterError::BinaryNotFound(self.claude_bin.display().to_string())
            } else {
                AdapterError::Protocol(format!("failed to run claude /usage: {e}"))
            }
        })?;

        let stdout = String::from_utf8_lossy(&output.stdout);
        let stderr = String::from_utf8_lossy(&output.stderr);

        if !output.status.success() {
            if is_signed_out(&stdout) || is_signed_out(&stderr) {
                return Err(signed_out_error());
            }
            return Err(AdapterError::Protocol(format!(
                "claude /usage exited with {}: {}",
                output.status,
                shorten(&stderr)
            )));
        }

        parse_claude_usage_json(&stdout, Utc::now().timestamp())
    }
}

fn is_signed_out(text: &str) -> bool {
    let t = text.to_lowercase();
    t.contains("/login") || t.contains("not logged in") || t.contains("claude auth login")
}

fn signed_out_error() -> AdapterError {
    AdapterError::AuthExpired(AuthAction::ClaudeLogin)
}

pub fn parse_claude_usage_json(
    raw: &str,
    now_epoch: i64,
) -> Result<ProviderQuotaSnapshot, AdapterError> {
    let env: ClaudeResultEnvelope = serde_json::from_str(raw.trim())
        .map_err(|e| AdapterError::Protocol(format!("invalid claude /usage JSON: {e}")))?;
    let text = env.result.unwrap_or_default();

    let mut windows: Vec<QuotaWindow> = Vec::new();
    let mut only_other_week = None;
    if !env.is_error {
        for line in text.lines() {
            let Some(duration_mins) = shared_window_minutes(line)? else {
                if line.trim_start().starts_with("Current week (") {
                    only_other_week = Some(line);
                }
                continue;
            };
            let unreadable = || AdapterError::Protocol(format!("unreadable claude line: {}", shorten(line)));
            let used = parse_used_percent(line).ok_or_else(unreadable)?;
            let resets_at = match line.split_once("resets ") {
                Some((_, when)) => parse_reset_utc(when, now_epoch)
                    .filter(|at| is_plausible_reset(*at, duration_mins, now_epoch))
                    .ok_or_else(unreadable)?,
                // No reset is reported while the window has not started yet
                None if used <= 0.0 => now_epoch + i64::from(duration_mins) * 60,
                None => return Err(unreadable()),
            };
            windows.push(build_quota_window(
                window_id(duration_mins),
                used,
                duration_mins,
                resets_at,
                now_epoch,
            ));
        }
    }

    // Without the shared week, that line may be the shared week under a new name, perhaps spent
    if let Some(line) = only_other_week.filter(|_| !windows.iter().any(|w| w.id == "7d")) {
        return Err(AdapterError::Protocol(format!("no shared claude week, only: {}", shorten(line))));
    }
    if windows.is_empty() {
        if is_signed_out(&text) {
            return Err(signed_out_error());
        }
        let first_line = text.lines().next().unwrap_or("empty result");
        return Err(AdapterError::Protocol(format!(
            "claude /usage returned no quota windows: {}",
            shorten(first_line)
        )));
    }
    mark_binding_window(&mut windows);

    Ok(ProviderQuotaSnapshot {
        id: "anthropic-claude".to_string(),
        display_name: "Claude (Anthropic)".to_string(),
        plan_label: None,
        auth_mode: AuthMode::Subscription,
        ordinary_usage_allowed: None,
        buckets: vec![QuotaBucket {
            id: "claude".to_string(),
            name: Some("All models".to_string()),
            windows,
        }],
        credits: None,
        estimate: None,
        fetched_at: now_epoch,
        stale: false,
    })
}

/// How long the window on this line lasts, or `None` when the line is not about a shared quota.
/// A line that reports usage but was not recognized is an error: it could be a renamed, spent quota.
fn shared_window_minutes(line: &str) -> Result<Option<u32>, AdapterError> {
    let label = line.split(':').next().unwrap_or_default().trim();
    match label {
        "Current session" => Ok(Some(300)),
        "Current week" | "Current week (all models)" => Ok(Some(10_080)),
        // Weekly limits of a single model do not block the others
        _ if label.starts_with("Current week (") => Ok(None),
        _ if line.contains("% used") => {
            Err(AdapterError::Protocol(format!("unknown claude quota line: {}", shorten(line))))
        }
        _ => Ok(None),
    }
}

/// `"Current session: 4% used · 48m of 5h · ..."` -> `4.0`; `"<1% used"` counts as 1.
fn parse_used_percent(line: &str) -> Option<f64> {
    let (before, _) = line.split_once("% used")?;
    let (_, number) = before.rsplit_once(':')?;
    number.trim().trim_start_matches('<').parse().ok().filter(|p| (0.0..=100.0).contains(p))
}

/// Parses `"Dec 25, 2:30am (UTC)"`, `"Dec 31, 4pm (UTC)"` or a bare `"2:30am (UTC)"`.
/// The year is never printed, so the first candidate not already in the past is used.
fn parse_reset_utc(raw: &str, now_epoch: i64) -> Option<i64> {
    let (when, zone) = raw.trim().split_once(" (")?;
    if !zone.starts_with("UTC)") {
        return None;
    }
    let (date, time) = match when.rsplit_once(", ") {
        Some((d, t)) => (Some(d), t),
        None => (None, when),
    };
    let time = if time.contains(':') {
        time.to_string()
    } else {
        // chrono needs explicit minutes: "4pm" -> "4:00pm"
        let split = time.len().checked_sub(2)?;
        format!("{}:00{}", time.get(..split)?, time.get(split..)?)
    };

    let now = Utc.timestamp_opt(now_epoch, 0).single()?;
    // Printed times are rounded, so a reset due right now may look slightly past
    let earliest = now_epoch - 3600;
    let candidates: Vec<NaiveDateTime> = match date {
        Some(d) => [now.year() - 1, now.year(), now.year() + 1]
            .iter()
            .filter_map(|y| {
                NaiveDateTime::parse_from_str(&format!("{y} {d} {time}"), "%Y %b %d %I:%M%p").ok()
            })
            .collect(),
        None => {
            let t = NaiveTime::parse_from_str(&time, "%I:%M%p").ok()?;
            let today = now.date_naive();
            vec![today.and_time(t), today.succ_opt()?.and_time(t)]
        }
    };
    candidates
        .into_iter()
        .map(|dt| dt.and_utc().timestamp())
        .find(|ts| *ts >= earliest)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn epoch(rfc3339: &str) -> i64 {
        chrono::DateTime::parse_from_rfc3339(rfc3339)
            .unwrap()
            .timestamp()
    }

    fn envelope(result: &str) -> String {
        serde_json::json!({ "type": "result", "is_error": false, "result": result }).to_string()
    }

    #[test]
    fn parses_real_claude_usage_shape() {
        let raw = envelope(
            "You are currently using your subscription to power your Claude Code usage\n\n\
             Current session: 4% used · 48m of 5h · resets Dec 25, 2:30am (UTC)\n\
             Current week (all models): 12% used · day 1 of 7 · resets Dec 31, 4pm (UTC)",
        );
        let snap = parse_claude_usage_json(&raw, epoch("2026-12-24T22:18:00Z")).unwrap();
        assert_eq!(snap.id, "anthropic-claude");
        let w = &snap.buckets[0].windows;
        assert_eq!(w.len(), 2);
        assert_eq!((w[0].id.as_str(), w[0].remaining_percent), ("5h", 96.0));
        assert_eq!(w[0].resets_at, epoch("2026-12-25T02:30:00Z"));
        assert_eq!((w[1].id.as_str(), w[1].remaining_percent), ("7d", 88.0));
        assert_eq!(w[1].resets_at, epoch("2026-12-31T16:00:00Z"));
        assert!(w[1].is_binding);
    }

    #[test]
    fn reset_after_new_year_rolls_to_next_year() {
        let now = epoch("2026-12-30T12:00:00Z");
        assert_eq!(
            parse_reset_utc("Jan 2, 12am (UTC)", now),
            Some(epoch("2027-01-02T00:00:00Z"))
        );
    }

    #[test]
    fn time_only_reset_picks_next_occurrence() {
        let now = epoch("2026-12-24T22:18:00Z");
        assert_eq!(
            parse_reset_utc("2:30am (UTC)", now),
            Some(epoch("2026-12-25T02:30:00Z"))
        );
        assert_eq!(
            parse_reset_utc("11pm (UTC)", now),
            Some(epoch("2026-12-24T23:00:00Z"))
        );
    }

    #[test]
    fn idle_session_without_reset_is_full_window() {
        let now = epoch("2026-12-24T22:18:00Z");
        let snap = parse_claude_usage_json(&envelope("Current session: 0% used"), now).unwrap();
        assert_eq!(snap.buckets[0].windows[0].seconds_until_reset, 18_000);
    }

    #[test]
    fn never_guesses_when_reset_or_windows_are_unreadable() {
        let now = epoch("2026-12-24T22:18:00Z");
        for text in [
            "Current session: 4% used · resets Dec 25, 2:30am (America/Sao_Paulo)",
            "Current session: 4% used · resets soon",
            "Current session: 4% used · renews Dec 25, 2:30am (UTC)",
            "Current session: 4% used",
            "Current session: 4% used · resets Mar 3, 2:30am (UTC)",
            "Current session: lots used",
            // The weekly quota is there but unreadable or renamed: it must not just vanish
            "Current session: 4% used · resets Dec 25, 2:30am (UTC)\nCurrent week (all models): spent",
            "Current session: 4% used · resets Dec 25, 2:30am (UTC)\nWeekly limit: 100% used",
            "Something else entirely",
            "",
        ] {
            assert!(
                matches!(
                    parse_claude_usage_json(&envelope(text), now),
                    Err(AdapterError::Protocol(_))
                ),
                "{text}"
            );
        }
    }

    #[test]
    fn reads_small_usage_and_the_short_week_label_and_skips_single_models() {
        let now = epoch("2026-12-24T22:18:00Z");
        let raw = envelope(
            "Current session: <1% used · resets Dec 25, 2:30am (UTC)\n\
             Current week: 100% used · resets Dec 31, 4pm (UTC)\n\
             Current week (Opus): 80% used · resets Dec 31, 4pm (UTC)",
        );
        let snap = parse_claude_usage_json(&raw, now).unwrap();
        let shown: Vec<_> = snap.buckets[0].windows.iter().map(|w| (w.id.as_str(), w.remaining_percent)).collect();
        assert_eq!(shown, [("5h", 99.0), ("7d", 0.0)]);
    }

    #[test]
    fn a_renamed_shared_week_is_an_error_and_not_a_missing_window() {
        let raw = envelope(
            "Current session: 40% used · resets Dec 25, 2:30am (UTC)\n\
             Current week (all plans): 100% used · resets Dec 31, 4pm (UTC)",
        );
        assert!(parse_claude_usage_json(&raw, epoch("2026-12-25T00:00:00Z")).is_err());
    }

    #[test]
    fn a_reset_just_passed_at_new_year_is_not_a_year_away() {
        assert_eq!(
            parse_reset_utc("Dec 31, 11:59pm (UTC)", epoch("2027-01-01T00:00:30Z")),
            Some(epoch("2026-12-31T23:59:00Z"))
        );
    }

    #[test]
    fn signed_out_maps_to_auth_expired() {
        let raw = r#"{"is_error":true,"result":"Not logged in · Please run /login"}"#;
        assert!(matches!(
            parse_claude_usage_json(raw, 1_797_700_000),
            Err(AdapterError::AuthExpired(_))
        ));
    }
}
