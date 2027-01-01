package dev.tachibanayu24.ploom

import android.app.TimePickerDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.glance.appwidget.updateAll
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContent {
            val scheme =
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(this)
                else dynamicLightColorScheme(this)
            MaterialTheme(colorScheme = scheme) { Surface(Modifier.fillMaxSize()) { Dashboard() } }
        }
    }
}

@Composable
fun Dashboard() {
    val ctx = LocalContext.current
    val db = remember { DatabaseFile.open(ctx) }
    LaunchedEffect(Unit) { schedule(ctx) }
    val history by remember { db.history() }.collectAsState(emptyList())
    val devices by remember { db.devices() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(10000)
        }
    }
    val zone = now.zone
    var offset by remember { mutableIntStateOf(0) }
    val day = now.toLocalDate().minusDays(offset.toLong())
    val entries = history.filter { it.date(zone) == day }
    val num = count(entries, day, zone)
    var max by remember { mutableIntStateOf(ctx.limit()) }
    var selected by remember { mutableStateOf(ctx.settings().getString("device", "") ?: "") }
    var dialog by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Event?>(null) }
    var notice by remember { mutableStateOf("") }
    val live by LiveService.status.collectAsState()
    val requestLive =
        rememberLauncherForActivityResult(RequestPermission()) { granted ->
            if (granted)
                ctx.startForegroundService(android.content.Intent(ctx, LiveService::class.java))
            else notice = "接続には付近のデバイスの権限が必要です"
        }
    val colors = MaterialTheme.colorScheme
    fun update(block: suspend () -> Unit) {
        scope.launch {
            block()
            schedule(ctx)
            Counter().updateAll(ctx)
            Square().updateAll(ctx)
        }
    }
    fun select(id: String) {
        selected = id
        ctx.settings().edit().putString("device", id).apply()
    }
    fun record(t: ZonedDateTime) {
        if (t.toInstant() > Instant.now()) {
            notice = "未来の時刻は記録できません"
            return
        }
        val event = Event(UUID.randomUUID().toString(), selected, t.toInstant().toEpochMilli())
        update { db.add(listOf(event)) }
        notice = ""
    }
    Column(
        Modifier.safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .widthIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Ploom Counter",
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                modifier = Modifier.weight(1f),
            )
            TextButton({ dialog = "settings" }) { Text("設定") }
        }
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0xff153b35))
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ offset++ }) { Text("‹", fontSize = 26.sp, color = Color.White) }
                Text(
                    day.format(DateTimeFormatter.ofPattern("M月d日 (E)", java.util.Locale.JAPAN)),
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                TextButton({ offset-- }, enabled = offset > 0) {
                    Text(
                        "›",
                        fontSize = 26.sp,
                        color = Color.White.copy(if (offset > 0) 1f else .25f),
                    )
                }
            }
            val accent =
                if (max > 0 && num >= max) Color(0xffffa393)
                else if (max > 0 && num >= max * .8) Color(0xffffce91) else Color(0xffbef6cf)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    if (entries.isEmpty()) "–" else "$num",
                    fontSize = 76.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
                Text(
                    if (max > 0) " / $max 本" else " 本",
                    fontSize = 22.sp,
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
            }
            if (max > 0)
                LinearProgressIndicator(
                    progress = { (num.toFloat() / max).coerceAtMost(1f) },
                    color = accent,
                    trackColor = Color.White.copy(.17f),
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                )
            Spacer(Modifier.height(18.dp))
            Text(
                live?.let { "自動記録 β · 接続 $it 台" } ?: "手動記録のみ",
                color = Color.White.copy(.8f),
                fontSize = 13.sp,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ dialog = "devices" }, Modifier.weight(1f)) {
                Text(devices.find { it.id == selected }?.name ?: "デバイス", maxLines = 1)
            }
            Button(
                {
                    val n = ZonedDateTime.now()
                    if (offset == 0) record(n)
                    else
                        TimePickerDialog(
                                ctx,
                                { _, h, m -> record(day.atTime(h, m).atZone(zone)) },
                                n.hour,
                                n.minute,
                                true,
                            )
                            .show()
                },
                Modifier.weight(1f),
            ) {
                Text("＋ 1本")
            }
        }
        if (notice.isNotEmpty()) Text(notice, color = colors.error)
        Text("7日間", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        val totals = (6 downTo 0).map { count(history, day.minusDays(it.toLong()), zone) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            totals.forEachIndexed { i, total ->
                val date = day.minusDays(6L - i)
                Column(
                    Modifier.weight(1f).clickable { offset += 6 - i },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        if (history.any { it.date(zone) == date }) "$total" else "–",
                        fontSize = 13.sp,
                    )
                    Box(
                        Modifier.padding(vertical = 6.dp)
                            .height(56.dp)
                            .width(18.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceVariant)
                    ) {
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(total.toFloat() / maxOf(1, totals.max()))
                                .background(if (i == 6) colors.primary else colors.secondary)
                        )
                    }
                    Text("${date.dayOfMonth}", fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
            }
        }
        HorizontalDivider()
        Text("記録", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (entries.isEmpty()) Text("記録はありません", color = colors.onSurfaceVariant)
        entries.forEach { e ->
            Row(
                Modifier.fillMaxWidth().clickable { editing = e }.padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    Instant.ofEpochMilli(e.time)
                        .atZone(zone)
                        .format(DateTimeFormatter.ofPattern("HH:mm")),
                    fontSize = 18.sp,
                )
                Text(
                    devices.find { it.id == e.device }?.name ?: "手動",
                    Modifier.weight(1f).padding(start = 20.dp),
                )
                Text(
                    when (e.state) {
                        COUNTED -> "1 本"
                        REVIEW -> "要確認"
                        else -> "除外"
                    },
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.height(32.dp))
    }
    editing?.let { e ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("記録を編集") },
            text = {
                Column {
                    TextButton({
                        val t = Instant.ofEpochMilli(e.time).atZone(zone)
                        TimePickerDialog(
                                ctx,
                                { _, h, m ->
                                    val value =
                                        t.toLocalDate()
                                            .atTime(h, m)
                                            .atZone(zone)
                                            .toInstant()
                                            .toEpochMilli()
                                    if (value <= System.currentTimeMillis())
                                        update { db.change(e.copy(time = value)) }
                                    else notice = "未来の時刻は記録できません"
                                    editing = null
                                },
                                t.hour,
                                t.minute,
                                true,
                            )
                            .show()
                    }) {
                        Text("時刻を変更")
                    }
                    TextButton({
                        update {
                            db.change(e.copy(state = if (e.state == COUNTED) EXCLUDED else COUNTED))
                        }
                        editing = null
                    }) {
                        Text(if (e.state == COUNTED) "集計から除外" else "集計に含める")
                    }
                    TextButton({
                        update { db.delete(e) }
                        editing = null
                    }) {
                        Text("削除", color = colors.error)
                    }
                }
            },
            confirmButton = { TextButton({ editing = null }) { Text("閉じる") } },
        )
    }
    if (dialog == "settings") {
        var limit by remember { mutableStateOf(if (max == 0) "" else "$max") }
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("設定") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        limit,
                        { if (it.length <= 3 && it.all { c -> c in '0'..'9' }) limit = it },
                        label = { Text("1日の上限本数") },
                        placeholder = { Text("未設定") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Spacer(Modifier.height(20.dp))
                    TextButton({
                        dialog = ""
                        if (live != null)
                            ctx.stopService(android.content.Intent(ctx, LiveService::class.java))
                        else if (
                            devices.none {
                                android.bluetooth.BluetoothAdapter.checkBluetoothAddress(it.id)
                            }
                        )
                            dialog = "devices"
                        else requestLive.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
                    }) {
                        Text(if (live == null) "自動記録を開始（β）" else "自動記録を停止")
                    }
                    Text("My Ploom接続中のみ。途中終了や重複の疑いがある記録は要確認になります。", fontSize = 12.sp)
                    TextButton({ dialog = "logbook" }) { Text("Logbook連携") }
                    Export(history, devices) {
                        notice = it
                        dialog = ""
                    }
                }
            },
            confirmButton = {
                TextButton({
                    max = limit.toIntOrNull() ?: 0
                    ctx.settings().edit().putInt("limit", max).apply()
                    update {}
                    dialog = ""
                }) {
                    Text("保存")
                }
            },
            dismissButton = { TextButton({ dialog = "" }) { Text("キャンセル") } },
        )
    }
    if (dialog == "logbook") LogbookSettings(db) { dialog = "" }
    if (dialog == "devices")
        DeviceDialog(devices, entries, { dialog = "" }) { d ->
            scope.launch {
                db.save(d)
                select(d.id)
                dialog = ""
            }
        }
}
