package com.aiusagemonitor.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.theme.ThemeTokens
import com.aiusagemonitor.shared.theme.statusColorArgb

data class AppPalette(
    val isDark: Boolean,
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgRaised: Color,
    val trackBg: Color,
    val trackUnlit: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val ok: Color,
    val warn: Color,
    val critical: Color,
    val stale: Color,
    val focus: Color,
)

val DarkPalette = AppPalette(
    isDark = true,
    bgCanvas = Color(ThemeTokens.Dark.colorBgCanvas),
    bgSurface = Color(ThemeTokens.Dark.colorBgSurface),
    bgRaised = Color(ThemeTokens.Dark.colorBgRaised),
    trackBg = Color(ThemeTokens.Dark.colorTrackBg),
    trackUnlit = Color(ThemeTokens.Dark.colorTrackUnlit),
    borderSubtle = Color(ThemeTokens.Dark.colorBorderSubtle),
    borderStrong = Color(ThemeTokens.Dark.colorBorderStrong),
    textPrimary = Color(ThemeTokens.Dark.colorTextPrimary),
    textSecondary = Color(ThemeTokens.Dark.colorTextSecondary),
    textMuted = Color(ThemeTokens.Dark.colorTextMuted),
    ok = Color(ThemeTokens.Dark.colorStatusOk),
    warn = Color(ThemeTokens.Dark.colorStatusWarn),
    critical = Color(ThemeTokens.Dark.colorStatusCritical),
    stale = Color(ThemeTokens.Dark.colorStatusStale),
    focus = Color(ThemeTokens.Dark.colorAccentFocus),
)

val LightPalette = AppPalette(
    isDark = false,
    bgCanvas = Color(ThemeTokens.Light.colorBgCanvas),
    bgSurface = Color(ThemeTokens.Light.colorBgSurface),
    bgRaised = Color(ThemeTokens.Light.colorBgRaised),
    trackBg = Color(ThemeTokens.Light.colorTrackBg),
    trackUnlit = Color(ThemeTokens.Light.colorTrackUnlit),
    borderSubtle = Color(ThemeTokens.Light.colorBorderSubtle),
    borderStrong = Color(ThemeTokens.Light.colorBorderStrong),
    textPrimary = Color(ThemeTokens.Light.colorTextPrimary),
    textSecondary = Color(ThemeTokens.Light.colorTextSecondary),
    textMuted = Color(ThemeTokens.Light.colorTextMuted),
    ok = Color(ThemeTokens.Light.colorStatusOk),
    warn = Color(ThemeTokens.Light.colorStatusWarn),
    critical = Color(ThemeTokens.Light.colorStatusCritical),
    stale = Color(ThemeTokens.Light.colorStatusStale),
    focus = Color(ThemeTokens.Light.colorAccentFocus),
)

fun AppPalette.colorFor(status: PaceStatus, stale: Boolean): Color =
    Color(statusColorArgb(status, stale, isDark))

@Composable
fun AiUsageMonitorTheme(
    themeMode: String = "dark",
    content: @Composable (AppPalette) -> Unit,
) {
    val useDark = when (themeMode) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val palette = if (useDark) DarkPalette else LightPalette
    val scheme = if (useDark) {
        darkColorScheme(
            background = palette.bgCanvas,
            surface = palette.bgSurface,
            surfaceVariant = palette.bgRaised,
            primary = palette.focus,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            outline = palette.borderStrong,
        )
    } else {
        lightColorScheme(
            background = palette.bgCanvas,
            surface = palette.bgSurface,
            surfaceVariant = palette.bgRaised,
            primary = palette.focus,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            outline = palette.borderStrong,
        )
    }

    MaterialTheme(colorScheme = scheme) {
        content(palette)
    }
}
