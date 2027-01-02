package dev.tachibanayu24.ploom

import android.content.Context
import androidx.room.*
import java.time.*
import kotlinx.coroutines.flow.Flow

const val COUNTED = 1
const val EXCLUDED = 0
const val REVIEW = 2

@Entity
data class Event(
    @PrimaryKey val id: String,
    val device: String,
    val time: Long,
    val state: Int = COUNTED,
    val seconds: Int? = null,
    val puffTimes: String? = null,
) {
    fun date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
}

val Event.draws: List<Int>?
    get() = puffTimes?.split(',')?.mapNotNull { it.toIntOrNull() }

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

// 元のライブIDは開始時刻を含みます。訂正・削除後も履歴との対応は残します。
@Entity(indices = [Index(value = ["archive"], unique = true)])
data class SessionLink(@PrimaryKey val live: String, val archive: String)

// 本体履歴が先に届いたときは、訂正・削除しても元の開始時刻で終了通知を照合します。
// liveState が null の行は本体履歴です。候補が複数あるときは終了時の判定も保留します。
@Entity(indices = [Index(value = ["device", "time"])])
data class PendingSession(
    @PrimaryKey val id: String,
    val device: String,
    val time: Long,
    val liveState: Int? = null,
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

    @Query(
        "UPDATE Event SET seconds=:seconds, puffTimes=:times WHERE id=:key AND puffTimes IS NULL"
    )
    suspend fun attach(key: String, seconds: Int, times: String): Int

    @Insert suspend fun link(pair: SessionLink)

    @Query("SELECT EXISTS(SELECT 1 FROM SessionLink WHERE live=:id OR archive=:id)")
    suspend fun linked(id: String): Boolean

    // Deliveryには削除済みのライブIDも残ります。表示用に訂正された時刻では照合しません。
    @Query(
        """SELECT id FROM Delivery
        WHERE substr(id,1,length(:prefix))=:prefix
        AND CAST(substr(id,length(:prefix)+1) AS INTEGER) BETWEEN :start AND :end
        AND id NOT IN (SELECT live FROM SessionLink)"""
    )
    suspend fun originalIds(prefix: String, start: Long, end: Long): List<String>

    @Upsert suspend fun defer(session: PendingSession)

    @Query(
        "SELECT * FROM PendingSession WHERE device=:device AND liveState IS NOT NULL ORDER BY time"
    )
    suspend fun waitingForArchive(device: String): List<PendingSession>

    @Query(
        "SELECT id FROM PendingSession WHERE liveState IS NULL AND device=:device AND time BETWEEN :start AND :end"
    )
    suspend fun archives(device: String, start: Long, end: Long): List<String>

    @Query("DELETE FROM PendingSession WHERE id=:live OR id=:archive")
    suspend fun resolved(live: String, archive: String)

    @Query("DELETE FROM PendingSession WHERE time<:before") suspend fun expire(before: Long)

    @Query("SELECT * FROM Event WHERE id=:id") suspend fun saved(id: String): Event?

    // 戻り値は、ログに残す判断の結果です。
    @Transaction
    suspend fun recover(record: Recovered, since: Long): String {
        val event = record.event
        expire(event.time - 86400000L)
        if (event.time < since) return "before automatic recording was enabled"
        if (revision(event.id) != null) return "already known"
        val near = during(event.time - 30000, event.time + record.duration + 30000)
        val originals = originalIds("live:${event.device}:", event.time - 30000, event.time + 30000)
        val manual = near.filter { !it.automatic && it.puffTimes == null }
        // 本体の履歴は読んだあと消去するため再受信できません。候補が複数なら開始時刻が最も近いものに決めます。
        val candidate =
            originals.minByOrNull {
                kotlin.math.abs(it.substringAfterLast(':').toLong() - event.time)
            } ?: record.target(manual)?.id
        var outcome = "same session as a manual entry"
        if (candidate != null) {
            link(SessionLink(candidate, event.id))
            val updated =
                attach(candidate, requireNotNull(event.seconds), requireNotNull(event.puffTimes))
            val target = candidate.substringAfterLast(':')
            outcome =
                if (updated > 0) "attached to $target"
                else "belongs to $target, which was deleted or already has draws"
        } else if (manual.none(record::matches)) {
            // 本体に残る履歴は実際の加熱なので数えます。重なる記録があるときだけ確認に回します。
            // 先に始まって続いている記録も重なりの対象なので、最長の加熱時間だけ前から探します。
            val running = during(event.time - 600000, event.time + record.duration)
            val state = if (duplicated(event, running)) REVIEW else COUNTED
            insert(listOf(event.copy(state = state)))
            defer(PendingSession(event.id, event.device, event.time))
            if (state == COUNTED) {
                enqueue(Delivery(event.id, 1, event.time / 1000, true))
                return "added as counted"
            }
            outcome = "added for review, overlaps a counted entry"
        }
        // 既存の記録との照合結果も残し、再受信時に削除・訂正済みの履歴を復活させません。
        enqueue(Delivery(event.id, 1, null, false))
        return outcome
    }

    // ライブ通知と本体履歴は別々に届きます。先に届いた履歴が未確認なら同じ行を確定します。
    @Transaction
    suspend fun finishLive(event: Event, end: Long): String {
        expire(end - 86400000L)
        if (revision(event.id) != null || linked(event.id)) return "already known"
        val candidates = archives(event.device, event.time - 30000, event.time + 30000)
        // 同じセッションの本体履歴は重複として扱いません。
        val span = event.copy(seconds = ((end - event.time) / 1000).toInt())
        val others = during(event.time - 600000, end + 30000).filter { it.id !in candidates }
        val state = if (duplicated(span, others)) REVIEW else event.state
        val verdict = if (state == COUNTED) "counted" else "for review, overlaps a counted entry"
        if (candidates.isEmpty()) {
            add(listOf(event.copy(state = state)))
            return "added as $verdict"
        }
        defer(PendingSession(event.id, event.device, event.time, state))
        var outcome = "waiting, several device records are candidates"
        // 1組確定するたび、ほかの終了通知も候補が1件に絞れたか再判定します。
        while (true) {
            val (live, id) =
                waitingForArchive(event.device).firstNotNullOfOrNull { pending ->
                    archives(pending.device, pending.time - 30000, pending.time + 30000)
                        .singleOrNull()
                        ?.let { pending to it }
                } ?: break
            link(SessionLink(live.id, id))
            resolved(live.id, id)
            val archived = saved(id)
            // 未編集の本体履歴にだけ、終了時の判定を反映します。
            val untouched = archived != null && revision(id) == 1L
            if (live.id == event.id)
                outcome =
                    when {
                        archived == null -> "matched with a deleted device record"
                        !untouched -> "matched with an edited device record, left as it is"
                        else -> "matched with the device record as $verdict"
                    }
            if (archived == null || !untouched) continue
            if (live.liveState == COUNTED) change(archived.copy(time = live.time, state = COUNTED))
            else if (archived.state == COUNTED) change(archived.copy(state = REVIEW))
        }
        return outcome
    }

    @Query("SELECT * FROM Event WHERE state=$REVIEW ORDER BY time")
    suspend fun uncertain(): List<Event>

    // 以前の版が判断を保留した記録を、重なる記録が無ければ本数に含めます。
    @Transaction
    suspend fun countUncertain() {
        for (event in uncertain()) {
            val end = event.time + (event.seconds ?: 0) * 1000L
            val near = during(event.time - 600000, end + 30000)
            if (!duplicated(event, near)) change(event.copy(state = COUNTED))
        }
    }

    @Transaction
    suspend fun change(event: Event) {
        if (edit(event.id, event.time, event.state) > 0) stage(event)
    }

    @Transaction
    suspend fun delete(event: Event) {
        if (remove(event) > 0) stage(event, true)
    }

    @Upsert suspend fun save(device: Device)

    @Delete suspend fun remove(event: Event): Int

    @Query("UPDATE Event SET time=:time, state=:state WHERE id=:key")
    suspend fun edit(key: String, time: Long, state: Int): Int
}

@Database(
    entities =
        [Event::class, Device::class, Delivery::class, SessionLink::class, PendingSession::class],
    version = 5,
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
                                    },
                                    object : androidx.room.migration.Migration(2, 3) {
                                        override fun migrate(
                                            db: androidx.sqlite.db.SupportSQLiteDatabase
                                        ) {
                                            db.execSQL(
                                                "ALTER TABLE Event ADD COLUMN seconds INTEGER"
                                            )
                                            db.execSQL(
                                                "ALTER TABLE Event ADD COLUMN puffTimes TEXT"
                                            )
                                        }
                                    },
                                    object : androidx.room.migration.Migration(3, 4) {
                                        override fun migrate(
                                            db: androidx.sqlite.db.SupportSQLiteDatabase
                                        ) {
                                            db.execSQL(
                                                "CREATE TABLE SessionLink (live TEXT NOT NULL PRIMARY KEY, archive TEXT NOT NULL)"
                                            )
                                            db.execSQL(
                                                "CREATE UNIQUE INDEX index_SessionLink_archive ON SessionLink (archive)"
                                            )
                                        }
                                    },
                                    object : androidx.room.migration.Migration(4, 5) {
                                        override fun migrate(
                                            db: androidx.sqlite.db.SupportSQLiteDatabase
                                        ) {
                                            db.execSQL(
                                                "CREATE TABLE PendingSession (id TEXT NOT NULL PRIMARY KEY, device TEXT NOT NULL, time INTEGER NOT NULL, liveState INTEGER)"
                                            )
                                            db.execSQL(
                                                "CREATE INDEX index_PendingSession_device_time ON PendingSession (device, time)"
                                            )
                                            db.execSQL(
                                                """INSERT INTO PendingSession (id,device,time)
                                                   SELECT id,device,time FROM Event
                                                   WHERE id LIKE 'ble:aura:%'
                                                   AND id NOT IN (SELECT archive FROM SessionLink)"""
                                            )
                                        }
                                    },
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

internal fun hasNearbyEntry(entries: Map<LocalDate, List<Event>>, time: ZonedDateTime): Boolean {
    val at = time.toInstant().toEpochMilli()
    val first = time.minusMinutes(1).toLocalDate()
    val last = time.plusMinutes(1).toLocalDate()
    fun nearby(day: LocalDate) =
        entries[day].orEmpty().any { it.state != EXCLUDED && kotlin.math.abs(it.time - at) < 60000 }
    return nearby(first) || (last != first && nearby(last))
}
