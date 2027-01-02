package dev.tachibanayu24.ploom

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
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
    val journal = remember { Journal.of(ctx) }
    val history by remember { db.history() }.collectAsState(emptyList())
    val devices by remember { db.devices() }.collectAsState(emptyList())
    val pending by remember { db.waiting() }.collectAsState(0)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    val live by LiveService.status.collectAsState()
    var enabled by remember { mutableStateOf(ctx.settings().getBoolean("recording", false)) }
    LaunchedEffect(Unit) {
        // 判断を保留していた以前の記録を、一度だけ本数に含め直します。
        if (!ctx.settings().getBoolean("recounted", false)) {
            db.countUncertain()
            ctx.settings().edit().putBoolean("recounted", true).apply()
            Counter().updateAll(ctx)
            Square().updateAll(ctx)
        }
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
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    val close = {
        focus = null
        page = null
    }
    fun devicesPage(id: String?) {
        focus = id
        page = Page.DEVICES
    }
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
                if (!enabled) {
                    ctx.settings()
                        .edit()
                        .putBoolean("recording", true)
                        .putLong("since", System.currentTimeMillis())
                        .apply()
                    enabled = true
                }
                ctx.resumeRecording()
            } else {
                page = null
                message("自動記録には「付近のデバイス」の権限が必要です")
            }
        }
    val toggle: () -> Unit = {
        when {
            enabled -> {
                enabled = false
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

    val active = live?.values?.any { it.phase == Phase.ACTIVE || it.phase == Phase.WARMING } == true
    BoxWithConstraints(
        Modifier.fillMaxSize().backdrop(active).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val split = maxWidth >= 680.dp
        val gutter = if (maxWidth < 380.dp || split) 16.dp else 22.dp
        val add = {
            val t = ZonedDateTime.now()
            draftTime = day.atTime(t.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
            page = Page.ADD
        }
        val summary: @Composable () -> Unit = {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { calendar() }
                            .heightIn(min = 48.dp)
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (day.year == today.year) day.title()
                            else "${day.year}年${day.title()}",
                            Modifier.weight(1f, fill = false),
                            fontSize = if (day.year == today.year) 23.sp else 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Icon(
                            Glyph.ExpandMore,
                            null,
                            Modifier.padding(start = 5.dp).size(17.dp),
                            tint = dim,
                        )
                    }
                    Action(Glyph.ChevronLeft, "前日") { pick(day.minusDays(1)) }
                    Action(Glyph.ChevronRight, "翌日", day < today) { pick(day.plusDays(1)) }
                    Action(Glyph.Settings, "設定") { page = Page.SETTINGS }
                }
                Meter(today, day, totals, limit, subtitle, { page = Page.LIMIT }, ::pick)
                HomeDevices(devices, live, ::devicesPage)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.clip(CircleShape)
                            .clickable { devicesPage(null) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val tone = if (enabled && live.isNullOrEmpty()) warning else dim
                        Icon(
                            if (live?.isNotEmpty() == true) Glyph.BluetoothConnected
                            else Glyph.Bluetooth,
                            null,
                            Modifier.size(16.dp),
                            tint = tone,
                        )
                        Text(
                            if (enabled && live == null) "自動記録 停止中" else connectionLabel(live),
                            fontSize = 13.sp,
                            color = tone,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (day != today) TextButton({ pick(today) }) { Text("今日") }
                    else
                        Row(
                            Modifier.clip(CircleShape)
                                .clickable { page = Page.LIMIT }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Glyph.Flag, null, Modifier.size(15.dp), tint = dim)
                            Text(
                                when {
                                    limit == 0 -> "上限を設定"
                                    span.size == limit -> "上限に到達"
                                    span.size > limit -> "${span.size-limit}本超過"
                                    else -> "上限 $limit 本"
                                },
                                fontSize = 13.sp,
                                color = if (limit > 0 && span.size >= limit) palette.error else dim,
                            )
                        }
                }
            }
        }
        val list: @Composable () -> Unit = {
            Records(entries, devices, zone, day, live) {
                editingId = it.id
                page = Page.EDIT
            }
        }
        @Composable
        fun historyPane(modifier: Modifier, withSummary: Boolean) {
            Box(modifier) {
                Column(
                    Modifier.fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val start = (size.height - 111.dp.toPx()).coerceAtLeast(0f)
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(Color.Black, Color.Black.copy(.24f), Color.Transparent),
                                    startY = start,
                                    endY = size.height,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = gutter)
                        .padding(top = 12.dp, bottom = 120.dp)
                ) {
                    if (withSummary) summary()
                    list()
                }
                AddButton(Modifier.align(Alignment.BottomCenter), add)
            }
        }
        if (split) {
            Row(Modifier.widthIn(max = 1120.dp).fillMaxSize()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(gutter)) {
                    summary()
                }
                Box(Modifier.width(.5.dp).fillMaxHeight().background(palette.onSurface.copy(.1f)))
                historyPane(Modifier.weight(1f), false)
            }
        } else {
            historyPane(Modifier.widthIn(max = 560.dp).fillMaxSize(), true)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    when (page) {
        Page.SETTINGS ->
            Panel("設定", close) {
                RecordingSwitch(enabled, toggle)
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
                ExportJournal {
                    page = null
                    message(it)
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
            DeviceDialog(
                devices,
                entries,
                live,
                focus,
                enabled,
                { requestLive.launch(android.Manifest.permission.BLUETOOTH_CONNECT) },
                toggle,
                close,
            ) { d ->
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
                journal.write("manual entry added at $time")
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
                        remove = {
                            journal.write("entry ${event.time} deleted")
                            update { db.delete(event) }
                        },
                        change = { value ->
                            journal.write(
                                "entry ${event.time} changed to time ${value.time} state ${value.state}"
                            )
                            update { db.change(value) }
                        },
                    )
                }
        null -> Unit
    }
}

@Composable
private fun AddButton(modifier: Modifier, add: () -> Unit) {
    Box(
        modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(74.dp)
                .glass(CircleShape)
                .clickable(onClick = add)
                .padding(8.dp)
                .background(accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Glyph.Add, "記録を追加", Modifier.size(31.dp), tint = palette.onPrimary)
        }
    }
}

@Composable
private fun Records(
    entries: List<Event>,
    devices: List<Device>,
    zone: ZoneId,
    day: LocalDate,
    live: Map<String, DeviceStatus>?,
    edit: (Event) -> Unit,
) {
    // 終了後の記録と同じく、開始した日の一覧に表示します。
    val heating =
        live.orEmpty().filterValues { status ->
            status.heating &&
                status.since?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } == day
        }
    val review = entries.count { it.state == REVIEW }
    Row(
        Modifier.fillMaxWidth().padding(start = 5.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("記録", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        if (review > 0)
            Text(
                "要確認 $review 件",
                Modifier.padding(start = 12.dp),
                color = warning,
                fontSize = 14.sp,
            )
    }
    heating.forEach { (id, status) ->
        LiveRow(status, devices.firstOrNull { it.id == id }?.name ?: "Ploom", zone)
    }
    if (entries.isEmpty() && heating.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().padding(vertical = 42.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("記録はありません", color = dim, fontSize = 15.sp)
        }
    }
    entries.forEach { e ->
        val t = Instant.ofEpochMilli(e.time).atZone(zone)
        val excluded = e.state == EXCLUDED
        val draws = e.draws
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { edit(e) }
                .heightIn(min = 53.dp)
                .padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            Text(
                t.format(clockFormat),
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                color = if (excluded) dim else palette.onSurface,
            )
            Text(
                devices.firstOrNull { it.id == e.device }?.name ?: "手動",
                Modifier.weight(1f),
                color = dim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 15.sp,
            )
            when (e.state) {
                REVIEW -> Text("要確認", color = warning, fontSize = 14.sp)
                EXCLUDED -> Text("除外", color = dim, fontSize = 14.sp)
                else ->
                    when {
                        draws != null -> {
                            if (
                                LocalDensity.current.fontScale <= 1.15f &&
                                    e.seconds != null &&
                                    e.seconds > 0
                            )
                                PuffChart(
                                    draws,
                                    e.seconds,
                                    Modifier.width(65.dp).height(18.dp),
                                    compact = true,
                                )
                            Text("吸引 ${draws.size}回", color = dim, fontSize = 14.sp)
                        }
                        !e.automatic -> Icon(Glyph.Edit, "手動記録", Modifier.size(18.dp), tint = dim)
                        e.seconds != null ->
                            Text("${e.seconds/60}分${e.seconds%60}秒", color = dim, fontSize = 14.sp)
                        else -> Icon(Glyph.Bluetooth, "自動記録", Modifier.size(18.dp), tint = dim)
                    }
            }
        }
    }
}

// 加熱中のセッションです。終了すると通常の記録の行に置き換わります。
@Composable
private fun LiveRow(status: DeviceStatus, name: String, zone: ZoneId) {
    val since = status.since ?: return
    val elapsed by
        produceState(0L, since) {
            while (true) {
                value = ((System.currentTimeMillis() - since) / 1000).coerceAtLeast(0)
                delay(1000)
            }
        }
    val pulse by
        rememberInfiniteTransition(label = "live")
            .animateFloat(
                1f,
                .25f,
                infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "live",
            )
    val started = Instant.ofEpochMilli(since).atZone(zone).format(clockFormat)
    val label =
        if (status.phase == Phase.WARMING) status.phase.label
        else "${status.phase.label} ${elapsed / 60}:${(elapsed % 60).toString().padStart(2, '0')}"
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 53.dp)
            .padding(horizontal = 6.dp, vertical = 7.dp)
            .clearAndSetSemantics { contentDescription = "$started、$name、$label" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Text(
            started,
            fontSize = 19.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            name,
            Modifier.weight(1f),
            color = dim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 15.sp,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Spacer(Modifier.size(7.dp).background(accent.copy(alpha = pulse), CircleShape))
            Text(label, color = accent, fontSize = 14.sp)
        }
    }
}
