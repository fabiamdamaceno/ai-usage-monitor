package com.aiusagemonitor.wear.complications

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Icon
import androidx.core.content.ContextCompat
import androidx.wear.watchface.complications.data.ColorRamp
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.GoalProgressComplicationData
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.domain.QuotaText
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.theme.statusColorArgb
import com.aiusagemonitor.wear.R
import com.aiusagemonitor.wear.data.WearLocale
import com.aiusagemonitor.wear.data.WearPrefs
import com.aiusagemonitor.wear.data.WearSnapshotStore
import com.aiusagemonitor.wear.ui.WearMainActivity
import com.aiusagemonitor.wear.ui.iconRes
import java.time.Instant
import kotlin.math.roundToInt

/**
 * Wear OS Complication Data Source base (refined on a Galaxy Watch8):
 * - RANGED_VALUE / GOAL_PROGRESS: NO `title` (prevents Samsung watch faces from truncating into "3h/...").
 *   Provides ONLY `value` (0..100 arc) + `text` ("56%") + `monochromaticImage` (Codex/Gemini icon) + `colorRamp`.
 * - SHORT_TEXT: NO `title` (prevents Samsung circular slots from hiding `monochromaticImage`).
 *   Displays crisp provider icon on top + "56%" below (matching native heart-rate / notification circles).
 * - SMALL_IMAGE: renders a custom circular progress-ring Bitmap (arc + icon + "%") for slots that accept SMALL_IMAGE.
 * - LONG_TEXT: includes full countdown `title` + icon + "%" where horizontal space allows.
 */
abstract class BaseQuotaComplicationService : SuspendingComplicationDataSourceService() {

    protected abstract val targetKind: ProviderKind
    protected abstract val targetWindowId: String

    private fun tapAction(): PendingIntent {
        val intent = Intent(this, WearMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            (targetKind.ordinal * 10) + if (targetWindowId == "7d") 1 else 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData {
        val now = System.currentTimeMillis() / 1000L
        val samplePct = when (targetKind) {
            ProviderKind.CODEX -> 56f
            ProviderKind.GEMINI -> 41f
            ProviderKind.CLAUDE, ProviderKind.UNKNOWN -> 78f
        }
        val sampleReset = now + if (targetWindowId == "7d") 579_000L else 8_100L
        val kindLabel = targetKind.name.lowercase().replaceFirstChar { it.uppercase() }
        return buildData(
            type = type,
            pct = samplePct,
            resetsAt = sampleReset,
            status = PaceStatus.OK,
            stale = false,
            desc = "$kindLabel $targetWindowId ${samplePct.roundToInt()}%",
        )
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData {
        val store = WearSnapshotStore(applicationContext)
        val lang = WearPrefs(applicationContext).language
        val res = WearLocale.localizedContext(applicationContext, lang)
        val payload = store.loadCached()
        val now = System.currentTimeMillis() / 1000L
        val snap = payload?.snapshot
        val state = if (snap != null) PaceEngine.effectiveSyncState(snap.syncState, snap.fetchedAt, now) else SyncState.UNCONFIGURED
        val stale = PaceEngine.isStale(state)

        val prov = snap?.providers?.firstOrNull { it.kind == targetKind }
        // A spent week blocks the 5h quota too, so its 0% takes the place of a number nobody can use
        val win = if (targetWindowId == "7d" || prov?.isWeeklyExhausted == true) prov?.window7d else prov?.window5h

        val pct = win?.remainingPercent?.toFloat()?.coerceIn(0f, 100f)
        val resetsAt = win?.resetsAt ?: (now + 3600L)
        val status = win?.paceStatus ?: PaceStatus.UNKNOWN
        val itemStale = win == null || stale || prov?.stale == true
        val kindLabel = targetKind.name.lowercase().replaceFirstChar { it.uppercase() }
        val fallbackName = "${prov?.shortName ?: kindLabel} ${win?.id ?: targetWindowId}"
        val spoken = if (prov != null && win != null) {
            QuotaText.describe(prov, win, now, itemStale, lang)
        } else {
            res.getString(R.string.comp_no_data, fallbackName)
        }

        return buildData(
            type = request.complicationType,
            pct = pct,
            resetsAt = resetsAt,
            status = status,
            stale = itemStale,
            hasData = win != null,
            desc = spoken,
        )
    }

    private fun renderCircularRingIcon(pct: Float?, paceColor: Int, stale: Boolean): Icon {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111722")
            style = Paint.Style.FILL
        }
        c.drawCircle(size / 2f, size / 2f, size / 2f - 2f, bgPaint)

        val pad = 10f
        val oval = RectF(pad, pad, size - pad, size - pad)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A3547")
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
        }
        val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paceColor
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
        }
        // 270° circular gauge opening at bottom (matches Watch8 native ring style)
        c.drawArc(oval, 135f, 270f, false, trackPaint)
        val sweep = ((pct ?: 0f).coerceIn(0f, 100f) / 100f) * 270f
        if (sweep > 1f) {
            c.drawArc(oval, 135f, sweep, false, activePaint)
        }

        // Draw provider geometric icon on upper center
        ContextCompat.getDrawable(this, targetKind.iconRes)?.mutate()?.let { d ->
            d.setTint(paceColor)
            val iconSize = 36
            val left = (size - iconSize) / 2
            val top = 26
            d.setBounds(left, top, left + iconSize, top + iconSize)
            d.draw(c)
        }

        // Always keep last known % visible; when stale render muted gray + tiny stale marker
        val txt = if (pct == null) "—" else "${pct.roundToInt()}%"
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (stale) Color.parseColor("#9AA4B2") else Color.WHITE
            textSize = 31f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(txt, size / 2f, 96f, txtPaint)

        if (stale && pct != null) {
            val stalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#9AA4B2")
                textSize = 18f
                textAlign = Paint.Align.CENTER
            }
            c.drawText("⊘", size / 2f, 118f, stalePaint)
        }

        return Icon.createWithBitmap(bmp)
    }

    private fun buildData(
        type: ComplicationType,
        pct: Float?,
        resetsAt: Long,
        status: PaceStatus,
        stale: Boolean,
        hasData: Boolean = pct != null,
        desc: String,
    ): ComplicationData {
        val numericPct = (pct ?: 0f).coerceIn(0f, 100f)
        // Never hide the last known % when stale — keep the % visible with a subtle stale symbol + gray color
        val pctLabel = when {
            !hasData -> "—"
            stale -> "${numericPct.roundToInt()}%⊘"
            else -> "${numericPct.roundToInt()}%"
        }
        val plainPct = PlainComplicationText.Builder(pctLabel).build()
        val contentDesc = PlainComplicationText.Builder(desc).build()
        val resetCountdown = if (!hasData) {
            PlainComplicationText.Builder("—").build()
        } else if (stale) {
            PlainComplicationText.Builder("⊘").build()
        } else {
            TimeDifferenceComplicationText.Builder(
                style = TimeDifferenceStyle.SHORT_SINGLE_UNIT,
                countDownTimeReference = CountDownTimeReference(Instant.ofEpochSecond(resetsAt)),
            ).build()
        }

        val iconObj = Icon.createWithResource(this, targetKind.iconRes)
        val monoImg = MonochromaticImage.Builder(iconObj)
            .setAmbientImage(iconObj)
            .build()
        val paceColor = statusColorArgb(status, stale)
        val ramp = ColorRamp(intArrayOf(paceColor, paceColor), interpolated = false)

        return when (type) {
            // NO title -> peripheral arcs show clean "[icon] 56%" + progress bar (never "3h/...")
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
                value = numericPct,
                min = 0f,
                max = 100f,
                contentDescription = contentDesc,
            )
                .setText(plainPct)
                .setMonochromaticImage(monoImg)
                .setColorRamp(ramp)
                .setTapAction(tapAction())
                .build()

            ComplicationType.GOAL_PROGRESS -> GoalProgressComplicationData.Builder(
                value = numericPct,
                targetValue = 100f,
                contentDescription = contentDesc,
            )
                .setText(plainPct)
                .setMonochromaticImage(monoImg)
                .setColorRamp(ramp)
                .setTapAction(tapAction())
                .build()

            // NO title -> circular slots show provider icon on top + "56%" below!
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = plainPct,
                contentDescription = contentDesc,
            )
                .setMonochromaticImage(monoImg)
                .setTapAction(tapAction())
                .build()

            // Wide slot -> has room for icon + "%" + live countdown to reset
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder("${targetKind.name.lowercase().replaceFirstChar { it.uppercase() }} $pctLabel").build(),
                contentDescription = contentDesc,
            )
                .setTitle(resetCountdown)
                .setMonochromaticImage(monoImg)
                .setTapAction(tapAction())
                .build()

            ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(
                smallImage = SmallImage.Builder(
                    renderCircularRingIcon(pct, paceColor, stale),
                    SmallImageType.ICON,
                )
                    .setAmbientImage(iconObj)
                    .build(),
                contentDescription = contentDesc,
            )
                .setTapAction(tapAction())
                .build()

            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(
                monochromaticImage = monoImg,
                contentDescription = contentDesc,
            )
                .setTapAction(tapAction())
                .build()

            else -> ShortTextComplicationData.Builder(
                text = plainPct,
                contentDescription = contentDesc,
            )
                .setMonochromaticImage(monoImg)
                .setTapAction(tapAction())
                .build()
        }
    }
}
