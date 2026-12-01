package com.yourstudio.shared.notifications

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * "Done" and "Snooze" notification buttons. A snooze is a separate one-time reminder
 * keyed "<key>#snooze", so snoozing a repeating reminder never disturbs its schedule.
 */
object ReminderActions {
    const val SNOOZE_MINUTES = 10L
    private const val ACTION_DONE = "com.yourstudio.shared.notifications.DONE"
    private const val ACTION_SNOOZE = "com.yourstudio.shared.notifications.SNOOZE"
    private const val EXTRA_KEY = "key"
    private const val SNOOZE_SUFFIX = "#snooze"

    /** The reminder a (possibly snoozed) notification belongs to. */
    fun ownerKey(key: String) = key.removeSuffix(SNOOZE_SUFFIX)

    internal fun addTo(builder: NotificationCompat.Builder, context: Context, spec: ReminderSpec) {
        builder.addAction(0, "Done", broadcast(context, ACTION_DONE, spec, 1))
        builder.addAction(0, "Snooze $SNOOZE_MINUTES min", broadcast(context, ACTION_SNOOZE, spec, 2))
    }

    private fun broadcast(context: Context, action: String, spec: ReminderSpec, salt: Int): PendingIntent {
        val intent = Intent(context, ReminderActionReceiver::class.java).setAction(action)
            .putExtra(EXTRA_KEY, spec.key)
            .putExtras(android.os.Bundle().apply {
                putString("title", spec.title); putString("text", spec.text); putString("route", spec.route); putString("channel", spec.channel.name)
            })
        return PendingIntent.getBroadcast(context, spec.key.hashCode() * 31 + salt, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun handle(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        NotificationManagerCompat.from(context).cancel(key.hashCode())
        when (intent.action) {
            ACTION_SNOOZE -> {
                val now = LocalDateTime.now()
                ReminderScheduler(context).schedule(
                    ReminderSpec(
                        key = ownerKey(key) + SNOOZE_SUFFIX,
                        title = intent.getStringExtra("title").orEmpty(),
                        text = intent.getStringExtra("text").orEmpty(),
                        start = now.plusMinutes(SNOOZE_MINUTES),
                        channel = runCatching { Channel.valueOf(intent.getStringExtra("channel")!!) }.getOrDefault(Channel.Reminders),
                        route = intent.getStringExtra("route"),
                        actions = true,
                    ),
                    now,
                )
            }
            ACTION_DONE -> {
                val gate = ReminderGate.instance ?: return
                CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { gate.onDone(ownerKey(key)) }
            }
        }
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        try { ReminderActions.handle(context.applicationContext, intent) } finally { pending.finish() }
    }
}
