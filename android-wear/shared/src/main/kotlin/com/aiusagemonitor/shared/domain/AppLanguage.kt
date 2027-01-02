package com.aiusagemonitor.shared.domain

import java.util.Locale

enum class AppLanguage(
    val code: String,
    val languageTag: String,
    val locale: Locale,
) {
    EN("en", "en", Locale.US),
    PT("pt", "pt-BR", Locale.forLanguageTag("pt-BR"));

    companion object {
        fun fromCode(raw: String?): AppLanguage = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "pt", "pt-br", "pt_br", "pt-pt", "pt_pt", "portuguese", "português" -> PT
            else -> EN
        }

        /**
         * Existing installs without a saved language keep Portuguese so nobody wakes up in
         * English after an update. Fresh installs start in English.
         */
        fun resolveInitial(savedCode: String?, hasExistingData: Boolean): AppLanguage = when {
            !savedCode.isNullOrBlank() -> fromCode(savedCode)
            hasExistingData -> PT
            else -> EN
        }
    }
}
