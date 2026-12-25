use std::collections::HashMap;
use std::fs;
use std::path::Path;

use serde::{Deserialize, Serialize};

use crate::domain::QuotaSnapshot;
use crate::private_fs;
use crate::storage::{CyclePoint, DailyBar, HistorySummary, SparkPoint};

/// Unified payload written atomically to `state.json` (for Cinnamon GJS FileMonitor)
/// and served over HTTP/HTTPS `/v1/snapshot` (for the phone, the watch and mirror daemons).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClientStatePayload {
    pub snapshot: QuotaSnapshot,
    pub sparkline_5h: Vec<SparkPoint>,
    pub daily_7d: Vec<DailyBar>,
    pub history_summary: HistorySummary,
    #[serde(default)]
    pub cycle_series: HashMap<String, Vec<CyclePoint>>,
}

/// Atomically writes `state.json` via temporary sibling + rename so Cinnamon FileMonitor
/// never reads a half-written JSON document.
pub fn write_atomic_state(path: &Path, payload: &ClientStatePayload) -> std::io::Result<()> {
    private_fs::write_atomic(path, &serde_json::to_vec(payload)?)
}

/// Last payload written before a restart, if any, so its readings can still be carried over.
pub fn read_state(path: &Path) -> Option<ClientStatePayload> {
    serde_json::from_str(&fs::read_to_string(path).ok()?).ok()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::{SyncState, SCHEMA_VERSION};

    #[test]
    fn atomic_write_creates_valid_json_without_leaving_tmp() {
        let dir = std::env::temp_dir().join(format!("ai-usage-test-{}", std::process::id()));
        let path = dir.join("state.json");
        let payload = ClientStatePayload {
            snapshot: QuotaSnapshot {
                schema_version: SCHEMA_VERSION,
                fetched_at: 1_797_700_000,
                sync_state: SyncState::Fresh,
                error_message: None,
                providers: vec![],
            },
            sparkline_5h: vec![],
            daily_7d: vec![],
            history_summary: HistorySummary::default(),
            cycle_series: HashMap::new(),
        };
        write_atomic_state(&path, &payload).unwrap();
        assert!(path.exists());
        assert!(!path.with_extension("json.tmp").exists());
        let parsed = read_state(&path).unwrap();
        assert_eq!(parsed.snapshot.schema_version, SCHEMA_VERSION);
        let _ = fs::remove_dir_all(&dir);
    }
}
