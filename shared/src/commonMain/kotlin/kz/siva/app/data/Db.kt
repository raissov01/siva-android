package kz.siva.app.data

import androidx.room.Dao
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabaseConstructor
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** «Сабақ кестесі»: one weekly class (AppState.timetable). wd: Monday = 0 … Sunday = 6; t/end 'HH:MM'. */
@Entity(tableName = "timetable")
data class ClassEntry(
    @PrimaryKey val id: String,
    val name: String,
    val wd: Int,
    val t: String,
    val end: String,
    val room: String = "",
    val kind: String = "",
)

/** «Күнтізбе»: the student's own deadline / event / to-do (AppState.deadlines, lib/calendar.ts OwnDeadline).
    date '' = a to-do without a date; color 0 = deadline/to-do, 1–8 = an own event. */
@Entity(tableName = "own_items")
data class OwnItem(
    @PrimaryKey val id: String,
    val title: String,
    val date: String,
    val time: String = "",
    val end: String = "",
    val note: String = "",
    val place: String = "",
    val prio: String = "mid",
    val done: Long = 0,
    val color: Int = 0,
    val created: Long = 0,
)

/** «Күнтізбеге қосу»: an opportunity / vacancy / event pinned into the calendar (CalPin). ref = 'opp:<id>' … */
@Entity(tableName = "pins")
data class Pin(
    @PrimaryKey val ref: String,
    val kind: String,
    val titleKk: String,
    val titleRu: String,
    val date: String,
    val time: String = "",
    val prio: String = "mid",
    val done: Long = 0,
    val created: Long = 0,
)

/** a saved item (heart), with a copy of its title so the list survives the item leaving the feed */
@Entity(tableName = "saved")
data class Saved(
    @PrimaryKey val ref: String,
    val titleKk: String,
    val titleRu: String,
    val sub: String = "",
    val created: Long = 0,
)

/** «Бағалар»: own RK/exam scores and absences per subject (lib/scores.ts), device-only */
@Entity(tableName = "scores")
data class ScoreEntry(
    @PrimaryKey val subject: String,
    val name: String,
    val rk1: Double? = null,
    val rk2: Double? = null,
    val exam: Double? = null,
    val retake: Double? = null,
    val absences: Int = 0,
    val absenceLimit: Int? = null,
    val updated: Long = 0,
)

/** «Менің өтінімдерім»: an application the student tracks (lib/applications.ts), device-only */
@Entity(tableName = "apps")
data class TrackedApp(
    @PrimaryKey val ref: String,
    val titleKk: String,
    val titleRu: String,
    val company: String = "",
    val stage: String = "sent",
    val appliedAt: Long = 0,
    val followUp: String = "",
    val note: String = "",
)

@Dao
interface ScoreDao {
    @Query("select * from scores order by name") fun all(): Flow<List<ScoreEntry>>
    @Upsert suspend fun put(e: ScoreEntry)
    @Query("delete from scores where subject = :subject") suspend fun delete(subject: String)
    @Query("delete from scores") suspend fun clear()
}

@Dao
interface AppDao {
    @Query("select * from apps order by appliedAt desc") fun all(): Flow<List<TrackedApp>>
    @Upsert suspend fun put(a: TrackedApp)
    @Query("delete from apps where ref = :ref") suspend fun delete(ref: String)
    @Query("delete from apps") suspend fun clear()
}

/** last good copy of a server response (the feed), shown at once and offline */
@Entity(tableName = "cache")
data class CacheBlob(@PrimaryKey val key: String, val json: String, val at: Long)

@Dao
interface TimetableDao {
    @Query("select * from timetable order by wd, t") fun all(): Flow<List<ClassEntry>>
    @Upsert suspend fun upsert(e: ClassEntry)
    @Query("delete from timetable where id = :id") suspend fun delete(id: String)
    @Query("select count(*) from timetable") suspend fun count(): Int
    @Query("delete from timetable") suspend fun clear()
}

@Dao
interface OwnDao {
    @Query("select * from own_items order by date, time") fun all(): Flow<List<OwnItem>>
    @Upsert suspend fun upsert(e: OwnItem)
    @Query("delete from own_items where id = :id") suspend fun delete(id: String)
    @Query("update own_items set done = :done where id = :id") suspend fun setDone(id: String, done: Long)
    @Query("delete from own_items") suspend fun clear()
}

@Dao
interface PinDao {
    @Query("select * from pins order by date, time") fun all(): Flow<List<Pin>>
    @Upsert suspend fun upsert(p: Pin)
    @Query("delete from pins where ref = :ref") suspend fun delete(ref: String)
    @Query("delete from pins") suspend fun clear()
}

@Dao
interface SavedDao {
    @Query("select * from saved order by created desc") fun all(): Flow<List<Saved>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(s: Saved)
    @Query("delete from saved where ref = :ref") suspend fun delete(ref: String)
    @Query("delete from saved") suspend fun clear()
}

@Dao
interface CacheDao {
    @Query("select * from cache where `key` = :key") suspend fun get(key: String): CacheBlob?
    @Upsert suspend fun put(b: CacheBlob)
    @Query("delete from cache") suspend fun clear()
    /** every entry under one key prefix (a feature's own keys); `substr` so `_` / `%` in the prefix are literal */
    @Query("delete from cache where substr(`key`, 1, length(:prefix)) = :prefix") suspend fun deletePrefix(prefix: String)
}

@ConstructedBy(SivaDbConstructor::class)
@Database(entities = [ClassEntry::class, OwnItem::class, Pin::class, Saved::class, CacheBlob::class, ScoreEntry::class, TrackedApp::class], version = 1, exportSchema = true)
abstract class SivaDb : RoomDatabase() {
    abstract fun timetable(): TimetableDao
    abstract fun own(): OwnDao
    abstract fun pins(): PinDao
    abstract fun saved(): SavedDao
    abstract fun cache(): CacheDao
    abstract fun scores(): ScoreDao
    abstract fun apps(): AppDao
}

/** Room KMP: the generated constructor per platform (KSP writes the actuals) */
@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object SivaDbConstructor : RoomDatabaseConstructor<SivaDb> {
    override fun initialize(): SivaDb
}
