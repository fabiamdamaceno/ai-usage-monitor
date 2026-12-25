use serde::{Deserialize, Serialize};

pub const SCHEMA_VERSION: u32 = 1;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SyncState {
    Fresh,
    Aging,
    Stale,
    Syncing,
    AuthExpired,
    Offline,
    Unconfigured,
    /// A state added by a newer server; a mirror must still accept the rest of the reading.
    #[serde(other)]
    Unknown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PaceStatus {
    Ok,
    Warn,
    Critical,
    Exhausted,
    #[serde(other)]
    Unknown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum AuthMode {
    Subscription,
    ApiKeyUnsupported,
    SignedOut,
    Expired,
    #[serde(other)]
    Unknown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum EstimateConfidence {
    None,
    Low,
    High,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QuotaSnapshot {
    pub schema_version: u32,
    pub fetched_at: i64,
    pub sync_state: SyncState,
    pub error_message: Option<String>,
    pub providers: Vec<ProviderQuotaSnapshot>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProviderQuotaSnapshot {
    pub id: String,
    pub display_name: String,
    pub plan_label: Option<String>,
    pub auth_mode: AuthMode,
    pub ordinary_usage_allowed: Option<bool>,
    pub buckets: Vec<QuotaBucket>,
    pub credits: Option<CreditsInfo>,
    pub estimate: Option<PaceEstimate>,
    /// When this provider was last read successfully (may be older than the snapshot itself).
    #[serde(default)]
    pub fetched_at: i64,
    /// True when recent reads failed and these are old values carried over from an earlier snapshot.
    #[serde(default)]
    pub stale: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QuotaBucket {
    pub id: String,
    pub name: Option<String>,
    pub windows: Vec<QuotaWindow>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QuotaWindow {
    pub id: String,
    pub duration_mins: u32,
    pub used_percent: f64,
    pub remaining_percent: f64,
    pub resets_at: i64,
    pub seconds_until_reset: i64,
    pub time_remaining_percent: f64,
    pub pace_delta_percent: f64,
    pub pace_status: PaceStatus,
    pub is_binding: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreditsInfo {
    pub has_credits: bool,
    pub unlimited: bool,
    pub balance_raw: Option<String>,
    pub balance_numeric: Option<f64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PaceEstimate {
    pub burn_rate_pct_per_hour: Option<f64>,
    pub projected_exhaustion_secs: Option<i64>,
    pub sustainable_daily_pct: Option<f64>,
    pub confidence: EstimateConfidence,
}

/// Evaluates pace-relative color status comparing remaining quota against remaining time until reset.
///
/// Above 80% remaining never warns: early in the week a normal day already looks "behind".
/// - `Exhausted`: remaining <= 0%
/// - `Critical`: (remaining <= 15% AND time_remaining > remaining + 5%) OR (pace_delta <= -35% AND remaining <= 35%)
/// - `Warn`: remaining < 80% AND pace_delta < -8%
/// - `Ok`: otherwise (e.g., 18% left with 25m until reset -> Ok!)
pub fn evaluate_pace_status(remaining_pct: f64, time_remaining_pct: f64) -> PaceStatus {
    let rem = remaining_pct.clamp(0.0, 100.0);
    let time_rem = time_remaining_pct.clamp(0.0, 100.0);
    let pace_delta = rem - time_rem;

    if rem <= 0.0 {
        PaceStatus::Exhausted
    } else if (rem <= 15.0 && time_rem > rem + 5.0) || (pace_delta <= -35.0 && rem <= 35.0) {
        PaceStatus::Critical
    } else if rem < 80.0 && pace_delta < -8.0 {
        PaceStatus::Warn
    } else {
        PaceStatus::Ok
    }
}

/// Names a window by how long it lasts, never by its position in the CLI's answer.
pub fn window_id(duration_mins: u32) -> String {
    match duration_mins {
        10_080 => "7d".into(),
        m if m > 1_440 && m % 1_440 == 0 => format!("{}d", m / 1_440),
        m if m > 0 && m % 60 == 0 => format!("{}h", m / 60),
        m => format!("{m}m"),
    }
}

/// A reset further away than the window itself (plus some clock drift) was misread.
pub fn is_plausible_reset(resets_at: i64, duration_mins: u32, now_epoch: i64) -> bool {
    const CLOCK_DRIFT_SECS: i64 = 3_600;
    resets_at <= now_epoch + i64::from(duration_mins) * 60 + CLOCK_DRIFT_SECS
}

/// Computes derived deterministic metrics for a single quota window at `now_epoch`.
pub fn build_quota_window(
    id: impl Into<String>,
    used_percent: f64,
    duration_mins: u32,
    resets_at: i64,
    now_epoch: i64,
) -> QuotaWindow {
    let used = used_percent.clamp(0.0, 100.0);
    // Rounded first, so what shows as 0% is also treated as exhausted
    let remaining = ((100.0 - used).clamp(0.0, 100.0) * 10.0).round() / 10.0;
    let secs_left = (resets_at - now_epoch).max(0);
    let total_secs = (duration_mins as f64) * 60.0;
    let time_remaining_pct = if total_secs > 0.0 {
        ((secs_left as f64 / total_secs) * 100.0).clamp(0.0, 100.0)
    } else {
        0.0
    };
    let pace_delta = ((remaining - time_remaining_pct) * 10.0).round() / 10.0;
    let pace_status = evaluate_pace_status(remaining, time_remaining_pct);

    QuotaWindow {
        id: id.into(),
        duration_mins,
        used_percent: used,
        remaining_percent: remaining,
        resets_at,
        seconds_until_reset: secs_left,
        time_remaining_percent: (time_remaining_pct * 10.0).round() / 10.0,
        pace_delta_percent: pace_delta,
        pace_status,
        is_binding: false,
    }
}

/// Marks the single most constraining window in a slice as `is_binding = true`.
/// On a tie the one that renews later wins: with both at 0%, the week is what blocks the person.
pub fn mark_binding_window(windows: &mut [QuotaWindow]) {
    if windows.is_empty() {
        return;
    }
    for w in windows.iter_mut() {
        w.is_binding = false;
    }
    let best_idx = windows
        .iter()
        .enumerate()
        .min_by(|(_, a), (_, b)| {
            a.remaining_percent
                .partial_cmp(&b.remaining_percent)
                .unwrap_or(std::cmp::Ordering::Equal)
                .then(b.resets_at.cmp(&a.resets_at))
        })
        .map(|(i, _)| i)
        .unwrap_or(0);
    windows[best_idx].is_binding = true;
}

/// Evaluates freshness state based on snapshot age in seconds.
pub fn evaluate_freshness(fetched_at: i64, now_epoch: i64) -> SyncState {
    let age = (now_epoch - fetched_at).max(0);
    if age < 120 {
        SyncState::Fresh
    } else if age <= 600 {
        SyncState::Aging
    } else {
        SyncState::Stale
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn low_quota_near_reset_is_ok_green() {
        // 18% remaining with 25m left of 5h (8.3% time remaining) -> +9.7% margin -> OK!
        assert_eq!(evaluate_pace_status(18.0, 8.3), PaceStatus::Ok);
    }

    #[test]
    fn early_weekly_window_high_headroom_is_ok_green() {
        // Seen on a real account: 84% remaining with 96.2% of week left -> still OK!
        assert_eq!(evaluate_pace_status(84.0, 96.2), PaceStatus::Ok);
    }

    #[test]
    fn accelerated_burn_mid_window_is_warn() {
        // Scenario 02: 46% remaining with 3h50m left (76.7% time) -> -30.7% -> WARN
        assert_eq!(evaluate_pace_status(46.0, 76.7), PaceStatus::Warn);
    }

    #[test]
    fn near_limit_with_time_left_is_critical() {
        // Scenario 03: 12% remaining with 1h42m left (34% time) -> CRITICAL
        assert_eq!(evaluate_pace_status(12.0, 34.0), PaceStatus::Critical);
    }

    #[test]
    fn zero_remaining_is_exhausted() {
        assert_eq!(evaluate_pace_status(0.0, 26.0), PaceStatus::Exhausted);
    }

    #[test]
    fn binding_window_promotes_weekly_when_lower() {
        // Scenario 04: 5h at 82% remaining, 7d at 9% remaining -> 7d must become binding
        let now = 1_797_700_000;
        let mut wins = vec![
            build_quota_window("5h", 18.0, 300, now + 15000, now),
            build_quota_window("7d", 91.0, 10080, now + 151200, now),
        ];
        mark_binding_window(&mut wins);
        assert!(!wins[0].is_binding);
        assert!(wins[1].is_binding);
        assert_eq!(wins[1].pace_status, PaceStatus::Critical);
    }

    #[test]
    fn with_both_windows_spent_the_later_reset_is_binding() {
        let now = 1_797_700_000;
        let mut wins = vec![
            build_quota_window("5h", 100.0, 300, now + 7_200, now),
            build_quota_window("7d", 100.0, 10_080, now + 200_000, now),
        ];
        mark_binding_window(&mut wins);
        assert!(wins[1].is_binding && !wins[0].is_binding);
    }

    #[test]
    fn what_rounds_to_zero_is_exhausted() {
        let now = 1_797_700_000;
        let w = build_quota_window("7d", 99.96, 10_080, now + 200_000, now);
        assert_eq!((w.remaining_percent, w.pace_status), (0.0, PaceStatus::Exhausted));
    }

    #[test]
    fn windows_are_named_by_duration() {
        for (mins, id) in [(300, "5h"), (10_080, "7d"), (1_440, "24h"), (43_200, "30d"), (90, "90m")] {
            assert_eq!(window_id(mins), id);
        }
    }

    #[test]
    fn states_from_a_newer_server_do_not_break_the_reading() {
        assert_eq!(serde_json::from_str::<SyncState>("\"paused\"").unwrap(), SyncState::Unknown);
        assert_eq!(serde_json::from_str::<PaceStatus>("\"boost\"").unwrap(), PaceStatus::Unknown);
        assert_eq!(serde_json::from_str::<AuthMode>("\"team\"").unwrap(), AuthMode::Unknown);
    }

    #[test]
    fn freshness_thresholds_match_spec() {
        let now = 1_000_000;
        assert_eq!(evaluate_freshness(now - 45, now), SyncState::Fresh);
        assert_eq!(evaluate_freshness(now - 300, now), SyncState::Aging);
        assert_eq!(evaluate_freshness(now - 1080, now), SyncState::Stale);
    }
}
