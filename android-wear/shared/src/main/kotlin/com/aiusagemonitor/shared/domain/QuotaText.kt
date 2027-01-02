package com.aiusagemonitor.shared.domain

import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaWindow
import kotlin.math.roundToInt

/** Words for what the screens otherwise say only with color. */
object QuotaText {
    fun statusWord(
        status: PaceStatus,
        stale: Boolean,
        lang: AppLanguage = AppLanguage.EN,
    ): String? = when {
        stale -> null
        lang == AppLanguage.PT && status == PaceStatus.WARN -> "atenção"
        lang == AppLanguage.PT && status == PaceStatus.CRITICAL -> "crítico"
        lang == AppLanguage.PT && status == PaceStatus.EXHAUSTED -> "esgotado"
        status == PaceStatus.WARN -> "caution"
        status == PaceStatus.CRITICAL -> "critical"
        status == PaceStatus.EXHAUSTED -> "exhausted"
        else -> null
    }

    /** With old data the renewal may already have happened; with fresh data it is about to be read. */
    fun renewal(
        secsLeft: Long,
        stale: Boolean,
        lang: AppLanguage = AppLanguage.EN,
    ): String = if (lang == AppLanguage.PT) {
        when {
            secsLeft > 0L -> "Renova em ${PaceEngine.formatCountdown(secsLeft)}"
            stale -> "Já renovou"
            else -> "Renovando…"
        }
    } else {
        when {
            secsLeft > 0L -> "Resets in ${PaceEngine.formatCountdown(secsLeft)}"
            stale -> "Already reset"
            else -> "Resetting…"
        }
    }

    /** Countdown for narrow spaces. Old data says so with a symbol, never only with gray. */
    fun shortRenewal(secsLeft: Long, stale: Boolean): String = when {
        !stale -> PaceEngine.formatCountdown(secsLeft)
        secsLeft > 0L -> "⊘ ${PaceEngine.formatCountdown(secsLeft)}"
        else -> "⊘"
    }

    /** One full sentence for screen readers. */
    fun describe(
        provider: ProviderQuotaSnapshot,
        win: QuotaWindow,
        now: Long,
        stale: Boolean,
        lang: AppLanguage = AppLanguage.EN,
    ): String {
        val window = if (lang == AppLanguage.PT) {
            when (win.id) {
                "5h" -> "5 horas"
                "7d" -> "7 dias"
                else -> win.id
            }
        } else {
            when (win.id) {
                "5h" -> "5 hours"
                "7d" -> "7 days"
                else -> win.id
            }
        }
        val pct = win.remainingPercent.roundToInt()
        val remaining = if (lang == AppLanguage.PT) "restam $pct%" else "$pct% left"
        val oldLabel = if (lang == AppLanguage.PT) "dado antigo" else "old data"
        return listOfNotNull(
            "${provider.shortName}, $window",
            remaining,
            statusWord(win.paceStatus, stale, lang),
            if (stale) oldLabel else null,
            renewal(PaceEngine.liveSecondsUntilReset(win, now), stale, lang)
                .replaceFirstChar { it.lowercase(lang.locale) },
        ).joinToString(", ")
    }
}
