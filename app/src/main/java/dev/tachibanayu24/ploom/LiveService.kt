package dev.tachibanayu24.ploom

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.*
import android.content.Intent
import android.os.*
import androidx.glance.appwidget.updateAll
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@SuppressLint("MissingPermission")
class LiveService : Service() {
    companion object {
        val status = MutableStateFlow<Map<String, DeviceStatus>?>(null)
        private val cccd = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val hardware = UUID.fromString("00002a27-0000-1000-8000-00805f9b34fb")
        private val software = UUID.fromString("00002a28-0000-1000-8000-00805f9b34fb")
        private val requests = UUID.fromString("53654011-a391-4a65-83fa-bc58084aca28")
        private val channel = UUID.fromString("53654012-a391-4a65-83fa-bc58084aca28")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val links = mutableMapOf<String, BluetoothGatt>()
    private val listening = mutableMapOf<String, DeviceStatus>()
    private lateinit var notification: Notification.Builder
    private val store by lazy { DatabaseFile.open(this) }
    private val journal by lazy { Journal.of(this) }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("live", "Ploom 接続", NotificationManager.IMPORTANCE_LOW)
        )
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        notification =
            Notification.Builder(this, "live")
                .setSmallIcon(dev.tachibanayu24.ploom.R.drawable.notification)
                .setContentTitle("Ploom Counter")
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
        refresh()
        journal.write("service started, build ${BuildConfig.COMMIT}")
        scope.launch {
            val bt = getSystemService(BluetoothManager::class.java)
            while (isActive) {
                try {
                    val known = store.devices().first().map { it.id }.toSet()
                    val adapter = bt.adapter
                    val candidates =
                        if (adapter?.isEnabled == true)
                            adapter.bondedDevices.filter {
                                it.address in known && it.name?.startsWith("Ploom", true) == true
                            }
                        else emptyList()
                    for (id in links.keys.toList()) if (candidates.none { it.address == id })
                        drop(id, "no longer bonded or Bluetooth is off")
                    for (d in candidates) {
                        if (d.address in links) continue
                        val link =
                            d.connectGatt(
                                this@LiveService,
                                true,
                                Listener(d.address),
                                BluetoothDevice.TRANSPORT_LE,
                            )
                        if (link != null) {
                            links[d.address] = link
                            journal.write("${d.address.takeLast(5)} waiting for connection")
                        }
                    }
                } catch (_: SecurityException) {
                    stopSelf()
                    return@launch
                }
                delay(15000)
            }
        }
    }

    private fun refresh() {
        if (!scope.isActive) return
        status.value = listening.toMap()
        val label = connectionLabel(listening)
        startForeground(7, notification.setContentText(label).build())
    }

    private fun drop(id: String, reason: String = "") {
        if (id in links) journal.write("${id.takeLast(5)} closed $reason")
        links.remove(id)?.close()
        listening.remove(id)
        refresh()
    }

    private inner class Listener(val id: String) : BluetoothGattCallback() {
        val session = LiveSession(id)
        val history = SessionHistory(id)
        private val frames = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
        private val syncing = Mutex()
        private var queued = false
        private var settled = false
        private var finish: Finish? = null
        private var firmware: String? = null
        private val operations = Mutex()
        private var completion: CompletableDeferred<Boolean>? = null

        private fun log(text: String) = journal.write("${id.takeLast(5)} $text")

        // GATTはデバイスごとに同時に1件だけ開始できます。ビジーなら同じ要求を再試行します。
        private suspend fun perform(
            g: BluetoothGatt,
            needed: () -> Boolean = { true },
            start: () -> Boolean,
        ): Boolean =
            operations.withLock {
                repeat(3) { attempt ->
                    if (links[id] !== g || !needed()) return false
                    val done = CompletableDeferred<Boolean>()
                    completion = done
                    val launched =
                        try {
                            start()
                        } catch (_: SecurityException) {
                            stopSelf()
                            return false
                        }
                    val result = if (launched) withTimeoutOrNull(10000) { done.await() } else false
                    completion = null
                    if (result == true) return true
                    if (result == null) {
                        if (links[id] === g) drop(id, "request timed out")
                        return false
                    }
                    if (attempt < 2) delay(500L shl attempt)
                }
                false
            }

        // 送るのは状態の再通知、最古の未消去履歴の読み出し、履歴の消去だけです。
        private suspend fun write(g: BluetoothGatt, opcode: Int): Boolean {
            require(opcode == STATUS || opcode == OLDEST || opcode == ERASE)
            val c =
                g.services.firstNotNullOfOrNull { it.getCharacteristic(requests) } ?: return false
            val data = byteArrayOf(2, opcode.toByte(), 0)
            log("send %02x".format(opcode))
            // ほかの操作を待つ間に加熱が始まったら送りません。
            return perform(g, ::resting) {
                if (Build.VERSION.SDK_INT >= 33)
                    g.writeCharacteristic(
                        c,
                        data,
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
                    ) == BluetoothStatusCodes.SUCCESS
                else {
                    @Suppress("DEPRECATION")
                    c.setValue(data) && g.writeCharacteristic(c)
                }
            }
        }

        private fun resting() = session.phase != Phase.WARMING && session.phase != Phase.ACTIVE

        // 状態を更新し、本体に残っている最古の履歴を読みます。
        private suspend fun sync(g: BluetoothGatt) {
            syncing.withLock {
                if (links[id] !== g) return
                HistorySync(
                        frames,
                        { write(g, it) },
                        { links[id] === g && resting() },
                        { history.timed },
                        { settled },
                        ::log,
                    )
                    .run()
            }
        }

        private fun show(g: BluetoothGatt, measurement: Long? = null) {
            val state =
                DeviceStatus(
                    session.phase,
                    session.battery,
                    session.health,
                    finish,
                    firmware,
                    session.since,
                )
            val old = listening[id]
            if (links[id] !== g) return
            if (old != state || measurement != null) saveInfo(id, state, measurement)
            if (old == state) return
            listening[id] = state
            refresh()
        }

        // 先に通知を購読して状態を要求し、完了後に機器情報を1項目ずつ読みます。
        private suspend fun readInfo(g: BluetoothGatt) {
            for (uuid in listOf(hardware, software)) {
                if (links[id] !== g) return
                val c = g.services.firstNotNullOfOrNull { it.getCharacteristic(uuid) } ?: continue
                perform(g) { g.readCharacteristic(c) }
            }
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            result: Int,
        ) {
            scope.launch {
                if (g === links[id] && c.uuid == requests)
                    completion?.complete(result == BluetoothGatt.GATT_SUCCESS)
            }
        }

        @Deprecated("Android 12")
        override fun onCharacteristicRead(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            result: Int,
        ) {
            onCharacteristicRead(g, c, c.value?.clone() ?: byteArrayOf(), result)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            data: ByteArray,
            result: Int,
        ) {
            scope.launch {
                if (g !== links[id]) return@launch
                if (result == BluetoothGatt.GATT_SUCCESS) {
                    val value = data.toString(Charsets.US_ASCII).trimEnd(0.toChar())
                    when (c.uuid) {
                        hardware -> finish = finishOf(value)
                        software -> firmware = firmwareOf(value)
                    }
                    show(g)
                }
                completion?.complete(result == BluetoothGatt.GATT_SUCCESS)
            }
        }

        override fun onConnectionStateChange(g: BluetoothGatt, result: Int, state: Int) {
            scope.launch {
                if (g !== links[id]) return@launch
                log("connection state $state status $result")
                if (
                    result != BluetoothGatt.GATT_SUCCESS ||
                        state != BluetoothProfile.STATE_CONNECTED ||
                        !g.discoverServices()
                ) {
                    drop(id, "disconnected")
                    return@launch
                }
                delay(15000)
                if (links[id] === g && id !in listening) drop(id, "setup did not finish")
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, result: Int) {
            scope.launch {
                if (g !== links[id]) return@launch
                val c = g.services.firstNotNullOfOrNull { it.getCharacteristic(channel) }
                val descriptor = c?.getDescriptor(cccd)
                if (
                    result != BluetoothGatt.GATT_SUCCESS ||
                        c == null ||
                        descriptor == null ||
                        !g.setCharacteristicNotification(c, true)
                ) {
                    drop(id, "service discovery failed, status $result")
                    return@launch
                }
                // 標準の通知購読を有効にします。
                val enable = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                val requested =
                    if (Build.VERSION.SDK_INT >= 33) {
                        g.writeDescriptor(descriptor, enable) == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        descriptor.setValue(enable) && g.writeDescriptor(descriptor)
                    }
                if (!requested) drop(id, "subscription was refused")
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, result: Int) {
            scope.launch {
                if (g !== links[id] || d.uuid != cccd) return@launch
                if (result == BluetoothGatt.GATT_SUCCESS) {
                    log("subscribed")
                    show(g)
                    // 接続中は定期的に状態と履歴を読み直します。
                    scope.launch {
                        while (links[id] === g) {
                            sync(g)
                            delay(600000)
                        }
                    }
                    readInfo(g)
                } else drop(id, "subscription failed, status $result")
            }
        }

        @Deprecated("Android 12")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            c.value?.let { changed(g, c, it.clone()) }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            data: ByteArray,
        ) {
            changed(g, c, data)
        }

        private fun changed(g: BluetoothGatt, c: BluetoothGattCharacteristic, data: ByteArray) {
            if (c.uuid != channel) return
            val time = System.currentTimeMillis()
            scope.launch {
                if (g !== links[id]) return@launch
                val type = data.getOrNull(1)?.toInt()?.and(255) ?: return@launch
                log(
                    "recv %02x len %d".format(type, data.size) +
                        if (type == 0x31 || type == 0x35) " " + data.drop(2).joinToString(" ")
                        else ""
                )
                val waiting =
                    type == 0x35 && data.size == 6 && (data[2].toInt() != 0 || data[3].toInt() != 0)
                val recovered = history.accept(data, time)
                val previous = session.measuredAt
                val event = session.accept(data, time)
                show(g, session.measuredAt?.takeIf { it != previous })
                // 消去した記録は読み直せないため、時計と履歴は内容もログに残します。
                if (type == 0x30 || type in 0x36..0x3a)
                    log("raw " + data.joinToString("") { "%02x".format(it) })
                if (type == 0x36) settled = false
                if (recovered != null) {
                    val since = settings().getLong("since", Long.MAX_VALUE)
                    log(
                        "record ${recovered.event.id.substringAfter(id)} at ${recovered.event.time}" +
                            " draws ${recovered.event.puffTimes}: ${store.recover(recovered, since)}"
                    )
                }
                if (type == 0x3a) {
                    history.discarded?.let { log("discarded: $it") }
                    settled = recovered != null || history.discarded != null
                }
                if (event != null)
                    log(
                        "session ${event.time} lasted ${event.seconds}s: " +
                            store.finishLive(event, time)
                    )
                // 保存を終えてから渡し、消去が保存より先に進まないようにします。
                frames.emit(data)
                // 終了の通知と件数の通知は続けて届くため、読み出しは1回にまとめます。
                if ((event != null || waiting) && !queued && !syncing.isLocked) {
                    queued = true
                    scope.launch {
                        delay(3000)
                        queued = false
                        sync(g)
                    }
                }
                // 本体履歴だけで本数が変わることもあるため、どちらの場合も表示と同期を更新します。
                if (event == null && recovered == null) return@launch
                schedule(applicationContext)
                Counter().updateAll(applicationContext)
                Square().updateAll(applicationContext)
            }
        }
    }

    override fun onDestroy() {
        journal.write("service stopped")
        scope.cancel()
        links.keys.toList().forEach(::drop)
        status.value = null
        super.onDestroy()
    }
}

fun connectionLabel(states: Map<String, DeviceStatus>?): String =
    when {
        states == null -> "手動記録"
        states.isEmpty() -> "未接続"
        states.values.any { it.phase == Phase.ACTIVE } -> "喫煙中"
        states.values.any { it.phase == Phase.WARMING } -> "予熱中"
        else -> "${states.size}台接続中"
    }
