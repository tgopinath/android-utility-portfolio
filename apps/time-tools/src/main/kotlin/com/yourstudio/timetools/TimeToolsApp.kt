package com.yourstudio.timetools

import android.app.Application
import com.yourstudio.shared.notifications.NotificationChannels
import com.yourstudio.shared.notifications.ReminderGate
import com.yourstudio.timetools.alarm.AlarmScheduler
import com.yourstudio.timetools.data.TimeReminderGate
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TimeToolsApp : Application() {
    @Inject lateinit var reminderGate: TimeReminderGate

    override fun onCreate() {
        super.onCreate()
        ReminderGate.instance = reminderGate
        NotificationChannels.ensure(this)
        AlarmScheduler.ensureChannels(this)
    }
}
