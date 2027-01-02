package dev.tachibanayu24.ploom

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class Recovered(val event: Event) {
    val duration
        get() = requireNotNull(event.seconds) * 1000L

    val puffs
        get() = requireNotNull(event.draws).size

    // 開始時刻とデバイスが一意に一致した場合だけ吸引時刻を補います。
    fun target(near: List<Event>): Event? =
        near.find { it.id == event.id }
            ?: near.singleOrNull {
                it.device == event.device &&
                    !it.id.startsWith("ble:") &&
                    kotlin.math.abs(it.time - event.time) <= 30000
            }

    fun matches(other: Event): Boolean {
        if (other.automatic && other.device != event.device) return false
        if (other.id.startsWith("ble:")) return other.id == event.id
        if (other.automatic) return kotlin.math.abs(other.time - event.time) <= 30000
        val grace = 30000L
        return other.time in event.time - grace..event.time + duration + grace
    }
}

// 時刻はデバイスごとに補正します。途中で切れた履歴や現在時刻の基準がない履歴は採用しません。
// 本体の時計は接続していない間に遅れるため、推定した開始時刻は実際より後になることがあります。
internal class SessionHistory(private val device: String) {
    private var epoch: Long? = null

    // 本体の時計を受信済みで、履歴の時刻を決められる状態です。
    val timed
        get() = epoch != null
    private var next = 0
    private var start = 0L
    private var duration = 0
    private var number = 0L
    private val offsets = mutableListOf<Int>()

    // 完全に受信したうえで採用しなかった記録の理由です。次の記録が始まると消えます。
    var discarded: String? = null
        private set

    fun accept(bytes: ByteArray, now: Long): Recovered? {
        if (bytes.size < 3 || bytes[0].toInt() != bytes.size - 1) return null
        val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun word(offset: Int) = Integer.toUnsignedLong(input.getInt(offset))
        fun short(offset: Int) = input.getShort(offset).toInt() and 65535
        val type = bytes[1].toInt()
        // 状態の応答は履歴の途中にも届くため、時計だけを更新して履歴の並びは保ちます。
        if (type == 0x30 && bytes.size == 17) {
            epoch = word(2).takeIf { it > 0 }?.let { now - it * 1000 }
            return null
        }
        if (type !in 0x36..0x3a) return null
        if (bytes.size != (if (type == 0x39) 16 else 20) || type != 0x36 && next != type) {
            next = 0
            return null
        }
        next = type + 1
        when (type) {
            0x36 -> {
                start = word(2)
                // 続く2バイトは吸引回数と停止設定です。
                duration = short(6)
                number = word(14)
                discarded = null
                offsets.clear()
            }
            in 0x37..0x39 ->
                for (i in 2 until bytes.size step 2) {
                    val offset = short(i)
                    // 空きの欄と加熱時間を超える値だけを除き、記録そのものは残します。
                    if (offset in 1..duration) offsets.add(offset)
                }
            0x3a -> {
                next = 0
                val base = epoch ?: return null
                if (start == 0L || duration !in 1..600) {
                    discarded = "no start or duration"
                    return null
                }
                // 終了が現在より後になる推定は時計の遅れなので、終了を現在に合わせます。
                val at = minOf(base + start * 1000, now - duration * 1000L)
                if (at < now - 86400000L) {
                    discarded = "older than a day"
                    return null
                }
                val key = "ble:aura:$device:$start:$number"
                return Recovered(
                    Event(key, device, at, REVIEW, duration, offsets.joinToString(","))
                )
            }
        }
        return null
    }
}
