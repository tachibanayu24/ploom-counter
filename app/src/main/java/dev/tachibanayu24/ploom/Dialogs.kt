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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.*
import org.json.*

@SuppressLint("MissingPermission")
@Composable
fun DeviceDialog(
    saved: List<Device>,
    entries: List<Event>,
    close: () -> Unit,
    choose: (Device) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("登録は記録の分類に使います。自動同期は未対応です。") }
    var label by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }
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
    AlertDialog(
        onDismissRequest = close,
        title = { Text("デバイス") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                saved.forEach { d ->
                    Row(Modifier.fillMaxWidth()) {
                        TextButton({ choose(d) }, Modifier.weight(1f)) {
                            Text(
                                d.name +
                                    (if (d.id.contains(":")) " · " + d.id.takeLast(5) else "") +
                                    "  " +
                                    entries.count { it.device == d.id && it.state == COUNTED } +
                                    "本"
                            )
                        }
                        TextButton({
                            label = d.name
                            id = d.id
                        }) {
                            Text("編集")
                        }
                    }
                }
                Text(message)
                TextButton(
                    { request.launch(arrayOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT)) },
                    enabled = !scanning,
                ) {
                    Text("近くのPloomを検索")
                }
                val pending = found.filterKeys { addr -> saved.none { it.id == addr } }
                if (pending.size > 1) {
                    TextButton({
                        val batch =
                            pending.keys.sorted().mapIndexed { index, key ->
                                Device(key, "Ploom " + (saved.size + index + 1))
                            }
                        scope.launch {
                            DatabaseFile.open(ctx).register(batch)
                            message = "登録しました。使うデバイスを選択してください"
                        }
                    }) {
                        Text("まとめて登録（${pending.size}台）")
                    }
                }
                pending.forEach { (addr, name) ->
                    TextButton({
                        id = addr
                        label = "Ploom " + (saved.size + 1)
                    }) {
                        Text(name)
                    }
                }
                if (id.isNotBlank())
                    Text("選択中　" + (found[id] ?: saved.find { it.id == id }?.name.orEmpty()))
                OutlinedTextField(
                    label,
                    { label = it.take(24) },
                    singleLine = true,
                    label = { Text("名前") },
                    placeholder = { Text("自宅用") },
                )
            }
        },
        confirmButton = {
            TextButton(
                { choose(Device(id.ifBlank { UUID.randomUUID().toString() }, label.trim())) },
                enabled =
                    label.isNotBlank() && saved.none { it.id != id && it.name == label.trim() },
            ) {
                Text("保存")
            }
        },
        dismissButton = { TextButton(close) { Text("閉じる") } },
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
                                                )
                                            }
                                        val fields = listOf("timestamp", "device", "state")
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
        TextButton({ launcher.launch("ploom-counter.$format") }) {
            Text(format.uppercase() + "で保存")
        }
    }
    Row {
        option("csv", "text/csv")
        option("json", "application/json")
    }
}

@Composable
fun LogbookSettings(store: Store, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = context.destination()
    val pending by remember { store.waiting() }.collectAsState(0)
    var origin by remember {
        mutableStateOf(if (file.exists()) file.useLines { it.firstOrNull().orEmpty() } else "")
    }
    var token by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Logbook") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (file.exists()) "未送信 $pending 件" else "連携すると過去の記録を含む喫煙時刻と訂正を送信します")
                OutlinedTextField(
                    origin,
                    { origin = it.trim().trimEnd('/') },
                    label = { Text("https://…") },
                    singleLine = true,
                )
                OutlinedTextField(
                    token,
                    { token = it.trim() },
                    label = { Text("書き込み用トークン") },
                    singleLine = true,
                    visualTransformation =
                        androidx.compose.ui.text.input.PasswordVisualTransformation(),
                )
                if (file.exists()) {
                    TextButton({
                        schedule(context)
                        close()
                    }) {
                        Text("今すぐ同期")
                    }
                    TextButton({
                        file.delete()
                        val work = androidx.work.WorkManager.getInstance(context)
                        work.cancelUniqueWork("logbook")
                        work.cancelUniqueWork("logbook-retry")
                        close()
                    }) {
                        Text("連携を解除")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                {
                    scope.launch {
                        file.writeText(origin + "\n" + token)
                        store.resend()
                        schedule(context)
                        close()
                    }
                },
                enabled = validOrigin(origin) && token.matches(Regex("[A-Za-z0-9._~-]{32,256}")),
            ) {
                Text("連携する")
            }
        },
        dismissButton = { TextButton(close) { Text("閉じる") } },
    )
}
