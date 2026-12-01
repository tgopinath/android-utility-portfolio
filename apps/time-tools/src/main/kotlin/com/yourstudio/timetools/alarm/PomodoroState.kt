package com.yourstudio.timetools.alarm

import android.content.Context
import com.yourstudio.timetools.domain.PomodoroPhase

/**
 * Current Pomodoro run. Small and read by the alarm receiver without a UI, so it's kept in
 * private SharedPreferences (commit() so a receiver never loses a write).
 */
data class PomodoroRun(
    val phase: PomodoroPhase = PomodoroPhase.Work,
    /** Running: wall-clock end of the phase. */
    val endsAtWall: Long? = null,
    /** Paused or not started: time left in the phase. */
    val remainingMs: Long? = null,
    val completedWork: Int = 0,
    val workMin: Int = 25,
    val shortMin: Int = 5,
    val longMin: Int = 15,
    val longEvery: Int = 4,
    val autoStart: Boolean = false,
) {
    fun minutesFor(p: PomodoroPhase) = when (p) { PomodoroPhase.Work -> workMin; PomodoroPhase.ShortBreak -> shortMin; PomodoroPhase.LongBreak -> longMin }
}

class PomodoroState(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pomodoro_state", Context.MODE_PRIVATE)

    fun read() = PomodoroRun(
        phase = runCatching { PomodoroPhase.valueOf(prefs.getString("phase", null)!!) }.getOrDefault(PomodoroPhase.Work),
        endsAtWall = prefs.getLong("endsAt", -1).takeIf { it > 0 },
        remainingMs = prefs.getLong("remaining", -1).takeIf { it >= 0 },
        completedWork = prefs.getInt("completed", 0),
        workMin = prefs.getInt("work", 25), shortMin = prefs.getInt("short", 5), longMin = prefs.getInt("long", 15),
        longEvery = prefs.getInt("every", 4), autoStart = prefs.getBoolean("auto", false),
    )

    fun write(r: PomodoroRun) {
        prefs.edit().putString("phase", r.phase.name).putLong("endsAt", r.endsAtWall ?: -1).putLong("remaining", r.remainingMs ?: -1)
            .putInt("completed", r.completedWork).putInt("work", r.workMin).putInt("short", r.shortMin).putInt("long", r.longMin)
            .putInt("every", r.longEvery).putBoolean("auto", r.autoStart).commit()
    }

    fun clear() = prefs.edit().clear().commit()
}
