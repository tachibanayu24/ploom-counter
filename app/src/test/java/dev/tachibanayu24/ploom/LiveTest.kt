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
        assertEquals(REVIEW, state(b, 0, 54000)?.state)
        for (i in 3..8) a.accept(byteArrayOf(2, -16, i.toByte()), 30000L * i)
        assertEquals(Event("live:a:24500", "a", 24500L, seconds = 300), state(a, 0, 324570))
        assertNull(state(a, 0, 324600))
        state(a, 4, 500000)
        assertEquals(REVIEW, state(a, 0, 800000)?.state)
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
