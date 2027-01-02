package dev.tachibanayu24.ploom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.*
import androidx.glance.action.*
import androidx.glance.layout.*

class SquareReceiver : CounterReceiver() {
    override val glanceAppWidget = Square()
}

class Square : Counter(true)

@Composable
internal fun Tile(summary: WidgetDay, limit: Int, square: Boolean) {
    val w = LocalSize.current.width.takeIf { it.value > 0 } ?: 60.dp
    val h = LocalSize.current.height.takeIf { it.value > 0 } ?: 60.dp
    val side = minOf(w, h)
    val modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>())
    if (!square) {
        val context = LocalContext.current
        val heatmap =
            remember(summary, limit, w, h, context) {
                val mark = requireNotNull(context.getDrawable(R.drawable.notification)).mutate()
                drawHeatmap(summary, limit, w.value, h.value, mark)
            }
        Box(modifier.background(ImageProvider(R.drawable.widget_frame))) {
            Image(
                ImageProvider(heatmap),
                summary.description(limit),
                GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
        }
        return
    }
    val n = summary.total
    val picture = remember(n, limit) { drawSquare(n, limit) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(picture),
            if (limit > 0) "$n 本、上限 $limit 本" else "$n 本",
            GlanceModifier.size(side),
        )
    }
}

private fun drawSquare(n: Int, limit: Int): Bitmap {
    val picture = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    canvas.scale(2.4f, 2.4f)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    brush.color = 0xff101a18.toInt()
    canvas.drawRoundRect(0f, 0f, 100f, 100f, 28f, 28f, brush)
    val ink =
        when {
            limit > 0 && n >= limit -> 0xffff998c.toInt()
            limit > 0 && n * 5 >= limit * 4 -> 0xffffc38c.toInt()
            else -> 0xff84f2c3.toInt()
        }
    if (limit > 0) {
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 6f
        brush.strokeCap = Paint.Cap.ROUND
        val bounds = RectF(9f, 9f, 91f, 91f)
        brush.color = 0xff30443e.toInt()
        canvas.drawArc(bounds, 130f, 280f, false, brush)
        brush.color = ink
        if (n > 0)
            canvas.drawArc(
                bounds,
                130f,
                280f * (n.toFloat() / limit).coerceAtMost(1f),
                false,
                brush,
            )
    }
    brush.style = Paint.Style.FILL
    brush.typeface = Typeface.create(Typeface.DEFAULT, 580, false)
    val value = n.toString()
    val available = if (limit > 0) 62f else 82f
    brush.textSize = if (limit > 0) 68f else 83f
    brush.textSize *= minOf(1f, available / brush.measureText(value))
    val bounds = Rect()
    brush.getTextBounds(value, 0, value.length, bounds)
    brush.textAlign = Paint.Align.CENTER
    brush.color = ink
    canvas.drawText(value, 50f, 50f - bounds.exactCenterY(), brush)
    return picture
}
