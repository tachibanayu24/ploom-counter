package dev.tachibanayu24.ploom

import org.junit.Assert.*
import org.junit.Test

class LiveTest {
    @Test
    fun isolatedSessionsAndInterruptions() {
        val a = LiveSession("a")
        val b = LiveSession("b")
        fun state(d: LiveSession, n: Int, ms: Long) =
            d.accept(byteArrayOf(4, 49, n.toByte(), 0, 0), ms)
        assertNull(state(a, 1, 100))
        assertNull(state(a, 0, 200))
        assertNull(state(a, 2, 300))
        assertNull(state(a, 0, 400))
        state(a, 2, 1000)
        state(a, 4, 24500)
        state(b, 2, 25000)
        state(b, 4, 48000)
        assertEquals(COUNTED, state(b, 0, 54000)?.state)
        assertEquals(Event("live:a:24500", "a", 24500L, seconds = 300), state(a, 0, 324570))
        assertNull(state(a, 0, 324600))
        state(a, 4, 500000)
        assertEquals(COUNTED, state(a, 0, 800000)?.state)
    }

    @Test
    fun overlappingCountedRecordsAreDuplicates() {
        val event = Event("ble:aura:a:1:1", "a", 100000, REVIEW, 300)
        fun other(id: String, device: String, time: Long, seconds: Int? = null) =
            Event(id, device, time, COUNTED, seconds)
        assertTrue(duplicated(event, listOf(other("live:a:200000", "a", 200000, 300))))
        assertTrue(duplicated(event, listOf(other("manual", "", 420000))))
        assertFalse(duplicated(event, listOf(other("live:a:90000", "a", 90000, 8))))
        assertFalse(duplicated(event, listOf(other("live:b:200000", "b", 200000, 300))))
        assertFalse(duplicated(event, listOf(other("manual", "", 440000))))
        assertFalse(duplicated(event, listOf(event.copy(state = COUNTED))))
        assertFalse(duplicated(event, listOf(other("manual", "", 200000).copy(state = EXCLUDED))))
    }

    @Test
    fun safeOrigin() {
        assertTrue(validOrigin("https://example.test"))
        listOf(
                "http://example.test",
                "https://user@example.test",
                "https://example.test/path",
                "https://example.test?x=y",
            )
            .forEach { assertFalse(validOrigin(it)) }
    }
}
