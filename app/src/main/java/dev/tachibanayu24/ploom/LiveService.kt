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

@SuppressLint("MissingPermission")
class LiveService : Service() {
    companion object {
        val status = MutableStateFlow<Int?>(null)
        private val channel = UUID.fromString("53654012-a391-4a65-83fa-bc58084aca28")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val links = mutableMapOf<String, BluetoothGatt>()
    private val listening = mutableSetOf<String>()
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
        startForeground(
            7,
            Notification.Builder(this, "live")
                .setSmallIcon(dev.tachibanayu24.ploom.R.drawable.icon)
                .setContentTitle("Ploom Counter")
                .setContentText("My Ploomの接続を確認中です")
                .setContentIntent(open)
                .setOngoing(true)
                .build(),
        )
        status.value = 0
        scope.launch {
            val bt = getSystemService(BluetoothManager::class.java)
            while (isActive) {
                try {
                    val known = store.devices().first().map { it.id }.toSet()
                    val connected =
                        bt.getConnectedDevices(BluetoothProfile.GATT).filter {
                            it.address in known && it.name?.startsWith("Ploom", true) == true
                        }
                    for (id in links.keys.toList()) if (connected.none { it.address == id })
                        drop(id)
                    connected
                        .filter { it.address !in links }
                        .forEach { d ->
                            val link =
                                d.connectGatt(
                                    this@LiveService,
                                    false,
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

    private fun drop(id: String) {
        links.remove(id)?.close()
        listening.remove(id)
        status.value = listening.size
    }

    private inner class Listener(val id: String) : BluetoothGattCallback() {
        val session = LiveSession(id)

        override fun onConnectionStateChange(g: BluetoothGatt, result: Int, state: Int) {
            scope.launch {
                if (
                    g === links[id] &&
                        (state != BluetoothProfile.STATE_CONNECTED || !g.discoverServices())
                )
                    drop(id)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, result: Int) {
            scope.launch {
                if (g !== links[id]) return@launch
                val c = g.services.firstNotNullOfOrNull { it.getCharacteristic(channel) }
                if (c == null || !g.setCharacteristicNotification(c, true)) drop(id)
                else {
                    listening.add(id)
                    status.value = listening.size
                }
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
                val event = session.accept(data, time) ?: return@launch
                val overlap =
                    store.history().first().any {
                        it.state == COUNTED &&
                            (it.device == id || it.device.isBlank()) &&
                            it.time in event.time - 30000..time
                    }
                store.add(listOf(if (overlap) event.copy(state = REVIEW) else event))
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
