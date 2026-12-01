package com.yourstudio.timetools.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Work
import androidx.compose.runtime.Composable
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

object TimeToolsTools {
    val Clocks = ToolCategory("clocks", "Clocks & timers")
    val Dates = ToolCategory("dates", "Dates")
    val Plan = ToolCategory("plan", "Planners")
    val categories = listOf(Clocks, Dates, Plan)

    val all = listOf(
        ToolDefinition("worldclock", "World Clock", "Time in cities around the world", Clocks, Icons.Outlined.Language,
            keywords = listOf("time zone", "timezone", "city", "international", "gmt", "utc"), featured = true),
        ToolDefinition("stopwatch", "Stopwatch", "Stopwatch with laps that keeps running in the background", Clocks, Icons.Outlined.Timelapse,
            keywords = listOf("lap", "split", "running", "chronometer")),
        ToolDefinition("timers", "Multi Timer", "Several labelled timers at once", Clocks, Icons.Outlined.Timer,
            keywords = listOf("timer", "countdown", "cooking", "kitchen", "laundry")),
        ToolDefinition("alarms", "Alarms", "One-time and repeating alarms with snooze", Clocks, Icons.Outlined.Alarm,
            keywords = listOf("alarm", "wake up", "morning", "snooze", "clock"), featured = true),
        ToolDefinition("pomodoro", "Pomodoro Timer", "Focus sessions and breaks with history", Clocks, Icons.Outlined.Spa,
            keywords = listOf("focus", "study", "productivity", "work", "break", "tomato")),
        ToolDefinition("birthdays", "Birthday Reminder", "Upcoming birthdays, ages and reminders", Dates, Icons.Outlined.Cake,
            keywords = listOf("birthday", "bday", "dob", "age", "wish"), featured = true),
        ToolDefinition("anniversaries", "Anniversary Reminder", "Yearly events with countdowns and reminders", Dates, Icons.Outlined.Celebration,
            keywords = listOf("anniversary", "wedding", "yearly", "special day")),
        ToolDefinition("countdowns", "Countdowns", "Days and hours to your events, with a home-screen widget", Dates, Icons.Outlined.HourglassTop,
            keywords = listOf("countdown", "days left", "widget", "trip", "exam", "festival")),
        ToolDefinition("calendar", "Calendar Planner", "Monthly calendar with events and reminders", Dates, Icons.Outlined.CalendarMonth,
            keywords = listOf("calendar", "event", "schedule", "appointment", "month")),
        ToolDefinition("milestones", "Age Milestones", "Days, weeks and seconds lived, and upcoming milestones", Dates, Icons.Outlined.EmojiEvents,
            keywords = listOf("age", "days lived", "10000 days", "billion seconds", "milestone")),
        ToolDefinition("streaks", "Daily Streak Counter", "Keep a daily streak going and see your history", Dates, Icons.Outlined.LocalFireDepartment,
            keywords = listOf("streak", "daily", "habit", "chain", "consistency")),
        ToolDefinition("workhours", "Work Hours Calculator", "Hours worked, breaks and overtime", Plan, Icons.Outlined.Work,
            keywords = listOf("timesheet", "shift", "overtime", "hours worked", "office")),
        ToolDefinition("sleep", "Sleep Time Calculator", "Bedtimes and wake-up times based on sleep cycles", Plan, Icons.Outlined.Bedtime,
            keywords = listOf("sleep", "bedtime", "wake", "rest", "cycle")),
        ToolDefinition("travel", "Travel Time Calculator", "Journey time, arrival and cost from distance and speed", Plan, Icons.Outlined.DirectionsCar,
            keywords = listOf("travel", "trip", "journey", "drive", "eta", "arrival", "distance")),
        ToolDefinition("meeting", "Meeting Planner", "Find a meeting time across time zones", Plan, Icons.Outlined.Groups,
            keywords = listOf("meeting", "time zone", "schedule", "call", "remote", "international")),
    )
}

object TimeToolsContent : ToolContentProvider {
    @Composable
    override fun Content(toolId: String, host: ToolHost) {
        when (toolId) {
            "worldclock" -> WorldClockScreen(host)
            "stopwatch" -> StopwatchScreen(host)
            "timers" -> TimersScreen(host)
            "alarms" -> AlarmsScreen(host)
            "pomodoro" -> PomodoroScreen(host)
            "birthdays" -> BirthdaysScreen(host)
            "anniversaries" -> AnniversariesScreen(host)
            "countdowns" -> CountdownsScreen(host)
            "calendar" -> CalendarScreen(host)
            "milestones" -> MilestonesScreen(host)
            "streaks" -> StreaksScreen(host)
            "workhours" -> WorkHoursScreen(host)
            "sleep" -> SleepScreen(host)
            "travel" -> TravelScreen(host)
            "meeting" -> MeetingScreen(host)
        }
    }
}
