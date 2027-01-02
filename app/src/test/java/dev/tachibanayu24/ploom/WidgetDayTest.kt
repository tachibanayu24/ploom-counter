package dev.tachibanayu24.ploom

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class WidgetDayTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val day = LocalDate.of(2026, 6, 9)
    private val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun entry(minute: Int, device: String = "A", state: Int = COUNTED) =
        Event("$device:$minute", device, midnight + minute * 60000L, state)

    @Test
    fun usesLocalHoursAndOnlyCountedSticks() {
        val events =
            listOf(
                entry(1440),
                entry(1439),
                entry(-1),
                entry(0),
                entry(59, "B"),
                entry(60),
                entry(61, "B", REVIEW),
                entry(119, "C", EXCLUDED),
            )
        val result = widgetDay(events, day, zone)
        assertEquals(24, result.hours.size)
        assertEquals(2, result.hours[0])
        assertEquals(1, result.hours[1])
        assertEquals(1, result.hours[23])
        assertEquals(4, result.total)
        assertEquals(count(events, day, zone), result.total)
        assertEquals(LocalTime.of(23, 59), result.last)
    }

    @Test
    fun noDataSinceMidnight() {
        val result = widgetDay(listOf(entry(-1)), day, zone)
        assertEquals(List(24) { 0 }, result.hours)
        assertEquals(0, result.total)
        assertNull(result.last)
    }

    @Test
    fun repeatedHourKeepsBothRecordsAndLatestInstant() {
        val events =
            listOf("2026-11-01T05:53:00Z", "2026-11-01T06:12:00Z").map {
                Event(it, "A", Instant.parse(it).toEpochMilli())
            }
        val result = widgetDay(events, LocalDate.of(2026, 11, 1), ZoneId.of("America/New_York"))
        assertEquals(2, result.hours[1])
        assertEquals(2, result.total)
        assertEquals(LocalTime.of(1, 12), result.last)
    }
}
