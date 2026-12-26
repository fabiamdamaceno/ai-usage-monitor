package com.aiusagemonitor.shared.domain

import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaWindow
import kotlin.math.roundToInt

/** Words for what the screens otherwise say only with color. */
object QuotaText {
    fun statusWord(status: PaceStatus, stale: Boolean): String? = when {
        stale -> null
        status == PaceStatus.WARN -> "atenção"
        status == PaceStatus.CRITICAL -> "crítico"
        status == PaceStatus.EXHAUSTED -> "esgotado"
        else -> null
    }

    /** With old data the renewal may already have happened; with fresh data it is about to be read. */
    fun renewal(secsLeft: Long, stale: Boolean): String = when {
        secsLeft > 0L -> "Renova em ${PaceEngine.formatCountdown(secsLeft)}"
        stale -> "Já renovou"
        else -> "Renovando…"
    }

    /** Countdown for narrow spaces. Old data says so with a symbol, never only with gray. */
    fun shortRenewal(secsLeft: Long, stale: Boolean): String = when {
        !stale -> PaceEngine.formatCountdown(secsLeft)
        secsLeft > 0L -> "⊘ ${PaceEngine.formatCountdown(secsLeft)}"
        else -> "⊘"
    }

    /** One full sentence for screen readers. */
    fun describe(provider: ProviderQuotaSnapshot, win: QuotaWindow, now: Long, stale: Boolean): String {
        val window = when (win.id) {
            "5h" -> "5 horas"
            "7d" -> "7 dias"
            else -> win.id
        }
        return listOfNotNull(
            "${provider.shortName}, $window",
            "restam ${win.remainingPercent.roundToInt()}%",
            statusWord(win.paceStatus, stale),
            if (stale) "dado antigo" else null,
            renewal(PaceEngine.liveSecondsUntilReset(win, now), stale).replaceFirstChar { it.lowercase() },
        ).joinToString(", ")
    }
}
