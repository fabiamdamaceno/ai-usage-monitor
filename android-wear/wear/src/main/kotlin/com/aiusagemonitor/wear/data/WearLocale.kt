package com.aiusagemonitor.wear.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import com.aiusagemonitor.shared.domain.AppLanguage

object WearLocale {
    fun localizedContext(context: Context, lang: AppLanguage = WearPrefs(context).language): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(lang.locale)
        return context.createConfigurationContext(config)
    }

    /** Keeps Wear OS 4+ system surfaces (tile picker, complication labels) in sync with the phone's language. */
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
}
