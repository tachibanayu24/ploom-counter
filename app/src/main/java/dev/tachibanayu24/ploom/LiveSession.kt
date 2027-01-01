package dev.tachibanayu24.ploom

// 1台ごとに状態を保持します。中断や観測漏れのあるセッションは本人の確認まで計上しません。
class LiveSession(private val device: String) {
    private var preheat: Long? = null
    private var start: Long? = null
    private var last = 0
    private var increments = 0

    fun accept(bytes: ByteArray, now: Long): Event? {
        if (bytes.size < 3 || bytes[0].toInt() != bytes.size - 1) return null
        val value = bytes[2].toInt() and 255
        if (bytes.size == 3 && bytes[1].toInt() == -16 && start != null && value > last) {
            increments++
            last = value
        }
        if (bytes.size != 5 || bytes[1].toInt() != 49) return null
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
                return Event("live:$device:$t", device, t, if (ok) COUNTED else REVIEW)
            }
        }
        return null
    }
}
