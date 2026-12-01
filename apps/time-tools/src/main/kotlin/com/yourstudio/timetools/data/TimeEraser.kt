package com.yourstudio.timetools.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.yourstudio.shared.commonui.AppDataEraser
import com.yourstudio.timetools.alarm.AlarmScheduler
import com.yourstudio.timetools.alarm.PomodoroState
import com.yourstudio.timetools.widget.CountdownWidget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** "Delete all my data": cancels every alarm and timer first, so nothing rings after the data is gone. */
@Singleton
class TimeEraser @Inject constructor(private val db: TimeDatabase, private val scheduler: AlarmScheduler, @ApplicationContext private val context: Context) : AppDataEraser {
    override suspend fun eraseAll() = withContext(Dispatchers.IO) {
        db.alarms().alarms().first().forEach { scheduler.cancelAlarm(it.id) }
        db.clocks().timers().first().forEach { scheduler.cancelTimer(it.id) }
        scheduler.cancelPomodoro()
        PomodoroState(context).clear()
        db.clearAllTables()
        CountdownWidget().updateAll(context)
    }
}
