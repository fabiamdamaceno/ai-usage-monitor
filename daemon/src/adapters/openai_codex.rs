use std::path::PathBuf;
use std::process::Stdio;
use std::time::Duration;

use chrono::Utc;
use serde::Deserialize;
use serde_json::{json, Value};
use tokio::io::{AsyncBufReadExt, AsyncWriteExt, BufReader};
use tokio::process::Command;
use tokio::time::timeout;

use crate::adapters::AdapterError;
use crate::domain::{
    build_quota_window, mark_binding_window, AuthMode, CreditsInfo, ProviderQuotaSnapshot,
    QuotaBucket,
};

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
    #[serde(default)]
    rate_limits_by_limit_id: std::collections::HashMap<String, RawRateLimitSnapshot>,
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
    used_percent: f64,
    window_duration_mins: u32,
    resets_at: i64,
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

fn parse_responses(
    acc_msg: Value,
    rl_msg: Value,
    now_epoch: i64,
) -> Result<ProviderQuotaSnapshot, AdapterError> {
    if let Some(err) = rl_msg.get("error") {
        let msg = err.to_string();
        if msg.contains("401") || msg.contains("auth") || msg.contains("refresh_token") {
            return Err(AdapterError::AuthExpired(msg));
        }
        return Err(AdapterError::Protocol(msg));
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

    let mut plan_label = acc_res.account.and_then(|a| a.plan_type);
    let mut credits = None;
    let mut buckets = Vec::new();

    let raw_buckets: Vec<(String, RawRateLimitSnapshot)> = if !rl_res.rate_limits_by_limit_id.is_empty() {
        rl_res.rate_limits_by_limit_id.into_iter().collect()
    } else if let Some(single) = rl_res.rate_limits {
        vec![(single.limit_id.clone().unwrap_or_else(|| "codex".into()), single)]
    } else {
        vec![]
    };

    for (key, snap) in raw_buckets {
        if plan_label.is_none() {
            plan_label = snap.plan_type.clone();
        }
        if credits.is_none() {
            credits = parse_credits(snap.credits);
        }
        let mut windows = Vec::new();
        if let Some(p) = snap.primary {
            let wid = if p.window_duration_mins == 300 { "5h" } else { "primary" };
            windows.push(build_quota_window(
                wid,
                p.used_percent,
                p.window_duration_mins,
                p.resets_at,
                now_epoch,
            ));
        }
        if let Some(s) = snap.secondary {
            let wid = if s.window_duration_mins == 10080 { "7d" } else { "secondary" };
            windows.push(build_quota_window(
                wid,
                s.used_percent,
                s.window_duration_mins,
                s.resets_at,
                now_epoch,
            ));
        }
        mark_binding_window(&mut windows);
        buckets.push(QuotaBucket {
            id: snap.limit_id.unwrap_or(key),
            name: snap.limit_name,
            windows,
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
