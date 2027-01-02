package dev.tachibanayu24.ploom

import android.graphics.*
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

private val muted = 0xffa7acbe.toInt()
private val mint = 0xff84f2c3.toInt()
private val heat =
    intArrayOf(
        0xff323743.toInt(),
        0xff387a70.toInt(),
        0xff52ac91.toInt(),
        0xff6cd9ad.toInt(),
        0xffa0ffcf.toInt(),
    )

internal fun drawHeatmap(
    day: WidgetDay,
    limit: Int,
    width: Float,
    height: Float,
    mark: Drawable,
): Bitmap {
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
    val medium = Typeface.create(Typeface.DEFAULT, 500, false)
    val n = day.total
    val ink =
        when {
            limit > 0 && n >= limit -> 0xffff998c.toInt()
            limit > 0 && n * 5 >= limit * 4 -> 0xffffc38c.toInt()
            else -> 0xfff0f2f6.toInt()
        }
    val left = minOf(11f, width * .06f)
    val right = width - left
    val h = minOf(height, 80f)
    val top = (height - h) / 2
    val y = top + minOf(15f, h * .25f)
    val axis = width >= 90f && h >= 39f
    val axisSize = minOf(10.5f, h * .2f, width / 11)
    val small = minOf(12f, h * .25f)
    fun text(
        s: String,
        x: Float,
        cy: Float,
        size: Float,
        color: Int,
        face: Typeface = Typeface.DEFAULT,
    ): Float {
        brush.color = color
        brush.typeface = face
        brush.textSize = size
        canvas.drawText(s, x, cy - (brush.ascent() + brush.descent()) / 2, brush)
        return x + brush.measureText(s)
    }

    var x = left
    if (width >= 106f && h >= 38f) {
        val size = minOf(20f, h * .42f)
        canvas.save()
        canvas.translate(left - 1.5f, y - size / 2)
        mark.setTint(mint)
        mark.setBounds(0, 0, size.roundToInt(), size.roundToInt())
        mark.draw(canvas)
        canvas.restore()
        x += size + 3f
    }
    val count = n.toString()
    val suffix = if (limit > 0) " / $limit 本" else " 本"
    val mainSize = minOf(16f, h * .36f)
    brush.typeface = medium
    brush.textSize = mainSize
    val valueWidth = brush.measureText(count)
    brush.typeface = Typeface.DEFAULT
    brush.textSize = small
    val fit = minOf(1f, (right - x) / (valueWidth + brush.measureText(suffix)))
    x = text(count, x, y, mainSize * fit, ink, medium)
    x = text(suffix, x, y, small * fit, 0xffc5c9d3.toInt())
    val stamp = day.last?.format(clockFormat)
    if (stamp != null) {
        brush.textSize = small
        val label = if (right - x >= brush.measureText("前回  $stamp") + 10f) "前回  $stamp" else stamp
        val start = right - brush.measureText(label)
        if (start - x >= 8f) text(label, start, y, small, muted)
    }

    val start = y + minOf(13f, h * .215f)
    val bottom = top + h - if (axis) axisSize + minOf(10f, h * .14f) else minOf(8f, h * .14f)
    val gap = minOf(2f, (right - left) / 98)
    val pitch = (right - left + gap) / 24
    val radius = minOf(2f, pitch * .23f)
    day.hours.forEachIndexed { hour, num ->
        val x0 = left + pitch * hour
        brush.color = heat[num.coerceAtMost(heat.lastIndex)]
        canvas.drawRoundRect(
            x0,
            start,
            x0 + pitch - gap,
            maxOf(start + 1f, bottom),
            radius,
            radius,
            brush,
        )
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
                hour.toString(),
                center,
                top + h - axisSize / 2 - minOf(5f, h * .07f),
                axisSize,
                muted,
            )
        }
    }
    return bitmap
}
