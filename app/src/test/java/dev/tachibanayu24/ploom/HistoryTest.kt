package dev.tachibanayu24.ploom

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val day = LocalDate.parse("2027-01-02")
    private val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun exclusions() {
        val e = Event("a", "b", midnight)
        assertEquals(
            0,
            count(listOf(e.copy(state = EXCLUDED), e.copy(id = "c", state = REVIEW)), day, zone),
        )
        assertEquals(1, count(listOf(e), day, zone))
    }

    @Test
    fun warningIncludesBothSidesOfMidnight() {
        val past = Event("a", "A", midnight - 20000)
        val future = Event("b", "B", midnight + 10000, REVIEW)
        val entries = listOf(past, future).groupBy { it.date(zone) }
        val t = day.atStartOfDay(zone)
        assertTrue(hasNearbyEntry(entries - day, t.plusSeconds(10)))
        assertTrue(hasNearbyEntry(entries - day.minusDays(1), t.minusSeconds(20)))
        assertFalse(hasNearbyEntry(entries, t.plusSeconds(70)))
        assertFalse(hasNearbyEntry(mapOf(day to listOf(future.copy(state = EXCLUDED))), t))
    }
}
