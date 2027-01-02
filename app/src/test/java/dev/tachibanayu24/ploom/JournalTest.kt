package dev.tachibanayu24.ploom

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    private val start = ZonedDateTime.parse("2027-01-02T23:59:59.500+09:00")

    private fun read(files: JournalFiles, today: ZonedDateTime = start) =
        ByteArrayOutputStream().also { files.export(it, today.toLocalDate()) }.toString()

    @Test
    fun keepsLinesByDayInOrder() {
        val files = JournalFiles(Files.createTempDirectory("journal").toFile())
        files.append("first", start)
        files.append("second", start.plusSeconds(1))
        assertEquals(
            "# 2027-01-02\n23:59:59.500 first\n# 2027-01-03\n00:00:00.500 second\n",
            read(files),
        )
    }

    @Test
    fun dropsDaysPastRetention() {
        val files = JournalFiles(Files.createTempDirectory("journal").toFile(), days = 2)
        files.append("old", start)
        files.append("kept", start.plusDays(1))
        files.append("new", start.plusDays(2))
        assertFalse("old" in read(files))
        assertTrue("kept" in read(files) && "new" in read(files))
        assertEquals("", read(files, start.plusDays(9)))
    }

    @Test
    fun stopsAtTheDailyLimit() {
        val files = JournalFiles(Files.createTempDirectory("journal").toFile(), limit = 30)
        repeat(5) { files.append("line $it", start) }
        assertEquals(2, read(files).lines().count { "line" in it })
    }
}
