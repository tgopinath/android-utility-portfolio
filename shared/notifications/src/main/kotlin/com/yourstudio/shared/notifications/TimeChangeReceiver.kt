package com.yourstudio.shared.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * WorkManager delays are durations, so after a time-zone or manual clock change every
 * reminder is rescheduled from its local wall-clock time.
 */
class TimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val gate = ReminderGate.instance ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val scheduler = ReminderScheduler(context.applicationContext)
                gate.activeReminders().forEach { scheduler.schedule(it) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        val ACTIONS = setOf(Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)
    }
}
