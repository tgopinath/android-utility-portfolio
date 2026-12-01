package com.yourstudio.shared.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.content.getSystemService

/** Channels let people switch off one kind of notification in system settings. */
enum class Channel(val id: String, val label: String, val description: String, val importance: Int) {
    Reminders("reminders", "Reminders", "Reminders you create in the app", NotificationManager.IMPORTANCE_HIGH),
    Timers("timers", "Timers", "Timer and stopwatch alerts", NotificationManager.IMPORTANCE_HIGH),
    Updates("updates", "Summaries", "Budget alerts and summaries", NotificationManager.IMPORTANCE_DEFAULT),
}

object NotificationChannels {
    fun ensure(context: Context, channels: Collection<Channel> = Channel.entries) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        manager.createNotificationChannels(channels.map { NotificationChannel(it.id, it.label, it.importance).apply { description = it.description } })
    }
}
