package com.aiusagemonitor.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aiusagemonitor.shared.model.ProviderKind

/**
 * Geometric provider icons matching the desktop applet:
 * - CODEX: hexagon + terminal ">_"
 * - GEMINI: 4-point concave sparkle star
 * - CLAUDE: refined 12-ray sunburst + central core
 */
@Composable
fun ProviderIcon(
    kind: ProviderKind,
    color: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 20f
        when (kind) {
            ProviderKind.CODEX -> {
                val hex = Path().apply {
                    moveTo(10f * s, 2f * s)
                    lineTo(17f * s, 6f * s)
                    lineTo(17f * s, 14f * s)
                    lineTo(10f * s, 18f * s)
                    lineTo(3f * s, 14f * s)
                    lineTo(3f * s, 6f * s)
                    close()
                }
                drawPath(hex, color = color, style = Stroke(width = 1.8f * s, join = StrokeJoin.Round))
                val prompt = Path().apply {
                    moveTo(7.2f * s, 7.8f * s)
                    lineTo(9.8f * s, 10f * s)
                    lineTo(7.2f * s, 12.2f * s)
                }
                drawPath(prompt, color = color, style = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(
                    color = color,
                    start = Offset(10.8f * s, 12.2f * s),
                    end = Offset(13.4f * s, 12.2f * s),
                    strokeWidth = 1.8f * s,
                    cap = StrokeCap.Round,
                )
            }
            ProviderKind.UNKNOWN -> {
                drawCircle(color = color, radius = 7f * s, center = Offset(10f * s, 10f * s), style = Stroke(width = 1.8f * s))
                drawCircle(color = color, radius = 1.8f * s, center = Offset(10f * s, 10f * s))
            }
            ProviderKind.GEMINI -> {
                val star = Path().apply {
                    moveTo(10f * s, 1.8f * s)
                    cubicTo(10.5f * s, 6.4f * s, 13.6f * s, 9.5f * s, 18.2f * s, 10f * s)
                    cubicTo(13.6f * s, 10.5f * s, 10.5f * s, 13.6f * s, 10f * s, 18.2f * s)
                    cubicTo(9.5f * s, 13.6f * s, 6.4f * s, 10.5f * s, 1.8f * s, 10f * s)
                    cubicTo(6.4f * s, 9.5f * s, 9.5f * s, 6.4f * s, 10f * s, 1.8f * s)
                    close()
                }
                drawPath(star, color = color)
            }
            ProviderKind.CLAUDE -> {
                val rays = arrayOf(
                    floatArrayOf(12.12f, 9.55f, 17.83f, 8.33f, 1.6f),
                    floatArrayOf(12.53f, 10.83f, 16.03f, 11.96f, 1.2f),
                    floatArrayOf(11.45f, 11.61f, 15.35f, 15.94f, 1.6f),
                    floatArrayOf(10.56f, 12.61f, 11.32f, 16.19f, 1.2f),
                    floatArrayOf(9.33f, 12.06f, 7.53f, 17.61f, 1.6f),
                    floatArrayOf(8.02f, 11.78f, 5.29f, 14.24f, 1.2f),
                    floatArrayOf(7.88f, 10.45f, 2.17f, 11.67f, 1.6f),
                    floatArrayOf(7.47f, 9.17f, 3.97f, 8.04f, 1.2f),
                    floatArrayOf(8.55f, 8.39f, 4.65f, 4.06f, 1.6f),
                    floatArrayOf(9.44f, 7.39f, 8.68f, 3.81f, 1.2f),
                    floatArrayOf(10.67f, 7.94f, 12.48f, 2.39f, 1.6f),
                    floatArrayOf(11.98f, 8.22f, 14.71f, 5.76f, 1.2f),
                )
                for (r in rays) {
                    drawLine(
                        color = color,
                        start = Offset(r[0] * s, r[1] * s),
                        end = Offset(r[2] * s, r[3] * s),
                        strokeWidth = r[4] * s,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(color = color, radius = 1.85f * s, center = Offset(10f * s, 10f * s))
            }
        }
    }
}

/** Crisp Bitmap renderer for Jetpack Glance widgets (RemoteViews). */
object ProviderIconBitmapRenderer {
    fun render(kind: ProviderKind, colorArgb: Int, sizePx: Int = 56): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val s = sizePx / 20f
        val stroke = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            style = AndroidPaint.Style.STROKE
            strokeJoin = AndroidPaint.Join.ROUND
            strokeCap = AndroidPaint.Cap.ROUND
        }
        val fill = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            style = AndroidPaint.Style.FILL
        }

        when (kind) {
            ProviderKind.CODEX -> {
                stroke.strokeWidth = 1.8f * s
                val hex = AndroidPath().apply {
                    moveTo(10f * s, 2f * s)
                    lineTo(17f * s, 6f * s)
                    lineTo(17f * s, 14f * s)
                    lineTo(10f * s, 18f * s)
                    lineTo(3f * s, 14f * s)
                    lineTo(3f * s, 6f * s)
                    close()
                }
                c.drawPath(hex, stroke)
                val prompt = AndroidPath().apply {
                    moveTo(7.2f * s, 7.8f * s)
                    lineTo(9.8f * s, 10f * s)
                    lineTo(7.2f * s, 12.2f * s)
                }
                c.drawPath(prompt, stroke)
                c.drawLine(10.8f * s, 12.2f * s, 13.4f * s, 12.2f * s, stroke)
            }
            ProviderKind.UNKNOWN -> {
                stroke.strokeWidth = 1.8f * s
                c.drawCircle(10f * s, 10f * s, 7f * s, stroke)
                c.drawCircle(10f * s, 10f * s, 1.8f * s, fill)
            }
            ProviderKind.GEMINI -> {
                val star = AndroidPath().apply {
                    moveTo(10f * s, 1.8f * s)
                    cubicTo(10.5f * s, 6.4f * s, 13.6f * s, 9.5f * s, 18.2f * s, 10f * s)
                    cubicTo(13.6f * s, 10.5f * s, 10.5f * s, 13.6f * s, 10f * s, 18.2f * s)
                    cubicTo(9.5f * s, 13.6f * s, 6.4f * s, 10.5f * s, 1.8f * s, 10f * s)
                    cubicTo(6.4f * s, 9.5f * s, 9.5f * s, 6.4f * s, 10f * s, 1.8f * s)
                    close()
                }
                c.drawPath(star, fill)
            }
            ProviderKind.CLAUDE -> {
                val rays = arrayOf(
                    floatArrayOf(12.12f, 9.55f, 17.83f, 8.33f, 1.6f),
                    floatArrayOf(12.53f, 10.83f, 16.03f, 11.96f, 1.2f),
                    floatArrayOf(11.45f, 11.61f, 15.35f, 15.94f, 1.6f),
                    floatArrayOf(10.56f, 12.61f, 11.32f, 16.19f, 1.2f),
                    floatArrayOf(9.33f, 12.06f, 7.53f, 17.61f, 1.6f),
                    floatArrayOf(8.02f, 11.78f, 5.29f, 14.24f, 1.2f),
                    floatArrayOf(7.88f, 10.45f, 2.17f, 11.67f, 1.6f),
                    floatArrayOf(7.47f, 9.17f, 3.97f, 8.04f, 1.2f),
                    floatArrayOf(8.55f, 8.39f, 4.65f, 4.06f, 1.6f),
                    floatArrayOf(9.44f, 7.39f, 8.68f, 3.81f, 1.2f),
                    floatArrayOf(10.67f, 7.94f, 12.48f, 2.39f, 1.6f),
                    floatArrayOf(11.98f, 8.22f, 14.71f, 5.76f, 1.2f),
                )
                for (r in rays) {
                    stroke.strokeWidth = r[4] * s
                    c.drawLine(r[0] * s, r[1] * s, r[2] * s, r[3] * s, stroke)
                }
                c.drawCircle(10f * s, 10f * s, 1.85f * s, fill)
            }
        }
        return bmp
    }
}
