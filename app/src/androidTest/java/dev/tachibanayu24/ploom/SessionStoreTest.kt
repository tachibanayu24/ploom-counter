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
        recover(this@SessionStoreTest.history, 0)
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
}
