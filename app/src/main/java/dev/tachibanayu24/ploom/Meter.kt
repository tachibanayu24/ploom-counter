package dev.tachibanayu24.ploom

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.*

@Composable
fun Meter(
    today: LocalDate,
    day: LocalDate,
    totals: Map<LocalDate, Int>,
    limit: Int,
    subtitle: String,
    onLimit: () -> Unit,
    pick: (LocalDate) -> Unit,
) {
    val num = totals[day] ?: 0
    val tint =
        when {
            limit == 0 -> palette.onSurface
            num >= limit -> palette.error
            num * 5 >= limit * 4 -> warning
            else -> palette.onSurface
        }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 22.dp)) {
        val compact = maxWidth < 350.dp || LocalDensity.current.fontScale > 1.22f
        val count: @Composable () -> Unit = {
            Column(
                Modifier.clip(RoundedCornerShape(18.dp))
                    .clickable(onClickLabel = "1日の上限を設定", onClick = onLimit)
                    .padding(horizontal = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier =
                        Modifier.clearAndSetSemantics {
                            contentDescription =
                                if (limit == 0) "${num}本" else "${num}本、上限${limit}本"
                        },
                ) {
                    val font =
                        when {
                            num >= 1000 -> 45
                            num >= 100 -> 57
                            num >= 10 && limit > 0 -> 65
                            else -> 80
                        }
                    Text(
                        num.toString(),
                        color = tint,
                        fontSize = font.sp,
                        letterSpacing = (-3).sp,
                        fontWeight = FontWeight.Light,
                        lineHeight = font.sp,
                        maxLines = 1,
                    )
                    Text(
                        if (limit == 0) "本" else " / $limit 本",
                        Modifier.padding(start = 7.dp, bottom = (font * .16f).dp),
                        color = dim,
                        fontSize = if (limit == 0) 19.sp else 16.sp,
                        maxLines = 1,
                    )
                }
                if (subtitle.isNotBlank())
                    Text(
                        subtitle,
                        Modifier.padding(start = 3.dp),
                        color = dim,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
            }
        }
        if (compact) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                count()
                Spacer(Modifier.height(16.dp))
                WeekChart(today, day, totals, pick, true)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.weight(.39f)) { count() }
                Box(Modifier.weight(.61f)) { WeekChart(today, day, totals, pick, false) }
            }
        }
    }
}

@Composable
private fun WeekChart(
    today: LocalDate,
    day: LocalDate,
    totals: Map<LocalDate, Int>,
    pick: (LocalDate) -> Unit,
    compact: Boolean,
) {
    val days = week(today, day)
    val peak = days.maxOf { totals[it] ?: 0 }.coerceAtLeast(1)
    val height = if (compact) 34f else 54f
    Row(Modifier.fillMaxWidth()) {
        days.forEach { date ->
            val selected = date == day
            val num = totals[date] ?: 0
            val color = if (selected) accent else dim
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(17.dp))
                    .selectable(selected, onClick = { pick(date) })
                    .clearAndSetSemantics {
                        contentDescription = "${date.title()}、$num 本"
                        this.selected = selected
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (num == 0) "" else num.toString(),
                    color = color,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
                Box(
                    Modifier.padding(vertical = 7.dp).height(height.dp).width(10.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val base =
                        if (selected) accent else if (num == 0) dim.copy(.29f) else dim.copy(.62f)
                    Box(
                        Modifier.fillMaxWidth()
                            .height(maxOf(3f, height * num / peak).dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(base, base.copy(alpha = base.alpha * .82f))
                                )
                            )
                    )
                }
                Text(
                    date.dayOfMonth.toString(),
                    color = if (selected || date == today) accent else dim,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }
    }
}
