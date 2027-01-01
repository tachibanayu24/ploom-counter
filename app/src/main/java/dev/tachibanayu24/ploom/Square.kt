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
fun Tile(value: String, n: Int, max: Int) {
    val size = minOf(LocalSize.current.width, LocalSize.current.height)
    val picture = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    brush.color = 0xff10342f.toInt()
    canvas.drawRoundRect(0f, 0f, 320f, 320f, 80f, 80f, brush)
    val ink =
        when {
            max > 0 && n >= max -> 0xffff9f8a.toInt()
            max > 0 && n >= max * .8 -> 0xffffca87.toInt()
            else -> 0xffb3f9d6.toInt()
        }
    if (max > 0) {
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 15f
        brush.strokeCap = Paint.Cap.ROUND
        brush.color = 0xff34564e.toInt()
        val ring = RectF(41f, 41f, 279f, 279f)
        canvas.drawArc(ring, 130f, 280f, false, brush)
        brush.color = ink
        if (n > 0)
            canvas.drawArc(ring, 130f, 280f * (n.toFloat() / max).coerceAtMost(1f), false, brush)
    }
    brush.style = Paint.Style.FILL
    brush.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    brush.textSize = if (max > 0) 136f else 162f
    brush.color = ink
    brush.textAlign = Paint.Align.CENTER
    val width = brush.measureText(value)
    if (width > 185f) brush.textSize *= 185f / width
    canvas.drawText(value, 160f, 160f - (brush.ascent() + brush.descent()) / 2, brush)
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(picture),
            if (max > 0) "$value 本、上限 $max 本" else "$value 本",
            GlanceModifier.size(if (size.value > 0) size else 52.dp)
                .clickable(actionStartActivity<MainActivity>()),
        )
    }
}
