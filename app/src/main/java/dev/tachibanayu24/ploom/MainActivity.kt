package dev.tachibanayu24.ploom

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.glance.appwidget.updateAll
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContent { CounterTheme { Surface(Modifier.fillMaxSize()) { Dashboard() } } }
    }
}

private enum class Page {
    SETTINGS,
    DEVICES,
    BOOK,
    LIMIT,
    ADD,
    EDIT,
}

@Composable
fun Dashboard() {
    val ctx = LocalContext.current
    val db = remember { DatabaseFile.open(ctx) }
    val history by remember { db.history() }.collectAsState(emptyList())
    val devices by remember { db.devices() }.collectAsState(emptyList())
    val pending by remember { db.waiting() }.collectAsState(0)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    val live by LiveService.status.collectAsState()
    LaunchedEffect(Unit) {
        schedule(ctx)
        if (live == null) ctx.resumeRecording()
        while (true) {
            now = ZonedDateTime.now()
            delay(10000)
        }
    }
    val zone = now.zone
    val today = now.toLocalDate()
    var past by rememberSaveable { mutableStateOf<Long?>(null) }
    val day = past?.let { LocalDate.ofEpochDay(it) }?.coerceAtMost(today) ?: today
    val entriesByDay = remember(history, zone) { history.groupBy { it.date(zone) } }
    val entries = entriesByDay[day].orEmpty()
    val totals =
        remember(entriesByDay) {
            entriesByDay.mapValues { (_, list) -> list.count { it.state == COUNTED } }
        }
    val last =
        remember(history) {
            history.firstOrNull { it.state == COUNTED }?.let { Instant.ofEpochMilli(it.time) }
        }
    val span = entries.filter { it.state == COUNTED }
    val subtitle =
        when {
            day == today && last != null && last <= now.toInstant() ->
                "前回から ${elapsed(Duration.between(last,now.toInstant()))}"
            span.isEmpty() -> ""
            span.size == 1 ->
                Instant.ofEpochMilli(span.first().time).atZone(zone).format(clockFormat)
            else ->
                listOf(span.last(), span.first()).joinToString(" – ") {
                    Instant.ofEpochMilli(it.time).atZone(zone).format(clockFormat)
                }
        }
    var limit by remember { mutableIntStateOf(ctx.limit()) }
    var selected by remember { mutableStateOf(ctx.settings().getString("device", "").orEmpty()) }
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftTime by rememberSaveable { mutableLongStateOf(0L) }
    val close = { page = null }
    fun pick(date: LocalDate) {
        past = date.takeIf { it < today }?.toEpochDay()
    }
    fun message(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }
    fun select(id: String) {
        selected = id
        ctx.settings().edit().putString("device", id).apply()
    }
    fun update(block: suspend () -> Unit) {
        page = null
        scope.launch {
            block()
            schedule(ctx)
            Counter().updateAll(ctx)
            Square().updateAll(ctx)
        }
    }
    val requestLive =
        rememberLauncherForActivityResult(RequestPermission()) { granted ->
            if (granted) {
                ctx.settings()
                    .edit()
                    .putBoolean("recording", true)
                    .putLong("since", System.currentTimeMillis())
                    .apply()
                ctx.resumeRecording()
            } else {
                page = null
                message("自動記録には「付近のデバイス」の権限が必要です")
            }
        }
    val toggle: () -> Unit = {
        when {
            live != null -> {
                ctx.settings().edit().putBoolean("recording", false).apply()
                ctx.stopService(Intent(ctx, LiveService::class.java))
            }
            devices.none { android.bluetooth.BluetoothAdapter.checkBluetoothAddress(it.id) } ->
                page = Page.DEVICES
            else -> requestLive.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
    val dark = isSystemInDarkTheme()
    val calendar = {
        DatePickerDialog(
                ctx,
                if (dark) android.R.style.Theme_Material_Dialog_Alert
                else android.R.style.Theme_Material_Light_Dialog_Alert,
                { _, y, m, d -> pick(LocalDate.of(y, m + 1, d)) },
                day.year,
                day.monthValue - 1,
                day.dayOfMonth,
            )
            .apply { datePicker.maxDate = System.currentTimeMillis() }
            .show()
    }

    BoxWithConstraints(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val split = maxWidth >= 680.dp
        val gutter = if (maxWidth < 380.dp) 16.dp else 24.dp
        val summary: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val tone =
                        when {
                            live == null -> dim
                            live.isNullOrEmpty() -> warning
                            else -> accent
                        }
                    Row(
                        Modifier.clip(CircleShape)
                            .clickable { page = Page.DEVICES }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            when {
                                live == null -> Glyph.Edit
                                live.isNullOrEmpty() -> Glyph.BluetoothSearching
                                else -> Glyph.BluetoothConnected
                            },
                            null,
                            Modifier.size(20.dp),
                            tint = tone,
                        )
                        Text(
                            connectionLabel(live),
                            fontSize = 14.sp,
                            color = tone,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(Glyph.ExpandMore, null, Modifier.size(16.dp), tint = tone)
                    }
                    if (day != today) TextButton({ pick(today) }) { Text("今日") }
                    Action(Glyph.Settings, "設定") { page = Page.SETTINGS }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Action(Glyph.ChevronLeft, "前日") { pick(day.minusDays(1)) }
                    TextButton(
                        calendar,
                        colors = ButtonDefaults.textButtonColors(contentColor = palette.onSurface),
                    ) {
                        Text(
                            if (day.year == today.year) day.title()
                            else "${day.year}年${day.title()}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                        )
                    }
                    Action(Glyph.ChevronRight, "翌日", day < today) { pick(day.plusDays(1)) }
                }
                Meter(totals[day] ?: 0, limit, subtitle) { page = Page.LIMIT }
                Spacer(Modifier.height(12.dp))
                WeekChart(today, day, totals, ::pick)
            }
        }
        val list: @Composable () -> Unit = {
            Records(
                entries,
                devices,
                zone,
                add = {
                    val t = ZonedDateTime.now()
                    draftTime = day.atTime(t.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                    page = Page.ADD
                },
                edit = {
                    editingId = it.id
                    page = Page.EDIT
                },
            )
        }
        if (split) {
            Row(
                Modifier.widthIn(max = 1120.dp).fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(gutter)) {
                    summary()
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(gutter)) {
                    list()
                }
            }
        } else {
            Column(
                Modifier.widthIn(max = 540.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = gutter)
                    .padding(top = 6.dp, bottom = 24.dp)
            ) {
                summary()
                Rule()
                list()
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    when (page) {
        Page.SETTINGS ->
            Panel("設定", close) {
                RecordingSwitch(live != null, toggle)
                Option(Glyph.Bluetooth, "デバイス", "${devices.size}台") { page = Page.DEVICES }
                Option(Glyph.Flag, "1日の上限", if (limit == 0) "未設定" else "$limit 本") {
                    page = Page.LIMIT
                }
                Rule()
                Option(
                    Glyph.Sync,
                    "Logbook",
                    when {
                        !ctx.destination().isFile -> "未連携"
                        pending > 0 -> "未送信 $pending 件"
                        else -> "同期済み"
                    },
                ) {
                    page = Page.BOOK
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Glyph.FileDownload, null, Modifier.size(22.dp))
                    Text("書き出し", Modifier.weight(1f).padding(start = 14.dp))
                    Export(history, devices) {
                        page = null
                        message(it)
                    }
                }
            }
        Page.LIMIT ->
            LimitPanel(limit, close) { value ->
                limit = value
                ctx.settings().edit().putInt("limit", value).apply()
                update {}
            }
        Page.BOOK -> LogbookSettings(db, close)
        Page.DEVICES ->
            DeviceDialog(devices, entries, live, toggle, close) { d ->
                scope.launch {
                    db.save(d)
                    select(d.id)
                }
            }
        Page.ADD ->
            AddPanel(
                Instant.ofEpochMilli(draftTime).atZone(zone),
                selected,
                devices,
                entriesByDay,
                close,
            ) { device, time ->
                select(device)
                val event = Event(UUID.randomUUID().toString(), device, time)
                update { db.add(listOf(event)) }
            }
        Page.EDIT ->
            history
                .find { it.id == editingId }
                ?.let { event ->
                    EditPanel(
                        event,
                        devices,
                        zone,
                        close,
                        remove = { update { db.delete(event) } },
                        change = { value -> update { db.change(value) } },
                    )
                }
        null -> Unit
    }
}

@Composable
private fun Records(
    entries: List<Event>,
    devices: List<Device>,
    zone: ZoneId,
    add: () -> Unit,
    edit: (Event) -> Unit,
) {
    val review = entries.count { it.state == REVIEW }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("記録", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (review > 0)
            Text(
                "要確認 $review 件",
                Modifier.padding(start = 12.dp),
                color = warning,
                fontSize = 13.sp,
            )
        Spacer(Modifier.weight(1f))
        FilledIconButton(add, Modifier.size(48.dp), shape = CircleShape) {
            Icon(Glyph.Add, "記録を追加", Modifier.size(26.dp))
        }
    }
    if (entries.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().padding(vertical = 42.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("記録はありません", color = dim, fontSize = 15.sp)
        }
    }
    entries.forEachIndexed { index, e ->
        val t = Instant.ofEpochMilli(e.time).atZone(zone)
        val excluded = e.state == EXCLUDED
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { edit(e) }
                .heightIn(min = 58.dp)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                t.format(clockFormat),
                fontSize = 22.sp,
                fontWeight = FontWeight.Medium,
                color = if (excluded) dim else palette.onSurface,
            )
            Text(
                devices.find { it.id == e.device }?.name ?: "手動",
                Modifier.weight(1f),
                color = dim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 15.sp,
            )
            when (e.state) {
                REVIEW -> Text("要確認", color = warning, fontSize = 14.sp)
                EXCLUDED -> Text("除外", color = dim, fontSize = 14.sp)
                else -> {
                    e.draws?.let { Text("吸引 ${it.size}回", color = accent, fontSize = 14.sp) }
                    val automatic = e.automatic
                    Icon(
                        if (automatic) Glyph.Bluetooth else Glyph.Edit,
                        if (automatic) "自動記録" else "手動記録",
                        Modifier.size(17.dp),
                        tint = dim,
                    )
                }
            }
            Icon(Glyph.ChevronRight, null, Modifier.size(18.dp), tint = dim)
        }
        if (index != entries.lastIndex) HorizontalDivider(color = palette.outlineVariant)
    }
}
