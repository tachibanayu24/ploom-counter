package dev.tachibanayu24.ploom

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val day = LocalDate.parse("2027-01-02")
    private val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun offlineReplay() {
        val batch =
            (1..3).flatMap { device ->
                val samples =
                    listOf(-1, 0, 1).map {
                        Session(it.toString(), Instant.ofEpochMilli(midnight + it), true, true)
                    }
                importBatch(device.toString(), "1", samples + samples.reversed())
            }
        val events = batch
        assertEquals(9, events.map { it.id }.toSet().size)
        assertEquals(6, count(events, day, zone))
        assertEquals(3, count(events, day.minusDays(1), zone))
        assertEquals(0, count(events, day.plusDays(1), zone))
    }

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
    fun uncertainHeatingIsNeverSilentlyCounted() {
        assertEquals(EXCLUDED, classify(false, null))
        assertEquals(REVIEW, classify(true, false))
        assertEquals(REVIEW, classify(true, null))
        assertEquals(COUNTED, classify(true, true))
    }
}
