package dev.tachibanayu24.ploom

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.*
import org.json.*

@SuppressLint("MissingPermission")
@Composable
fun DeviceDialog(
    saved: List<Device>,
    entries: List<Event>,
    live: Map<String, DeviceStatus>?,
    focus: String?,
    enabled: Boolean,
    retry: () -> Unit,
    toggle: () -> Unit,
    close: () -> Unit,
    choose: (Device) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    val found = remember { mutableStateMapOf<String, String>() }
    val request =
        rememberLauncherForActivityResult(RequestMultiplePermissions()) {
            if (it.values.all { grant -> grant }) scanning = true
            else message = "検索には付近のデバイスの権限が必要です"
        }
    if (scanning) {
        LaunchedEffect(Unit) {
            val bt = ctx.getSystemService(BluetoothManager::class.java)?.adapter
            val scan = bt?.bluetoothLeScanner
            val callback =
                object : ScanCallback() {
                    override fun onScanResult(type: Int, r: ScanResult) {
                        val name = r.scanRecord?.deviceName ?: r.device.name ?: return
                        if (name.startsWith("Ploom", true)) found[r.device.address] = name
                    }

                    override fun onScanFailed(errorCode: Int) {
                        message = "検索エラー $errorCode"
                        scanning = false
                    }
                }
            try {
                if (scan == null) {
                    message = "Bluetoothをオンにしてください"
                    return@LaunchedEffect
                }
                message = "検索中…"
                bt.bondedDevices
                    .filter { it.name?.startsWith("Ploom", true) == true }
                    .forEach { found[it.address] = it.name }
                scan.startScan(callback)
                delay(15000)
                message = if (found.isEmpty()) "検出できませんでした" else "検索終了"
            } catch (_: SecurityException) {
                message = "Bluetooth権限を確認してください"
            } finally {
                runCatching { scan?.stopScan(callback) }
                scanning = false
            }
        }
    }
    Panel("デバイス", close) {
        if (saved.any { BluetoothAdapter.checkBluetoothAddress(it.id) })
            RecordingSwitch(enabled, toggle)
        if (enabled && live == null) Option(Glyph.Sync, "自動記録を再開", tap = retry)
        if (live != null && live.isEmpty())
            Text(
                "未接続の間は自動記録できません。Bluetoothと本体の状態を確認してください。",
                Modifier.padding(8.dp),
                color = warning,
                fontSize = 14.sp,
            )
        if (saved.isNotEmpty()) Rule()
        saved
            .sortedByDescending { it.id == focus }
            .forEach { d ->
                val count = entries.count { it.device == d.id && it.state == COUNTED }
                val rename = {
                    label = d.name
                    id = d.id
                    editing = true
                }
                if (BluetoothAdapter.checkBluetoothAddress(d.id))
                    DeviceCard(d, live?.get(d.id), count, d.id == focus, rename)
                else Option(Glyph.Edit, d.name, "手動記録  ·  $count 本", tap = rename)
            }
        Rule()
        val pending = found.filterKeys { addr -> saved.none { it.id == addr } }
        if (pending.size > 1) {
            Option(Glyph.Add, "まとめて登録", "${pending.size}台") {
                val batch =
                    pending.keys.sorted().mapIndexed { i, key ->
                        Device(key, "Ploom " + (saved.size + i + 1))
                    }
                scope.launch {
                    DatabaseFile.open(ctx).register(batch)
                    message = "登録しました"
                }
            }
        }
        pending.forEach { (addr, name) ->
            Option(Glyph.Bluetooth, name) {
                id = addr
                label = "Ploom " + (saved.size + 1)
                editing = true
            }
        }
        Primary(if (scanning) "検索中…" else "近くのPloomを検索", !scanning) {
            request.launch(arrayOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT))
        }
        if (!scanning && message.isNotEmpty())
            Text(message, Modifier.padding(8.dp), fontSize = 14.sp, color = dim)
        TextButton(
            {
                id = ""
                label = ""
                editing = true
            },
            Modifier.fillMaxWidth(),
        ) {
            Text("手動記録用の名前を追加")
        }
        if (
            saved.none { BluetoothAdapter.checkBluetoothAddress(it.id) } || live?.isEmpty() == true
        ) {
            Text(
                "自動記録にはMy Ploomでの初回ペアリングが必要です。",
                Modifier.padding(8.dp),
                fontSize = 14.sp,
                color = dim,
            )
            val intent = ctx.packageManager.getLaunchIntentForPackage("jp.myploom.app")
            if (intent != null) Option(Glyph.OpenInNew, "My Ploomを開く") { ctx.startActivity(intent) }
        }
    }
    if (editing)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("デバイス名") },
            text = {
                OutlinedTextField(
                    label,
                    { label = it.take(24) },
                    singleLine = true,
                    placeholder = { Text("自宅用") },
                )
            },
            confirmButton = {
                TextButton(
                    {
                        choose(Device(id.ifBlank { UUID.randomUUID().toString() }, label.trim()))
                        editing = false
                    },
                    enabled =
                        label.isNotBlank() && saved.none { it.id != id && it.name == label.trim() },
                ) {
                    Text("保存")
                }
            },
            dismissButton = { TextButton({ editing = false }) { Text("キャンセル") } },
        )
}

@Composable
fun Export(history: List<Event>, devices: List<Device>, finish: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    @Composable
    fun option(format: String, mime: String) {
        val launcher =
            rememberLauncherForActivityResult(CreateDocument(mime)) { uri ->
                if (uri != null)
                    scope.launch {
                        val ok =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                        val data =
                                            history.map { e ->
                                                listOf(
                                                    Instant.ofEpochMilli(e.time).toString(),
                                                    devices
                                                        .find { it.id == e.device }
                                                        ?.name
                                                        .orEmpty(),
                                                    when (e.state) {
                                                        COUNTED -> "counted"
                                                        EXCLUDED -> "excluded"
                                                        else -> "review"
                                                    },
                                                    e.seconds?.toString().orEmpty(),
                                                    e.draws?.size?.toString().orEmpty(),
                                                    e.puffTimes.orEmpty(),
                                                )
                                            }
                                        val fields =
                                            listOf(
                                                "timestamp",
                                                "device",
                                                "state",
                                                "duration_seconds",
                                                "puffs",
                                                "puff_offsets_seconds",
                                            )
                                        val text =
                                            if (format == "csv")
                                                (listOf(fields) + data).joinToString("\r\n") { row
                                                    ->
                                                    row.joinToString(",") { value ->
                                                        val safe =
                                                            if (
                                                                value.firstOrNull() in
                                                                    listOf('=', '+', '-', '@')
                                                            )
                                                                "'$value"
                                                            else value
                                                        "\"" + safe.replace("\"", "\"\"") + "\""
                                                    }
                                                }
                                            else
                                                JSONArray(
                                                        data.map {
                                                            JSONObject(fields.zip(it).toMap())
                                                        }
                                                    )
                                                    .toString(2)
                                        checkNotNull(ctx.contentResolver.openOutputStream(uri))
                                            .bufferedWriter()
                                            .use { it.write(text) }
                                    }
                                    .isSuccess
                            }
                        finish(if (ok) "記録を書き出しました" else "保存できませんでした")
                    }
            }
        TextButton({ launcher.launch("ploom-counter.$format") }) { Text(format.uppercase()) }
    }
    Row {
        option("csv", "text/csv")
        option("json", "application/json")
    }
}

// 不具合の調査用に、端末内の動作ログを1つのファイルに書き出します。
@Composable
fun ExportJournal(finish: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher =
        rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
            if (uri != null)
                scope.launch {
                    val ok =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    checkNotNull(ctx.contentResolver.openOutputStream(uri)).use {
                                        Journal.of(ctx).export(it)
                                    }
                                }
                                .isSuccess
                        }
                    finish(if (ok) "動作ログを書き出しました" else "保存できませんでした")
                }
        }
    Option(Glyph.FileDownload, "動作ログを書き出し", "7日分") { launcher.launch("ploom-counter-log.txt") }
}

@Composable
fun LogbookSettings(store: Store, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = context.destination()
    val pending by remember { store.waiting() }.collectAsState(0)
    var origin by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var detach by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    Panel("Logbook", close) {
        if (file.isFile) {
            Text(
                if (pending == 0) "同期済み" else "未送信 $pending 件",
                Modifier.padding(8.dp),
                color = if (pending == 0) accent else dim,
            )
            Option(Glyph.Sync, "今すぐ同期") {
                schedule(context)
                close()
            }
            Rule()
            Option(Glyph.RemoveCircleOutline, "連携を解除", tint = palette.error) { detach = true }
        } else {
            Text("連携すると、過去の記録を含む喫煙時刻と訂正を送信します。", Modifier.padding(8.dp), color = dim)
            OutlinedTextField(
                origin,
                { origin = it.trim().trimEnd('/') },
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                label = { Text("LogbookのURL") },
                placeholder = { Text("https://…") },
                singleLine = true,
            )
            OutlinedTextField(
                token,
                { token = it.trim() },
                Modifier.fillMaxWidth(),
                label = { Text("書き込み用トークン") },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            )
            Primary(
                "連携する",
                !saving && validOrigin(origin) && token.matches(Regex("[A-Za-z0-9._~-]{32,256}")),
            ) {
                saving = true
                scope.launch {
                    file.writeText(origin + "\n" + token)
                    store.resend()
                    schedule(context)
                    close()
                }
            }
        }
    }
    if (detach)
        AlertDialog(
            onDismissRequest = { detach = false },
            title = { Text("連携を解除しますか？") },
            text = { Text("Logbookに送信した記録は残ります。") },
            confirmButton = {
                TextButton({
                    file.delete()
                    val work = androidx.work.WorkManager.getInstance(context)
                    work.cancelUniqueWork("logbook")
                    work.cancelUniqueWork("logbook-retry")
                    close()
                }) {
                    Text("解除", color = palette.error)
                }
            },
            dismissButton = { TextButton({ detach = false }) { Text("キャンセル") } },
        )
}
