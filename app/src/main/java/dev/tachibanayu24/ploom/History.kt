package dev.tachibanayu24.ploom

import android.content.Context
import androidx.room.*
import java.time.*
import kotlinx.coroutines.flow.Flow

const val COUNTED = 1
const val EXCLUDED = 0
const val REVIEW = 2

fun classify(heated: Boolean, completed: Boolean?) =
    when {
        !heated -> EXCLUDED
        completed == true -> COUNTED
        else -> REVIEW
    }

@Entity
data class Event(
    @PrimaryKey val id: String,
    val device: String,
    val time: Long,
    val state: Int = COUNTED,
) {
    fun date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
}

fun count(events: List<Event>, date: LocalDate, zone: ZoneId) =
    events.count { it.state == COUNTED && it.date(zone) == date }

val Event.automatic
    get() = id.startsWith("live:") || id.startsWith("ble:")

@Entity data class Device(@PrimaryKey val id: String, val name: String)

@Entity
data class Delivery(
    @PrimaryKey val id: String,
    val revision: Long,
    val at: Long?,
    val pending: Boolean,
)

@Dao
interface Store {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun register(devices: List<Device>)

    @Query("SELECT * FROM Event ORDER BY time DESC") fun history(): Flow<List<Event>>

    @Query("SELECT * FROM Device ORDER BY name") fun devices(): Flow<List<Device>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(batch: List<Event>): List<Long>

    @Query("SELECT * FROM Delivery WHERE pending=1 LIMIT 50") suspend fun pending(): List<Delivery>

    @Query("SELECT count(*) FROM Delivery WHERE pending=1") fun waiting(): Flow<Int>

    @Query("SELECT revision FROM Delivery WHERE id=:key") suspend fun revision(key: String): Long?

    @Query("UPDATE Delivery SET pending=0 WHERE id=:key AND revision=:rev")
    suspend fun ack(key: String, rev: Long)

    @Query("UPDATE Delivery SET pending=1") suspend fun resend()

    @Upsert suspend fun enqueue(row: Delivery)

    suspend fun stage(event: Event, remove: Boolean = false) {
        val at = if (remove || event.state != COUNTED) null else event.time / 1000
        enqueue(Delivery(event.id, (revision(event.id) ?: 0L) + 1L, at, true))
    }

    @Transaction
    suspend fun add(batch: List<Event>) {
        insert(batch).forEachIndexed { i, k -> if (k != -1L) stage(batch[i]) }
    }

    @Query("SELECT * FROM Event WHERE time BETWEEN :start AND :end")
    suspend fun during(start: Long, end: Long): List<Event>

    @Transaction
    suspend fun recover(record: Recovered) {
        val event = record.event
        if (revision(event.id) != null) return
        val near = during(event.time - 90000, event.time + record.duration + 90000)
        if (near.none(record::matches)) insert(listOf(event))
        // 既存の記録との照合結果も残し、再受信時に削除・訂正済みの履歴を復活させません。
        enqueue(Delivery(event.id, 1, null, false))
    }

    @Transaction
    suspend fun change(event: Event) {
        if (edit(event) > 0) stage(event)
    }

    @Transaction
    suspend fun delete(event: Event) {
        if (remove(event) > 0) stage(event, true)
    }

    @Upsert suspend fun save(device: Device)

    @Delete suspend fun remove(event: Event): Int

    @Update suspend fun edit(event: Event): Int
}

@Database(
    entities = [Event::class, Device::class, Delivery::class],
    version = 2,
    exportSchema = false,
)
abstract class DatabaseFile : RoomDatabase() {
    abstract fun store(): Store

    companion object {
        @Volatile private var db: DatabaseFile? = null

        fun open(context: Context) =
            (db
                    ?: synchronized(this) {
                        db
                            ?: Room.databaseBuilder(
                                    context.applicationContext,
                                    DatabaseFile::class.java,
                                    "counter.db",
                                )
                                .addMigrations(
                                    object : androidx.room.migration.Migration(1, 2) {
                                        override fun migrate(
                                            db: androidx.sqlite.db.SupportSQLiteDatabase
                                        ) {
                                            db.execSQL(
                                                "CREATE TABLE Delivery (id TEXT NOT NULL PRIMARY KEY, revision INTEGER NOT NULL, at INTEGER, pending INTEGER NOT NULL)"
                                            )
                                            db.execSQL(
                                                "INSERT INTO Delivery SELECT id,1,time/1000,1 FROM Event WHERE state=1"
                                            )
                                        }
                                    }
                                )
                                .build()
                                .also { db = it }
                    })
                .store()
    }
}

fun week(today: LocalDate, selected: LocalDate): List<LocalDate> {
    val weeks = java.time.temporal.ChronoUnit.WEEKS.between(selected, today)
    val end = today.minusWeeks(weeks)
    return List(7) { end.minusDays(6L - it) }
}
