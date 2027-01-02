package com.aiusagemonitor.app.ui.components

import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aiusagemonitor.app.ui.theme.AppPalette
import com.aiusagemonitor.app.ui.theme.colorFor
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.model.CyclePoint
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaWindow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * SRE Error-Budget / Quota Burn-down Line Chart (Fixed Y 0-100%, X Start->Reset,
 * Steady-Burn Ideal Diagonal + Observed Curve + [EST] Projection Line).
 */
@Composable
fun BurnDownChart(
    provider: ProviderQuotaSnapshot?,
    window: QuotaWindow?,
    series: List<CyclePoint>,
    stale: Boolean,
    palette: AppPalette,
    idealPaceLabel: String = "Ideal pace",
    noDataLabel: String = "No data for this window",
    height: Dp = 200.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val w = size.width
        val h = size.height
        val now = System.currentTimeMillis() / 1000L
        val r = 10.dp.toPx()

        drawRoundRect(
            color = palette.trackBg,
            topLeft = Offset(0.5f, 0.5f),
            size = Size(w - 1f, h - 1f),
            cornerRadius = CornerRadius(r, r),
        )
        drawRoundRect(
            color = palette.borderSubtle,
            topLeft = Offset(0.5f, 0.5f),
            size = Size(w - 1f, h - 1f),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = 1.dp.toPx()),
        )

        val padL = 40.dp.toPx()
        val padR = 14.dp.toPx()
        val padT = 18.dp.toPx()
        val padB = 28.dp.toPx()
        val plotW = max(40f, w - padL - padR)
        val plotH = max(40f, h - padT - padB)
        val x0 = padL
        val y0 = padT
        val x1 = padL + plotW
        val y1 = padT + plotH

        fun toY(pct: Double): Float = y0 + plotH * (1f - (pct.coerceIn(0.0, 100.0) / 100.0).toFloat())

        val axisPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = palette.textMuted.toArgb()
            textSize = 10.dp.toPx()
            typeface = android.graphics.Typeface.MONOSPACE
        }

        // Horizontal gridlines: 100%, 75% (subtle), 50%, 25% (subtle), 0%
        for (row in listOf(
            GridSpec(100.0, showLabel = true, dashed = false, alpha = 1f),
            GridSpec(75.0, showLabel = false, dashed = true, alpha = 0.45f),
            GridSpec(50.0, showLabel = true, dashed = true, alpha = 0.85f),
            GridSpec(25.0, showLabel = false, dashed = true, alpha = 0.45f),
            GridSpec(0.0, showLabel = true, dashed = false, alpha = 1f),
        )) {
            val gy = toY(row.pct)
            drawLine(
                color = (if (row.pct == 0.0) palette.borderStrong else palette.borderSubtle).copy(alpha = row.alpha),
                start = Offset(x0, gy),
                end = Offset(x1, gy),
                strokeWidth = 1.dp.toPx(),
                pathEffect = if (row.dashed) {
                    PathEffect.dashPathEffect(if (row.showLabel) floatArrayOf(6f, 6f) else floatArrayOf(4f, 8f))
                } else null,
            )
            if (row.showLabel) {
                val lbl = "${row.pct.toInt()}%"
                val tw = axisPaint.measureText(lbl)
                drawContext.canvas.nativeCanvas.drawText(lbl, x0 - tw - 6.dp.toPx(), gy + 3.5.dp.toPx(), axisPaint)
            }
        }

        if (window == null) {
            drawContext.canvas.nativeCanvas.drawText(noDataLabel, x0 + 12.dp.toPx(), y0 + plotH / 2f, axisPaint)
            return@Canvas
        }

        val durSecs = max(60L, window.durationMins * 60L)
        val cycleEnd = if (window.resetsAt > 0L) window.resetsAt else (now + durSecs)
        val cycleStart = cycleEnd - durSecs

        fun toX(ts: Long): Float = x0 + plotW * (((ts - cycleStart).toDouble() / durSecs.toDouble()).coerceIn(0.0, 1.0)).toFloat()

        // Steady-Burn Ideal Diagonal: (Start, 100%) -> (Reset, 0%)
        drawLine(
            color = palette.textMuted.copy(alpha = 0.85f),
            start = Offset(x0, toY(100.0)),
            end = Offset(x1, toY(0.0)),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)),
        )
        drawContext.canvas.nativeCanvas.drawText(
            idealPaceLabel,
            x0 + plotW * 0.65f,
            toY(43.0),
            axisPaint,
        )

        val nowX = toX(now)
        val nowY = toY(window.remainingPercent)
        drawLine(
            color = palette.trackUnlit,
            start = Offset(nowX, y0),
            end = Offset(nowX, y1),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f)),
        )

        val pts = series
            .filter { it.fetchedAt in cycleStart..cycleEnd }
            .toMutableList()
        if (pts.isEmpty() || (now - pts.last().fetchedAt) > 20L) {
            pts.add(CyclePoint(min(now, cycleEnd), window.remainingPercent))
        }

        val col = palette.colorFor(window.paceStatus, stale)

        if (pts.size >= 2) {
            val fillPath = Path().apply {
                moveTo(toX(pts.first().fetchedAt), y1)
                for (p in pts) lineTo(toX(p.fetchedAt), toY(p.remainingPercent))
                lineTo(toX(pts.last().fetchedAt), y1)
                close()
            }
            drawPath(fillPath, color = col.copy(alpha = 0.16f))

            val linePath = Path().apply {
                moveTo(toX(pts.first().fetchedAt), toY(pts.first().remainingPercent))
                for (i in 1 until pts.size) lineTo(toX(pts[i].fetchedAt), toY(pts[i].remainingPercent))
            }
            drawPath(
                linePath,
                color = col,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // Projection [EST]
        var burnPerHr: Double? = null
        val est = provider?.estimate
        val estBurn = est?.burnRatePctPerHour
        if (window.id == "5h" && estBurn != null && estBurn > 0.1) {
            burnPerHr = estBurn
        } else if (pts.size >= 2) {
            val dtHrs = (pts.last().fetchedAt - pts.first().fetchedAt) / 3600.0
            val drop = pts.first().remainingPercent - pts.last().remainingPercent
            if (dtHrs >= 0.15 && drop > 0.5) {
                burnPerHr = drop / dtHrs
            }
        }

        if (!stale && burnPerHr != null && burnPerHr > 0.1 && window.remainingPercent > 0.0 && now < cycleEnd) {
            val secsToZero = ((window.remainingPercent / burnPerHr) * 3600.0).toLong()
            val exhaustTs = now + secsToZero
            if (exhaustTs < cycleEnd) {
                val exX = toX(exhaustTs)
                drawLine(
                    color = palette.critical,
                    start = Offset(nowX, nowY),
                    end = Offset(exX, toY(0.0)),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 8f)),
                )
                drawCircle(color = palette.critical, radius = 4.dp.toPx(), center = Offset(exX, toY(0.0)))
            } else {
                val remAtReset = max(0.0, window.remainingPercent - burnPerHr * ((cycleEnd - now) / 3600.0))
                drawLine(
                    color = palette.focus,
                    start = Offset(nowX, nowY),
                    end = Offset(x1, toY(remAtReset)),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 8f)),
                )
            }
        }

        // Current point halo + dot + inline % tag
        drawCircle(color = palette.trackBg, radius = 6.5.dp.toPx(), center = Offset(nowX, nowY))
        drawCircle(color = col, radius = 4.5.dp.toPx(), center = Offset(nowX, nowY))

        val nowPaint = AndroidPaint(axisPaint).apply {
            color = col.toArgb()
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }
        val nowTag = "${window.remainingPercent.roundToInt()}%"
        val nw = nowPaint.measureText(nowTag)
        val tagX = (nowX - nw / 2f).coerceIn(x0 + 4.dp.toPx(), max(x0 + 4.dp.toPx(), x1 - nw - 4.dp.toPx()))
        val tagY = if (nowY > y0 + 22.dp.toPx()) nowY - 10.dp.toPx() else nowY + 18.dp.toPx()
        drawContext.canvas.nativeCanvas.drawText(nowTag, tagX, tagY, nowPaint)

        // X-axis tick marks + clean time scale (0h..5h or 0d..7d) without vertical lines
        val isWeekly = window.id == "7d" || window.durationMins >= 1440
        val steps = if (isWeekly) 7 else 5
        val unit = if (isWeekly) "d" else "h"
        val baseTextY = h - 7.dp.toPx()
        for (i in 0..steps) {
            val tx = x0 + (plotW * i.toFloat()) / steps.toFloat()
            drawLine(
                color = palette.borderStrong,
                start = Offset(tx, y1),
                end = Offset(tx, y1 + 4.5.dp.toPx()),
                strokeWidth = 1.1.dp.toPx(),
            )
            val lbl = "$i$unit"
            val lw = axisPaint.measureText(lbl)
            val lx = when (i) {
                0 -> x0
                steps -> x1 - lw
                else -> tx - lw / 2f
            }
            drawContext.canvas.nativeCanvas.drawText(lbl, lx, baseTextY, axisPaint)
        }
    }
}

private data class GridSpec(val pct: Double, val showLabel: Boolean, val dashed: Boolean, val alpha: Float)
