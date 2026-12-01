package com.yourstudio.shared.notifications

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Everything needed to show (and repeat) one reminder. [key] must be stable per reminder. */
data class ReminderSpec(
    val key: String,
    val title: String,
    val text: String,
    val start: LocalDateTime,
    val recurrence: Recurrence = Recurrence.None,
    val channel: Channel = Channel.Reminders,
    /** Deep link the notification opens, e.g. "tool/emi". */
    val route: String? = null,
    /** Adds "Done" and "Snooze 10 min" buttons to the notification. */
    val actions: Boolean = false,
)

/**
 * Schedules reminders with WorkManager. One unique work name per reminder key, with
 * REPLACE, so rescheduling never creates duplicate notifications. WorkManager keeps
 * work across reboots. Delivery time is best-effort: Android may defer work in Doze;
 * alarm-clock style exact timing uses AlarmManager in Time Tools instead.
 */
@Singleton
class ReminderScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    private val workManager get() = WorkManager.getInstance(context)

    /** Schedules the next occurrence after now. Returns the trigger time, or null if none is left. */
    fun schedule(spec: ReminderSpec, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): LocalDateTime? {
        val next = RecurrenceMath.next(spec.start, spec.recurrence, now)
        if (next == null) { cancel(spec.key); return null }
        val delay = (RecurrenceMath.toEpochMillis(next, zone) - RecurrenceMath.toEpochMillis(now, zone)).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(toData(spec, next))
            .addTag(TAG)
            .addTag(tagFor(spec.key))
            .build()
        workManager.enqueueUniqueWork(workName(spec.key), ExistingWorkPolicy.REPLACE, request)
        return next
    }

    fun cancel(key: String) { workManager.cancelUniqueWork(workName(key)) }

    fun cancelAll() { workManager.cancelAllWorkByTag(TAG) }

    companion object {
        const val TAG = "portfolio-reminder"
        fun workName(key: String) = "reminder:$key"
        fun tagFor(key: String) = "reminder-key:$key"

        internal const val K_KEY = "key"; internal const val K_TITLE = "title"; internal const val K_TEXT = "text"
        internal const val K_START = "start"; internal const val K_RECUR = "recur"; internal const val K_CHANNEL = "channel"
        internal const val K_ROUTE = "route"; internal const val K_FIRES_AT = "firesAt"; internal const val K_ACTIONS = "actions"

        internal fun toData(spec: ReminderSpec, firesAt: LocalDateTime): Data = workDataOf(
            K_KEY to spec.key, K_TITLE to spec.title, K_TEXT to spec.text, K_START to spec.start.toString(),
            K_RECUR to spec.recurrence.encode(), K_CHANNEL to spec.channel.name, K_ROUTE to spec.route, K_FIRES_AT to firesAt.toString(), K_ACTIONS to spec.actions,
        )

        internal fun fromData(d: Data): ReminderSpec? = runCatching {
            ReminderSpec(
                key = d.getString(K_KEY)!!, title = d.getString(K_TITLE)!!, text = d.getString(K_TEXT).orEmpty(),
                start = LocalDateTime.parse(d.getString(K_START)!!), recurrence = Recurrence.decode(d.getString(K_RECUR).orEmpty()),
                channel = Channel.valueOf(d.getString(K_CHANNEL) ?: Channel.Reminders.name), route = d.getString(K_ROUTE),
                actions = d.getBoolean(K_ACTIONS, false),
            )
        }.getOrNull()
    }
}
