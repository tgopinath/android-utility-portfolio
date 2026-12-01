package com.yourstudio.timetools.data

import com.yourstudio.shared.notifications.Recurrence
import com.yourstudio.shared.notifications.ReminderScheduler
import com.yourstudio.shared.notifications.ReminderSpec
import com.yourstudio.shared.preferences.UserPreferencesRepository
import com.yourstudio.timetools.domain.DateMath
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Birthday, anniversary and calendar-event reminders through the shared WorkManager
 * scheduler (best-effort timing is fine for these; alarms and timers use AlarmManager).
 * Keys: bday-<id>, anniv-<id>, event-<id>.
 */
@Singleton
class TimeReminderGate @Inject constructor(
    private val db: TimeDatabase,
    private val prefs: UserPreferencesRepository,
    private val scheduler: ReminderScheduler,
) : com.yourstudio.shared.notifications.ReminderGate {

    override suspend fun shouldFire(key: String): Boolean {
        if (!prefs.preferences.first().notificationsEnabled) return false
        val id = key.substringAfter('-').toLongOrNull() ?: return false
        return when {
            key.startsWith("bday-") -> db.dates().birthday(id)?.remind == true
            key.startsWith("anniv-") -> db.dates().anniversary(id)?.remind == true
            key.startsWith("event-") -> db.dates().event(id)?.remindBefore != null
            else -> false
        }
    }

    override suspend fun activeReminders(): List<ReminderSpec> {
        if (!prefs.preferences.first().notificationsEnabled) return emptyList()
        return db.dates().birthdaysToRemind().map(::spec) + db.dates().anniversariesToRemind().map(::spec) +
            db.dates().eventsToRemind(LocalDate.now().toString()).mapNotNull(::spec)
    }

    /** (Re)schedules or cancels the reminder for one record after it's saved or deleted. */
    fun sync(key: String, spec: ReminderSpec?) { if (spec == null) scheduler.cancel(key) else scheduler.schedule(spec) }

    companion object {
        private val NINE = LocalTime.of(9, 0)

        fun spec(b: BirthdayEntity): ReminderSpec {
            val next = DateMath.nextOccurrence(b.month, b.day, LocalDate.now())
            val age = DateMath.yearsOn(b.year, next)
            val text = if (b.daysBefore == 0) "Today" + (age?.let { " — turning $it" } ?: "") else "In ${b.daysBefore} day${if (b.daysBefore == 1) "" else "s"}" + (age?.let { " — turning $it" } ?: "")
            return ReminderSpec("bday-${b.id}", "🎂 ${b.name}'s birthday", text, next.minusDays(b.daysBefore.toLong()).atTime(NINE), Recurrence.Yearly, route = "tool/birthdays")
        }

        fun spec(a: AnniversaryEntity): ReminderSpec {
            val d = LocalDate.parse(a.date)
            val next = DateMath.nextOccurrence(d.monthValue, d.dayOfMonth, LocalDate.now())
            val years = next.year - d.year
            return ReminderSpec("anniv-${a.id}", "🎉 ${a.title}", (if (a.daysBefore == 0) "Today" else "In ${a.daysBefore} days") + if (years > 0) " — $years years" else "",
                next.minusDays(a.daysBefore.toLong()).atTime(NINE), Recurrence.Yearly, route = "tool/anniversaries")
        }

        /** Null when there's no reminder or it would be in the past. */
        fun spec(e: EventEntity): ReminderSpec? {
            val before = e.remindBefore ?: return null
            val start = LocalDate.parse(e.date).atTime(e.start?.let(LocalTime::parse) ?: NINE)
            val at = if (e.start == null) start else start.minusMinutes(before.toLong())
            if (!at.isAfter(LocalDateTime.now())) return null
            return ReminderSpec("event-${e.id}", e.title, (e.start?.let { "At $it" } ?: "Today") + if (e.notes.isNotBlank()) " · ${e.notes}" else "", at, route = "tool/calendar")
        }
    }
}
