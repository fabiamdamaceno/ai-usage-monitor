package com.aiusagemonitor.app.data

import android.content.Context
import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.domain.RenewalRule
import java.io.File

class AppPrefs(context: Context) {
    private val appContext = context.applicationContext ?: context
    private val prefs = appContext.getSharedPreferences("ai_usage_monitor_prefs", Context.MODE_PRIVATE)

    /**
     * Resolved once on first access so fresh installs persist "en" before other prefs are saved,
     * while existing pre-i18n installs keep "pt".
     */
    var language: AppLanguage
        get() {
            val saved = prefs.getString(KEY_LANGUAGE, null)
            if (!saved.isNullOrBlank()) return AppLanguage.fromCode(saved)
            val hasExisting = prefs.all.isNotEmpty() || File(appContext.filesDir, "latest_state.json").exists()
            val resolved = AppLanguage.resolveInitial(savedCode = null, hasExistingData = hasExisting)
            prefs.edit().putString(KEY_LANGUAGE, resolved.code).apply()
            return resolved
        }
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.code).apply()

    var daemonUrl: String
        get() = prefs.getString("daemon_url", "") ?: ""
        set(value) = prefs.edit().putString("daemon_url", value.trim()).apply()

    var bearerToken: String
        get() = prefs.getString("bearer_token", "") ?: ""
        set(value) = prefs.edit().putString("bearer_token", value.trim()).apply()

    /** "all" | "codex" | "gemini" | "claude" */
    var widgetProviderFilter: String
        get() = prefs.getString("widget_provider_filter", "all") ?: "all"
        set(value) = prefs.edit().putString("widget_provider_filter", value).apply()

    /** "dark" | "light" | "system" */
    var themeMode: String
        get() = prefs.getString("theme_mode", "dark") ?: "dark"
        set(value) = prefs.edit().putString("theme_mode", value).apply()

    var useSimulatedPreview: Boolean
        get() = prefs.getBoolean("use_simulated_preview", false)
        set(value) = prefs.edit().putBoolean("use_simulated_preview", value).apply()

    /** Auto-refresh interval for home screen widget & watch push (minutes). Default: 2 min. */
    var autoSyncIntervalMins: Int
        get() = prefs.getInt("auto_sync_interval_mins", 2)
        set(value) = prefs.edit().putInt("auto_sync_interval_mins", value.coerceIn(1, 60)).apply()

    /** Background reads that failed since the last success; spaces out the next ones. */
    var syncFailures: Int
        get() = prefs.getInt("sync_failures", 0)
        set(value) = prefs.edit().putInt("sync_failures", value).apply()

    /** Whether a watch with this app was reachable the last time a reading was sent. */
    var hasWatch: Boolean
        get() = prefs.getBoolean("has_watch", false)
        set(value) = prefs.edit().putBoolean("has_watch", value).apply()

    /** What the watch last received and when, so an unchanged reading does not wake it again. */
    var lastWatchPush: Pair<Int, Long>
        get() = prefs.getInt("watch_push_digest", 0) to prefs.getLong("watch_push_at", 0L)
        set(value) = prefs.edit().putInt("watch_push_digest", value.first).putLong("watch_push_at", value.second).apply()

    /** The system permission is requested once, right after connecting; later only from Settings. */
    var askedForNotifications: Boolean
        get() = prefs.getBoolean("asked_for_notifications", false)
        set(value) = prefs.edit().putBoolean("asked_for_notifications", value).apply()

    // Focused notification preferences (zero spam by default)
    var notifyOnReset: Boolean
        get() = prefs.getBoolean("notify_on_reset", true)
        set(value) = prefs.edit().putBoolean("notify_on_reset", value).apply()

    var notifyOnCriticalOrExhausted: Boolean
        get() = prefs.getBoolean("notify_on_critical_or_exhausted", true)
        set(value) = prefs.edit().putBoolean("notify_on_critical_or_exhausted", value).apply()

    var notifyOnFastBurn: Boolean
        get() = prefs.getBoolean("notify_on_fast_burn", false)
        set(value) = prefs.edit().putBoolean("notify_on_fast_burn", value).apply()

    /** Returns true only the first time [key] is seen. Keys start with the cycle's reset time. */
    fun claimNotification(key: String, resetsAt: Long, nowEpochSec: Long): Boolean {
        val fired = prefs.getStringSet(FIRED_KEYS, emptySet()).orEmpty()
        val alreadyFired = fired.any {
            it.substringAfter('|') == key &&
                RenewalRule.isSameCycle(it.substringBefore('|').toLongOrNull() ?: 0L, resetsAt)
        }
        if (alreadyFired) return false
        val entry = "$resetsAt|$key"
        val current = fired.filterTo(mutableSetOf(entry)) {
            (it.substringBefore('|').toLongOrNull() ?: 0L) > nowEpochSec - KEEP_FIRED_SECS
        }
        prefs.edit().putStringSet(FIRED_KEYS, current).apply()
        return true
    }

    private companion object {
        const val KEY_LANGUAGE = "app_language"
        const val FIRED_KEYS = "fired_notifications"
        const val KEEP_FIRED_SECS = 86_400L
    }
}
