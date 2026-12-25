package com.aiusagemonitor.wear.ui

import androidx.annotation.DrawableRes
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.wear.R

@get:DrawableRes
val ProviderKind.iconRes: Int
    get() = when (this) {
        ProviderKind.CODEX -> R.drawable.ic_provider_codex
        ProviderKind.GEMINI -> R.drawable.ic_provider_gemini
        ProviderKind.CLAUDE -> R.drawable.ic_provider_claude
        ProviderKind.UNKNOWN -> R.drawable.ic_provider_unknown
    }
