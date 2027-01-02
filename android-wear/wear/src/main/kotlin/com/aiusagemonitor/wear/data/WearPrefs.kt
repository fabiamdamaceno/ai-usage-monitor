package com.aiusagemonitor.wear.data

import android.content.Context
import com.aiusagemonitor.shared.domain.AppLanguage
import java.io.File

class WearPrefs(context: Context) {
    private val appContext = context.applicationContext ?: context
    private val prefs = appContext.getSharedPreferences("ai_usage_wear_prefs", Context.MODE_PRIVATE)

    /**
     * Follows the phone app's language once synced; before that, existing pre-i18n installs keep
     * Portuguese and fresh installs start in English.
     */
    var language: AppLanguage
        get() {
            val saved = prefs.getString(KEY_LANGUAGE, null)
            if (!saved.isNullOrBlank()) return AppLanguage.fromCode(saved)
            val hasExisting = prefs.all.isNotEmpty() || File(appContext.filesDir, "wear_state.json").exists()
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

    private companion object {
        const val KEY_LANGUAGE = "app_language"
    }
}
