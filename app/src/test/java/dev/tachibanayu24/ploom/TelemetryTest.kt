package dev.tachibanayu24.ploom

import org.junit.Assert.*
import org.junit.Test

class TelemetryTest {
    @Test
    fun readsKnownFinishesOnlyAtTheExpectedPosition() {
        assertEquals(Finish.BLUE, finishOf("12345678L14ABCD"))
        assertEquals(Finish.BLACK, finishOf("12345678L12ABCD 170B"))
        assertEquals(Finish.SILVER, finishOf("GEN412345678L4YABCD"))
        assertNull(finishOf("L14"))
        assertNull(finishOf("12345678LZZABCD"))
        assertNull(finishOf("12345678L14"))
        assertNull(firmwareOf("12345678L14ABCD"))
        assertEquals("M1.0014_G4", firmwareOf("M1.0014_G4"))
    }

    @Test
    fun separatesHealthFromLevelAndDoesNotCountHeatingAsDraws() {
        val session = LiveSession("x")
        session.accept(byteArrayOf(3, 60, 75, 0), 1)
        session.accept(byteArrayOf(2, 51, 95), 2)
        session.accept(byteArrayOf(2, 51, -1), 3)
        assertEquals(1L, session.measuredAt)
        session.accept(byteArrayOf(3, 60, 75, 0), 4)
        assertEquals(4L, session.measuredAt)
        assertEquals(75, session.battery)
        assertEquals(95, session.health)
        session.accept(byteArrayOf(4, 49, 2, 0, 0), 5)
        session.accept(byteArrayOf(4, 49, 4, 0, 0), 25000)
        session.accept(byteArrayOf(2, -16, 1), 36000)
        val event = session.accept(byteArrayOf(4, 49, 0, 0, 0), 325150)!!
        assertEquals(300, event.seconds)
        assertNull(event.draws)
    }

    @Test
    fun enrichesOnlyOneMatchingDeviceAndStart() {
        val event = Event("ble:aura:A:2:3", "A", 100000L, REVIEW, 300, "1,7,52")
        val recovered = Recovered(event)
        val live = Event("live:A:90000", "A", 90000, seconds = 301)
        val other = live.copy(id = "live:B:90000", device = "B")
        assertEquals(listOf(1, 7, 52), event.draws)
        assertEquals(3, recovered.puffs)
        assertEquals(live, recovered.target(listOf(live, other)))
        assertNull(recovered.target(listOf(other)))
        assertNull(recovered.target(listOf(live, live.copy(id = "x"))))
        assertNull(recovered.target(listOf(live.copy(device = ""))))
        assertNull(recovered.target(listOf(live.copy(time = 135000L))))
        assertEquals(event, recovered.target(listOf(event, live)))
    }
}
