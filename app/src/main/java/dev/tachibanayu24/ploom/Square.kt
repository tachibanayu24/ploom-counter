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
fun Tile(week: List<Int>, limit: Int, square: Boolean) {
    val w = LocalSize.current.width.takeIf { it.value > 0 } ?: 60.dp
    val h = LocalSize.current.height.takeIf { it.value > 0 } ?: 60.dp
    val compact = square || w < h * 1.45f
    val side = minOf(w, h)
    val ratio = if (compact) 1f else (w / h).coerceAtMost(8f)
    val picture = remember(week, limit, ratio) { drawTile(week, limit, ratio) }
    val n = week.last()
    val description = if (limit > 0) "$n 本、上限 $limit 本" else "$n 本"
    Box(
        GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(picture),
            if (compact) description else "$description。直近7日間の本数 ${week.joinToString()}",
            if (compact) GlanceModifier.size(side) else GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
    }
}

private fun drawTile(week: List<Int>, limit: Int, ratio: Float): Bitmap {
    val h = minOf(240, (840 / ratio).toInt())
    val picture = Bitmap.createBitmap((h * ratio).toInt(), h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    canvas.scale(h / 100f, h / 100f)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    val w = 100 * ratio
    val n = week.last()
    val compact = ratio == 1f
    val radius = if (compact) 28f else 26f
    brush.color = 0xff101a18.toInt()
    canvas.drawRoundRect(0f, 0f, w, 100f, radius, radius, brush)
    val ink =
        when {
            limit > 0 && n >= limit -> 0xffff998c.toInt()
            limit > 0 && n * 5 >= limit * 4 -> 0xffffc38c.toInt()
            else -> 0xff84f2c3.toInt()
        }
    if (compact && limit > 0) {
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
    val suffix = if (!compact && limit > 0) " / $limit" else ""
    val bars = if (compact) 0f else minOf(128f, w * (if (limit > 0) .34f else .46f))
    val gap = if (compact) 0f else minOf(38f, w * .09f)
    val available =
        when {
            !compact -> w - 36f - bars - gap
            limit > 0 -> 62f
            else -> 82f
        }
    // 数字の実際の輪郭に合わせ、小さいホーム画面でも上下の余白をそろえます。
    brush.textSize = if (compact && limit > 0) 68f else 83f
    val primary = brush.textSize
    val width = brush.measureText(value)
    brush.textSize = 43f
    val total = width + brush.measureText(suffix)
    val scale = minOf(1f, available / total)
    val start = (w - total * scale - gap - bars) / 2
    brush.textSize = primary * scale
    val bounds = Rect()
    brush.getTextBounds(value, 0, value.length, bounds)
    val baseline = 50f - bounds.exactCenterY()
    brush.color = ink
    canvas.drawText(value, start, baseline, brush)
    if (!compact) {
        brush.textSize = 43f * scale
        brush.color = 0xffc0cec8.toInt()
        canvas.drawText(suffix, start + width * scale, baseline, brush)
        val peak = week.max().coerceAtLeast(1)
        val pitch = bars / 7
        val r = minOf(pitch * .34f, 5f)
        week.forEachIndexed { i, count ->
            val x = w - start - bars + (i + .5f) * pitch
            val height = if (count == 0) 2 * r else maxOf(r * 2, 60f * count / peak)
            brush.color =
                when {
                    i == 6 -> ink
                    count == 0 -> 0xff344540.toInt()
                    else -> 0xff80958d.toInt()
                }
            canvas.drawRoundRect(x - r, 80f - height, x + r, 80f, r, r, brush)
        }
    }
    return picture
}
