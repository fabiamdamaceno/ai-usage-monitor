package com.aiusagemonitor.shared.domain

import com.aiusagemonitor.shared.model.QuotaWindow
import com.aiusagemonitor.shared.model.SyncState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Age of the data and live countdowns. The pace status itself is decided only by the daemon.
 * The freshness limits match `evaluate_freshness` in `daemon/src/domain.rs`.
 */
object PaceEngine {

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

    fun formatAge(secs: Long, lang: AppLanguage = AppLanguage.EN): String {
        val s = max(0L, secs)
        return if (lang == AppLanguage.PT) {
            when {
                s < 60L -> "há ${s}s"
                s < 3_600L -> "há ${s / 60L}m"
                else -> "há ${s / 3_600L}h${((s % 3_600L) / 60L).toString().padStart(2, '0')}m"
            }
        } else {
            when {
                s < 60L -> "${s}s ago"
                s < 3_600L -> "${s / 60L}m ago"
                else -> "${s / 3_600L}h${((s % 3_600L) / 60L).toString().padStart(2, '0')}m ago"
            }
        }
    }

    /** Clock time of a reading, which stays true even on a widget that is not redrawn for a while. */
    fun formatReadAt(
        epochSec: Long,
        nowEpochSec: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        lang: AppLanguage = AppLanguage.EN,
    ): String {
        val at = Instant.ofEpochSecond(epochSec).atZone(zone)
        val today = Instant.ofEpochSecond(nowEpochSec).atZone(zone).toLocalDate()
        val sameDay = at.toLocalDate() == today
        val pattern = when {
            lang == AppLanguage.PT && sameDay -> "'às' HH:mm"
            lang == AppLanguage.PT -> "dd/MM HH:mm"
            sameDay -> "'at' HH:mm"
            else -> "MMM d HH:mm"
        }
        return at.format(DateTimeFormatter.ofPattern(pattern, lang.locale))
    }

    fun formatDecimal(value: Double, decimals: Int = 1, lang: AppLanguage = AppLanguage.EN): String =
        String.format(lang.locale, "%.${decimals}f", value)

    fun formatPercent(pct: Double): String = "${pct.coerceIn(0.0, 100.0).roundToInt()}%"
}
