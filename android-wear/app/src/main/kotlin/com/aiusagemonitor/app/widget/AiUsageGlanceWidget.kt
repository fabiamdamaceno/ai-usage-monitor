package com.aiusagemonitor.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.aiusagemonitor.app.R
import com.aiusagemonitor.app.data.AppLocale
import com.aiusagemonitor.app.data.SnapshotRepository
import com.aiusagemonitor.app.sync.QuotaSyncWorker
import com.aiusagemonitor.app.ui.MainActivity
import com.aiusagemonitor.app.ui.components.ProviderIconBitmapRenderer
import com.aiusagemonitor.app.ui.components.TickBarBitmapRenderer
import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.domain.QuotaText
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaWindow
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.theme.ThemeTokens
import com.aiusagemonitor.shared.theme.statusColorArgb
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private const val MAX_PROVIDERS = 3

/**
 * Wraps one provider's rows. Glance silently drops everything past 10 children per Column, so each
 * provider must count as a single child. With 3 providers the blocks share the full widget height.
 */
@Composable
private fun ColumnScope.ProviderBlock(fillHeight: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val base = GlanceModifier.fillMaxWidth()
    Column(
        modifier = if (fillHeight) base.defaultWeight() else base,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * Responsive home screen widget on a 95% opaque background.
 * Adapts cleanly across 1x1, 2x1, 2x2, 4x1, and 4x2 (up to 3 providers: Codex, Gemini, Claude).
 */
class AiUsageGlanceWidget : GlanceAppWidget() {

    // Exact renders only the placed size; Responsive drew every bucket's bitmaps on each 2-min sync
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = SnapshotRepository(context)

        provideContent {
            // Glance keeps this composition alive for a while and only recomposes it on the next
            // update, so the data has to be read here: outside, a second reading would be ignored
            val current by version.collectAsState()
            val payload = remember(current) { repo.loadCached() }
            val language = remember(current) { repo.prefs.language }
            val resCtx = remember(current, language) { AppLocale.localizedContext(context, language) }
            WidgetRoot(
                payload = payload,
                providerFilter = repo.prefs.widgetProviderFilter,
                dark = repo.prefs.themeMode != "light",
                language = language,
                resCtx = resCtx,
            )
        }
    }

    companion object {
        private val version = MutableStateFlow(0)

        /** Redraws every placed widget with the last saved reading and settings. */
        suspend fun refresh(context: Context) {
            version.update { it + 1 }
            AiUsageGlanceWidget().updateAll(context)
        }
    }
}

@Composable
private fun WidgetRoot(
    payload: ClientStatePayload?,
    providerFilter: String,
    dark: Boolean,
    language: AppLanguage,
    resCtx: Context,
) {
    val size = LocalSize.current
    val now = System.currentTimeMillis() / 1000L
    val snap = payload?.snapshot
    val state = if (snap != null) PaceEngine.effectiveSyncState(snap.syncState, snap.fetchedAt, now) else SyncState.UNCONFIGURED
    val stale = PaceEngine.isStale(state)

    val allProviders = snap?.providers.orEmpty()
    val providers = when (providerFilter) {
        "codex" -> allProviders.filter { it.kind == ProviderKind.CODEX }.ifEmpty { allProviders }
        "gemini" -> allProviders.filter { it.kind == ProviderKind.GEMINI }.ifEmpty { allProviders }
        "claude" -> allProviders.filter { it.kind == ProviderKind.CLAUDE }.ifEmpty { allProviders }
        else -> allProviders
    }.take(MAX_PROVIDERS)
    // 3 providers in a short 2-row widget need tighter rows to avoid clipping
    val dense = providers.size > 2 && size.height >= 125.dp && size.height < 200.dp
    val roomy = providers.size > 2 && size.height >= 200.dp && size.width >= 230.dp

    // 95% opaque scrim guarantees WCAG contrast on any wallpaper
    val bgColor = if (dark) Color(0xF20B0F15) else Color(0xF2FFFFFF)
    val textPrimary = ColorProvider(if (dark) Color.White else Color(0xFF11161D))
    val textSec = ColorProvider(if (dark) Color(0xFFCBD5E1) else Color(0xFF3D4858))
    val accent = ColorProvider(Color(if (dark) ThemeTokens.Dark.colorAccentFocus else ThemeTokens.Light.colorAccentFocus))
    val textMuted = ColorProvider(if (dark) Color(0xFF8F9CAE) else Color(0xFF576375))

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(bgColor)
            .cornerRadius(20.dp)
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = 12.dp, vertical = if (dense) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (providers.isEmpty()) {
            Text(
                text = resCtx.getString(R.string.widget_title_short),
                style = TextStyle(color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp),
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = resCtx.getString(R.string.widget_tap_setup),
                style = TextStyle(color = textMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp),
            )
            return@Column
        }

        val primary = providers.first()
        when {
            size.width < 120.dp -> Layout1x1(primary, now, stale || primary.stale, dark, language, textSec)
            size.height < 125.dp && size.width < 190.dp -> Layout2x1(primary, now, stale || primary.stale, dark, language, textSec)
            size.height < 125.dp -> LayoutWide1Row(
                providers = providers,
                now = now,
                stale = stale,
                dark = dark,
                language = language,
                showWeeklyReset = providers.size <= 2 || size.width >= 275.dp,
                textSec = textSec,
            )
            size.width < 190.dp -> Layout2x2(providers, now, stale, dark, dense, language, textSec)
            else -> LayoutWideRows(
                providers = providers,
                now = now,
                stale = stale,
                fetchedAt = snap?.fetchedAt ?: now,
                dark = dark,
                dense = dense,
                roomy = roomy,
                isExtraWide = size.width >= 275.dp,
                language = language,
                resCtx = resCtx,
                textPrimary = textPrimary,
                textSec = textSec,
                textMuted = textMuted,
                accent = accent,
            )
        }
    }
}

@Composable
private fun Layout1x1(
    prov: ProviderQuotaSnapshot,
    now: Long,
    stale: Boolean,
    dark: Boolean,
    language: AppLanguage,
    textSec: ColorProvider,
) {
    val win = prov.headlineWindow ?: return
    val argb = statusColorArgb(win.paceStatus, stale, dark)
    val iconArgb = statusColorArgb(prov.worstStatus, stale, dark)
    val spoken = QuotaText.describe(prov, win, now, stale, language)
    val iconBmp = ProviderIconBitmapRenderer.render(prov.kind, iconArgb, 48)
    val secs = PaceEngine.liveSecondsUntilReset(win, now)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            provider = ImageProvider(iconBmp),
            contentDescription = spoken,
            modifier = GlanceModifier.size(18.dp),
        )
        Spacer(GlanceModifier.height(2.dp))
        Text(
            text = "${win.remainingPercent.roundToInt()}%",
            style = TextStyle(
                color = ColorProvider(Color(argb)),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
            ),
        )
        Text(
            text = QuotaText.shortRenewal(secs, stale),
            style = TextStyle(color = textSec, fontFamily = FontFamily.Monospace, fontSize = 10.sp),
        )
    }
}

@Composable
private fun Layout2x1(
    prov: ProviderQuotaSnapshot,
    now: Long,
    stale: Boolean,
    dark: Boolean,
    language: AppLanguage,
    textSec: ColorProvider,
) {
    val win = prov.headlineWindow ?: return
    val argb = statusColorArgb(win.paceStatus, stale, dark)
    val iconArgb = statusColorArgb(prov.worstStatus, stale, dark)
    val spoken = QuotaText.describe(prov, win, now, stale, language)
    val iconBmp = ProviderIconBitmapRenderer.render(prov.kind, iconArgb, 44)
    val barBmp = TickBarBitmapRenderer.render(
        remainingPercent = win.remainingPercent,
        timeRemainingPercent = PaceEngine.liveTimeRemainingPercent(win, now),
        statusColorArgb = argb,
        stale = stale,
        ticks = 20,
        widthPx = 420,
        heightPx = 36,
        dark = dark,
    )
    val secs = PaceEngine.liveSecondsUntilReset(win, now)

    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(provider = ImageProvider(iconBmp), contentDescription = spoken, modifier = GlanceModifier.size(16.dp))
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = "${win.id} ${win.remainingPercent.roundToInt()}%",
                style = TextStyle(
                    color = ColorProvider(Color(argb)),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                ),
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = QuotaText.shortRenewal(secs, stale),
                style = TextStyle(color = textSec, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
            )
        }
        Spacer(GlanceModifier.height(6.dp))
        Image(
            provider = ImageProvider(barBmp),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxWidth().height(18.dp),
        )
    }
}

@Composable
private fun LayoutWide1Row(
    providers: List<ProviderQuotaSnapshot>,
    now: Long,
    stale: Boolean,
    dark: Boolean,
    language: AppLanguage,
    showWeeklyReset: Boolean,
    textSec: ColorProvider,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        providers.forEachIndexed { idx, prov ->
            if (idx > 0) Spacer(GlanceModifier.width(8.dp))
            val main = prov.headlineWindow
            val other = prov.secondaryWindow
            val old = stale || prov.stale
            val argb = statusColorArgb(main?.paceStatus ?: PaceStatus.OK, old, dark)
            val iconArgb = statusColorArgb(prov.worstStatus, old, dark)
            val spoken = if (main != null) QuotaText.describe(prov, main, now, old, language) else prov.shortName
            val iconBmp = ProviderIconBitmapRenderer.render(prov.kind, iconArgb, 44)
            Row(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(provider = ImageProvider(iconBmp), contentDescription = spoken, modifier = GlanceModifier.size(16.dp))
                Spacer(GlanceModifier.width(6.dp))
                Column {
                    Text(
                        text = if (main != null) "${main.remainingPercent.roundToInt()}%" else "—",
                        style = TextStyle(
                            color = ColorProvider(Color(argb)),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        ),
                    )
                    if (other != null) {
                        val label = if (old) "⊘" else if (showWeeklyReset && !prov.isWeeklyExhausted) {
                            PaceEngine.formatCountdown(PaceEngine.liveSecondsUntilReset(other, now)).replace(" ", "")
                        } else other.id
                        Text(
                            text = "$label ${other.remainingPercent.roundToInt()}%",
                            style = TextStyle(color = textSec, fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Layout2x2(
    providers: List<ProviderQuotaSnapshot>,
    now: Long,
    stale: Boolean,
    dark: Boolean,
    dense: Boolean,
    language: AppLanguage,
    textSec: ColorProvider,
) {
    val fillHeight = providers.size > 2

    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        providers.forEachIndexed { idx, prov ->
            if (idx > 0 && !fillHeight) Spacer(GlanceModifier.height(10.dp))
            val win = prov.headlineWindow ?: return@forEachIndexed
            val old = stale || prov.stale
            val argb = statusColorArgb(win.paceStatus, old, dark)
            val iconArgb = statusColorArgb(prov.worstStatus, old, dark)
            val spoken = QuotaText.describe(prov, win, now, old, language)
            val iconBmp = ProviderIconBitmapRenderer.render(prov.kind, iconArgb, 44)
            val barBmp = TickBarBitmapRenderer.render(
                remainingPercent = win.remainingPercent,
                timeRemainingPercent = PaceEngine.liveTimeRemainingPercent(win, now),
                statusColorArgb = argb,
                stale = old,
                ticks = 20,
                widthPx = 360,
                heightPx = 36,
                dark = dark,
            )
            ProviderBlock(fillHeight) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(provider = ImageProvider(iconBmp), contentDescription = spoken, modifier = GlanceModifier.size(16.dp))
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = "${win.remainingPercent.roundToInt()}%",
                        style = TextStyle(
                            color = ColorProvider(Color(argb)),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (dense) 14.sp else 16.sp,
                        ),
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Text(
                        text = QuotaText.shortRenewal(PaceEngine.liveSecondsUntilReset(win, now), old),
                        style = TextStyle(color = textSec, fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                    )
                }
                Spacer(GlanceModifier.height(if (dense) 2.dp else 4.dp))
                Image(
                    provider = ImageProvider(barBmp),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(if (dense) 14.dp else 18.dp),
                )
            }
        }
    }
}

/**
 * Clean widget (one row per provider, up to 3) tailored for 3x2 and 5x2 (centered full width).
 * - In 3x2: geometric icon identifies provider (no redundant name), 25 crisp ticks (4%/tick), compact reset + 7d.
 * - In 4x2/5x2: shows provider name + 40 crisp ticks (2.5%/tick).
 */
@Composable
private fun LayoutWideRows(
    providers: List<ProviderQuotaSnapshot>,
    now: Long,
    stale: Boolean,
    fetchedAt: Long,
    dark: Boolean,
    dense: Boolean,
    roomy: Boolean,
    isExtraWide: Boolean,
    language: AppLanguage,
    resCtx: Context,
    textPrimary: ColorProvider,
    textSec: ColorProvider,
    textMuted: ColorProvider,
    accent: ColorProvider,
) {
    val tickCount = if (isExtraWide) 40 else 25
    val barWidthPx = if (isExtraWide) 760 else 500
    val alreadyResetLabel = resCtx.getString(R.string.widget_already_reset)

    val fillHeight = providers.size > 2

    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        providers.forEachIndexed { idx, prov ->
            if (idx > 0 && !fillHeight) Spacer(GlanceModifier.height(9.dp))
            val main = prov.headlineWindow ?: return@forEachIndexed
            val other = prov.secondaryWindow
            val old = stale || prov.stale
            val argb = statusColorArgb(main.paceStatus, old, dark)
            val iconArgb = statusColorArgb(prov.worstStatus, old, dark)
            val spoken = QuotaText.describe(prov, main, now, old, language)
            val iconBmp = ProviderIconBitmapRenderer.render(prov.kind, iconArgb, 48)
            val barBmp = TickBarBitmapRenderer.render(
                remainingPercent = main.remainingPercent,
                timeRemainingPercent = PaceEngine.liveTimeRemainingPercent(main, now),
                statusColorArgb = argb,
                stale = old,
                ticks = tickCount,
                widthPx = barWidthPx,
                heightPx = 40,
                dark = dark,
            )
            fun countdown(w: QuotaWindow): String {
                val left = PaceEngine.liveSecondsUntilReset(w, now)
                return if (old && left == 0L) alreadyResetLabel else PaceEngine.formatCountdown(left).replace(" ", "")
            }
            val rightMeta = when {
                // Only this provider failed, so the age at the bottom does not apply to it
                prov.stale && !stale -> resCtx.getString(
                    R.string.widget_read_stale,
                    PaceEngine.formatReadAt(prov.fetchedAt, now, lang = language),
                )
                other == null -> countdown(main)
                prov.isWeeklyExhausted -> "${countdown(main)} · ${other.id} ${other.remainingPercent.roundToInt()}%"
                else -> "${countdown(main)} · ${countdown(other)} ${other.remainingPercent.roundToInt()}%"
            }

            ProviderBlock(fillHeight) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(provider = ImageProvider(iconBmp), contentDescription = spoken, modifier = GlanceModifier.size(16.dp))
                    Spacer(GlanceModifier.width(6.dp))
                    if (isExtraWide) {
                        Text(
                            text = prov.shortName,
                            style = TextStyle(color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp),
                        )
                        Spacer(GlanceModifier.width(7.dp))
                    }
                    Text(
                        text = "${main.remainingPercent.roundToInt()}%",
                        style = TextStyle(
                            color = ColorProvider(Color(argb)),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (roomy) 18.sp else if (dense) 14.sp else 16.sp,
                        ),
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Text(
                        text = rightMeta,
                        style = TextStyle(color = textSec, fontFamily = FontFamily.Monospace, fontSize = if (roomy) 11.sp else 10.sp),
                    )
                }
                Spacer(GlanceModifier.height(if (dense) 2.dp else 4.dp))
                Image(
                    provider = ImageProvider(barBmp),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(if (roomy) 22.dp else if (dense) 12.dp else 19.dp),
                )
            }
        }

        Spacer(GlanceModifier.height(if (dense) 3.dp else 7.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val readAt = PaceEngine.formatReadAt(fetchedAt, now, lang = language)
            Text(
                text = resCtx.getString(if (stale) R.string.widget_read_stale else R.string.widget_read_fresh, readAt),
                style = TextStyle(color = textMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp),
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = resCtx.getString(R.string.action_sync),
                style = TextStyle(color = accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp),
                modifier = GlanceModifier.clickable(actionRunCallback<RefreshWidgetAction>()),
            )
        }
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        QuotaSyncWorker.enqueueImmediate(context, triggerRemote = true)
    }
}
