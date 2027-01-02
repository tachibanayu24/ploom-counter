package dev.tachibanayu24.ploom

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DisplayTest {
    @Test
    fun weekStaysInPlace() {
        val today = LocalDate.of(2027, 1, 2)
        assertEquals(week(today, today), week(today, today.minusDays(6)))
        assertEquals(today.minusDays(7), week(today, today.minusDays(7)).last())
    }

    @Test
    fun stateAndDuplicate() {
        val s = LiveSession("a")
        fun send(n: Int, t: Long) = s.accept(byteArrayOf(4, 49, n.toByte(), 0, 0), t)
        send(2, 1)
        assertEquals(Phase.WARMING, s.phase)
        send(4, 21000)
        assertEquals(Phase.ACTIVE, s.phase)
        val event = send(0, 321000)!!
        assertEquals(Phase.READY, s.phase)
        assertTrue(overlaps(event, 321000, listOf(Event("manual", "b", 280000))))
        assertFalse(overlaps(event, 321000, listOf(Event("live:b:1", "b", 280000))))
        assertFalse(overlaps(event, 321000, listOf(Event("manual", "a", 280000, EXCLUDED))))
    }

    @Test
    fun chargingIsNotHeating() {
        val s = LiveSession("d")
        assertNull(s.accept(byteArrayOf(4, 49, 8, 1, 0), 2))
        assertEquals(Phase.CHARGING, s.phase)
        s.accept(byteArrayOf(6, 52, 84, 6, 0, 0, 0), 3)
        assertEquals(84, s.battery)
        assertNull(s.accept(byteArrayOf(4, 49, 0, 1, 0), 5))
        assertEquals(Phase.READY, s.phase)
        s.accept(byteArrayOf(3, 60, 85, 0), 6)
        assertEquals(85, s.battery)
        s.accept(byteArrayOf(6, 52, 42, 6, 0, 0, 0), 7)
        assertEquals(85, s.battery)
        s.accept(byteArrayOf(3, 60, -1, 0), 7)
        assertEquals(85, s.battery)
    }

    @Test
    fun chargeEndDoesNotCompleteHeating() {
        val s = LiveSession("d")
        s.accept(byteArrayOf(4, 49, 4, 0, 0), 1000)
        assertNull(s.accept(byteArrayOf(4, 49, 0, 1, 0), 2000))
        assertEquals(Phase.ACTIVE, s.phase)
    }
}
