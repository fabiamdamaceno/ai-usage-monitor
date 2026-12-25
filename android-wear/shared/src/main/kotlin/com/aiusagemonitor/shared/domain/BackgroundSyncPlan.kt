package com.aiusagemonitor.shared.domain

import kotlin.math.max

/** When the phone should read the server again in the background. Null means that alarm is not needed. */
data class BackgroundSyncPlan(
    /** Fires only while the phone is already awake, so it costs almost nothing with the screen off. */
    val whileAwakeMins: Int?,
    /** Wakes the phone. Only for a paired watch, whose data turns gray after 10 minutes. */
    val wakingMins: Int?,
) {
    companion object {
        const val WATCH_WAKE_MINS = 8
        private val AFTER_FAILURES = listOf(5, 15, 30)

        fun of(
            hasServer: Boolean,
            hasWidget: Boolean,
            hasWatch: Boolean,
            intervalMins: Int,
            failuresInARow: Int,
        ): BackgroundSyncPlan {
            // The 15-minute worker still runs without either, which is enough for notifications
            if (!hasServer || (!hasWidget && !hasWatch)) return BackgroundSyncPlan(null, null)
            val backoff = if (failuresInARow <= 0) 0 else AFTER_FAILURES[(failuresInARow - 1).coerceAtMost(2)]
            return BackgroundSyncPlan(
                whileAwakeMins = max(intervalMins, backoff),
                wakingMins = if (hasWatch) maxOf(WATCH_WAKE_MINS, intervalMins, backoff) else null,
            )
        }
    }
}
