package dev.tachibanayu24.ploom

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

const val STATUS = 0xe3
const val OLDEST = 0xc1
const val ERASE = 0xc4

// 本体が返すのは最古の未消去の履歴1件だけで、消去は未消去の履歴を全件まとめて消します（実機で確認）。
// 2件以上たまると2件目以降は読めなくなるため、セッションが終わるたびに読んで保存し、消去します。
// 公式アプリに頼らず読むための処理で、消去した記録は公式アプリには渡りません。
internal class HistorySync(
    private val frames: Flow<ByteArray>,
    private val send: suspend (Int) -> Boolean,
    private val idle: () -> Boolean,
    private val timed: () -> Boolean,
    private val settled: () -> Boolean,
    private val log: (String) -> Unit = {},
) {
    private val group = listOf(0x36, 0x37, 0x38, 0x39, 0x3a)

    // 送信前に待ち受けを始め、応答の取りこぼしを防ぎます。
    private suspend fun ask(
        opcode: Int,
        timeout: Long,
        attempts: Int,
        reply: (ByteArray) -> Boolean,
    ): ByteArray? = coroutineScope {
        repeat(attempts) {
            if (!idle()) return@coroutineScope null
            val answer =
                async(start = CoroutineStart.UNDISPATCHED) {
                    withTimeoutOrNull(timeout) { frames.first(reply) }
                }
            if (!send(opcode)) {
                answer.cancel()
                return@coroutineScope null
            }
            answer.await()?.let {
                return@coroutineScope it
            }
        }
        null
    }

    private fun type(frame: ByteArray) = if (frame.size > 1) frame[1].toInt() and 255 else -1

    // 未消去の吸引履歴の件数を返します。購読の直後や加熱中は要求が無視されるため、応答が無ければ再送します。
    private suspend fun waiting(): Int? =
        ask(STATUS, 1500, 6) { type(it) == 0x35 && it.size == 6 }
            ?.let { (it[2].toInt() and 255) or (it[3].toInt() and 255 shl 8) }

    // 履歴を読んで消去したときに true を返します。
    suspend fun run(): Boolean {
        val count = waiting() ?: return false
        log("waiting $count")
        // 件数が0でも読み出し要求には過去の記録が返るため、要求しません。
        if (count == 0 || !timed()) return false
        val received = mutableListOf<ByteArray>()
        ask(OLDEST, 5000, 3) { frame ->
            if (type(frame) == 0x36) received.clear()
            if (type(frame) in 0x36..0x3a) received += frame
            type(frame) == 0x3a
        }
        val complete =
            received.map(::type) == group &&
                received.all { it.size == if (type(it) == 0x39) 16 else 20 }
        // 保存したか、理由を付けて不採用にした記録だけを消去します。
        if (!complete || !settled()) {
            log(if (complete) "unsettled record" else "incomplete record")
            return false
        }
        if (count > 1) log("${count - 1} unread records are lost")
        if (!idle() || !send(ERASE)) return false
        delay(500)
        log("left ${waiting()}")
        return true
    }
}
