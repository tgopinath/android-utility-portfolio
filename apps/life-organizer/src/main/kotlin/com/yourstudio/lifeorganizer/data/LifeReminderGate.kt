package com.yourstudio.lifeorganizer.data

import com.yourstudio.shared.notifications.Recurrence
import com.yourstudio.shared.notifications.ReminderScheduler
import com.yourstudio.shared.notifications.ReminderSpec
import com.yourstudio.shared.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** Connects stored reminders to the shared scheduler: fire checks, Done button, rescheduling. */
@Singleton
class LifeReminderGate @Inject constructor(
    private val db: LifeDatabase,
    private val prefs: UserPreferencesRepository,
    private val scheduler: ReminderScheduler,
) : com.yourstudio.shared.notifications.ReminderGate {

    override suspend fun shouldFire(key: String): Boolean {
        val id = idOf(key) ?: return false
        val r = db.reminders().get(id) ?: return false
        return !r.done && prefs.preferences.first().notificationsEnabled
    }

    override suspend fun activeReminders(): List<ReminderSpec> =
        if (!prefs.preferences.first().notificationsEnabled) emptyList() else db.reminders().active().map(::spec)

    /** Done on a one-time reminder completes it; on a repeating one it just dismisses this occurrence. */
    override suspend fun onDone(key: String) {
        val r = idOf(key)?.let { db.reminders().get(it) } ?: return
        if (Recurrence.decode(r.recurrence) == Recurrence.None) {
            db.reminders().upsert(r.copy(done = true))
            scheduler.cancel(key)
        }
    }

    companion object {
        fun key(id: Long) = "reminder-$id"
        fun idOf(key: String) = key.removePrefix("reminder-").toLongOrNull()
        fun spec(r: ReminderEntity) = ReminderSpec(
            key = key(r.id), title = r.title, text = r.notes.ifBlank { "Reminder" },
            start = LocalDateTime.parse(r.startAt), recurrence = Recurrence.decode(r.recurrence),
            route = "tool/reminders", actions = true,
        )
    }
}
