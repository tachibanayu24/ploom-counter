package dev.tachibanayu24.ploom

// 1台ごとに状態を保持します。加熱が始まった時点で1本を消費するため、途中で終わったセッションも数えます。
class LiveSession(private val device: String) {
    private var preheat: Long? = null
    private var start: Long? = null
    private var charging = false
    var battery: Int? = null
        private set

    var measuredAt: Long? = null
        private set

    var health: Int? = null
        private set

    // 加熱中だけ、その段階が始まった時刻を返します。
    val since: Long?
        get() = start ?: preheat

    val phase: Phase
        get() =
            when {
                start != null -> Phase.ACTIVE
                preheat != null -> Phase.WARMING
                charging -> Phase.CHARGING
                else -> Phase.READY
            }

    fun accept(bytes: ByteArray, now: Long): Event? {
        if (bytes.size < 3 || bytes[0].toInt() != bytes.size - 1) return null
        val value = bytes[2].toInt() and 255
        if (bytes.size == 3 && bytes[1].toInt() == 0x33 && value <= 100) {
            health = value
            return null
        }
        if (
            (bytes.size == 4 && bytes[1].toInt() == 0x3c ||
                charging && bytes.size == 7 && bytes[1].toInt() == 0x34 && bytes[3].toInt() == 6) &&
                value <= 100
        ) {
            battery = value
            measuredAt = now
            return null
        }
        if (bytes.size != 5 || bytes[1].toInt() != 49) return null
        if (bytes[3].toInt() == 1) {
            charging = value == 8
            return null
        }
        when (value) {
            2 -> {
                preheat = now
                start = null
            }
            4 -> if (start == null) start = now
            0 -> {
                val t = start
                start = null
                preheat = null
                if (t == null) return null
                val duration = ((now - t + 500) / 1000).takeIf { it in 1L..600L }?.toInt()
                return Event("live:$device:$t", device, t, COUNTED, duration)
            }
        }
        return null
    }
}

enum class Phase(val label: String) {
    READY("接続中"),
    WARMING("予熱中"),
    ACTIVE("喫煙中"),
    CHARGING("充電中"),
}

// 同じ1本を二重に数える疑いがある、時間の重なる数えた記録があるかを返します。
// 手動の記録は時刻がセッション中のどこにもなりうるため、前後30秒の余裕を見ます。
fun duplicated(event: Event, near: List<Event>): Boolean {
    val end = event.time + (event.seconds ?: 0) * 1000L
    return near.any {
        val grace = if (it.automatic) 0 else 30000
        it.id != event.id &&
            it.state == COUNTED &&
            (!it.automatic || it.device == event.device) &&
            it.time < end + grace &&
            it.time + (it.seconds ?: 0) * 1000L > event.time - grace
    }
}

fun overlaps(event: Event, end: Long, history: List<Event>) =
    history.any {
        val manual = !it.automatic
        it.state == COUNTED &&
            (manual || it.device == event.device) &&
            it.time in event.time - 30000..end
    }

data class DeviceStatus(
    val phase: Phase,
    val battery: Int?,
    val health: Int? = null,
    val finish: Finish? = null,
    val firmware: String? = null,
    val since: Long? = null,
) {
    val heating
        get() = phase == Phase.WARMING || phase == Phase.ACTIVE
}
