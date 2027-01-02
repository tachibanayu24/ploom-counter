package dev.tachibanayu24.ploom

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.*

@Composable
fun Meter(num: Int, limit: Int, subtitle: String, onLimit: () -> Unit) {
    val tint =
        when {
            limit == 0 -> accent
            num >= limit -> palette.error
            num * 5 >= limit * 4 -> warning
            else -> accent
        }
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.clearAndSetSemantics { contentDescription = "${num}本" },
        ) {
            Text(
                num.toString(),
                color = if (limit > 0 && num * 5 >= limit * 4) tint else palette.onSurface,
                fontSize =
                    when {
                        num < 100 -> 106.sp
                        num < 1000 -> 80.sp
                        else -> 58.sp
                    },
                letterSpacing = (-4).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text("本", Modifier.padding(start = 10.dp, top = 38.dp), color = dim, fontSize = 21.sp)
        }
        if (limit > 0) {
            val track = palette.outlineVariant
            Canvas(Modifier.widthIn(max = 268.dp).fillMaxWidth(.8f).height(8.dp)) {
                val slots = if (limit <= 30) limit else 1
                val gap = if (slots <= 20) 5.dp.toPx() else 3.dp.toPx()
                val width = (size.width - gap * (slots - 1)) / slots
                val fraction = (num.toFloat() / limit).coerceAtMost(1f)
                repeat(slots) { i ->
                    val start = i * (width + gap)
                    val fill = if (slots == 1) fraction else if (i < num) 1f else 0f
                    val radius = minOf(width / 2, size.height / 2)
                    fun segment(p: Float, color: androidx.compose.ui.graphics.Color) {
                        drawLine(
                            color,
                            Offset(start + radius, center.y),
                            Offset(start + maxOf(radius, width * p - radius), center.y),
                            2 * radius,
                            StrokeCap.Round,
                        )
                    }
                    segment(1f, track)
                    if (fill > 0) segment(fill, tint)
                }
            }
        }
        Row(
            Modifier.clip(CircleShape)
                .clickable(onClick = onLimit)
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Glyph.Flag, null, Modifier.size(16.dp), tint = if (limit == 0) dim else tint)
            Text(
                when {
                    limit == 0 -> "上限を設定"
                    num > limit -> "上限 $limit 本　${num-limit}本超過"
                    num == limit -> "上限 $limit 本に到達"
                    else -> "上限 $limit 本"
                },
                color = if (limit > 0 && num >= limit) tint else dim,
                fontSize = 14.sp,
            )
            Icon(Glyph.ChevronRight, null, Modifier.size(16.dp), tint = dim)
        }
        Text(subtitle, color = dim, fontSize = 14.sp)
    }
}

@Composable
fun WeekChart(
    today: LocalDate,
    day: LocalDate,
    totals: Map<LocalDate, Int>,
    pick: (LocalDate) -> Unit,
) {
    val days = week(today, day)
    val peak = days.maxOf { totals[it] ?: 0 }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        days.forEach { date ->
            val chosen = date == day
            val num = totals[date] ?: 0
            val color = if (chosen) accent else dim
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .selectable(chosen, onClick = { pick(date) })
                    .clearAndSetSemantics {
                        contentDescription = "${date.title()}、$num 本"
                        this.selected = chosen
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (num > 0) num.toString() else "–",
                    color = color,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Box(
                    Modifier.padding(vertical = 8.dp).height(52.dp).width(14.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(maxOf(3f, 52f * num / peak).dp)
                            .clip(CircleShape)
                            .background(
                                if (chosen) accent
                                else if (num == 0) palette.outlineVariant
                                else dim.copy(alpha = .55f)
                            )
                    )
                }
                Box(
                    Modifier.size(32.dp)
                        .clip(CircleShape)
                        .then(if (chosen) Modifier.background(accent) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        date.dayOfMonth.toString(),
                        fontSize = 14.sp,
                        color =
                            if (chosen) palette.onPrimary else if (date == today) accent else dim,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
