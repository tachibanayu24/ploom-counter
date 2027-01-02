package dev.tachibanayu24.ploom

import android.bluetooth.BluetoothAdapter
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
internal fun HomeDevices(
    devices: List<Device>,
    live: Map<String, DeviceStatus>?,
    open: (String?) -> Unit,
) {
    val hardware = devices.filter { BluetoothAdapter.checkBluetoothAddress(it.id) }
    if (hardware.isEmpty()) {
        Box(Modifier.glass(RoundedCornerShape(24.dp))) {
            Option(Glyph.Bluetooth, "デバイスを登録") { open(null) }
        }
        return
    }
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(30.dp)).padding(5.dp)) {
        hardware.chunked(3).forEach { group ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.Top,
            ) {
                group.forEachIndexed { index, d ->
                    if (index > 0)
                        Box(
                            Modifier.width(.5.dp)
                                .fillMaxHeight(.68f)
                                .align(Alignment.CenterVertically)
                                .background(palette.onSurface.copy(.12f))
                        )
                    Box(Modifier.weight(1f)) { DeviceTile(d, live?.get(d.id)) { open(d.id) } }
                }
            }
        }
    }
}

@Composable
private fun DeviceTile(d: Device, status: DeviceStatus?, open: () -> Unit) {
    val ctx = LocalContext.current
    val saved = remember(d.id, status) { ctx.deviceInfo(d.id) }
    val level = status?.battery ?: saved.level
    val display = level?.let { "$it%" } ?: "—"
    val current = status?.battery != null
    val phase = status?.phase?.label ?: "未接続"
    val state =
        when {
            status == null -> if (level == null) "未接続" else "前回"
            !current && level != null -> "前回"
            status.phase == Phase.READY || status.heating -> null
            else -> phase
        }
    val color =
        when {
            !current -> dim
            level != null && level <= 20 -> warning
            else -> accent
        }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(25.dp))
            .clickable(onClickLabel = "デバイスの詳細", onClick = open)
            .clearAndSetSemantics {
                contentDescription =
                    listOfNotNull(
                            d.name,
                            phase,
                            if (level == null) "残量未取得"
                            else if (current) "電池残量 $display" else "前回の残量 $display",
                        )
                        .joinToString("、")
            }
            .padding(horizontal = 3.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Spacer(
                Modifier.size(6.dp)
                    .background(if (status == null) dim.copy(.45f) else accent, CircleShape)
            )
            Text(
                d.name,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp,
            )
        }
        Spacer(Modifier.height(5.dp))
        Box(contentAlignment = Alignment.Center) {
            if (status?.heating == true) Ripple(Modifier.matchParentSize())
            Portrait(status?.finish ?: saved.finish, 89.dp, 9f)
        }
        Spacer(Modifier.height(5.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (level != null) Battery(level, color)
            Text(
                display,
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
                color = if (current) palette.onSurface else dim,
            )
        }
        if (state != null) Text(state, color = if (current) accent else dim, fontSize = 12.sp)
    }
}

// 加熱中のデバイスから輪が広がります。
@Composable
private fun Ripple(modifier: Modifier) {
    val ink = accent
    val motion = rememberInfiniteTransition(label = "ripple")
    val progress by
        motion.animateFloat(
            0f,
            1f,
            infiniteRepeatable(tween(2400, easing = LinearEasing)),
            label = "ripple",
        )
    Canvas(modifier) {
        for (ring in 0..2) {
            val t = (progress + ring / 3f) % 1f
            drawCircle(
                ink.copy(alpha = .34f * (1f - t)),
                size.minDimension * (.28f + .5f * t),
                style = Stroke(1.5.dp.toPx()),
            )
        }
    }
}

@Composable
private fun Battery(level: Int, ink: Color) {
    val edge = dim
    Canvas(Modifier.size(22.dp, 12.dp)) {
        val u = 1.dp.toPx()
        val w = size.width - 3 * u
        val h = size.height - u
        drawRoundRect(
            edge,
            Offset(u / 2, u / 2),
            Size(w, h),
            CornerRadius(3 * u),
            style = Stroke(u),
        )
        drawLine(
            edge,
            Offset(size.width - u, 4.5f * u),
            Offset(size.width - u, 7.5f * u),
            1.6f * u,
            StrokeCap.Round,
        )
        if (level > 0)
            drawRoundRect(
                ink,
                Offset(2.2f * u, 2.2f * u),
                Size((w - 3.4f * u) * level / 100, h - 3.4f * u),
                CornerRadius(1.4f * u),
            )
    }
}
