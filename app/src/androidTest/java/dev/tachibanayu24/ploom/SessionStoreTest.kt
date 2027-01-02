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
            val event = live.copy(id = "live:A:$i", time = live.time + i * 600000)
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
}
