package com.aiusagemonitor.app.data

import android.content.Intent
import com.aiusagemonitor.shared.network.normalizeServerUrl
import com.aiusagemonitor.shared.network.serverUrlProblem

/**
 * Server address and token read from the QR code shown by `ai-usage-daemon pair`.
 * Any app or web page can open this link, so it only fills in the form: nothing is saved or sent
 * until the person taps the button.
 */
data class SetupLink(val url: String, val token: String) {
    companion object {
        private val TOKEN = Regex("[A-Za-z0-9]{32,128}")

        fun from(intent: Intent?): SetupLink? {
            val uri = intent?.data?.takeIf { it.scheme == "aiusage" && it.host == "setup" } ?: return null
            val url = uri.getQueryParameter("url")?.takeIf { serverUrlProblem(it) == null } ?: return null
            val token = uri.getQueryParameter("token")?.takeIf(TOKEN::matches) ?: return null
            return SetupLink(normalizeServerUrl(url), token)
        }
    }
}
