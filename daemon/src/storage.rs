use std::path::Path;

use chrono::{DateTime, Datelike, Local};
use rusqlite::{params, Connection};
use serde::{Deserialize, Serialize};

use crate::domain::ProviderQuotaSnapshot;
use crate::i18n::{self, Lang};
use crate::private_fs;

const RETENTION_DAYS: i64 = 90;
/// Providers report the same reset a few seconds apart on each read.
const RESET_DRIFT_SECS: i64 = 120;

/// Identifies one quota series. Buckets matter: Antigravity has two groups with the same windows.
#[derive(Clone, Copy)]
pub struct SeriesKey<'a> {
    pub provider_id: &'a str,
    pub bucket_id: &'a str,
    pub window_id: &'a str,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WindowSample {
    pub fetched_at: i64,
    pub used_percent: f64,
    pub remaining_percent: f64,
    pub resets_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CyclePoint {
    pub fetched_at: i64,
    pub remaining_percent: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SparkPoint {
    pub label: String,
    pub used_percent: f64,
    pub remaining_percent: f64,
    pub is_estimate: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DailyBar {
    pub date: String,
    pub label: String,
    /// Percentage points consumed on this day (name kept for schema v1 clients).
    pub peak_used_percent: f64,
    pub is_estimate: bool,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HistorySummary {
    pub avg_daily_4w_pct: Option<f64>,
    pub exhausted_cycles_30d: u32,
}

pub struct Storage {
    conn: Connection,
}

impl Storage {
    pub fn open(path: &Path) -> rusqlite::Result<Self> {
        if let Some(parent) = path.parent() {
            // SQLite creates its files with default permissions, so the directory is what protects them
            if let Err(e) = private_fs::ensure_dir(parent) {
                tracing::warn!("failed to prepare {}: {e}", parent.display());
            }
        }
        let conn = Connection::open(path)?;
        let s = Self { conn };
        s.init()?;
        Ok(s)
    }

    #[cfg(test)]
    pub fn open_in_memory() -> rusqlite::Result<Self> {
        let conn = Connection::open_in_memory()?;
        let s = Self { conn };
        s.init()?;
        Ok(s)
    }

    fn init(&self) -> rusqlite::Result<()> {
        self.conn.execute_batch(
            "
            PRAGMA journal_mode = WAL;
            PRAGMA synchronous = NORMAL;

            CREATE TABLE IF NOT EXISTS window_samples (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fetched_at INTEGER NOT NULL,
                provider_id TEXT NOT NULL,
                bucket_id TEXT NOT NULL,
                window_id TEXT NOT NULL,
                duration_mins INTEGER NOT NULL,
                used_percent REAL NOT NULL,
                remaining_percent REAL NOT NULL,
                resets_at INTEGER NOT NULL
            );
            DROP INDEX IF EXISTS idx_ws_lookup;
            CREATE INDEX IF NOT EXISTS idx_ws_cycle
                ON window_samples (provider_id, bucket_id, window_id, resets_at);
            CREATE INDEX IF NOT EXISTS idx_ws_time
                ON window_samples (provider_id, bucket_id, window_id, fetched_at);

            CREATE TABLE IF NOT EXISTS credit_samples (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fetched_at INTEGER NOT NULL,
                provider_id TEXT NOT NULL,
                balance_numeric REAL NOT NULL
            );
            ",
        )
    }

    pub fn record_provider(&self, p: &ProviderQuotaSnapshot) -> rusqlite::Result<()> {
        let tx = self.conn.unchecked_transaction()?;
        for b in &p.buckets {
            for w in &b.windows {
                tx.execute(
                    "INSERT INTO window_samples
                     (fetched_at, provider_id, bucket_id, window_id, duration_mins, used_percent, remaining_percent, resets_at)
                     VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)",
                    params![
                        p.fetched_at,
                        p.id,
                        b.id,
                        w.id,
                        w.duration_mins,
                        w.used_percent,
                        w.remaining_percent,
                        w.resets_at
                    ],
                )?;
            }
        }
        if let Some(balance) = p.credits.as_ref().and_then(|c| c.balance_numeric) {
            tx.execute(
                "INSERT INTO credit_samples (fetched_at, provider_id, balance_numeric)
                 VALUES (?1, ?2, ?3)",
                params![p.fetched_at, p.id, balance],
            )?;
        }
        tx.commit()
    }

    /// Drops samples older than any screen can show, so the database stops growing.
    pub fn prune(&self, now_epoch: i64) -> rusqlite::Result<()> {
        let cutoff = now_epoch - RETENTION_DAYS * 86_400;
        for table in ["window_samples", "credit_samples"] {
            self.conn
                .execute(&format!("DELETE FROM {table} WHERE fetched_at < ?1"), [cutoff])?;
        }
        Ok(())
    }

    /// Returns all samples belonging to the exact same reset cycle (tolerant of ±120s resetsAt drift).
    pub fn samples_for_cycle(
        &self,
        key: SeriesKey,
        resets_at: i64,
    ) -> rusqlite::Result<Vec<WindowSample>> {
        let mut stmt = self.conn.prepare(
            "SELECT fetched_at, used_percent, remaining_percent, resets_at
             FROM window_samples
             WHERE provider_id = ?1 AND bucket_id = ?2 AND window_id = ?3
               AND resets_at BETWEEN ?4 AND ?5
             ORDER BY fetched_at ASC",
        )?;
        let rows = stmt.query_map(
            params![
                key.provider_id,
                key.bucket_id,
                key.window_id,
                resets_at - RESET_DRIFT_SECS,
                resets_at + RESET_DRIFT_SECS
            ],
            |r| {
                Ok(WindowSample {
                    fetched_at: r.get(0)?,
                    used_percent: r.get(1)?,
                    remaining_percent: r.get(2)?,
                    resets_at: r.get(3)?,
                })
            },
        )?;
        rows.collect()
    }

    /// Returns downsampled real observed (fetched_at, remaining_percent) points for burn-down charting.
    pub fn cycle_series(
        &self,
        key: SeriesKey,
        resets_at: i64,
        max_points: usize,
    ) -> rusqlite::Result<Vec<CyclePoint>> {
        let samples = self.samples_for_cycle(key, resets_at)?;
        Ok(downsample(&samples, max_points)
            .map(|s| CyclePoint {
                fetched_at: s.fetched_at,
                remaining_percent: round1(s.remaining_percent),
            })
            .collect())
    }

    /// Returns up to `max_points` observed samples of the current cycle for a small sparkline.
    pub fn recent_sparkline(
        &self,
        key: SeriesKey,
        resets_at: i64,
        max_points: usize,
    ) -> rusqlite::Result<Vec<SparkPoint>> {
        let samples = self.samples_for_cycle(key, resets_at)?;
        let mut pts: Vec<SparkPoint> = downsample(&samples, max_points)
            .map(|s| SparkPoint {
                label: DateTime::from_timestamp(s.fetched_at, 0)
                    .map(|d| d.with_timezone(&Local).format("%H:%M").to_string())
                    .unwrap_or_else(|| "-".into()),
                used_percent: s.used_percent,
                remaining_percent: s.remaining_percent,
                is_estimate: false,
            })
            .collect();
        Ok(pts.split_off(pts.len().saturating_sub(max_points)))
    }

    /// Quota consumed per local calendar day: the sum of observed increases. Drops are resets, not usage.
    pub fn daily_history(
        &self,
        key: SeriesKey,
        days: i64,
        now_epoch: i64,
        lang: Lang,
    ) -> rusqlite::Result<Vec<DailyBar>> {
        let cutoff = now_epoch - days * 86_400;
        let mut stmt = self.conn.prepare(
            "WITH steps AS (
                SELECT date(fetched_at, 'unixepoch', 'localtime') AS d,
                       used_percent - LAG(used_percent) OVER (ORDER BY fetched_at) AS delta
                FROM window_samples
                WHERE provider_id = ?1 AND bucket_id = ?2 AND window_id = ?3 AND fetched_at >= ?4
             )
             SELECT d, TOTAL(CASE WHEN delta > 0 THEN delta END) FROM steps GROUP BY d ORDER BY d",
        )?;
        let rows = stmt.query_map(
            params![key.provider_id, key.bucket_id, key.window_id, cutoff],
            |r| {
                let date: String = r.get(0)?;
                Ok(DailyBar {
                    label: short_weekday(&date, lang),
                    date,
                    peak_used_percent: round1(r.get(1)?),
                    is_estimate: false,
                })
            },
        )?;
        rows.collect()
    }

    pub fn history_summary(
        &self,
        key: SeriesKey,
        now_epoch: i64,
    ) -> rusqlite::Result<HistorySummary> {
        let bars = self.daily_history(key, 28, now_epoch, Lang::En)?;
        let total: f64 = bars.iter().map(|b| b.peak_used_percent).sum();
        let avg_daily_4w_pct = (!bars.is_empty()).then(|| round1(total / bars.len() as f64));

        let exhausted_cycles_30d = self.conn.query_row(
            "SELECT COUNT(DISTINCT window_id || ':' || (resets_at / 300))
             FROM window_samples
             WHERE provider_id = ?1 AND bucket_id = ?2 AND fetched_at >= ?3 AND remaining_percent <= 0.0",
            params![key.provider_id, key.bucket_id, now_epoch - 30 * 86_400],
            |r| r.get(0),
        )?;

        Ok(HistorySummary {
            avg_daily_4w_pct,
            exhausted_cycles_30d,
        })
    }
}

/// Evenly spaced samples, always keeping the most recent one.
fn downsample(samples: &[WindowSample], max_points: usize) -> impl Iterator<Item = &WindowSample> {
    let step = (samples.len() / max_points.max(1)).max(1);
    let last = samples.len().saturating_sub(1);
    samples
        .iter()
        .enumerate()
        .filter(move |(i, _)| i % step == 0 || *i == last)
        .map(|(_, s)| s)
}

fn round1(value: f64) -> f64 {
    (value * 10.0).round() / 10.0
}

fn short_weekday(iso_date: &str, lang: Lang) -> String {
    chrono::NaiveDate::parse_from_str(iso_date, "%Y-%m-%d")
        .map(|d| i18n::short_weekday(d.weekday(), lang))
        .unwrap_or("—")
        .to_string()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::{build_quota_window, AuthMode, QuotaBucket};

    const RESET: i64 = 1_797_760_000;
    const CODEX_5H: SeriesKey = SeriesKey {
        provider_id: "openai-codex",
        bucket_id: "codex",
        window_id: "5h",
    };

    fn record(st: &Storage, bucket: &str, ts: i64, used: f64, resets_at: i64) {
        st.record_provider(&ProviderQuotaSnapshot {
            id: "openai-codex".into(),
            display_name: "ChatGPT & Codex".into(),
            plan_label: None,
            auth_mode: AuthMode::Subscription,
            ordinary_usage_allowed: None,
            buckets: vec![QuotaBucket {
                id: bucket.into(),
                name: None,
                windows: vec![build_quota_window("5h", used, 300, resets_at, ts)],
            }],
            credits: None,
            estimate: None,
            fetched_at: ts,
            stale: false,
        })
        .unwrap();
    }

    #[test]
    fn cycle_samples_do_not_cross_resets_or_buckets() {
        let st = Storage::open_in_memory().unwrap();
        let next = RESET + 18_000;
        record(&st, "codex", RESET - 10_000, 10.0, RESET);
        record(&st, "codex", RESET - 6_400, 22.0, RESET + 3);
        record(&st, "other-models", RESET - 6_400, 99.0, RESET);
        record(&st, "codex", next - 17_000, 4.0, next);

        let used = |reset| -> Vec<f64> {
            let samples = st.samples_for_cycle(CODEX_5H, reset).unwrap();
            samples.iter().map(|s| s.used_percent).collect()
        };
        assert_eq!(used(RESET), [10.0, 22.0]);
        assert_eq!(used(next), [4.0]);
    }

    #[test]
    fn daily_history_counts_increases_and_ignores_resets_and_idle_time() {
        let st = Storage::open_in_memory().unwrap();
        // Samples seconds apart so the test never straddles midnight in a real time zone
        for (i, used) in [80.0, 80.0, 85.0, 2.0, 5.0].into_iter().enumerate() {
            record(&st, "codex", RESET + i as i64, used, RESET);
        }
        let bars = st.daily_history(CODEX_5H, 7, RESET + 60, Lang::En).unwrap();
        let total: f64 = bars.iter().map(|b| b.peak_used_percent).sum();
        assert_eq!(total, 8.0);
        assert!(["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].contains(&bars[0].label.as_str()));
        let bars_pt = st.daily_history(CODEX_5H, 7, RESET + 60, Lang::Pt).unwrap();
        assert!(["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"].contains(&bars_pt[0].label.as_str()));
    }

    #[test]
    fn prune_keeps_only_the_retention_period() {
        let st = Storage::open_in_memory().unwrap();
        let old_reset = RESET - (RETENTION_DAYS + 1) * 86_400;
        record(&st, "codex", old_reset, 50.0, old_reset);
        record(&st, "codex", RESET, 50.0, RESET);
        st.prune(RESET).unwrap();
        assert!(st.samples_for_cycle(CODEX_5H, old_reset).unwrap().is_empty());
        assert_eq!(st.samples_for_cycle(CODEX_5H, RESET).unwrap().len(), 1);
    }

    #[test]
    fn downsampling_keeps_first_and_latest_reading() {
        let st = Storage::open_in_memory().unwrap();
        for i in 0..200 {
            record(&st, "codex", RESET - 10_000 + i, f64::from(i as i32) / 4.0, RESET);
        }
        let pts = st.cycle_series(CODEX_5H, RESET, 60).unwrap();
        assert!(pts.len() <= 70);
        assert_eq!(pts.first().unwrap().fetched_at, RESET - 10_000);
        assert_eq!(pts.last().unwrap().fetched_at, RESET - 9_801);
        assert_eq!(st.recent_sparkline(CODEX_5H, RESET, 6).unwrap().len(), 6);
    }
}
