package com.aiusagemonitor.wear.tile

import android.graphics.Color
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.DpProp
import androidx.wear.protolayout.DimensionBuilders.SpProp
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.domain.QuotaText
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.theme.ThemeTokens
import com.aiusagemonitor.shared.theme.statusColorArgb
import com.aiusagemonitor.wear.R
import com.aiusagemonitor.wear.data.WearLocale
import com.aiusagemonitor.wear.data.WearPrefs
import com.aiusagemonitor.wear.data.WearSnapshotStore
import com.aiusagemonitor.wear.ui.WearMainActivity
import com.aiusagemonitor.wear.ui.iconRes
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.max
import kotlin.math.roundToInt

/** Same bands as the watch app , one per provider. Tapping opens the app. */
class AiUsageTileService : TileService() {

    private companion object {
        const val RES_VERSION = "5"
        const val REFRESH_MS = 15 * 60 * 1000L
        const val DESIGN_SIZE = 438f
        const val BAR_WIDTH = 294f
        const val BAR_HEIGHT = 16f
        const val NEEDLE_WIDTH = 10f
    }

    /** Converts the 438px design to this screen, ignoring the font scale so text stays inside the circle. */
    private class Scale(device: DeviceParameters) {
        private val unit = device.screenWidthDp / DESIGN_SIZE
        private val fontScale = device.fontScale.takeIf { it > 0f } ?: 1f
        fun size(design: Float) = dp(design * unit)
        fun font(design: Float) = sp(design * unit / fontScale)
    }

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val snap = WearSnapshotStore(applicationContext).loadCached()?.snapshot
        val lang = WearPrefs(applicationContext).language
        val res = WearLocale.localizedContext(applicationContext, lang)
        val now = System.currentTimeMillis() / 1000L
        val stale = snap == null ||
            PaceEngine.isStale(PaceEngine.effectiveSyncState(snap.syncState, snap.fetchedAt, now))
        val providers = snap?.providers.orEmpty().filter { it.bindingWindow != null }.take(3)
        val scale = Scale(requestParams.deviceConfiguration)

        val content = Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        if (providers.isEmpty()) {
            content.addContent(text(res.getString(R.string.wear_empty_title), scale.font(34f), Color.WHITE, bold = true))
            content.addContent(text(res.getString(R.string.wear_tile_tap_open), scale.font(26f), ThemeTokens.Dark.colorStatusStale.toInt()))
        }
        providers.forEachIndexed { i, prov ->
            if (i > 0) content.addContent(Spacer.Builder().setHeight(scale.size(18f)).build())
            content.addContent(band(prov, now, stale || prov.stale, lang, scale))
        }

        val root = Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(background(Color.BLACK))
                    .setClickable(openApp())
                    .build()
            )
            .addContent(content.build())
            .build()

        return Futures.immediateFuture(
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RES_VERSION)
                .setFreshnessIntervalMillis(REFRESH_MS)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
                .build()
        )
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> {
        val resources = ResourceBuilders.Resources.Builder().setVersion(RES_VERSION)
        for (kind in ProviderKind.entries) {
            resources.addIdToImageMapping(
                kind.name,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(kind.iconRes).build()
                    )
                    .build()
            )
        }
        return Futures.immediateFuture(resources.build())
    }

    private fun band(
        prov: ProviderQuotaSnapshot,
        now: Long,
        stale: Boolean,
        lang: AppLanguage,
        scale: Scale,
    ): LayoutElement {
        val main = prov.headlineWindow ?: return Spacer.Builder().build()
        val other = prov.secondaryWindow
        val mainColor = statusColorArgb(main.paceStatus, stale)
        // Old data says so with a symbol, not only with gray
        val reset = if (stale) "⊘" else PaceEngine.formatShortCountdown(PaceEngine.liveSecondsUntilReset(main, now))

        val details = Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_END)
            .addContent(text(reset, scale.font(if ('d' in reset) 25f else 30f), Color.WHITE))
        if (other != null) {
            val label = "${other.id} ${other.remainingPercent.roundToInt()}%"
            details.addContent(text(label, scale.font(22f), statusColorArgb(other.paceStatus, stale)))
        }

        val header = Row.Builder()
            .setWidth(scale.size(BAR_WIDTH))
            .setHeight(scale.size(68f))
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(
                LayoutElementBuilders.Image.Builder()
                    .setResourceId(prov.kind.name)
                    .setWidth(scale.size(44f))
                    .setHeight(scale.size(44f))
                    .setColorFilter(LayoutElementBuilders.ColorFilter.Builder().setTint(argb(mainColor)).build())
                    .build()
            )
            .addContent(Spacer.Builder().setWidth(scale.size(8f)).build())
            .addContent(text("${main.remainingPercent.roundToInt()}%", scale.font(60f), mainColor, bold = true))
            .addContent(
                Box.Builder()
                    .setWidth(expand())
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_END)
                    .addContent(details.build())
                    .build()
            )
            .build()

        val needleAt = if (stale) null else PaceEngine.liveTimeRemainingPercent(main, now)
        val spoken = ModifiersBuilders.Semantics.Builder()
            .setContentDescription(QuotaText.describe(prov, main, now, stale, lang))
            .build()
        return Column.Builder()
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setSemantics(spoken).build())
            .addContent(header)
            .addContent(bar(main.remainingPercent, needleAt, mainColor, scale))
            .build()
    }

    /** Remaining quota with a white needle marking the time left in the window. */
    private fun bar(remainingPct: Double, timePct: Double?, color: Int, scale: Scale): LayoutElement {
        val box = Box.Builder()
            .setWidth(scale.size(BAR_WIDTH))
            .setHeight(scale.size(26f))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(pill(BAR_WIDTH, BAR_HEIGHT, ThemeTokens.Dark.colorTrackUnlit.toInt(), scale))
        if (remainingPct > 0.0) {
            val width = BAR_WIDTH * remainingPct.coerceAtMost(100.0).toFloat() / 100f
            box.addContent(pill(max(BAR_HEIGHT, width), BAR_HEIGHT, color, scale))
        }
        if (timePct != null) {
            val x = BAR_WIDTH * timePct.coerceIn(2.0, 98.0).toFloat() / 100f - NEEDLE_WIDTH / 2f
            box.addContent(
                Row.Builder()
                    .addContent(Spacer.Builder().setWidth(scale.size(x)).build())
                    .addContent(
                        Box.Builder()
                            .addContent(pill(NEEDLE_WIDTH, 26f, Color.BLACK, scale))
                            .addContent(pill(4f, 24f, Color.WHITE, scale))
                            .build()
                    )
                    .build()
            )
        }
        return box.build()
    }

    private fun pill(width: Float, height: Float, color: Int, scale: Scale): LayoutElement =
        Box.Builder()
            .setWidth(scale.size(width))
            .setHeight(scale.size(height))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(background(color, scale.size(minOf(width, height) / 2f)))
                    .build()
            )
            .build()

    private fun background(color: Int, radius: DpProp = dp(0f)) =
        ModifiersBuilders.Background.Builder()
            .setColor(argb(color))
            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(radius).build())
            .build()

    private fun text(
        value: String,
        size: SpProp,
        color: Int,
        bold: Boolean = false,
    ): LayoutElement =
        Text.Builder()
            .setText(value)
            .setMaxLines(1)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(size)
                    .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_MEDIUM)
                    .setColor(argb(color))
                    .build()
            )
            .build()

    private fun openApp() =
        ModifiersBuilders.Clickable.Builder()
            .setId("open_app")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(WearMainActivity::class.java.name)
                            .build()
                    )
                    .build()
            )
            .build()
}
