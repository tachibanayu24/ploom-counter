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

@Entity data class Device(@PrimaryKey val id: String, val name: String)

@Dao
interface Store {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun register(devices: List<Device>)

    @Query("SELECT * FROM Event ORDER BY time DESC") fun history(): Flow<List<Event>>

    @Query("SELECT * FROM Device ORDER BY name") fun devices(): Flow<List<Device>>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(batch: List<Event>)

    @Upsert suspend fun save(device: Device)

    @Delete suspend fun delete(event: Event)

    @Update suspend fun change(event: Event)
}

@Database(entities = [Event::class, Device::class], version = 1, exportSchema = false)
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
                                .build()
                                .also { db = it }
                    })
                .store()
    }
}
