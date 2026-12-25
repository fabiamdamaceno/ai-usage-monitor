package com.aiusagemonitor.wear.data

import android.content.Context

class WearPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ai_usage_wear_prefs", Context.MODE_PRIVATE)

    var daemonUrl: String
        get() = prefs.getString("daemon_url", "") ?: ""
        set(value) = prefs.edit().putString("daemon_url", value.trim()).apply()

    var bearerToken: String
        get() = prefs.getString("bearer_token", "") ?: ""
        set(value) = prefs.edit().putString("bearer_token", value.trim()).apply()
}
