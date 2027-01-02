package dev.tachibanayu24.ploom

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.io.IOException
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

@Composable
internal fun Portrait(finish: Finish?, height: Dp = 84.dp, tilt: Float = 0f) {
    val ctx = LocalContext.current
    val image by
        produceState<ImageBitmap?>(null, finish) {
            value = null
            if (finish != null)
                value =
                    withContext(Dispatchers.IO) {
                        try {
                            ctx.assets.open("aura/${finish.photo}.webp").use {
                                BitmapFactory.decodeStream(
                                        it,
                                        null,
                                        BitmapFactory.Options().apply { inSampleSize = 2 },
                                    )
                                    ?.asImageBitmap()
                            }
                        } catch (_: IOException) {
                            null
                        }
                    }
        }
    // 写真の余白をレイアウトから外し、本体の輪郭に沿って影を付けます。
    val contour = remember {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            moveTo(0f, h * .13f)
            cubicTo(0f, h * .04f, w * .02f, 0f, w * .40f, 0f)
            cubicTo(w * .70f, 0f, w, h * .038f, w, h * .115f)
            lineTo(w * .974f, h * .87f)
            cubicTo(w * .974f, h * .985f, w * .78f, h, w * .60f, h)
            cubicTo(w * .45f, h, w * .14f, h * .97f, w * .09f, h * .93f)
            cubicTo(w * .04f, h * .88f, 0f, h * .38f, 0f, h * .13f)
            close()
        }
    }
    Box(
        Modifier.size(height * .68f, height * 1.18f).drawBehind {
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0x23c5d5ff), Color.Transparent),
                    center,
                    size.height * .62f,
                ),
                radius = size.height * .62f,
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        val photo = image
        val body =
            Modifier.size(height * .267f, height)
                .graphicsLayer { rotationZ = tilt }
                .shadow(6.dp, contour, clip = true)
        if (photo != null) {
            Canvas(body) {
                val rect =
                    when (finish) {
                        Finish.WHITE -> Rect(169f, 67f, 244f, 344f)
                        Finish.BLUE -> Rect(164f, 68f, 236f, 333f)
                        else -> Rect(163f, 68f, 233f, 333f)
                    }
                val scale = photo.width / 400f
                drawImage(
                    photo,
                    srcOffset = IntOffset((rect.left * scale).toInt(), (rect.top * scale).toInt()),
                    srcSize = IntSize((rect.width * scale).toInt(), (rect.height * scale).toInt()),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                    filterQuality = FilterQuality.High,
                )
            }
        } else {
            val base = Color(finish?.rgb ?: 0xff818c8b)
            Canvas(body) {
                val w = size.width
                val h = size.height
                val radius = CornerRadius(w * .48f, w * .45f)
                drawRoundRect(
                    Brush.horizontalGradient(
                        listOf(
                            lerp(base, Color.Black, .35f),
                            base,
                            lerp(base, Color.White, .26f),
                            base,
                            lerp(base, Color.Black, .4f),
                        )
                    ),
                    cornerRadius = radius,
                )
                drawOval(
                    lerp(base, Color.Black, .45f),
                    Offset(.13f * w, 2f),
                    Size(.74f * w, .28f * w),
                )
                drawLine(
                    Color.White.copy(alpha = .8f),
                    Offset(w * .5f, h * .22f),
                    Offset(w * .5f, h * .32f),
                    1.dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
fun DeviceCard(
    device: Device,
    status: DeviceStatus?,
    count: Int,
    initiallyExpanded: Boolean,
    rename: () -> Unit,
) {
    val context = LocalContext.current
    val saved = remember(device.id, status) { context.deviceInfo(device.id) }
    val finish = status?.finish ?: saved.finish
    var expanded by rememberSaveable(device.id) { mutableStateOf(initiallyExpanded) }
    val level = status?.battery ?: saved.level
    val current = status?.battery != null
    val tone = if (!current) dim else if (level != null && level <= 20) warning else accent
    val dark = isSystemInDarkTheme()
    val surface = if (dark) palette.surfaceContainer else Color.White
    Column(
        Modifier.fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(surface)
            .clickable(onClickLabel = if (expanded) "詳細を閉じる" else "詳細を表示") { expanded = !expanded }
            .padding(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Portrait(finish)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        device.name,
                        Modifier.weight(1f, fill = false),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        Glyph.ExpandMore,
                        null,
                        Modifier.padding(start = 4.dp).size(17.dp).graphicsLayer {
                            rotationZ = if (expanded) 180f else 0f
                        },
                        tint = dim,
                    )
                }
                Text(finish?.label ?: "Ploom", fontSize = 13.sp, color = dim)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val connection = if (status != null) accent else dim
                    Spacer(Modifier.size(7.dp).background(connection, CircleShape))
                    Text(
                        status?.phase?.label ?: "未接続",
                        Modifier.padding(start = 6.dp),
                        fontSize = 13.sp,
                        color = connection,
                    )
                    Text("  ·  $count 本", color = dim, fontSize = 13.sp)
                }
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 4.dp)) {
                Text(
                    level?.let { "$it%" } ?: "—",
                    fontWeight = FontWeight.Medium,
                    color = if (current) palette.onSurface else dim,
                    fontSize = 23.sp,
                )
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier.width(54.dp)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(palette.outlineVariant)
                ) {
                    if (level != null)
                        Spacer(
                            Modifier.fillMaxHeight()
                                .fillMaxWidth(level / 100f)
                                .background(tone, CircleShape)
                        )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        current -> "電池残量"
                        level == null -> "未取得"
                        else -> "前回"
                    },
                    fontSize = 12.sp,
                    color = dim,
                )
            }
        }
        if (expanded) {
            Rule()
            @Composable
            fun detail(name: String, value: String) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(name, fontSize = 14.sp, color = dim)
                    Text(value, fontSize = 14.sp)
                }
            }
            if (!current && saved.measuredAt > 0)
                detail(
                    "残量の確認日時",
                    Instant.ofEpochMilli(saved.measuredAt)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("M/d HH:mm")),
                )
            (status?.health ?: saved.health)?.let { detail("バッテリーの健全度", "$it%") }
            (status?.firmware ?: saved.firmware)?.let { detail("ファームウェア", it) }
            detail("Bluetooth", device.id.takeLast(5))
            Option(Glyph.Edit, "名前を変更", tap = rename)
        }
    }
}
