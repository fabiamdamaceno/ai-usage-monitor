use std::collections::BTreeMap;
use std::path::PathBuf;
use std::process::Stdio;
use std::time::Duration;

use chrono::Utc;
use serde::Deserialize;
use serde_json::{json, Value};
use tokio::io::{AsyncBufReadExt, AsyncWriteExt, BufReader};
use tokio::process::Command;
use tokio::time::timeout;

use crate::adapters::{shorten, AdapterError};
use crate::i18n::AuthAction;
use crate::domain::{
    build_quota_window, is_plausible_reset, mark_binding_window, window_id, AuthMode, CreditsInfo,
    ProviderQuotaSnapshot, QuotaBucket, QuotaWindow,
};

/// Limit of the plan itself, used when the answer does not name it.
const MAIN_LIMIT_ID: &str = "codex";

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawAccountReadResult {
    account: Option<RawAccount>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawAccount {
    #[serde(rename = "type")]
    account_type: Option<String>,
    plan_type: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawRateLimitsResult {
    ordinary_usage_allowed: Option<bool>,
    rate_limits: Option<RawRateLimitSnapshot>,
    rate_limits_by_limit_id: Option<BTreeMap<String, RawRateLimitSnapshot>>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawRateLimitSnapshot {
    limit_id: Option<String>,
    limit_name: Option<String>,
    primary: Option<RawWindow>,
    secondary: Option<RawWindow>,
    credits: Option<RawCredits>,
    plan_type: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawWindow {
    used_percent: Option<f64>,
    window_duration_mins: Option<u32>,
    resets_at: Option<i64>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawCredits {
    has_credits: bool,
    unlimited: bool,
    balance: Option<Value>,
}

pub struct OpenAiCodexAdapter {
    codex_bin: PathBuf,
    rpc_timeout: Duration,
}

impl OpenAiCodexAdapter {
    pub fn new(codex_bin: PathBuf, rpc_timeout: Duration) -> Self {
        Self {
            codex_bin,
            rpc_timeout,
        }
    }

    pub async fn fetch_snapshot(&self) -> Result<ProviderQuotaSnapshot, AdapterError> {
        let mut child = Command::new(&self.codex_bin)
            .args(["app-server", "--listen", "stdio://"])
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .kill_on_drop(true)
            .spawn()
            .map_err(|e| {
                if e.kind() == std::io::ErrorKind::NotFound {
                    AdapterError::BinaryNotFound(self.codex_bin.display().to_string())
                } else {
                    AdapterError::Protocol(format!("failed to run codex: {e}"))
                }
            })?;

        let mut stdin = child
            .stdin
            .take()
            .ok_or_else(|| AdapterError::Protocol("missing child stdin".into()))?;
        let stdout = child
            .stdout
            .take()
            .ok_or_else(|| AdapterError::Protocol("missing child stdout".into()))?;
        let mut reader = BufReader::new(stdout).lines();

        let rpc_fut = async {
            write_json_line(
                &mut stdin,
                &json!({
                    "id": 1,
                    "method": "initialize",
                    "params": {
                        "clientInfo": { "name": "ai-usage-daemon", "version": env!("CARGO_PKG_VERSION") },
                        "capabilities": { "experimentalApi": true }
                    }
                }),
            )
            .await?;
            let _init = read_response_for_id(&mut reader, 1).await?;

            write_json_line(&mut stdin, &json!({ "method": "initialized", "params": {} })).await?;
            write_json_line(&mut stdin, &json!({ "id": 2, "method": "account/read", "params": {} }))
                .await?;
            let acc_msg = read_response_for_id(&mut reader, 2).await?;

            write_json_line(
                &mut stdin,
                &json!({ "id": 3, "method": "account/rateLimits/read", "params": {} }),
            )
            .await?;
            let rl_msg = read_response_for_id(&mut reader, 3).await?;

            Ok::<(Value, Value), AdapterError>((acc_msg, rl_msg))
        };

        let res = timeout(self.rpc_timeout, rpc_fut)
            .await
            .map_err(|_| AdapterError::Timeout(self.rpc_timeout.as_secs()))?;

        // Clean shutdown: drop stdin then wait briefly before drop/kill_on_drop
        drop(stdin);
        let _ = timeout(Duration::from_secs(2), child.wait()).await;

        let (acc_msg, rl_msg) = res?;
        parse_responses(acc_msg, rl_msg, Utc::now().timestamp())
    }
}

async fn write_json_line(
    stdin: &mut tokio::process::ChildStdin,
    val: &Value,
) -> Result<(), AdapterError> {
    let mut line = serde_json::to_string(val).map_err(|e| AdapterError::Protocol(e.to_string()))?;
    line.push('\n');
    stdin
        .write_all(line.as_bytes())
        .await
        .map_err(|e| AdapterError::Protocol(e.to_string()))?;
    stdin
        .flush()
        .await
        .map_err(|e| AdapterError::Protocol(e.to_string()))
}

async fn read_response_for_id(
    lines: &mut tokio::io::Lines<BufReader<tokio::process::ChildStdout>>,
    target_id: u64,
) -> Result<Value, AdapterError> {
    while let Some(line) = lines
        .next_line()
        .await
        .map_err(|e| AdapterError::Protocol(e.to_string()))?
    {
        if line.trim().is_empty() {
            continue;
        }
        let val: Value = match serde_json::from_str(&line) {
            Ok(v) => v,
            Err(_) => continue,
        };
        if val.get("id").and_then(Value::as_u64) == Some(target_id) {
            return Ok(val);
        }
    }
    Err(AdapterError::Protocol(format!(
        "eof before response id={target_id}"
    )))
}

fn parse_credits(raw: Option<RawCredits>) -> Option<CreditsInfo> {
    raw.map(|c| {
        let (balance_raw, balance_numeric) = match c.balance {
            Some(Value::String(s)) => {
                let parsed = s.parse::<f64>().ok();
                (Some(s), parsed)
            }
            Some(Value::Number(n)) => {
                let f = n.as_f64();
                (Some(n.to_string()), f)
            }
            _ => (None, None),
        };
        CreditsInfo {
            has_credits: c.has_credits,
            unlimited: c.unlimited,
            balance_raw,
            balance_numeric,
        }
    })
}

/// Reads one limit. A window whose numbers are missing is an error: hiding it could leave a spent
/// quota out of sight.
fn parse_windows(
    raw: [Option<RawWindow>; 2],
    now_epoch: i64,
) -> Result<Vec<QuotaWindow>, AdapterError> {
    let mut windows = Vec::new();
    for w in raw.into_iter().flatten() {
        let (Some(used), Some(duration)) = (w.used_percent, w.window_duration_mins) else {
            return Err(AdapterError::Protocol("codex window without usage or duration".into()));
        };
        let resets_at = match w.resets_at {
            Some(at) if is_plausible_reset(at, duration, now_epoch) => at,
            // An untouched window may have no reset yet
            None if used <= 0.0 => now_epoch + i64::from(duration) * 60,
            other => {
                return Err(AdapterError::Protocol(format!("unusable codex reset time: {other:?}")))
            }
        };
        windows.push(build_quota_window(window_id(duration), used, duration, resets_at, now_epoch));
    }
    windows.sort_by_key(|w| w.duration_mins);
    mark_binding_window(&mut windows);
    Ok(windows)
}

fn is_signed_out(message: &str) -> bool {
    let m = message.to_lowercase();
    ["401", "unauthorized", "unauthenticated", "refresh_token", "not logged in", "authentication required"]
        .iter()
        .any(|hint| m.contains(hint))
}

fn signed_out_error() -> AdapterError {
    AdapterError::AuthExpired(AuthAction::CodexLogin)
}

fn parse_responses(
    acc_msg: Value,
    rl_msg: Value,
    now_epoch: i64,
) -> Result<ProviderQuotaSnapshot, AdapterError> {
    if let Some(err) = rl_msg.get("error") {
        let msg = err.to_string();
        if is_signed_out(&msg) {
            return Err(signed_out_error());
        }
        return Err(AdapterError::Protocol(shorten(&msg)));
    }

    let acc_res: RawAccountReadResult = serde_json::from_value(
        acc_msg.get("result").cloned().unwrap_or(Value::Null),
    )
    .unwrap_or(RawAccountReadResult { account: None });

    let auth_mode = match acc_res
        .account
        .as_ref()
        .and_then(|a| a.account_type.as_deref())
    {
        Some("chatgpt") => AuthMode::Subscription,
        Some("apiKey") => return Err(AdapterError::ApiKeyUnsupported),
        None => AuthMode::SignedOut,
        _ => AuthMode::Unknown,
    };

    let rl_res: RawRateLimitsResult = serde_json::from_value(
        rl_msg.get("result").cloned().unwrap_or(Value::Null),
    )
    .map_err(|e| AdapterError::Protocol(format!("invalid rateLimits payload: {e}")))?;

    // `rateLimits` is the plan's own limit; the map repeats it and may add others
    let main = rl_res.rate_limits;
    let main_id = main
        .as_ref()
        .and_then(|m| m.limit_id.clone())
        .unwrap_or_else(|| MAIN_LIMIT_ID.into());
    let mut limits: BTreeMap<String, RawRateLimitSnapshot> =
        rl_res.rate_limits_by_limit_id.unwrap_or_default();
    if let Some(main) = main {
        limits.entry(main_id.clone()).or_insert(main);
    }

    let mut plan_label = acc_res.account.and_then(|a| a.plan_type);
    let mut credits = None;
    let mut buckets = Vec::new();
    // Every client shows the first bucket, so the plan's own limit always comes first
    let first = limits.remove(&main_id).map(|snap| (main_id, snap));
    for (idx, (id, snap)) in first.into_iter().chain(limits).enumerate() {
        plan_label = plan_label.or(snap.plan_type);
        credits = credits.or_else(|| parse_credits(snap.credits));
        match parse_windows([snap.primary, snap.secondary], now_epoch) {
            Ok(windows) if !windows.is_empty() => buckets.push(QuotaBucket {
                id,
                name: snap.limit_name,
                windows,
            }),
            // Only the first one is on screen; an extra limit may be left out
            Err(e) if idx == 0 => return Err(e),
            _ if idx == 0 => break,
            _ => {}
        }
    }

    if buckets.is_empty() {
        return Err(if auth_mode == AuthMode::SignedOut {
            signed_out_error()
        } else {
            AdapterError::Protocol("codex returned no quota windows".into())
        });
    }

    Ok(ProviderQuotaSnapshot {
        id: "openai-codex".into(),
        display_name: "ChatGPT & Codex".into(),
        plan_label,
        auth_mode,
        ordinary_usage_allowed: rl_res.ordinary_usage_allowed,
        buckets,
        credits,
        estimate: None,
        fetched_at: now_epoch,
        stale: false,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    const NOW: i64 = 1_797_700_000;

    fn window(used: f64, mins: u32, secs_left: i64) -> Value {
        json!({ "usedPercent": used, "windowDurationMins": mins, "resetsAt": NOW + secs_left })
    }

    fn limit(id: &str, used_5h: f64, used_7d: f64) -> Value {
        json!({
            "limitId": id,
            "primary": window(used_5h, 300, 8_000),
            "secondary": window(used_7d, 10_080, 400_000),
            "credits": { "hasCredits": true, "unlimited": false, "balance": "12.5" },
            "planType": "plus"
        })
    }

    fn parse(result: Value) -> Result<ProviderQuotaSnapshot, AdapterError> {
        let account = json!({ "id": 2, "result": { "account": { "type": "chatgpt", "planType": "plus" } } });
        parse_responses(account, json!({ "id": 3, "result": result }), NOW)
    }

    fn shown(snap: &ProviderQuotaSnapshot) -> Vec<(&str, f64)> {
        snap.buckets[0].windows.iter().map(|w| (w.id.as_str(), w.remaining_percent)).collect()
    }

    #[test]
    fn parses_the_usual_answer() {
        let snap = parse(json!({
            "ordinaryUsageAllowed": true,
            "rateLimits": limit("codex", 44.0, 34.0),
            "rateLimitsByLimitId": { "codex": limit("codex", 44.0, 34.0) }
        }))
        .unwrap();
        assert_eq!(snap.buckets.len(), 1);
        assert_eq!(shown(&snap), [("5h", 56.0), ("7d", 66.0)]);
        assert_eq!(snap.credits.unwrap().balance_numeric, Some(12.5));
        assert_eq!(snap.plan_label.as_deref(), Some("plus"));
    }

    #[test]
    fn the_plan_limit_always_comes_first() {
        for _ in 0..50 {
            let snap = parse(json!({
                "rateLimits": limit("codex", 80.0, 10.0),
                "rateLimitsByLimitId": {
                    "a_other": limit("a_other", 0.0, 0.0),
                    "codex": limit("codex", 80.0, 10.0),
                    "z_other": limit("z_other", 0.0, 0.0)
                }
            }))
            .unwrap();
            assert_eq!(snap.buckets.iter().map(|b| b.id.as_str()).collect::<Vec<_>>(), ["codex", "a_other", "z_other"]);
            assert_eq!(shown(&snap)[0], ("5h", 20.0));
        }
    }

    #[test]
    fn a_null_map_falls_back_to_the_single_limit() {
        let snap = parse(json!({ "rateLimits": limit("codex", 44.0, 34.0), "rateLimitsByLimitId": null })).unwrap();
        assert_eq!(shown(&snap), [("5h", 56.0), ("7d", 66.0)]);
    }

    #[test]
    fn a_lone_weekly_window_is_never_called_5h() {
        let snap = parse(json!({ "rateLimits": { "primary": window(60.0, 10_080, 500_000), "secondary": null } })).unwrap();
        assert_eq!(shown(&snap), [("7d", 40.0)]);
    }

    #[test]
    fn an_answer_without_usable_windows_is_an_error() {
        for result in [
            json!({}),
            json!({ "limits": limit("codex", 1.0, 1.0) }),
            json!({ "rateLimits": { "primary": null, "secondary": null } }),
            json!({ "rateLimits": { "primary": { "usedPercent": 5.0, "windowDurationMins": 300, "resetsAt": null } } }),
            json!({ "rateLimits": { "primary": { "usedPercent": null, "windowDurationMins": 300, "resetsAt": NOW } } }),
            json!({ "rateLimits": { "primary": window(5.0, 300, 90_000) } }),
            // The plan's limit is unreadable: showing the other one in its place would mislead
            json!({
                "rateLimits": { "limitId": "codex", "primary": null },
                "rateLimitsByLimitId": { "codex": { "primary": null }, "other": limit("other", 0.0, 0.0) }
            }),
        ] {
            assert!(matches!(parse(result.clone()), Err(AdapterError::Protocol(_))), "{result}");
        }
    }

    #[test]
    fn an_untouched_window_may_have_no_reset() {
        let snap = parse(json!({ "rateLimits": { "primary": { "usedPercent": 0.0, "windowDurationMins": 300 } } })).unwrap();
        assert_eq!(snap.buckets[0].windows[0].seconds_until_reset, 18_000);
    }

    #[test]
    fn only_a_real_sign_out_asks_for_login() {
        let fail = |message: &str| {
            parse_responses(json!({}), json!({ "id": 3, "error": { "message": message } }), NOW).unwrap_err()
        };
        assert!(matches!(fail("HTTP 401 Unauthorized"), AdapterError::AuthExpired(_)));
        assert!(matches!(
            fail("error sending request for url (https://auth.openai.com/oauth/token)"),
            AdapterError::Protocol(_)
        ));
        let signed_out = parse_responses(json!({ "result": { "account": null } }), json!({ "result": {} }), NOW);
        assert!(matches!(signed_out, Err(AdapterError::AuthExpired(_))));
        let api_key = parse_responses(json!({ "result": { "account": { "type": "apiKey" } } }), json!({ "result": {} }), NOW);
        assert!(matches!(api_key, Err(AdapterError::ApiKeyUnsupported)));
    }
}
