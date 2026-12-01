package com.yourstudio.timetools.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "world_clocks")
data class WorldClockEntity(@PrimaryKey val zoneId: String, val label: String, val position: Int)

/**
 * A countdown timer. While running, [endsAtWall] is the wall-clock moment it finishes
 * (so it keeps running when the app is closed); while paused, [remainingMs] holds what's left.
 */
@Entity(tableName = "timers")
data class TimerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val durationMs: Long,
    val remainingMs: Long,
    val endsAtWall: Long? = null,
    val finished: Boolean = false,
    val createdAt: Long,
)

/** [days] is a bit mask, Monday = bit 0 … Sunday = bit 6; 0 = rings once. */
@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hour: Int,
    val minute: Int,
    val days: Int = 0,
    val label: String = "",
    val enabled: Boolean = true,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    /** Wall-clock time of a pending snooze, if any. */
    val snoozedUntil: Long? = null,
)

@Entity(tableName = "pomodoro_sessions", indices = [Index("endedAt")])
data class PomodoroSessionEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val kind: String, val minutes: Int, val endedAt: Long)

/** Year may be unknown (0): reminders still work, the age is just not shown. */
@Entity(tableName = "birthdays")
data class BirthdayEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val month: Int, val day: Int, val year: Int = 0, val remind: Boolean = true, val daysBefore: Int = 0)

@Entity(tableName = "anniversaries")
data class AnniversaryEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val date: String, val remind: Boolean = true, val daysBefore: Int = 0)

@Entity(tableName = "countdowns")
data class CountdownEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, /** ISO local date-time */ val target: String, val pinned: Boolean = false)

@Entity(tableName = "events", indices = [Index("date")])
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    /** HH:mm, or null for an all-day event */
    val start: String? = null,
    val end: String? = null,
    val title: String,
    val notes: String = "",
    /** Minutes before the start to remind; null = no reminder. All-day events remind at 09:00 that day. */
    val remindBefore: Int? = null,
)

@Entity(tableName = "milestones")
data class MilestoneEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val label: String, val amount: Long, val unit: String)

@Entity(tableName = "streak_activities")
data class StreakActivityEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdOn: String)

@Entity(
    tableName = "streak_checks",
    primaryKeys = ["activityId", "date"],
    foreignKeys = [ForeignKey(entity = StreakActivityEntity::class, parentColumns = ["id"], childColumns = ["activityId"], onDelete = ForeignKey.CASCADE)],
)
data class StreakCheckEntity(val activityId: Long, val date: String)

/** Single-row stopwatch state, so it keeps counting while the app is closed. */
@Entity(tableName = "stopwatch")
data class StopwatchEntity(
    @PrimaryKey val id: Int = 0,
    val running: Boolean = false,
    /** Accumulated time before the current run. */
    val accumulatedMs: Long = 0,
    /** Wall-clock start of the current run. */
    val startedWall: Long = 0,
    /** Lap split times (total elapsed at each lap), comma-separated ms. */
    val laps: String = "",
)

@Dao
interface ClockDao {
    @Query("SELECT * FROM world_clocks ORDER BY position") fun clocks(): Flow<List<WorldClockEntity>>
    @Upsert suspend fun upsertClock(c: WorldClockEntity)
    @Query("DELETE FROM world_clocks WHERE zoneId = :zone") suspend fun deleteClock(zone: String)
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM world_clocks") suspend fun nextPosition(): Int

    @Query("SELECT * FROM timers ORDER BY createdAt") fun timers(): Flow<List<TimerEntity>>
    @Query("SELECT * FROM timers WHERE endsAtWall IS NOT NULL") suspend fun runningTimers(): List<TimerEntity>
    @Query("SELECT * FROM timers WHERE id = :id") suspend fun timer(id: Long): TimerEntity?
    @Upsert suspend fun upsertTimer(t: TimerEntity): Long
    @Query("DELETE FROM timers WHERE id = :id") suspend fun deleteTimer(id: Long)

    @Query("SELECT * FROM stopwatch WHERE id = 0") fun stopwatch(): Flow<StopwatchEntity?>
    @Upsert suspend fun saveStopwatch(s: StopwatchEntity)

    @Query("SELECT * FROM pomodoro_sessions ORDER BY endedAt DESC LIMIT 200") fun pomodoro(): Flow<List<PomodoroSessionEntity>>
    @Insert suspend fun addPomodoro(p: PomodoroSessionEntity)
    @Query("DELETE FROM pomodoro_sessions") suspend fun clearPomodoro()
}

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY hour, minute") fun alarms(): Flow<List<AlarmEntity>>
    @Query("SELECT * FROM alarms WHERE enabled = 1") suspend fun enabled(): List<AlarmEntity>
    @Query("SELECT * FROM alarms WHERE id = :id") suspend fun alarm(id: Long): AlarmEntity?
    @Upsert suspend fun upsert(a: AlarmEntity): Long
    @Query("DELETE FROM alarms WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface DatesDao {
    @Query("SELECT * FROM birthdays ORDER BY name COLLATE NOCASE") fun birthdays(): Flow<List<BirthdayEntity>>
    @Query("SELECT * FROM birthdays WHERE remind = 1") suspend fun birthdaysToRemind(): List<BirthdayEntity>
    @Query("SELECT * FROM birthdays WHERE id = :id") suspend fun birthday(id: Long): BirthdayEntity?
    @Upsert suspend fun upsertBirthday(b: BirthdayEntity): Long
    @Query("DELETE FROM birthdays WHERE id = :id") suspend fun deleteBirthday(id: Long)

    @Query("SELECT * FROM anniversaries ORDER BY title COLLATE NOCASE") fun anniversaries(): Flow<List<AnniversaryEntity>>
    @Query("SELECT * FROM anniversaries WHERE remind = 1") suspend fun anniversariesToRemind(): List<AnniversaryEntity>
    @Query("SELECT * FROM anniversaries WHERE id = :id") suspend fun anniversary(id: Long): AnniversaryEntity?
    @Upsert suspend fun upsertAnniversary(a: AnniversaryEntity): Long
    @Query("DELETE FROM anniversaries WHERE id = :id") suspend fun deleteAnniversary(id: Long)

    @Query("SELECT * FROM countdowns ORDER BY pinned DESC, target") fun countdowns(): Flow<List<CountdownEntity>>
    @Query("SELECT * FROM countdowns ORDER BY pinned DESC, target") suspend fun allCountdowns(): List<CountdownEntity>
    @Upsert suspend fun upsertCountdown(c: CountdownEntity): Long
    @Query("DELETE FROM countdowns WHERE id = :id") suspend fun deleteCountdown(id: Long)

    @Query("SELECT * FROM events WHERE date BETWEEN :from AND :to ORDER BY date, start") fun events(from: String, to: String): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE remindBefore IS NOT NULL AND date >= :from") suspend fun eventsToRemind(from: String): List<EventEntity>
    @Query("SELECT * FROM events WHERE id = :id") suspend fun event(id: Long): EventEntity?
    @Upsert suspend fun upsertEvent(e: EventEntity): Long
    @Query("DELETE FROM events WHERE id = :id") suspend fun deleteEvent(id: Long)

    @Query("SELECT * FROM milestones ORDER BY id") fun milestones(): Flow<List<MilestoneEntity>>
    @Insert suspend fun addMilestone(m: MilestoneEntity)
    @Query("DELETE FROM milestones WHERE id = :id") suspend fun deleteMilestone(id: Long)

    @Query("SELECT * FROM streak_activities ORDER BY id") fun activities(): Flow<List<StreakActivityEntity>>
    @Query("SELECT * FROM streak_checks") fun checks(): Flow<List<StreakCheckEntity>>
    @Insert suspend fun addActivity(a: StreakActivityEntity): Long
    @Query("UPDATE streak_activities SET name = :name WHERE id = :id") suspend fun renameActivity(id: Long, name: String)
    @Query("DELETE FROM streak_activities WHERE id = :id") suspend fun deleteActivity(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun check(c: StreakCheckEntity)
    @androidx.room.Delete suspend fun uncheck(c: StreakCheckEntity)
}

/** Version 1. Bump + add a Migration for every schema change; never destructive. */
@Database(
    entities = [
        WorldClockEntity::class, TimerEntity::class, AlarmEntity::class, PomodoroSessionEntity::class, BirthdayEntity::class,
        AnniversaryEntity::class, CountdownEntity::class, EventEntity::class, MilestoneEntity::class, StreakActivityEntity::class,
        StreakCheckEntity::class, StopwatchEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TimeDatabase : RoomDatabase() {
    abstract fun clocks(): ClockDao
    abstract fun alarms(): AlarmDao
    abstract fun dates(): DatesDao
    companion object { const val NAME = "time_tools.db" }
}
