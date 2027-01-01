package dev.tachibanayu24.ploom

import java.time.Instant

// 本体の履歴に識別子と時刻がある場合だけ使います。
data class Session(
    val sourceId: String,
    val time: Instant,
    val heated: Boolean,
    val completed: Boolean?,
)

fun importBatch(device: String, epoch: String, sessions: List<Session>): List<Event> {
    require(device.isNotBlank() && epoch.isNotBlank())
    return sessions
        .map {
            require(it.sourceId.isNotBlank())
            val id = "ble:${device.length}:$device:${epoch.length}:$epoch:${it.sourceId}"
            Event(id, device, it.time.toEpochMilli(), classify(it.heated, it.completed))
        }
        .distinctBy { it.id }
}
