package com.aiusagemonitor.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aiusagemonitor.app.ui.theme.AppPalette
import com.aiusagemonitor.shared.theme.ThemeTokens
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * High-contrast 40-tick gauge (2.5% per tick · 2 ticks = 5%) with recessed track,
 * quarter notches (25%/50%/75%) and white time-remaining pace needle with dark halo.
 */
@Composable
fun TickBar40(
    remainingPercent: Double,
    timeRemainingPercent: Double?,
    statusColor: Color,
    palette: AppPalette,
    stale: Boolean,
    ticks: Int = 40,
    height: Dp = 26.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val w = size.width
        val h = size.height
        val radius = 6.dp.toPx()

        drawRoundRect(
            color = palette.trackBg,
            topLeft = Offset(0.5f, 0.5f),
            size = Size(w - 1f, h - 1f),
            cornerRadius = CornerRadius(radius, radius),
        )
        drawRoundRect(
            color = palette.borderStrong,
            topLeft = Offset(0.5f, 0.5f),
            size = Size(w - 1f, h - 1f),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = 1.2.dp.toPx()),
        )

        val padX = 7.dp.toPx()
        val usableW = max(24f, w - padX * 2f)
        val step = usableW / ticks.toFloat()
        val tickW = max(2.2.dp.toPx(), floor(step - 2.4.dp.toPx()))
        val tickY = 5.5.dp.toPx()
        val tickH = max(6f, h - tickY * 2f)
        val lit = ((remainingPercent.coerceIn(0.0, 100.0) / 100.0) * ticks).roundToInt()
        val litColor = if (stale) palette.stale else statusColor
        val tickRadius = 1.5.dp.toPx()

        for (i in 0 until ticks) {
            if (ticks >= 40 && i > 0 && i % 10 == 0) {
                drawRect(
                    color = palette.borderStrong,
                    topLeft = Offset(padX + i * step - 0.75.dp.toPx(), 1.dp.toPx()),
                    size = Size(1.5.dp.toPx(), 2.5.dp.toPx()),
                )
            }
            val tx = padX + i * step + (step - tickW) / 2f
            drawRoundRect(
                color = if (i < lit) litColor else palette.trackUnlit,
                topLeft = Offset(tx, tickY),
                size = Size(tickW, tickH),
                cornerRadius = CornerRadius(tickRadius, tickRadius),
            )
        }

        if (!stale && timeRemainingPercent != null) {
            val frac = (timeRemainingPercent.coerceIn(2.0, 98.0) / 100.0).toFloat()
            val nx = padX + usableW * frac
            drawRect(
                color = palette.trackBg.copy(alpha = 0.88f),
                topLeft = Offset(nx - 2.5.dp.toPx(), 1.5.dp.toPx()),
                size = Size(5.dp.toPx(), h - 3.dp.toPx()),
            )
            drawRoundRect(
                color = if (palette.isDark) Color.White else palette.textPrimary,
                topLeft = Offset(nx - 1.25.dp.toPx(), 1.5.dp.toPx()),
                size = Size(2.5.dp.toPx(), h - 3.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
            )
        }
    }
}

/** Crisp Bitmap renderer for Jetpack Glance widgets (20 ticks on 2×1/2×2, 40 ticks on 4×2). */
object TickBarBitmapRenderer {
    fun render(
        remainingPercent: Double,
        timeRemainingPercent: Double?,
        statusColorArgb: Int,
        stale: Boolean,
        ticks: Int = 40,
        widthPx: Int = 720,
        heightPx: Int = 44,
        dark: Boolean = true,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val density = heightPx / 22f

        val bgArgb = (if (dark) ThemeTokens.Dark.colorTrackBg else ThemeTokens.Light.colorTrackBg).toInt()
        val borderArgb = (if (dark) ThemeTokens.Dark.colorBorderStrong else ThemeTokens.Light.colorBorderStrong).toInt()
        val unlitArgb = (if (dark) ThemeTokens.Dark.colorTrackUnlit else ThemeTokens.Light.colorTrackUnlit).toInt()
        val staleArgb = (if (dark) ThemeTokens.Dark.colorStatusStale else ThemeTokens.Light.colorStatusStale).toInt()
        val needleArgb = if (dark) 0xFFFFFFFF.toInt() else 0xFF11161D.toInt()

        val paintFill = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.FILL }
        val paintStroke = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.STROKE
            color = borderArgb
            strokeWidth = 1.2f * density
        }

        val r = 6f * density
        val outer = RectF(1f, 1f, widthPx - 1f, heightPx - 1f)
        paintFill.color = bgArgb
        c.drawRoundRect(outer, r, r, paintFill)
        c.drawRoundRect(outer, r, r, paintStroke)

        val padX = 6f * density
        val usableW = max(20f, widthPx - padX * 2f)
        val step = usableW / ticks.toFloat()
        val tickW = max(2.2f * density, floor(step - 2.1f * density))
        val tickY = 4.5f * density
        val tickH = max(6f, heightPx - tickY * 2f)
        val lit = ((remainingPercent.coerceIn(0.0, 100.0) / 100.0) * ticks).roundToInt()
        val litArgb = if (stale) staleArgb else statusColorArgb
        val tr = 1.4f * density

        for (i in 0 until ticks) {
            val tx = padX + i * step + (step - tickW) / 2f
            paintFill.color = if (i < lit) litArgb else unlitArgb
            c.drawRoundRect(RectF(tx, tickY, tx + tickW, tickY + tickH), tr, tr, paintFill)
        }

        if (!stale && timeRemainingPercent != null) {
            val frac = (timeRemainingPercent.coerceIn(2.0, 98.0) / 100.0).toFloat()
            val nx = padX + usableW * frac
            paintFill.color = (bgArgb and 0x00FFFFFF) or (0xE0 shl 24)
            c.drawRect(nx - 2.4f * density, 1.5f * density, nx + 2.4f * density, heightPx - 1.5f * density, paintFill)
            paintFill.color = needleArgb
            c.drawRoundRect(
                RectF(nx - 1.2f * density, 1.5f * density, nx + 1.2f * density, heightPx - 1.5f * density),
                1f * density,
                1f * density,
                paintFill,
            )
        }
        return bmp
    }
}
