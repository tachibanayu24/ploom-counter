package dev.tachibanayu24.ploom

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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

private fun timestamp(seconds: Int) = "${seconds / 60}:${(seconds % 60).toString().padStart(2,'0')}"

@Composable
fun SessionSummary(event: Event) {
    val seconds = event.seconds
    val draws = event.draws
    if (seconds == null && !event.automatic) return
    val ink = accent
    val line = palette.outlineVariant
    Column(
        Modifier.fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surfaceContainer)
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                if (draws == null) "吸引 未取得" else "吸引 ${draws.size}回",
                fontWeight = FontWeight.Medium,
                color = if (draws == null) dim else palette.onSurface,
                fontSize = 18.sp,
            )
            if (seconds != null) Text("${seconds/60}分${seconds%60}秒", color = dim, fontSize = 15.sp)
        }
        if (!draws.isNullOrEmpty() && seconds != null && seconds > 0) {
            Spacer(Modifier.height(12.dp))
            Canvas(
                Modifier.fillMaxWidth().height(32.dp).semantics {
                    contentDescription = "吸引のタイミング、開始から" + draws.joinToString { "${it}秒" }
                }
            ) {
                drawLine(
                    line,
                    Offset(0f, center.y),
                    Offset(size.width, center.y),
                    2.dp.toPx(),
                    StrokeCap.Round,
                )
                val stroke = 3.dp.toPx()
                for (draw in draws) {
                    val x = (size.width - stroke) * draw / seconds + stroke / 2
                    drawLine(
                        ink,
                        Offset(x, stroke),
                        Offset(x, size.height - stroke),
                        stroke,
                        StrokeCap.Round,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("0:00", fontSize = 12.sp, color = dim)
                Text(timestamp(seconds), fontSize = 12.sp, color = dim)
            }
        }
    }
}
