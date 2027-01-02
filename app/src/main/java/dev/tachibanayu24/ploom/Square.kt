package dev.tachibanayu24.ploom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.*
import androidx.glance.action.*
import androidx.glance.layout.*

class SquareReceiver : CounterReceiver() {
    override val glanceAppWidget = Square()
}

class Square : Counter(true)

@Composable
fun Tile(n: Int, limit: Int, square: Boolean) {
    val w = LocalSize.current.width.takeIf { it.value > 0 } ?: 60.dp
    val h = LocalSize.current.height.takeIf { it.value > 0 } ?: 60.dp
    val compact = square || w < h * 1.45f
    val height = minOf(w, h)
    val width = if (compact) height else w
    val ratio = (width.value / height.value).coerceIn(1f, 6f)
    val picture =
        androidx.compose.runtime.remember(n, limit, ratio, compact) {
            drawTile(n, limit, ratio, compact)
        }
    Box(
        GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(picture),
            if (limit > 0) "$n 本、上限 $limit 本" else "$n 本",
            GlanceModifier.width(width).height(height),
        )
    }
}

private fun drawTile(n: Int, limit: Int, ratio: Float, compact: Boolean): Bitmap {
    val picture = Bitmap.createBitmap((256 * ratio).toInt(), 256, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    val w = picture.width.toFloat()
    brush.color = 0xff11231e.toInt()
    canvas.drawRoundRect(0f, 0f, w, 256f, 68f, 68f, brush)
    val ink =
        when {
            limit > 0 && n >= limit -> 0xffff9687.toInt()
            limit > 0 && n * 5 >= limit * 4 -> 0xffffbb80.toInt()
            else -> 0xff83edbe.toInt()
        }
    val fraction = if (limit > 0) (n.toFloat() / limit).coerceAtMost(1f) else 0f
    if (limit > 0) {
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 12f
        brush.strokeCap = Paint.Cap.ROUND
        fun meter(portion: Float, color: Int) {
            brush.color = color
            if (compact)
                canvas.drawArc(RectF(30f, 30f, 226f, 226f), 130f, 280f * portion, false, brush)
            else canvas.drawLine(60f, 201f, 60f + (w - 120f) * portion, 201f, brush)
        }
        meter(1f, 0xff344b43.toInt())
        if (fraction > 0) meter(fraction, ink)
    }
    brush.style = Paint.Style.FILL
    brush.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    brush.color = ink
    val value = n.toString()
    if (compact || limit == 0) {
        brush.textSize = if (limit > 0) 118f else 152f
        brush.textAlign = Paint.Align.CENTER
        val available = if (compact && limit > 0) 148f else w - 70f
        brush.textSize *= minOf(1f, available / brush.measureText(value))
        canvas.drawText(value, w / 2, 128f - (brush.ascent() + brush.descent()) / 2, brush)
    } else {
        val suffix = " / $limit"
        brush.textSize = 74f
        val secondaryWidth = brush.measureText(suffix)
        brush.textSize = 124f
        val primaryWidth = brush.measureText(value)
        val total = primaryWidth + secondaryWidth
        val scale = minOf(1f, (w - 80) / total)
        canvas.translate(w / 2, 108f)
        canvas.scale(scale, scale)
        val y = -(brush.ascent() + brush.descent()) / 2
        canvas.drawText(value, -total / 2, y, brush)
        brush.textSize = 74f
        brush.color = 0xffbed0c9.toInt()
        canvas.drawText(suffix, -total / 2 + primaryWidth, y, brush)
    }
    return picture
}
