package com.yourstudio.timetools.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.getSystemService
import com.yourstudio.timetools.MainActivity
import com.yourstudio.timetools.data.AlarmEntity
import com.yourstudio.timetools.data.TimeDatabase
import com.yourstudio.timetools.domain.AlarmMath
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exact scheduling with AlarmManager for alarms, timers and Pomodoro phases.
 * Alarms use setAlarmClock (shown in the status bar, survives Doze). If the user hasn't
 * allowed exact alarms (Android 12+), everything falls back to inexact alarms and the UI
 * says so — delivery may then be a few minutes late.
 */
@Singleton
class AlarmScheduler @Inject constructor(@ApplicationContext private val context: Context, private val db: TimeDatabase) {
    private val am get() = context.getSystemService<AlarmManager>()!!

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

    fun exactAlarmSettingsIntent(): Intent? = if (Build.VERSION.SDK_INT >= 31)
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else null

    /** Schedules the alarm's next ring (or pending snooze). Returns the ring time, or null if disabled. */
    fun schedule(a: AlarmEntity, now: LocalDateTime = LocalDateTime.now()): LocalDateTime? {
        cancelAlarm(a.id)
        if (!a.enabled) return null
        val snooze = a.snoozedUntil?.takeIf { it > System.currentTimeMillis() }
        val at = snooze ?: AlarmMath.next(a.hour, a.minute, a.days, now).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val fire = pending(AlarmReceiver.ACTION_ALARM, a.id)
        if (canScheduleExact()) {
            val show = PendingIntent.getActivity(context, a.id.toInt(), Intent(context, MainActivity::class.java).putExtra(com.yourstudio.shared.notifications.ReminderWorker.EXTRA_ROUTE, "tool/alarms"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), fire)
        } else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneId.systemDefault())
    }

    fun cancelAlarm(id: Long) = am.cancel(pending(AlarmReceiver.ACTION_ALARM, id))

    fun scheduleTimer(id: Long, atWall: Long) = exact(atWall, pending(AlarmReceiver.ACTION_TIMER, id))
    fun cancelTimer(id: Long) = am.cancel(pending(AlarmReceiver.ACTION_TIMER, id))

    fun schedulePomodoro(atWall: Long) = exact(atWall, pending(AlarmReceiver.ACTION_POMODORO, 0))
    fun cancelPomodoro() = am.cancel(pending(AlarmReceiver.ACTION_POMODORO, 0))

    private fun exact(at: Long, pi: PendingIntent) {
        if (canScheduleExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** After boot, clock or time-zone change: re-arm everything from the database. */
    suspend fun rescheduleAll() {
        db.alarms().enabled().forEach { schedule(it) }
        val now = System.currentTimeMillis()
        db.clocks().runningTimers().forEach { t -> scheduleTimer(t.id, maxOf(t.endsAtWall!!, now + 1000)) }
        PomodoroState(context).read().endsAtWall?.let { schedulePomodoro(maxOf(it, now + 1000)) }
    }

    private fun pending(action: String, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, (action.hashCode() * 31 + id).toInt(),
        Intent(context, AlarmReceiver::class.java).setAction(action).putExtra(AlarmReceiver.EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_ALARMS = "alarms"
        const val CHANNEL_TIMERS = "timer_done"

        /** Alarm-volume channels with the system alarm sound; users can change them in system settings. */
        fun ensureChannels(context: Context) {
            val nm = context.getSystemService<NotificationManager>() ?: return
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            nm.createNotificationChannels(listOf(
                NotificationChannel(CHANNEL_ALARMS, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Alarms you set"; setSound(sound, attrs); enableVibration(true); vibrationPattern = longArrayOf(0, 600, 400, 600); setBypassDnd(true)
                },
                NotificationChannel(CHANNEL_TIMERS, "Finished timers", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Timers, Pomodoro and laundry alerts"; setSound(sound, attrs); enableVibration(true)
                },
            ))
        }
    }
}
