package com.aiusagemonitor.app.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import com.aiusagemonitor.app.R
import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.network.ApiErrorKind
import com.aiusagemonitor.shared.network.ServerUrlError

object AppLocale {
    fun localizedContext(context: Context, lang: AppLanguage = AppPrefs(context).language): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(lang.locale)
        return context.createConfigurationContext(config)
    }

    /**
     * Keeps Android 13+ system surfaces (widget picker, app info) in sync with the chosen language.
     * Returns true when the platform locale changed (which triggers Activity recreation on API 33+).
     */
    fun syncSystemLocale(context: Context, lang: AppLanguage): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return syncSystemLocaleApi33(context, lang)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun syncSystemLocaleApi33(context: Context, lang: AppLanguage): Boolean =
        runCatching {
            val lm = context.getSystemService(LocaleManager::class.java) ?: return false
            val current = lm.applicationLocales
            if (current.isEmpty || current[0]?.language != lang.code) {
                lm.applicationLocales = LocaleList.forLanguageTags(lang.languageTag)
                true
            } else {
                false
            }
        }.getOrDefault(false)

    fun urlErrorMessage(context: Context, error: ServerUrlError): String = when (error) {
        ServerUrlError.EMPTY -> context.getString(R.string.err_url_empty)
        ServerUrlError.INVALID -> context.getString(R.string.err_url_invalid)
        ServerUrlError.INSECURE_HTTP -> context.getString(R.string.err_url_https)
    }

    fun apiErrorMessage(context: Context, kind: ApiErrorKind): String = when (kind) {
        is ApiErrorKind.InvalidUrl -> urlErrorMessage(context, kind.error)
        ApiErrorKind.AuthRejected -> context.getString(R.string.err_auth_rejected)
        is ApiErrorKind.HttpStatus -> context.getString(R.string.err_http_status, kind.code)
        ApiErrorKind.HostNotFound -> context.getString(R.string.err_host_not_found)
        ApiErrorKind.Timeout -> context.getString(R.string.err_timeout)
        ApiErrorKind.IoFailure -> context.getString(R.string.err_io)
        ApiErrorKind.UnknownFormat -> context.getString(R.string.err_unknown_format)
    }
}
