package com.yourstudio.shared.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.time.LocalDateTime

/**
 * Shows the reminder, then schedules its next occurrence. Reminders that should no
 * longer fire (deleted, completed, notifications off) are cancelled by the owning
 * feature, and [ReminderGate] lets an app veto a stale one at fire time.
 */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val spec = ReminderScheduler.fromData(inputData) ?: return Result.failure()
        val gate = ReminderGate.instance
        if (gate == null || gate.shouldFire(ReminderActions.ownerKey(spec.key))) post(applicationContext, spec)
        if (spec.recurrence != Recurrence.None) ReminderScheduler(applicationContext).schedule(spec, LocalDateTime.now())
        return Result.success()
    }

    companion object {
        fun canPost(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        fun post(context: Context, spec: ReminderSpec) {
            if (!canPost(context)) return
            NotificationChannels.ensure(context, listOf(spec.channel))
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                spec.route?.let { putExtra(EXTRA_ROUTE, it) }
            }
            val pending = launch?.let {
                PendingIntent.getActivity(context, spec.key.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val notification = NotificationCompat.Builder(context, spec.channel.id)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setContentTitle(spec.title)
                .setContentText(spec.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(spec.text))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(pending)
                .apply { if (spec.actions) ReminderActions.addTo(this, context, spec) }
                .build()
            try {
                // Same id per key: a repeat replaces the previous notification instead of stacking duplicates.
                NotificationManagerCompat.from(context).notify(spec.key.hashCode(), notification)
            } catch (_: SecurityException) {
                // Permission revoked between the check and notify(); nothing to show.
            }
        }

        const val EXTRA_ROUTE = "com.yourstudio.extra.ROUTE"
    }
}

/**
 * App hook consulted when a reminder fires and when the clock/time zone changes.
 * Apps set [instance] in Application.onCreate.
 */
interface ReminderGate {
    /** False when the reminder was deleted/completed or notifications are switched off. */
    suspend fun shouldFire(key: String): Boolean
    /** All reminders that should currently be scheduled; used to rebuild the schedule. */
    suspend fun activeReminders(): List<ReminderSpec>
    /** The user tapped "Done" on the notification for [key]. */
    suspend fun onDone(key: String) {}

    companion object { @Volatile var instance: ReminderGate? = null }
}
