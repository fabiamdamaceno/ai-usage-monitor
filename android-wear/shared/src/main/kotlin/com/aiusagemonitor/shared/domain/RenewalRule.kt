package com.aiusagemonitor.shared.domain

import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaWindow
import kotlin.math.abs

/** Decides when "renewed" is worth a notification. The desktop applet follows the same rule. */
object RenewalRule {
    private const val RESET_DRIFT_SECS = 120L

    /** Providers report the same reset a few seconds apart on each read. */
    fun isSameCycle(resetsAt: Long, otherResetsAt: Long): Boolean = abs(resetsAt - otherResetsAt) <= RESET_DRIFT_SECS

    /** A 5h quota running out says nothing new while the week is already spent. */
    fun shouldWarn(win: QuotaWindow, provider: ProviderQuotaSnapshot): Boolean =
        win.id == "7d" || !provider.isWeeklyExhausted

    /** False for a 5h quota that renewed while the week is spent: it still cannot be used. */
    fun shouldAnnounce(before: QuotaWindow, after: QuotaWindow, provider: ProviderQuotaSnapshot): Boolean {
        if (provider.isWeeklyExhausted && after.id != "7d") return false
        return wasRenewed(before, after)
    }

    /** A later reset time after real use, or a big jump back up, means a new cycle began. */
    private fun wasRenewed(before: QuotaWindow, after: QuotaWindow): Boolean {
        val gained = after.remainingPercent - before.remainingPercent
        val newCycle = after.resetsAt > before.resetsAt + 180L && (before.remainingPercent < 95.0 || gained > 10.0)
        val jumpedUp = before.remainingPercent <= 80.0 && gained >= 25.0
        return newCycle || jumpedUp
    }
}
