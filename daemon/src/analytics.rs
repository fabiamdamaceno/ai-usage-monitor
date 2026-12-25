use crate::domain::{EstimateConfidence, PaceEstimate, QuotaWindow};
use crate::storage::WindowSample;

/// Computes historical burn rate and exhaustion projection strictly within the same reset cycle.
///
/// Epistemic guard (Scenario 11):
/// - If fewer than 2 samples exist OR elapsed observation span < 120s -> returns `Confidence::None`
///   so UI displays `[EST indisponível]` instead of fabricating a rate.
pub fn compute_pace_estimate(
    cycle_samples: &[WindowSample],
    primary_window: Option<&QuotaWindow>,
    weekly_window: Option<&QuotaWindow>,
) -> PaceEstimate {
    let sustainable_daily_pct = weekly_window.and_then(|w| {
        let days_left = (w.seconds_until_reset as f64) / 86_400.0;
        if days_left > 0.05 {
            Some(((w.remaining_percent / days_left) * 10.0).round() / 10.0)
        } else {
            None
        }
    });

    if cycle_samples.len() < 2 {
        return PaceEstimate {
            burn_rate_pct_per_hour: None,
            projected_exhaustion_secs: None,
            sustainable_daily_pct,
            confidence: EstimateConfidence::None,
        };
    }

    let first = &cycle_samples[0];
    let last = &cycle_samples[cycle_samples.len() - 1];
    let dt_secs = last.fetched_at - first.fetched_at;
    if dt_secs < 120 {
        return PaceEstimate {
            burn_rate_pct_per_hour: None,
            projected_exhaustion_secs: None,
            sustainable_daily_pct,
            confidence: EstimateConfidence::None,
        };
    }

    let delta_used = (last.used_percent - first.used_percent).max(0.0);
    let hours = dt_secs as f64 / 3600.0;
    let burn_rate = ((delta_used / hours) * 10.0).round() / 10.0;

    let confidence = if cycle_samples.len() >= 4 && dt_secs >= 600 {
        EstimateConfidence::High
    } else {
        EstimateConfidence::Low
    };

    let projected_exhaustion_secs = primary_window.and_then(|w| {
        if burn_rate <= 0.1 || w.remaining_percent <= 0.0 {
            return None;
        }
        let secs_to_zero = ((w.remaining_percent / burn_rate) * 3600.0).round() as i64;
        // Only report exhaustion risk if it happens BEFORE the window resets
        if secs_to_zero < w.seconds_until_reset {
            Some(secs_to_zero)
        } else {
            None
        }
    });

    PaceEstimate {
        burn_rate_pct_per_hour: Some(burn_rate),
        projected_exhaustion_secs,
        sustainable_daily_pct,
        confidence,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::build_quota_window;

    #[test]
    fn insufficient_samples_returns_none_confidence() {
        let now = 1_797_700_000;
        let samples = vec![WindowSample {
            fetched_at: now,
            used_percent: 9.0,
            remaining_percent: 91.0,
            resets_at: now + 17_280,
        }];
        let p = build_quota_window("5h", 9.0, 300, now + 17_280, now);
        let est = compute_pace_estimate(&samples, Some(&p), None);
        assert_eq!(est.confidence, EstimateConfidence::None);
        assert!(est.burn_rate_pct_per_hour.is_none());
        assert!(est.projected_exhaustion_secs.is_none());
    }

    #[test]
    fn accelerated_burn_projects_exhaustion_before_reset() {
        let now = 1_797_700_000;
        let reset = now + 13_800; // 3h50m left
        let samples = vec![
            WindowSample { fetched_at: now - 1800, used_percent: 37.0, remaining_percent: 63.0, resets_at: reset },
            WindowSample { fetched_at: now - 1200, used_percent: 43.0, remaining_percent: 57.0, resets_at: reset },
            WindowSample { fetched_at: now - 600,  used_percent: 49.0, remaining_percent: 51.0, resets_at: reset },
            WindowSample { fetched_at: now,        used_percent: 54.0, remaining_percent: 46.0, resets_at: reset },
        ];
        let p = build_quota_window("5h", 54.0, 300, reset, now);
        let w = build_quota_window("7d", 36.0, 10080, now + 277_200, now); // ~3.2d left, 64% rem
        let est = compute_pace_estimate(&samples, Some(&p), Some(&w));
        assert_eq!(est.confidence, EstimateConfidence::High);
        assert_eq!(est.burn_rate_pct_per_hour, Some(34.0));
        // 46% / 34%/h = ~4871s (~1h21m) < 3h50m -> projected!
        assert!(est.projected_exhaustion_secs.is_some());
        assert!(est.sustainable_daily_pct.unwrap() > 19.0);
    }
}
