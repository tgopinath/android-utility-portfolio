package com.yourstudio.timetools.alarm

import androidx.glance.appwidget.updateAll
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import com.yourstudio.shared.notifications.ReminderWorker
import com.yourstudio.timetools.MainActivity
import com.yourstudio.timetools.data.PomodoroSessionEntity
import com.yourstudio.timetools.data.TimeDatabase
import com.yourstudio.timetools.domain.PomodoroMath
import com.yourstudio.timetools.domain.PomodoroPhase
import com.yourstudio.timetools.domain.TimerMath
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Rings alarms, finishes timers and Pomodoro phases, and handles Snooze / Dismiss / Stop. */
@AndroidEntryPoint
class AlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var db: TimeDatabase
    @Inject lateinit var scheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try { handle(context.applicationContext, intent.action, id) } finally { pending.finish() }
        }
    }

    private suspend fun handle(context: Context, action: String?, id: Long) {
        AlarmScheduler.ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        when (action) {
            ACTION_ALARM -> {
                val a = db.alarms().alarm(id) ?: return
                if (!a.enabled) return
                // One-time alarms switch off after ringing; repeating ones arm their next day now.
                val updated = a.copy(snoozedUntil = null, enabled = a.days != 0)
                db.alarms().upsert(updated)
                if (updated.enabled) scheduler.schedule(updated)
                postAlarm(context, a.id, a.label.ifBlank { "Alarm" }, String.format("%02d:%02d", a.hour, a.minute), a.snoozeMinutes)
            }
            ACTION_SNOOZE -> {
                nm.cancel(alarmNotificationId(id))
                val a = db.alarms().alarm(id) ?: return
                val until = System.currentTimeMillis() + a.snoozeMinutes * 60_000L
                val snoozed = a.copy(snoozedUntil = until, enabled = true)
                // A one-time alarm stays on only for the snooze; when the snooze rings, it switches off again.
                db.alarms().upsert(snoozed); scheduler.schedule(snoozed)
            }
            ACTION_DISMISS -> {
                nm.cancel(alarmNotificationId(id))
                db.alarms().alarm(id)?.let { a -> if (a.snoozedUntil != null) { val c = a.copy(snoozedUntil = null, enabled = a.days != 0); db.alarms().upsert(c); scheduler.schedule(c) } }
            }
            ACTION_TIMER -> {
                val t = db.clocks().timer(id) ?: return
                db.clocks().upsertTimer(t.copy(endsAtWall = null, remainingMs = 0, finished = true))
                post(context, timerNotificationId(id), AlarmScheduler.CHANNEL_TIMERS, "${t.label.ifBlank { "Timer" }} is done", "Set for ${TimerMath.format(t.durationMs)}",
                    "tool/timers", stopAction = pendingSelf(context, ACTION_STOP_TIMER, id))
                runCatching { com.yourstudio.timetools.widget.QuickTimerWidget().updateAll(context) }
            }
            ACTION_STOP_TIMER -> nm.cancel(timerNotificationId(id))
            ACTION_POMODORO -> {
                val state = PomodoroState(context)
                val r = state.read()
                if (r.endsAtWall == null) return
                db.clocks().addPomodoro(PomodoroSessionEntity(kind = r.phase.name, minutes = r.minutesFor(r.phase), endedAt = System.currentTimeMillis()))
                val completed = r.completedWork + if (r.phase == PomodoroPhase.Work) 1 else 0
                val next = PomodoroMath.nextPhase(r.phase, completed, r.longEvery)
                val nextMs = r.minutesFor(next) * 60_000L
                val ends = if (r.autoStart) System.currentTimeMillis() + nextMs else null
                state.write(r.copy(phase = next, completedWork = completed, endsAtWall = ends, remainingMs = if (ends == null) nextMs else null))
                if (ends != null) scheduler.schedulePomodoro(ends)
                val title = if (r.phase == PomodoroPhase.Work) "Focus session done" else "Break's over"
                post(context, POMODORO_NOTIFICATION, AlarmScheduler.CHANNEL_TIMERS, title,
                    "Next: ${next.label} (${r.minutesFor(next)} min)" + if (ends == null) " — open Pomodoro to start" else "", "tool/pomodoro",
                    stopAction = pendingSelf(context, ACTION_STOP_POMODORO_SOUND, 0))
            }
            ACTION_STOP_POMODORO_SOUND -> nm.cancel(POMODORO_NOTIFICATION)
        }
    }

    private fun postAlarm(context: Context, id: Long, label: String, time: String, snoozeMin: Int) {
        val full = PendingIntent.getActivity(context, id.toInt(),
            Intent(context, AlarmRingActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_LABEL, label).putExtra(EXTRA_TIME, time).putExtra(EXTRA_SNOOZE, snoozeMin)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, AlarmScheduler.CHANNEL_ALARMS)
            .setSmallIcon(com.yourstudio.shared.notifications.R.drawable.ic_stat_notification)
            .setContentTitle(label).setContentText(time)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true).setAutoCancel(false)
            .setFullScreenIntent(full, true).setContentIntent(full)
            .addAction(0, "Snooze $snoozeMin min", pendingSelf(context, ACTION_SNOOZE, id))
            .addAction(0, "Dismiss", pendingSelf(context, ACTION_DISMISS, id))
            .build().apply { flags = flags or android.app.Notification.FLAG_INSISTENT } // sound repeats until dismissed
        notify(context, alarmNotificationId(id), n)
    }

    private fun post(context: Context, nid: Int, channel: String, title: String, text: String, route: String, stopAction: PendingIntent) {
        val open = PendingIntent.getActivity(context, nid, Intent(context, MainActivity::class.java).putExtra(ReminderWorker.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(com.yourstudio.shared.notifications.R.drawable.ic_stat_notification)
            .setContentTitle(title).setContentText(text).setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open).setAutoCancel(true).setDeleteIntent(stopAction)
            .addAction(0, "Stop", stopAction)
            .build().apply { flags = flags or android.app.Notification.FLAG_INSISTENT }
        notify(context, nid, n)
    }

    private fun notify(context: Context, id: Int, n: android.app.Notification) {
        if (!ReminderWorker.canPost(context)) return
        try { NotificationManagerCompat.from(context).notify(id, n) } catch (_: SecurityException) { }
    }

    companion object {
        const val ACTION_ALARM = "com.yourstudio.timetools.ALARM"
        const val ACTION_SNOOZE = "com.yourstudio.timetools.SNOOZE"
        const val ACTION_DISMISS = "com.yourstudio.timetools.DISMISS"
        const val ACTION_TIMER = "com.yourstudio.timetools.TIMER"
        const val ACTION_STOP_TIMER = "com.yourstudio.timetools.STOP_TIMER"
        const val ACTION_POMODORO = "com.yourstudio.timetools.POMODORO"
        const val ACTION_STOP_POMODORO_SOUND = "com.yourstudio.timetools.STOP_POMODORO"
        const val EXTRA_ID = "id"; const val EXTRA_LABEL = "label"; const val EXTRA_TIME = "time"; const val EXTRA_SNOOZE = "snooze"
        const val POMODORO_NOTIFICATION = 7_000_000
        fun alarmNotificationId(id: Long) = 5_000_000 + id.toInt()
        fun timerNotificationId(id: Long) = 6_000_000 + id.toInt()

        fun pendingSelf(context: Context, action: String, id: Long): PendingIntent = PendingIntent.getBroadcast(
            context, (action.hashCode() * 31 + id).toInt(),
            Intent(context, AlarmReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Android 14+: whether the ringing alarm may take over the lock screen. */
        fun canUseFullScreen(context: Context) = Build.VERSION.SDK_INT < 34 || context.getSystemService<NotificationManager>()!!.canUseFullScreenIntent()
    }
}

/** Re-arms alarms, timers and Pomodoro after reboot, clock/time-zone change or exact-alarm permission change. */
@AndroidEntryPoint
class RescheduleReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: AlarmScheduler
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { try { scheduler.rescheduleAll() } finally { pending.finish() } }
    }
}

