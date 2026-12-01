package com.yourstudio.homeassistant

import android.app.Application
import com.yourstudio.homeassistant.reminders.HomeReminderGate
import com.yourstudio.shared.notifications.NotificationChannels
import com.yourstudio.shared.notifications.ReminderGate
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class HomeAssistantApp : Application() {
    @Inject lateinit var reminderGate: HomeReminderGate

    override fun onCreate() {
        super.onCreate()
        ReminderGate.instance = reminderGate
        NotificationChannels.ensure(this)
    }
}
