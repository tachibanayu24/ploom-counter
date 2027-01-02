package dev.tachibanayu24.ploom

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class SessionStoreTest {
    private val live = Event("live:A:100000", "A", 100000, COUNTED, 301)
    private val history = Recovered(Event("ble:aura:A:1:2", "A", 105000, REVIEW, 300, "4,16,40"))

    private fun checkStore(block: suspend Store.() -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, DatabaseFile::class.java).build()
        try {
            db.store().block()
        } finally {
            db.close()
        }
    }

    @Test
    fun inEitherOrder() = checkStore {
        for ((i, order) in listOf("live", "archive", "concurrent").withIndex()) {
            val event =
                live.copy(id = "live:A:${live.time+i*600000}", time = live.time + i * 600000)
            val record =
                Recovered(
                    this@SessionStoreTest.history.event.copy(
                        id = "ble:aura:A:1:$i",
                        time = event.time + 5000,
                    )
                )
            val end = event.time + 301000
            when (order) {
                "live" -> {
                    finishLive(event, end)
                    recover(record, 0)
                }
                "archive" -> {
                    recover(record, 0)
                    finishLive(event, end)
                }
                else ->
                    coroutineScope {
                        launch { recover(record, 0) }
                        launch { finishLive(event, end) }
                    }
            }
            recover(record, 0)
            val saved = during(event.time - 30000, end).single()
            assertEquals(COUNTED, saved.state)
            assertEquals(event.time, saved.time)
            assertEquals(300, saved.seconds)
            assertEquals(listOf(4, 16, 40), saved.draws)
            assertEquals(i + 1, pending().size)
        }
    }

    @Test
    fun noBackfillBeforeOptInAndNoResurrection() = checkStore {
        add(listOf(live))
        recover(this@SessionStoreTest.history, 110000)
        assertNull(history().first().single().draws)
        val prior = pending()
        recover(this@SessionStoreTest.history, 0)
        assertEquals(prior, pending())
        change(live.copy(state = EXCLUDED))
        val edited = history().first().single()
        assertEquals(3, edited.draws?.size)
        delete(edited)
        recover(this@SessionStoreTest.history, 0)
        assertTrue(history().first().isEmpty())
    }

    @Test
    fun deleteBeforeFirstArchive() = checkStore {
        add(listOf(live))
        delete(live)
        val outcome = recover(this@SessionStoreTest.history, 0)
        assertTrue("deleted" in outcome)
        assertTrue(history().first().isEmpty())
    }

    @Test
    fun editBeforeFirstArchive() = checkStore {
        add(listOf(live))
        change(live.copy(time = 800000))
        recover(this@SessionStoreTest.history, 0)
        val saved = history().first().single()
        assertEquals(800000L, saved.time)
        assertEquals(3, saved.draws?.size)
    }

    @Test
    fun distinctArchiveKeysCannotShareALiveEvent() = checkStore {
        val first =
            Recovered(this@SessionStoreTest.history.event.copy(seconds = 8, puffTimes = "3"))
        val next =
            Recovered(first.event.copy(id = "ble:aura:A:2:3", time = 120000, puffTimes = "5,7"))
        add(listOf(live.copy(seconds = 8, state = REVIEW)))
        recover(first, 0)
        recover(next, 0)
        recover(next, 0)
        val rows = history().first()
        assertEquals(2, rows.size)
        assertEquals(listOf(5, 7), rows.first().draws)
        assertEquals(listOf(3), rows.last().draws)
    }

    @Test
    fun ambiguousArchiveIsAttachedToTheNearestStart() = checkStore {
        val second = live.copy(id = "live:A:130000", time = 130000)
        add(listOf(live.copy(seconds = 8, state = REVIEW), second))
        val ambiguous = Recovered(this@SessionStoreTest.history.event.copy(time = 125000))
        recover(ambiguous, 0)
        assertEquals(2, history().first().size)
        assertEquals(1L, revision(ambiguous.event.id))
        assertEquals(listOf(4, 16, 40), history().first().first().draws)
        assertNull(history().first().last().draws)
        val first =
            Recovered(
                ambiguous.event.copy(
                    id = "ble:aura:A:0:1",
                    time = 99000,
                    seconds = 8,
                    puffTimes = "7",
                )
            )
        recover(first, 0)
        val rows = history().first()
        assertEquals(2, rows.size)
        assertEquals(listOf(7), rows.last().draws)
        assertEquals(listOf(4, 16, 40), rows.first().draws)
    }

    @Test
    fun deletedArchiveStaysDeletedAfterLiveEnd() = checkStore {
        recover(this@SessionStoreTest.history, 0)
        delete(history().first().single())
        val before = pending()
        finishLive(live, 401000)
        finishLive(live, 401000)
        assertTrue(history().first().isEmpty())
        assertEquals(before, pending())
    }

    @Test
    fun correctedArchiveKeepsItsTimeAndStateAfterLiveEnd() = checkStore {
        recover(this@SessionStoreTest.history, 0)
        val corrected = history().first().single().copy(time = 55000, state = EXCLUDED)
        change(corrected)
        assertTrue("edited" in finishLive(live, 401000))
        assertEquals(listOf(corrected), history().first())
    }

    @Test
    fun delayedLiveResultIsAppliedWhenOnlyOneArchiveRemains() = checkStore {
        val first =
            Recovered(
                this@SessionStoreTest.history.event.copy(time = 99000, seconds = 8, puffTimes = "5")
            )
        val second =
            Recovered(
                this@SessionStoreTest.history.event.copy(id = "ble:aura:A:1:3", time = 125000)
            )
        recover(first, 0)
        recover(second, 0)
        val completed = live.copy(id = "live:A:128000", time = 128000)
        assertTrue("waiting" in finishLive(completed, 429000))
        assertEquals(2, history().first().size)
        assertTrue(history().first().all { it.state == COUNTED })
        finishLive(
            live.copy(id = "live:A:94000", time = 94000, state = REVIEW, seconds = 8),
            102000,
        )
        val events = history().first()
        assertEquals(2, events.size)
        assertEquals(COUNTED, events.first().state)
        assertEquals(completed.time, events.first().time)
        assertEquals(REVIEW, events.last().state)
        assertEquals(2, pending().size)
    }

    @Test
    fun unpairedHistoryIsCountedUnlessItOverlapsACountedRecord() = checkStore {
        recover(this@SessionStoreTest.history, 0)
        assertEquals(COUNTED, history().first().single().state)
        assertEquals(105L, pending().single().at)
        add(listOf(Event("live:A:900000", "A", 900000, COUNTED, 300)))
        val late = this@SessionStoreTest.history.event.copy(id = "ble:aura:A:9:9", time = 1000000)
        recover(Recovered(late), 0)
        assertEquals(REVIEW, saved(late.id)?.state)
    }

    @Test
    fun liveEndOverlappingARunningRecordStaysInReview() = checkStore {
        add(listOf(live))
        val late = this@SessionStoreTest.history.event.copy(id = "ble:aura:A:9:9", time = 200000)
        recover(Recovered(late), 0)
        assertEquals(REVIEW, saved(late.id)?.state)
        finishLive(live.copy(id = "live:A:200000", time = 200000), 500000)
        assertEquals(REVIEW, saved(late.id)?.state)
        assertEquals(1, history().first().count { it.state == COUNTED })
    }

    @Test
    fun manualEntryAddedBeforeLiveEndPutsTheArchiveInReview() = checkStore {
        recover(this@SessionStoreTest.history, 0)
        add(listOf(Event("manual", "", 250000)))
        finishLive(live, 401000)
        assertEquals(REVIEW, saved(this@SessionStoreTest.history.event.id)?.state)
        assertNull(pending().single { it.id.startsWith("ble:") }.at)
    }

    @Test
    fun earlierUncertainRecordsAreCountedOnce() = checkStore {
        val short = live.copy(seconds = 8, state = REVIEW)
        val doubled = live.copy(id = "live:A:700000", time = 700000, state = REVIEW)
        add(listOf(short, doubled, Event("manual", "", 800000)))
        countUncertain()
        assertEquals(COUNTED, saved(short.id)?.state)
        assertEquals(REVIEW, saved(doubled.id)?.state)
        assertEquals(2L, revision(short.id))
    }

    @Test
    fun unpairedHistoryExpiresWithoutSuccessfulMatch() = checkStore {
        recover(this@SessionStoreTest.history, 0)
        val later = 90000000L
        finishLive(live.copy(id = "live:A:$later", time = later), later + 300000)
        assertTrue(archives("A", 0, 200000).isEmpty())
        assertEquals(2, history().first().size)
    }
}
