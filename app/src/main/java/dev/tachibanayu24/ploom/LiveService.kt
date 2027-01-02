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
                        drop(id)
                    for (d in candidates) {
                        if (d.address in links) continue
                        val link =
                            d.connectGatt(
                                this@LiveService,
                                true,
                                Listener(d.address),
                                BluetoothDevice.TRANSPORT_LE,
                            )
                        if (link != null) links[d.address] = link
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

    private fun drop(id: String) {
        links.remove(id)?.close()
        listening.remove(id)
        refresh()
    }

    private inner class Listener(val id: String) : BluetoothGattCallback() {
        val session = LiveSession(id)
        val history = SessionHistory(id)
        private var readPending = false
        private var seenHeader = false
        private var finish: Finish? = null
        private var firmware: String? = null
        private val operations = Mutex()
        private var completion: CompletableDeferred<Boolean>? = null

        // GATTはデバイスごとに同時に1件だけ開始できます。ビジーなら同じ要求を再試行します。
        private suspend fun perform(
            g: BluetoothGatt,
            needed: () -> Boolean = { true },
            start: () -> Boolean,
        ) {
            operations.withLock {
                repeat(3) { attempt ->
                    if (links[id] !== g || !needed()) return
                    val done = CompletableDeferred<Boolean>()
                    completion = done
                    val launched =
                        try {
                            start()
                        } catch (_: SecurityException) {
                            stopSelf()
                            return
                        }
                    val result = if (launched) withTimeoutOrNull(10000) { done.await() } else false
                    completion = null
                    if (result == true) return
                    if (result == null) {
                        if (links[id] === g) drop(id)
                        return
                    }
                    if (attempt < 2) delay(500L shl attempt)
                }
            }
        }

        // 許可するのは状態の再通知と最古の未取得履歴の読み出しだけです。
        private suspend fun request(g: BluetoothGatt, status: Boolean) {
            val c = g.services.firstNotNullOfOrNull { it.getCharacteristic(requests) } ?: return
            val data = byteArrayOf(2, (if (status) 0xe3 else 0xc1).toByte(), 0)
            perform(g, { status || (!seenHeader && session.phase == Phase.READY) }) {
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

        private fun requestOldest(g: BluetoothGatt) {
            if (readPending) return
            readPending = true
            seenHeader = false
            scope.launch {
                delay(5000)
                while (g === links[id] && !seenHeader && session.phase != Phase.READY) delay(2000)
                if (g === links[id] && !seenHeader) request(g, false)
                delay(15000)
                readPending = false
            }
        }

        private fun show(g: BluetoothGatt, measurement: Long? = null) {
            val state =
                DeviceStatus(session.phase, session.battery, session.health, finish, firmware)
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
                if (
                    result != BluetoothGatt.GATT_SUCCESS ||
                        state != BluetoothProfile.STATE_CONNECTED ||
                        !g.discoverServices()
                ) {
                    drop(id)
                    return@launch
                }
                delay(15000)
                if (links[id] === g && id !in listening) drop(id)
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
                    drop(id)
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
                if (!requested) drop(id)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, result: Int) {
            scope.launch {
                if (g !== links[id] || d.uuid != cccd) return@launch
                if (result == BluetoothGatt.GATT_SUCCESS) {
                    show(g)
                    request(g, true)
                    readInfo(g)
                } else drop(id)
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
                if (
                    data.size == 6 &&
                        data[1].toInt() == 0x35 &&
                        (data[2].toInt() != 0 || data[3].toInt() != 0)
                )
                    requestOldest(g)
                if (data.size == 20 && data[1].toInt() == 0x36) seenHeader = true
                val recovered = history.accept(data, time)
                val previous = session.measuredAt
                val event = session.accept(data, time)
                show(g, session.measuredAt?.takeIf { it != previous })
                if (recovered != null)
                    store.recover(recovered, settings().getLong("since", Long.MAX_VALUE))
                if (event == null) return@launch
                store.finishLive(event, time)
                schedule(applicationContext)
                Counter().updateAll(applicationContext)
                Square().updateAll(applicationContext)
            }
        }
    }

    override fun onDestroy() {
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
        states.values.any { it.phase == Phase.ACTIVE } -> "記録中"
        states.values.any { it.phase == Phase.WARMING } -> "予熱中"
        else -> "${states.size}台接続中"
    }
