package dev.tachibanayu24.ploom

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class BackfillTest {
    private fun packet(type: Int, size: Int = 20) =
        ByteArray(size).also {
            it[0] = (size - 1).toByte()
            it[1] = type.toByte()
        }

    private fun ByteArray.word(index: Int, n: Int) = apply {
        ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).putInt(index, n)
    }

    private val now = 1700000000000L
    private val stamp = 31900000
    private val header = packet(54).word(2, stamp - 400).word(6, 300).word(14, 123)
    private val clock = packet(48, 17).word(2, stamp)
    private val body = listOf(packet(55).word(2, 9 shl 16), packet(56), packet(57, 16), packet(58))

    @Test
    fun reconstruct() {
        val decoder = SessionHistory("A")
        val record = (listOf(clock, header) + body).mapNotNull { decoder.accept(it, now) }.single()
        assertEquals(now - 400000, record.event.time)
        assertEquals(REVIEW, record.event.state)
        assertEquals(1, record.puffs)
        assertTrue(record.matches(Event("manual", "B", record.event.time + 285000)))
        assertFalse(record.matches(Event("manual", "B", record.event.time + 700000)))
        assertFalse(record.matches(Event("live:A:later", "A", record.event.time + 360000)))
        assertTrue(record.matches(Event("live:A:same", "A", record.event.time - 15000)))
        assertFalse(record.matches(Event("live:B:200", "B", record.event.time)))
    }

    @Test
    fun clockInsideRecordKeepsIt() {
        val decoder = SessionHistory("A")
        val frames = listOf(clock, header, body[0], clock) + body.drop(1)
        assertEquals(1, frames.mapNotNull { decoder.accept(it, now) }.single().puffs)
    }

    @Test
    fun rejectIncomplete() {
        for (frames in
            listOf(
                listOf(header) + body,
                listOf(clock, header) + body.drop(1),
                listOf(clock, header.copyOf().word(2, 0)) + body,
                listOf(clock, header.copyOf().word(2, stamp + 1)) + body,
                listOf(clock, header.copyOf().word(2, stamp - 95000)) + body,
                listOf(clock, header, packet(55).word(2, 401)) + body.drop(1),
            )) {
            val decoder = SessionHistory("A")
            assertTrue(frames.mapNotNull { decoder.accept(it, now) }.isEmpty())
        }
    }
}
