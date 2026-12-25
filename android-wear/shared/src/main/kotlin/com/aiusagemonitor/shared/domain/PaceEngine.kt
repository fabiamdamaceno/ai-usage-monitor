package com.aiusagemonitor.shared.domain

import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.QuotaWindow
import com.aiusagemonitor.shared.model.SyncState
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared deterministic pace-relative & freshness domain engine.
 * Kept 1:1 with `daemon/src/domain.rs`.
 */
object PaceEngine {

    fun evaluatePaceStatus(remainingPct: Double, timeRemainingPct: Double): PaceStatus {
        val rem = remainingPct.coerceIn(0.0, 100.0)
        val timeRem = timeRemainingPct.coerceIn(0.0, 100.0)
        val paceDelta = rem - timeRem

        return when {
            rem <= 0.0 -> PaceStatus.EXHAUSTED
            (rem <= 15.0 && timeRem > rem + 5.0) || (paceDelta <= -35.0 && rem <= 35.0) -> PaceStatus.CRITICAL
            rem < 80.0 && paceDelta < -8.0 -> PaceStatus.WARN
            else -> PaceStatus.OK
        }
    }

    fun evaluateFreshness(fetchedAtEpochSec: Long, nowEpochSec: Long): SyncState {
        val age = max(0L, nowEpochSec - fetchedAtEpochSec)
        return when {
            age < 120L -> SyncState.FRESH
            age <= 600L -> SyncState.AGING
            else -> SyncState.STALE
        }
    }

    fun effectiveSyncState(rawState: SyncState, fetchedAtEpochSec: Long, nowEpochSec: Long): SyncState {
        if (rawState == SyncState.AUTH_EXPIRED || rawState == SyncState.OFFLINE || rawState == SyncState.UNCONFIGURED) {
            return rawState
        }
        return evaluateFreshness(fetchedAtEpochSec, nowEpochSec)
    }

    fun isStale(state: SyncState): Boolean =
        state == SyncState.STALE || state == SyncState.OFFLINE || state == SyncState.AUTH_EXPIRED || state == SyncState.UNCONFIGURED

    fun liveSecondsUntilReset(win: QuotaWindow, nowEpochSec: Long): Long =
        max(0L, win.resetsAt - nowEpochSec)

    fun liveTimeRemainingPercent(win: QuotaWindow, nowEpochSec: Long): Double {
        val total = win.durationMins * 60.0
        if (total <= 0.0) return 0.0
        val left = liveSecondsUntilReset(win, nowEpochSec).toDouble()
        return ((left / total) * 100.0).coerceIn(0.0, 100.0)
    }

    fun formatCountdown(secs: Long): String {
        if (secs <= 0L) return "0m"
        val d = secs / 86_400L
        val h = (secs % 86_400L) / 3_600L
        val m = (secs % 3_600L) / 60L
        return when {
            d > 0L -> "${d}d ${h}h"
            h > 0L -> "${h}h${m.toString().padStart(2, '0')}m"
            else -> "${max(1L, m)}m"
        }
    }

    /** Countdown for narrow spaces: "4h25m" -> "4h25", "1d 23h" -> "1d23h"; minutes keep their unit. */
    fun formatShortCountdown(secs: Long): String {
        val txt = formatCountdown(secs).replace(" ", "")
        return if ('h' in txt) txt.removeSuffix("m") else txt
    }

    fun formatAge(secs: Long): String {
        val s = max(0L, secs)
        if (s < 60L) return "há ${s}s"
        val m = s / 60L
        if (m < 60L) return "há ${m}m"
        return "há ${m / 60L}h${m % 60L}m"
    }

    fun formatPercent(pct: Double): String = "${pct.coerceIn(0.0, 100.0).roundToInt()}%"
}
