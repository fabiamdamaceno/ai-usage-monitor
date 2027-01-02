use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::Mutex;
use std::time::{Duration, Instant};

use axum::extract::{Query, State};
use axum::http::{HeaderMap, StatusCode};
use axum::routing::{get, post};
use axum::{Json, Router};
use rand::RngCore;
use serde::Deserialize;
use serde_json::{json, Value};
use tokio::sync::{watch, Notify, RwLock};

use crate::domain::{evaluate_freshness, SyncState, SCHEMA_VERSION};
use crate::i18n::Lang;
use crate::ipc::ClientStatePayload;
use crate::private_fs;
use crate::storage::{DailyBar, SeriesKey, Storage};

pub struct ApiState {
    pub token: String,
    pub latest: RwLock<ClientStatePayload>,
    pub db_path: PathBuf,
    pub config_dir: PathBuf,
    pub refresh_notify: Notify,
    /// Bumped after every finished collection, so `/v1/refresh` can wait for new data.
    collections: watch::Sender<u64>,
    last_collection: Mutex<Option<Instant>>,
}

impl ApiState {
    pub fn new(
        token: String,
        latest: ClientStatePayload,
        db_path: PathBuf,
        config_dir: PathBuf,
    ) -> Self {
        Self {
            token,
            latest: RwLock::new(latest),
            db_path,
            config_dir,
            refresh_notify: Notify::new(),
            collections: watch::Sender::new(0),
            last_collection: Mutex::new(None),
        }
    }

    pub fn finish_collection(&self) {
        *self.last_collection.lock().unwrap_or_else(|e| e.into_inner()) = Some(Instant::now());
        self.collections.send_modify(|n| *n += 1);
    }

    fn just_collected(&self) -> bool {
        self.last_collection
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .is_some_and(|at| at.elapsed() < MIN_REFRESH_GAP)
    }
}

/// Kept below the 6s client timeout; a slower collection still completes in the background.
const REFRESH_WAIT: Duration = Duration::from_secs(5);

/// A reading this recent already answers a refresh request, which keeps repeated taps cheap.
const MIN_REFRESH_GAP: Duration = Duration::from_secs(10);

#[derive(Debug, Deserialize)]
pub struct HistoryQuery {
    pub range: Option<String>,
    /// Provider id; defaults to the first connected provider.
    pub provider: Option<String>,
}

pub fn load_or_create_token(path: &Path) -> std::io::Result<String> {
    if let Some(parent) = path.parent() {
        private_fs::ensure_dir(parent)?;
    }
    if path.exists() {
        let existing = fs::read_to_string(path)?.trim().to_string();
        if existing.len() >= 32 {
            return Ok(existing);
        }
    }
    let mut bytes = [0u8; 32];
    rand::rng().fill_bytes(&mut bytes);
    let token: String = bytes.iter().map(|b| format!("{b:02x}")).collect();
    private_fs::write_atomic(path, format!("{token}\n").as_bytes())?;
    Ok(token)
}

fn check_bearer(headers: &HeaderMap, expected: &str) -> Result<(), StatusCode> {
    let auth = headers
        .get(axum::http::header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .ok_or(StatusCode::UNAUTHORIZED)?;
    let provided = auth
        .strip_prefix("Bearer ")
        .ok_or(StatusCode::UNAUTHORIZED)?;
    if constant_time_eq(provided.as_bytes(), expected.as_bytes()) {
        Ok(())
    } else {
        Err(StatusCode::UNAUTHORIZED)
    }
}

/// Compares every byte, so response time says nothing about how much of a guess was right.
fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    a.len() == b.len() && a.iter().zip(b).fold(0u8, |acc, (x, y)| acc | (x ^ y)) == 0
}

pub fn build_router(state: Arc<ApiState>) -> Router {
    Router::new()
        .route("/v1/health", get(health))
        .route("/v1/snapshot", get(get_snapshot))
        .route("/v1/history", get(get_history))
        .route("/v1/refresh", post(trigger_refresh))
        .with_state(state)
}

async fn health() -> Json<Value> {
    Json(json!({ "status": "ok", "schemaVersion": SCHEMA_VERSION }))
}

async fn get_snapshot(
    State(state): State<Arc<ApiState>>,
    headers: HeaderMap,
) -> Result<Json<ClientStatePayload>, StatusCode> {
    check_bearer(&headers, &state.token)?;
    let mut payload = state.latest.read().await.clone();
    if matches!(
        payload.snapshot.sync_state,
        SyncState::Fresh | SyncState::Aging | SyncState::Stale
    ) {
        let now = chrono::Utc::now().timestamp();
        payload.snapshot.sync_state = evaluate_freshness(payload.snapshot.fetched_at, now);
    }
    Ok(Json(payload))
}

async fn get_history(
    State(state): State<Arc<ApiState>>,
    headers: HeaderMap,
    Query(q): Query<HistoryQuery>,
) -> Result<Json<Vec<DailyBar>>, StatusCode> {
    check_bearer(&headers, &state.token)?;
    let days = match q.range.as_deref() {
        Some("30d") => 30,
        _ => 7,
    };
    let latest = state.latest.read().await;
    let provider = latest
        .snapshot
        .providers
        .iter()
        .find(|p| q.provider.as_ref().is_none_or(|id| *id == p.id))
        .ok_or(StatusCode::NOT_FOUND)?;
    let bucket = provider.buckets.first().ok_or(StatusCode::NOT_FOUND)?;
    let key = SeriesKey {
        provider_id: &provider.id,
        bucket_id: &bucket.id,
        window_id: "7d",
    };
    let now = chrono::Utc::now().timestamp();
    let fallback = std::env::var("AI_USAGE_LANG").ok();
    let lang = Lang::from_config_dir(Some(&state.config_dir), fallback.as_deref());
    let bars = Storage::open(&state.db_path)
        .and_then(|db| db.daily_history(key, days, now, lang))
        .map_err(|_| StatusCode::INTERNAL_SERVER_ERROR)?;
    Ok(Json(bars))
}

async fn trigger_refresh(
    State(state): State<Arc<ApiState>>,
    headers: HeaderMap,
) -> Result<Json<Value>, StatusCode> {
    check_bearer(&headers, &state.token)?;
    if state.just_collected() {
        return Ok(Json(json!({ "accepted": true, "completed": true })));
    }
    let mut done = state.collections.subscribe();
    state.refresh_notify.notify_one();
    let completed = matches!(
        tokio::time::timeout(REFRESH_WAIT, done.changed()).await,
        Ok(Ok(()))
    );
    Ok(Json(json!({ "accepted": true, "completed": completed })))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn headers(value: &str) -> HeaderMap {
        let mut h = HeaderMap::new();
        h.insert(axum::http::header::AUTHORIZATION, value.parse().unwrap());
        h
    }

    #[test]
    fn only_the_exact_bearer_token_is_accepted() {
        assert!(check_bearer(&headers("Bearer secret"), "secret").is_ok());
        for wrong in ["Bearer secreT", "Bearer secret1", "Bearer ", "secret", "Basic secret"] {
            assert!(check_bearer(&headers(wrong), "secret").is_err(), "{wrong}");
        }
        assert!(check_bearer(&HeaderMap::new(), "secret").is_err());
    }
}
