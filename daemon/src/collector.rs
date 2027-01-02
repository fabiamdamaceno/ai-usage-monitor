//! One collection cycle: read every provider, enrich with history and publish `state.json`.

use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicI64, Ordering};
use std::time::Duration;

use chrono::Utc;
use tracing::{error, info, warn};

use crate::adapters::anthropic_claude::AnthropicClaudeAdapter;
use crate::adapters::antigravity_gemini::AntigravityGeminiAdapter;
use crate::adapters::openai_codex::OpenAiCodexAdapter;
use crate::adapters::AdapterError;
use crate::analytics::compute_pace_estimate;
use crate::config::Config;
use crate::domain::{
    evaluate_freshness, ProviderQuotaSnapshot, QuotaSnapshot, SyncState, SCHEMA_VERSION,
};
use crate::i18n::{self, Lang};
use crate::ipc::{write_atomic_state, ClientStatePayload};
use crate::storage::{HistorySummary, SeriesKey, Storage};
use crate::upstream::UpstreamClient;

const DAY_SECS: i64 = 86_400;
const SPARKLINE_POINTS: usize = 6;
const CYCLE_POINTS: usize = 60;

/// Outcome of asking one provider for its quotas.
pub struct Reading {
    pub label: &'static str,
    pub provider_id: &'static str,
    pub result: Result<ProviderQuotaSnapshot, AdapterError>,
}

/// The official CLIs installed on this machine.
pub struct LocalProviders {
    codex: OpenAiCodexAdapter,
    gemini: AntigravityGeminiAdapter,
    claude: AnthropicClaudeAdapter,
}

impl LocalProviders {
    pub fn new(cfg: &Config) -> Self {
        // Normally 1-4s each; generous limits let a busy machine answer late instead of not at all
        Self {
            codex: OpenAiCodexAdapter::new(cfg.codex_bin.clone(), Duration::from_secs(30)),
            gemini: AntigravityGeminiAdapter::new(cfg.agy_bin.clone(), Duration::from_secs(45)),
            claude: AnthropicClaudeAdapter::new(
                cfg.claude_bin.clone(),
                cfg.claude_work_dir.clone(),
                Duration::from_secs(45),
            ),
        }
    }

    /// Together is faster, for when a person is waiting. One at a time keeps the memory peak low,
    /// because each CLI may take over 100 MB.
    pub async fn read_all(&self, together: bool) -> [Reading; 3] {
        let codex = self.codex.fetch_snapshot();
        let gemini = self.gemini.fetch_snapshot();
        let claude = self.claude.fetch_snapshot();
        let (codex, gemini, claude) = if together {
            tokio::join!(codex, gemini, claude)
        } else {
            (codex.await, gemini.await, claude.await)
        };
        [
            Reading { label: "Codex", provider_id: "openai-codex", result: codex },
            Reading { label: "Gemini", provider_id: "google_antigravity", result: gemini },
            Reading { label: "Claude", provider_id: "anthropic-claude", result: claude },
        ]
    }
}

enum Source {
    Local(LocalProviders),
    Upstream(UpstreamClient),
}

pub struct Collector {
    source: Source,
    config_dir: PathBuf,
    db_path: PathBuf,
    state_path: PathBuf,
    last_prune_day: AtomicI64,
}

impl Collector {
    pub fn new(cfg: &Config) -> Self {
        Self {
            source: match &cfg.upstream {
                Some(client) => Source::Upstream(client.clone()),
                None => Source::Local(LocalProviders::new(cfg)),
            },
            config_dir: cfg.config_dir.clone(),
            db_path: cfg.db_path.clone(),
            state_path: cfg.state_path.clone(),
            last_prune_day: AtomicI64::new(0),
        }
    }

    /// `manual` is true when a person asked for new data, which a mirror forwards to its server.
    pub async fn collect(
        &self,
        previous: Option<&ClientStatePayload>,
        manual: bool,
    ) -> ClientStatePayload {
        let fallback = std::env::var("AI_USAGE_LANG").ok();
        let lang = Lang::from_config_dir(Some(&self.config_dir), fallback.as_deref());
        self.collect_with_lang(previous, manual, lang).await
    }

    pub async fn collect_with_lang(
        &self,
        previous: Option<&ClientStatePayload>,
        manual: bool,
        lang: Lang,
    ) -> ClientStatePayload {
        let payload = match &self.source {
            Source::Local(providers) => {
                let started = Utc::now().timestamp();
                let readings = providers.read_all(manual).await;
                let now = Utc::now().timestamp();
                let merged = merge_readings(readings, previous, now, lang);
                match merged.failure {
                    Some(state) => degraded(previous, state, merged.errors, now),
                    None => self.enrich(merged, started, now, lang),
                }
            }
            Source::Upstream(client) => mirror(client, previous, manual, lang).await,
        };
        if let Err(e) = write_atomic_state(&self.state_path, &payload) {
            error!("failed to write atomic state.json: {e}");
        }
        payload
    }

    /// Adds history, estimates and chart series to fresh readings.
    fn enrich(&self, merged: Merged, started: i64, now: i64, lang: Lang) -> ClientStatePayload {
        let mut payload = empty_payload(now, SyncState::Fresh);
        payload.snapshot.error_message = join_errors(&merged.errors);
        payload.snapshot.providers = merged.providers;

        match Storage::open(&self.db_path) {
            Ok(storage) => {
                self.prune_daily(&storage, now);
                if let Err(e) = add_history(&storage, &mut payload, started, now, lang) {
                    warn!("failed to update history: {e}");
                }
            }
            Err(e) => error!("failed to open sqlite db: {e}"),
        }
        payload
    }

    fn prune_daily(&self, storage: &Storage, now: i64) {
        let today = now / DAY_SECS;
        if self.last_prune_day.swap(today, Ordering::Relaxed) != today {
            if let Err(e) = storage.prune(now) {
                warn!("failed to prune history: {e}");
            }
        }
    }
}

struct Merged {
    providers: Vec<ProviderQuotaSnapshot>,
    errors: Vec<String>,
    /// Set when no provider could be read in this cycle.
    failure: Option<SyncState>,
}

fn merge_readings(
    readings: impl IntoIterator<Item = Reading>,
    previous: Option<&ClientStatePayload>,
    now: i64,
    lang: Lang,
) -> Merged {
    let mut providers = Vec::new();
    let mut errors = Vec::new();
    let mut any_fresh = false;
    let mut only_auth_errors = true;

    for Reading { label, provider_id, result } in readings {
        match result {
            Ok(p) => {
                any_fresh = true;
                providers.push(p);
            }
            Err(e) => {
                let kept = carry_over(previous, provider_id, now);
                if let AdapterError::BinaryNotFound(bin) = &e {
                    // Never seen here: the person does not use it. The installer writes the full path
                    // only of a CLI it found, so a path that fails means the CLI moved to another folder.
                    let was_here = bin.contains('/')
                        || kept.as_ref().is_some_and(|p| now - p.fetched_at < DAY_SECS);
                    if !was_here {
                        info!("{label} CLI not found ({bin}); skipping");
                        continue;
                    }
                }
                warn!("{label} fetch failed: {e}");
                only_auth_errors &= matches!(e, AdapterError::AuthExpired(_));
                errors.push(format!("{label}: {}", e.public_message(lang)));
                providers.extend(kept);
            }
        }
    }

    let failure = if any_fresh {
        None
    } else if only_auth_errors && !errors.is_empty() {
        Some(SyncState::AuthExpired)
    } else {
        Some(SyncState::Offline)
    };
    if errors.is_empty() && failure.is_some() {
        errors.push(i18n::no_cli_found(lang).into());
    }
    Merged { providers, errors, failure }
}

/// Keeps the last good reading of a provider whose fetch failed, so one slow CLI does not make it
/// vanish from every client. Past the shared freshness limit it is flagged as stale.
fn carry_over(
    previous: Option<&ClientStatePayload>,
    provider_id: &str,
    now: i64,
) -> Option<ProviderQuotaSnapshot> {
    let mut kept = previous?
        .snapshot
        .providers
        .iter()
        .find(|p| p.id == provider_id)?
        .clone();
    kept.stale = evaluate_freshness(kept.fetched_at, now) == SyncState::Stale;
    Some(kept)
}

fn add_history(
    storage: &Storage,
    payload: &mut ClientStatePayload,
    started: i64,
    now: i64,
    lang: Lang,
) -> rusqlite::Result<()> {
    for (idx, provider) in payload.snapshot.providers.iter_mut().enumerate() {
        // Each CLI ends at its own second. What is older than this cycle was carried over from a
        // previous one, and is already stored.
        if provider.fetched_at >= started {
            storage.record_provider(provider)?;
        }
        let Some(bucket) = provider.buckets.first() else {
            continue;
        };
        let key = |window_id| SeriesKey {
            provider_id: &provider.id,
            bucket_id: &bucket.id,
            window_id,
        };
        let weekly = bucket.windows.iter().find(|w| w.id == "7d");
        let primary = bucket
            .windows
            .iter()
            .find(|w| w.id == "5h")
            .or_else(|| bucket.windows.first());

        let samples = match primary {
            Some(w) => storage.samples_for_cycle(key(&w.id), w.resets_at)?,
            None => vec![],
        };
        for w in &bucket.windows {
            let points = storage.cycle_series(key(&w.id), w.resets_at, CYCLE_POINTS)?;
            payload
                .cycle_series
                .insert(format!("{}:{}", provider.id, w.id), points);
        }
        if idx == 0 {
            if let Some(w) = primary {
                payload.sparkline_5h =
                    storage.recent_sparkline(key(&w.id), w.resets_at, SPARKLINE_POINTS)?;
            }
            payload.daily_7d = storage.daily_history(key("7d"), 7, now, lang)?;
            payload.history_summary = storage.history_summary(key("7d"), now)?;
        }
        provider.estimate = Some(compute_pace_estimate(&samples, primary, weekly));
    }
    Ok(())
}

async fn mirror(
    client: &UpstreamClient,
    previous: Option<&ClientStatePayload>,
    manual: bool,
    lang: Lang,
) -> ClientStatePayload {
    if manual {
        if let Err(e) = client.refresh().await {
            warn!("upstream refresh failed: {e}");
        }
    }
    match client.fetch().await {
        Ok(mut payload) => {
            // Its advice, such as a login command, is meant for that machine and not for this one
            if let Some(reason) = &mut payload.snapshot.error_message {
                reason.insert_str(0, i18n::on_server_prefix(lang));
            }
            payload
        }
        Err(e) => {
            warn!("upstream fetch failed: {e}");
            let (state, reason) = match e {
                AdapterError::AuthExpired(action) => {
                    (SyncState::AuthExpired, action.message(lang).into())
                }
                _ => (SyncState::Offline, i18n::server_did_not_respond(lang).into()),
            };
            degraded(previous, state, vec![reason], Utc::now().timestamp())
        }
    }
}

/// Repeats the last payload (keeping its original age) with the reason why it was not updated.
fn degraded(
    previous: Option<&ClientStatePayload>,
    state: SyncState,
    errors: Vec<String>,
    now: i64,
) -> ClientStatePayload {
    let mut payload = previous.cloned().unwrap_or_else(|| empty_payload(now, state));
    payload.snapshot.sync_state = state;
    payload.snapshot.error_message = join_errors(&errors);
    payload
}

fn join_errors(errors: &[String]) -> Option<String> {
    (!errors.is_empty()).then(|| errors.join(" · "))
}

/// What clients see on the very first start, until the first reading arrives.
pub fn first_reading_pending(lang: Lang) -> ClientStatePayload {
    let mut payload = empty_payload(Utc::now().timestamp(), SyncState::Syncing);
    payload.snapshot.error_message = Some(i18n::first_reading_pending(lang).into());
    payload
}

fn empty_payload(now: i64, state: SyncState) -> ClientStatePayload {
    ClientStatePayload {
        snapshot: QuotaSnapshot {
            schema_version: SCHEMA_VERSION,
            fetched_at: now,
            sync_state: state,
            error_message: None,
            providers: vec![],
        },
        sparkline_5h: vec![],
        daily_7d: vec![],
        history_summary: HistorySummary::default(),
        cycle_series: HashMap::new(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::adapters::anthropic_claude::parse_claude_usage_json;
    use crate::i18n::AuthAction;

    const READ_AT: i64 = 1_797_700_000;

    fn claude_payload() -> ClientStatePayload {
        let raw = r#"{"result":"Current session: 10% used · resets 8pm (UTC)"}"#;
        let provider = parse_claude_usage_json(raw, READ_AT).unwrap();
        let mut payload = empty_payload(READ_AT, SyncState::Fresh);
        payload.snapshot.providers.push(provider);
        payload
    }

    fn failing(e: AdapterError) -> Reading {
        Reading { label: "Claude", provider_id: "anthropic-claude", result: Err(e) }
    }

    #[test]
    fn failed_provider_keeps_last_reading_and_turns_stale_after_limit() {
        let payload = claude_payload();
        let recent = carry_over(Some(&payload), "anthropic-claude", READ_AT + 300).unwrap();
        assert!(!recent.stale);
        assert_eq!(recent.fetched_at, READ_AT);

        let old = carry_over(Some(&payload), "anthropic-claude", READ_AT + 1_200).unwrap();
        assert!(old.stale);
        assert_eq!(old.buckets[0].windows[0].remaining_percent, 90.0);

        assert!(carry_over(Some(&payload), "openai-codex", READ_AT).is_none());
        assert!(carry_over(None, "anthropic-claude", READ_AT).is_none());
    }

    #[test]
    fn cli_that_was_never_there_is_skipped() {
        let missing = || [failing(AdapterError::BinaryNotFound("claude".into()))];
        let merged = merge_readings(missing(), None, READ_AT, Lang::En);
        assert!(merged.providers.is_empty());
        assert_eq!(merged.failure, Some(SyncState::Offline));
        assert!(merged.errors[0].contains("doctor"));
    }

    #[test]
    fn cli_that_disappears_keeps_its_last_reading_for_a_day_and_says_why() {
        let payload = claude_payload();
        let missing = || [failing(AdapterError::BinaryNotFound("claude".into()))];
        let merged = merge_readings(missing(), Some(&payload), READ_AT + 1_200, Lang::En);
        assert!(merged.providers[0].stale);
        assert!(merged.errors[0].contains("install.sh"));
        assert!(merge_readings(missing(), Some(&payload), READ_AT + 2 * DAY_SECS, Lang::En).providers.is_empty());
    }

    #[test]
    fn asks_for_login_only_when_every_failure_is_a_login() {
        let login = || failing(AdapterError::AuthExpired(AuthAction::ClaudeLogin));
        assert_eq!(merge_readings([login()], None, READ_AT, Lang::En).failure, Some(SyncState::AuthExpired));
        let mixed = merge_readings([login(), failing(AdapterError::Timeout(30))], None, READ_AT, Lang::En);
        assert_eq!(mixed.failure, Some(SyncState::Offline));
        assert_eq!(mixed.errors.len(), 2);
    }

    #[test]
    fn raw_cli_output_never_reaches_the_clients() {
        let secret = "GET https://x/?key=abc for ana@example.com in /home/ana";
        let merged_en = merge_readings([failing(AdapterError::Protocol(secret.into()))], None, READ_AT, Lang::En);
        assert_eq!(merged_en.errors, ["Claude: failed or returned an unknown format"]);
        let merged_pt = merge_readings([failing(AdapterError::Protocol(secret.into()))], None, READ_AT, Lang::Pt);
        assert_eq!(merged_pt.errors, ["Claude: falhou ou respondeu em um formato desconhecido"]);
    }

    #[test]
    fn degraded_payload_keeps_original_age() {
        let payload = claude_payload();
        let out = degraded(Some(&payload), SyncState::Offline, vec!["x".into()], READ_AT + 900);
        assert_eq!(out.snapshot.fetched_at, READ_AT);
        assert_eq!(out.snapshot.sync_state, SyncState::Offline);
        assert_eq!(out.snapshot.providers.len(), 1);
    }

    #[test]
    fn history_adds_estimate_and_series_per_provider() {
        let st = Storage::open_in_memory().unwrap();
        let mut payload = claude_payload();
        // The other CLIs may take a few seconds more; this reading still belongs to the cycle
        add_history(&st, &mut payload, READ_AT - 2, READ_AT + 5, Lang::En).unwrap();
        assert_eq!(payload.cycle_series["anthropic-claude:5h"].len(), 1);
        assert!(payload.snapshot.providers[0].estimate.is_some());
    }

    #[test]
    fn carried_over_reading_is_not_stored_again() {
        let st = Storage::open_in_memory().unwrap();
        let mut payload = claude_payload();
        add_history(&st, &mut payload, READ_AT + 120, READ_AT + 125, Lang::En).unwrap();
        assert!(payload.cycle_series.get("anthropic-claude:5h").is_none_or(Vec::is_empty));
    }

    #[test]
    fn cli_that_moved_is_reported_even_without_a_previous_reading() {
        let moved = failing(AdapterError::BinaryNotFound("/home/ana/.nvm/v22/bin/claude".into()));
        let merged = merge_readings([moved], None, READ_AT, Lang::En);
        assert!(merged.errors[0].contains("install.sh"));
    }
}
