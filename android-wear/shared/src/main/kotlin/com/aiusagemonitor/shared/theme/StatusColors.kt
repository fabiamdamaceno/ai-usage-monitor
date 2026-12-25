package com.aiusagemonitor.shared.theme

import com.aiusagemonitor.shared.model.PaceStatus

/** The one mapping from quota status to color, used by phone, widget, watch app, tile and complications. */
fun statusColorArgb(status: PaceStatus, stale: Boolean, dark: Boolean = true): Int {
    val shown = if (stale) PaceStatus.UNKNOWN else status
    return when (shown) {
        PaceStatus.OK -> if (dark) ThemeTokens.Dark.colorStatusOk else ThemeTokens.Light.colorStatusOk
        PaceStatus.WARN -> if (dark) ThemeTokens.Dark.colorStatusWarn else ThemeTokens.Light.colorStatusWarn
        PaceStatus.CRITICAL, PaceStatus.EXHAUSTED ->
            if (dark) ThemeTokens.Dark.colorStatusCritical else ThemeTokens.Light.colorStatusCritical
        PaceStatus.UNKNOWN -> if (dark) ThemeTokens.Dark.colorStatusStale else ThemeTokens.Light.colorStatusStale
    }.toInt()
}
