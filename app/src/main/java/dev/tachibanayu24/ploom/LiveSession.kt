package dev.tachibanayu24.ploom

// 1台ごとに状態を保持します。中断や観測漏れのあるセッションは本人の確認まで計上しません。
class LiveSession(private val device: String) {
    private var preheat: Long? = null
    private var start: Long? = null
    private var last = 0
    private var increments = 0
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
        if (bytes.size == 3 && bytes[1].toInt() == -16 && start != null && value > last) {
            increments++
            last = value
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
                last = 0
                increments = 0
            }
            4 -> if (start == null) start = now
            0 -> {
                val t = start
                val warm = preheat
                start = null
                preheat = null
                if (t == null) return null
                val ok =
                    warm != null &&
                        t - warm in 0..90000 &&
                        now - t in 290000..310000 &&
                        increments >= 2
                val duration = ((now - t + 500) / 1000).takeIf { it in 1L..600L }?.toInt()
                return Event("live:$device:$t", device, t, if (ok) COUNTED else REVIEW, duration)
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
