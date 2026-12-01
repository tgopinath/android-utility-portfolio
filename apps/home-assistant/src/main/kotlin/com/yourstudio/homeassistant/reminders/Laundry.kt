package com.yourstudio.homeassistant.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.domain.LaundryMath
import com.yourstudio.shared.notifications.Channel
import com.yourstudio.shared.notifications.NotificationChannels
import com.yourstudio.shared.notifications.ReminderWorker
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Laundry timers ring through AlarmManager so they finish on time. Without the
 * "Alarms & reminders" permission (Android 12+) they fall back to inexact alarms, which
 * Android may deliver a few minutes late; the timer screen says so.
 */
@Singleton
class LaundryAlarms @Inject constructor(@ApplicationContext private val context: Context, private val db: HomeDatabase) {
    private val am get() = context.getSystemService<AlarmManager>()!!

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

    fun exactSettingsIntent(): Intent? = if (Build.VERSION.SDK_INT >= 31)
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, ("package:" + context.packageName).toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else null

    fun schedule(id: Long, atWall: Long) {
        val pi = pending(context, id)
        if (canScheduleExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atWall, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atWall, pi)
    }

    fun cancel(id: Long) = am.cancel(pending(context, id))

    /** After a restart or clock change: re-arm running timers (ones that ended meanwhile ring right away). */
    suspend fun rescheduleAll() {
        val now = System.currentTimeMillis()
        db.dao().runningTimers().forEach { schedule(it.id, maxOf(it.endsAtWall!!, now + 1_000)) }
    }

    companion object {
        const val ACTION_DONE = "com.yourstudio.homeassistant.LAUNDRY_DONE"
        const val EXTRA_ID = "id"
        fun notificationId(id: Long) = 8_000_000 + id.toInt()

        fun pending(context: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
            context, id.toInt(),
            Intent(context, LaundryReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

@AndroidEntryPoint
class LaundryReceiver : BroadcastReceiver() {
    @Inject lateinit var db: HomeDatabase

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != LaundryAlarms.ACTION_DONE) return
        val id = intent.getLongExtra(LaundryAlarms.EXTRA_ID, -1)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val t = db.dao().timer(id) ?: return@launch
                if (t.endsAtWall == null) return@launch // paused or reset after the alarm was set
                db.dao().upsertTimer(t.copy(endsAtWall = null, remainingMs = 0, finished = true))
                post(context.applicationContext, t.id, if (t.drying) "Drying is done" else "Washing is done",
                    "${t.label} · ${LaundryMath.format(t.durationMs)}")
            } finally { pending.finish() }
        }
    }

    private fun post(context: Context, id: Long, title: String, text: String) {
        if (!ReminderWorker.canPost(context)) return
        NotificationChannels.ensure(context, listOf(Channel.Timers))
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(ReminderWorker.EXTRA_ROUTE, "tool/laundry")
        }?.let { PendingIntent.getActivity(context, LaundryAlarms.notificationId(id), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val n = NotificationCompat.Builder(context, Channel.Timers.id)
            .setSmallIcon(com.yourstudio.shared.notifications.R.drawable.ic_stat_notification)
            .setContentTitle(title).setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open).setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(context).notify(LaundryAlarms.notificationId(id), n) } catch (_: SecurityException) { }
    }
}

/** Re-arms running laundry timers after reboot, clock/time-zone change or exact-alarm permission change. */
@AndroidEntryPoint
class LaundryRescheduleReceiver : BroadcastReceiver() {
    @Inject lateinit var alarms: LaundryAlarms
    private companion object {
        val ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")
    }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { try { alarms.rescheduleAll() } finally { pending.finish() } }
    }
}
