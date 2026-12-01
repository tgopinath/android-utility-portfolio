package com.yourstudio.lifeorganizer

import android.app.Application
import com.yourstudio.lifeorganizer.data.LifeReminderGate
import com.yourstudio.shared.notifications.NotificationChannels
import com.yourstudio.shared.notifications.ReminderGate
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class LifeOrganizerApp : Application() {
    @Inject lateinit var reminderGate: LifeReminderGate

    override fun onCreate() {
        super.onCreate()
        ReminderGate.instance = reminderGate
        NotificationChannels.ensure(this)
    }
}
