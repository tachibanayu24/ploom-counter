package dev.tachibanayu24.ploom

import android.graphics.*
import java.util.Locale
import kotlin.math.roundToInt

// agent-notifier と同じ Tokyo Night の配色で、時間帯ごとの本数を明るさで示します。
private val muted = 0xff737aa2.toInt()
private val blue = 0xff7aa2f7.toInt()
private val heat =
    intArrayOf(0xff292e42.toInt(), 0xff4966a4.toInt(), 0xff6287d4.toInt(), blue, 0xffb1ccff.toInt())

internal fun drawHeatmap(day: WidgetDay, limit: Int, width: Float, height: Float): Bitmap {
    val scale = minOf(3f, 1120f / width, 360f / height)
    val bitmap =
        Bitmap.createBitmap(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
    val canvas = Canvas(bitmap)
    canvas.scale(scale, scale)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    val regular = Typeface.MONOSPACE
    val n = day.total
    val ink =
        when {
            limit > 0 && n >= limit -> 0xfff7768e.toInt()
            limit > 0 && n * 5 >= limit * 4 -> 0xffe0af68.toInt()
            else -> blue
        }
    val inset = minOf(10f, width * .06f)
    val left = inset
    val right = width - inset
    val h = minOf(height, 80f)
    val top = (height - h) / 2
    val y = top + minOf(15f, h * .25f)
    val axis = width >= 90f && h >= 39f
    val axisSize = minOf(10f, h * .185f, width / 13)
    val small = minOf(10f, h * .25f)
    fun text(
        s: String,
        x: Float,
        cy: Float,
        size: Float,
        color: Int,
        strong: Boolean = false,
    ): Float {
        brush.color = color
        brush.typeface = if (strong) bold else regular
        brush.textSize = size
        canvas.drawText(s, x, cy - (brush.ascent() + brush.descent()) / 2, brush)
        return x + brush.measureText(s)
    }

    var x = left
    val full = width >= 190f && h >= 44f
    if (full) {
        brush.color = 0xffff9e64.toInt()
        brush.strokeWidth = 1.3f
        brush.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x + 3.5f, y - 3f, x + 6.5f, y, brush)
        canvas.drawLine(x + 6.5f, y, x + 3.5f, y + 3f, brush)
        canvas.drawLine(x + 7.6f, y + 3f, x + 10.5f, y + 3f, brush)
        x = text("PLOOM", x + 20f, y, 10f, muted, true) + 9f
    }
    val count = n.toString()
    val suffix = if (limit > 0) " / $limit" else ""
    val mainSize = minOf(16f, h * .36f)
    brush.typeface = bold
    brush.textSize = mainSize
    val valueWidth = brush.measureText(count)
    brush.typeface = regular
    brush.textSize = small + 1
    val fit = minOf(1f, (right - x) / (valueWidth + brush.measureText(suffix)))
    x = text(count, x, y, mainSize * fit, ink, true)
    x = text(suffix, x, y, (small + 1) * fit, 0xffc0caf5.toInt())
    val stamp = day.last?.format(clockFormat)
    if (stamp != null) {
        brush.textSize = small
        val label = if (right - x > brush.measureText("LAST $stamp") + 21f) "LAST $stamp" else stamp
        val start = right - brush.measureText(label)
        if (start - x >= 12f) {
            if (start - x > 17f) {
                brush.color = 0xff3b4261.toInt()
                canvas.drawRect(x + 6, y - .5f, start - 6, y + .5f, brush)
            }
            text(label, start, y, small, muted)
        }
    }

    val start = y + minOf(14f, h * .205f)
    val bottom = top + h - if (axis) axisSize + minOf(10f, h * .14f) else minOf(8f, h * .14f)
    val gap = minOf(2f, (right - left) / 108)
    val pitch = (right - left + gap) / 24
    day.hours.forEachIndexed { hour, num ->
        val x0 = left + pitch * hour
        brush.color = heat[num.coerceAtMost(heat.lastIndex)]
        canvas.drawRect(x0, start, x0 + pitch - gap, maxOf(start + 1f, bottom), brush)
    }
    if (axis) {
        for (hour in 0..24 step 6) {
            brush.textAlign =
                when (hour) {
                    0 -> Paint.Align.LEFT
                    24 -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
            val center = left + (right - left) * hour / 24
            text(
                String.format(Locale.ROOT, "%02d", hour),
                center,
                top + h - axisSize / 2 - minOf(5f, h * .07f),
                axisSize,
                muted,
            )
        }
    }
    return bitmap
}
