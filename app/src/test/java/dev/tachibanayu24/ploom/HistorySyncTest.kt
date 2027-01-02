package dev.tachibanayu24.ploom

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class HistorySyncTest {

    // 応答を返す本体の代役です。queue は未消去の記録番号で、先頭が最古です。消去は全件を消します。
    private class Device(val queue: MutableList<Int>) {
        val frames = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
        val sent = mutableListOf<Int>()
        var answers = true
        var drop = 0
        var timed = true
        var settled = true
        var idle = true

        fun packet(type: Int, size: Int = 20) =
            ByteArray(size).also {
                it[0] = (size - 1).toByte()
                it[1] = type.toByte()
            }

        fun send(opcode: Int): Boolean {
            sent += opcode
            if (!answers) return true
            when (opcode) {
                0xe3 -> {
                    for ((type, size) in listOf(0x30 to 17, 0x33 to 3, 0x3c to 4))
                        frames.tryEmit(packet(type, size))
                    frames.tryEmit(packet(0x35, 6).also { it[2] = queue.size.toByte() })
                }
                0xc1 -> {
                    // 件数が0でも過去の記録が返ります。
                    val head = queue.firstOrNull() ?: 0
                    for ((type, size) in
                        listOf(0x36 to 20, 0x37 to 20, 0x38 to 20, 0x39 to 16, 0x3a to 20)) {
                        if (type == drop) continue
                        frames.tryEmit(packet(type, size).also { if (type == 0x36) it[14] = head.toByte() })
                    }
                }
                0xc4 -> queue.clear()
            }
            return true
        }

        fun sync() = HistorySync(frames, ::send, { idle }, { timed }, { settled })
    }

    @Test
    fun readsOldestRecordThenErases() = runTest {
        val device = Device(mutableListOf(1))
        assertTrue(device.sync().run())
        assertTrue(device.queue.isEmpty())
        assertEquals(listOf(0xe3, 0xc1, 0xc4, 0xe3), device.sent)
    }

    @Test
    fun emptyQueueIsNeitherReadNorErased() = runTest {
        val device = Device(mutableListOf())
        assertFalse(device.sync().run())
        assertEquals(listOf(0xe3), device.sent)
    }

    @Test
    fun incompleteRecordIsNeverErased() = runTest {
        val device = Device(mutableListOf(1, 2)).apply { drop = 0x38 }
        assertFalse(device.sync().run())
        assertEquals(listOf(1, 2), device.queue)
        assertFalse(0xc4 in device.sent)
    }

    @Test
    fun recordWithoutAVerdictIsNeverErased() = runTest {
        val device = Device(mutableListOf(1)).apply { settled = false }
        assertFalse(device.sync().run())
        assertEquals(listOf(1), device.queue)
        assertFalse(0xc4 in device.sent)
    }

    @Test
    fun withoutClockNothingIsRead() = runTest {
        val device = Device(mutableListOf(1)).apply { timed = false }
        assertFalse(device.sync().run())
        assertEquals(listOf(0xe3), device.sent)
    }

    @Test
    fun silentDeviceIsLeftAlone() = runTest {
        val device = Device(mutableListOf(1)).apply { answers = false }
        assertFalse(device.sync().run())
        assertEquals(List(6) { 0xe3 }, device.sent)
        assertEquals(listOf(1), device.queue)
    }

    @Test
    fun heatingDeviceIsNotAsked() = runTest {
        val device = Device(mutableListOf(1)).apply { idle = false }
        assertFalse(device.sync().run())
        assertTrue(device.sent.isEmpty())
    }
}
