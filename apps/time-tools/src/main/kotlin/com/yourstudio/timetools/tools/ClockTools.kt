package com.yourstudio.timetools.tools

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AlarmAdd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.TimeField
import com.yourstudio.shared.designsystem.component.formatTime
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.notifications.ReminderWorker
import com.yourstudio.shared.notifications.openNotificationSettings
import com.yourstudio.shared.notifications.rememberNotificationPermission
import com.yourstudio.shared.preferences.UserPreferencesRepository
import com.yourstudio.timetools.alarm.AlarmReceiver
import com.yourstudio.timetools.alarm.AlarmScheduler
import com.yourstudio.timetools.alarm.PomodoroRun
import com.yourstudio.timetools.alarm.PomodoroState
import com.yourstudio.timetools.data.AlarmEntity
import com.yourstudio.timetools.data.PomodoroSessionEntity
import com.yourstudio.timetools.data.StopwatchEntity
import com.yourstudio.timetools.data.TimeDatabase
import com.yourstudio.timetools.data.TimerEntity
import com.yourstudio.timetools.data.WorldClockEntity
import com.yourstudio.timetools.domain.AlarmMath
import com.yourstudio.timetools.domain.PomodoroMath
import com.yourstudio.timetools.domain.PomodoroPhase
import com.yourstudio.timetools.domain.TimerMath
import com.yourstudio.timetools.domain.WorldClockMath
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

/** Wall-clock millis, refreshed every [periodMs] while on screen. */
@Composable
internal fun rememberNow(periodMs: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) { while (true) { now = System.currentTimeMillis(); delay(periodMs) } }
    return now
}

@HiltViewModel
class ClockViewModel @Inject constructor(
    private val db: TimeDatabase,
    val scheduler: AlarmScheduler,
    prefs: UserPreferencesRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val use24h = prefs.preferences.map { it.use24HourClock }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    // ---- world clock
    val clocks = db.clocks().clocks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun addClock(zone: String, label: String) = viewModelScope.launch { db.clocks().upsertClock(WorldClockEntity(zone, label, db.clocks().nextPosition())) }
    fun removeClock(zone: String) = viewModelScope.launch { db.clocks().deleteClock(zone) }

    // ---- stopwatch
    val stopwatch = db.clocks().stopwatch().map { it ?: StopwatchEntity() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StopwatchEntity())
    fun swStart() = viewModelScope.launch { db.clocks().saveStopwatch(stopwatch.value.copy(running = true, startedWall = System.currentTimeMillis())) }
    fun swPause() = viewModelScope.launch {
        val s = stopwatch.value
        db.clocks().saveStopwatch(s.copy(running = false, accumulatedMs = TimerMath.stopwatchElapsed(true, s.accumulatedMs, s.startedWall, System.currentTimeMillis())))
    }
    fun swLap() = viewModelScope.launch {
        val s = stopwatch.value
        val split = TimerMath.stopwatchElapsed(s.running, s.accumulatedMs, s.startedWall, System.currentTimeMillis())
        db.clocks().saveStopwatch(s.copy(laps = (s.laps.split(',').filter { it.isNotBlank() } + split.toString()).joinToString(",")))
    }
    fun swReset() = viewModelScope.launch { db.clocks().saveStopwatch(StopwatchEntity()) }

    // ---- timers
    val timers = db.clocks().timers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun addTimer(label: String, ms: Long, start: Boolean) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val t = TimerEntity(label = label.trim(), durationMs = ms, remainingMs = ms, endsAtWall = if (start) now + ms else null, createdAt = now)
        val id = db.clocks().upsertTimer(t)
        if (start) scheduler.scheduleTimer(id, now + ms)
    }
    fun startTimer(t: TimerEntity) = viewModelScope.launch {
        val left = if (t.finished || t.remainingMs <= 0) t.durationMs else t.remainingMs
        val ends = System.currentTimeMillis() + left
        db.clocks().upsertTimer(t.copy(endsAtWall = ends, remainingMs = left, finished = false)); scheduler.scheduleTimer(t.id, ends)
    }
    fun pauseTimer(t: TimerEntity) = viewModelScope.launch {
        scheduler.cancelTimer(t.id)
        db.clocks().upsertTimer(t.copy(endsAtWall = null, remainingMs = TimerMath.remaining(t.endsAtWall, t.remainingMs, System.currentTimeMillis())))
    }
    fun resetTimer(t: TimerEntity) = viewModelScope.launch { scheduler.cancelTimer(t.id); db.clocks().upsertTimer(t.copy(endsAtWall = null, remainingMs = t.durationMs, finished = false)) }
    fun deleteTimer(t: TimerEntity) = viewModelScope.launch { scheduler.cancelTimer(t.id); db.clocks().deleteTimer(t.id) }

    // ---- alarms
    val alarms = db.alarms().alarms().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun saveAlarm(a: AlarmEntity, onScheduled: (LocalDateTime?) -> Unit) = viewModelScope.launch {
        val id = db.alarms().upsert(a.copy(snoozedUntil = null)).let { if (a.id != 0L) a.id else it }
        onScheduled(scheduler.schedule(db.alarms().alarm(id)!!))
    }
    fun setEnabled(a: AlarmEntity, on: Boolean, onScheduled: (LocalDateTime?) -> Unit) = saveAlarm(a.copy(enabled = on), onScheduled)
    fun deleteAlarm(a: AlarmEntity) = viewModelScope.launch { scheduler.cancelAlarm(a.id); db.alarms().delete(a.id) }

    // ---- pomodoro
    private val pomodoroState = PomodoroState(context)
    private val _pomodoro = MutableStateFlow(pomodoroState.read())
    val pomodoro = _pomodoro.asStateFlow()
    val pomodoroSessions = db.clocks().pomodoro().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun refreshPomodoro() { _pomodoro.value = pomodoroState.read() }
    private fun savePomodoro(r: PomodoroRun) { pomodoroState.write(r); _pomodoro.value = r }
    fun pomodoroStart() {
        val r = pomodoroState.read()
        val left = r.remainingMs ?: (r.minutesFor(r.phase) * 60_000L)
        val ends = System.currentTimeMillis() + left
        savePomodoro(r.copy(endsAtWall = ends, remainingMs = null)); scheduler.schedulePomodoro(ends)
    }
    fun pomodoroPause() {
        val r = pomodoroState.read(); val ends = r.endsAtWall ?: return
        scheduler.cancelPomodoro(); savePomodoro(r.copy(endsAtWall = null, remainingMs = (ends - System.currentTimeMillis()).coerceAtLeast(0)))
    }
    /** Ends the current phase now without recording it. */
    fun pomodoroSkip() {
        scheduler.cancelPomodoro()
        val r = pomodoroState.read()
        val completed = r.completedWork + if (r.phase == PomodoroPhase.Work) 1 else 0
        val next = PomodoroMath.nextPhase(r.phase, completed, r.longEvery)
        savePomodoro(r.copy(phase = next, completedWork = completed, endsAtWall = null, remainingMs = r.minutesFor(next) * 60_000L))
    }
    fun pomodoroReset() { scheduler.cancelPomodoro(); val r = pomodoroState.read(); savePomodoro(PomodoroRun(workMin = r.workMin, shortMin = r.shortMin, longMin = r.longMin, longEvery = r.longEvery, autoStart = r.autoStart)) }
    fun pomodoroSettings(work: Int, short: Int, long: Int, every: Int, auto: Boolean) {
        val r = pomodoroState.read()
        val changed = r.copy(workMin = work, shortMin = short, longMin = long, longEvery = every, autoStart = auto)
        // A phase that hasn't started picks up the new length straight away.
        savePomodoro(if (r.endsAtWall == null) changed.copy(remainingMs = changed.minutesFor(r.phase) * 60_000L) else changed)
    }
    fun clearPomodoroHistory() = viewModelScope.launch { db.clocks().clearPomodoro() }

    fun notificationsAllowed() = ReminderWorker.canPost(context)
    fun fullScreenAllowed() = AlarmReceiver.canUseFullScreen(context)
}

/**
 * Explains and fixes the two things that stop alarms and timers from ringing on time:
 * notification permission and (Android 12+) exact alarms.
 */
@Composable
internal fun RingingChecks(vm: ClockViewModel, alarms: Boolean) {
    val context = LocalContext.current
    val now = rememberNow(2_000) // re-check after the user returns from settings
    val permission = rememberNotificationPermission("Time Tools shows notifications to ring alarms and tell you when timers finish.")
    if (!vm.notificationsAllowed()) {
        PortfolioCard(Modifier.fillMaxWidth()) {
            InfoBanner("Notifications are off, so ${if (alarms) "alarms can't ring" else "you won't hear when time is up"}.", tone = BannerTone.Error)
            TertiaryButton("Allow notifications", permission.request)
        }
    } else if (!vm.scheduler.canScheduleExact()) {
        PortfolioCard(Modifier.fillMaxWidth()) {
            InfoBanner("“Alarms & reminders” access is off, so Android may ring a few minutes late.", tone = BannerTone.Warning)
            TertiaryButton("Allow exact timing", { vm.scheduler.exactAlarmSettingsIntent()?.let(context::startActivity) })
        }
    } else if (alarms && !vm.fullScreenAllowed()) {
        PortfolioCard(Modifier.fillMaxWidth()) {
            InfoBanner("Alarms will ring as a notification. To show them over the lock screen, allow full-screen alerts.", tone = BannerTone.Info)
            TertiaryButton("Open settings", { openNotificationSettings(context) })
        }
    }
}

// ================================================================ World Clock

@Composable
internal fun WorldClockScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val clocks by vm.clocks.collectAsStateWithLifecycle()
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var toRemove by remember { mutableStateOf<WorldClockEntity?>(null) }
    val now = rememberNow(1_000)
    val instant = Instant.ofEpochMilli(now)
    val home = ZoneId.systemDefault()

    WithFab("Add city", { adding = true }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PortfolioCard(Modifier.fillMaxWidth()) {
                    val local = instant.atZone(home)
                    Text(formatTime(local.toLocalTime(), use24) + if (use24) ":%02d".format(local.second) else "", style = MaterialTheme.typography.displaySmall.merge(NumericStyle))
                    Text(local.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")) + " · " + home.id.substringAfterLast('/').replace('_', ' ') + " · " + WorldClockMath.offsetLabel(home, instant),
                        style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
                }
            }
            val list = clocks.orEmpty()
            if (clocks != null && list.isEmpty()) item { EmptyState("No cities yet", "Add cities to see their time and how far ahead or behind they are.", icon = Icons.Outlined.Language) }
            items(list, key = { it.zoneId }) { c ->
                val z = runCatching { ZoneId.of(c.zoneId) }.getOrNull() ?: return@items
                val t = instant.atZone(z)
                Surface(shape = MaterialTheme.shapes.large, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.titleSmall)
                            Text(listOf(WorldClockMath.dayLabel(z, home, instant), WorldClockMath.difference(z, home, instant), WorldClockMath.offsetLabel(z, instant)).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        Text(formatTime(t.toLocalTime(), use24), style = MaterialTheme.typography.headlineSmall.merge(NumericStyle))
                        IconButton(onClick = { toRemove = c }) { Icon(Icons.Outlined.DeleteOutline, "Remove ${c.label}") }
                    }
                }
            }
        }
    }
    if (adding) {
        var query by remember { mutableStateOf("") }
        val results = remember(query) { WorldClockMath.search(query).take(60) }
        val existing = clocks.orEmpty().map { it.zoneId }.toSet()
        BottomSheet({ adding = false }, "Add a city") {
            SearchBar(query, { query = it }, placeholder = "Search city or time zone")
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(results, key = { it.city + it.zoneId }) { cz ->
                    val z = ZoneId.of(cz.zoneId)
                    com.yourstudio.shared.designsystem.component.ListRow(cz.city, subtitle = cz.zoneId.replace('_', ' ') + " · " + WorldClockMath.offsetLabel(z, instant),
                        trailing = { if (cz.zoneId in existing) Text("Added", color = Portfolio.colors.textSecondary, style = MaterialTheme.typography.labelMedium) },
                        onClick = { if (cz.zoneId !in existing) vm.addClock(cz.zoneId, cz.city); adding = false })
                    HorizontalDivider(color = Portfolio.colors.border)
                }
            }
        }
    }
    toRemove?.let { c -> ConfirmationDialog("Remove ${c.label}?", "It's removed from your world clock.", "Remove", { vm.removeClock(c.zoneId) }, { toRemove = null }) }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Stopwatch

@Composable
internal fun StopwatchScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val sw by vm.stopwatch.collectAsStateWithLifecycle()
    val now = rememberNow(if (sw.running) 50 else 1_000)
    val elapsed = TimerMath.stopwatchElapsed(sw.running, sw.accumulatedMs, sw.startedWall, now)
    val splits = sw.laps.split(',').mapNotNull { it.toLongOrNull() }
    val laps = TimerMath.lapDurations(splits)
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(TimerMath.format(elapsed, showTenths = true), style = MaterialTheme.typography.displaySmall.merge(NumericStyle).copy(fontSize = 56.sp),
            modifier = Modifier.padding(vertical = 24.dp).semantics { contentDescription = "Elapsed " + TimerMath.format(elapsed) })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (sw.running) {
                SecondaryButton("Lap", vm::swLap, Modifier.weight(1f), icon = Icons.Outlined.Flag)
                PrimaryButton("Pause", vm::swPause, Modifier.weight(1f), icon = Icons.Outlined.Pause)
            } else {
                SecondaryButton("Reset", vm::swReset, Modifier.weight(1f), enabled = elapsed > 0, icon = Icons.Outlined.Refresh)
                PrimaryButton(if (elapsed > 0) "Resume" else "Start", vm::swStart, Modifier.weight(1f), icon = Icons.Outlined.PlayArrow)
            }
        }
        InfoBanner("Keeps counting even if you close the app.", Modifier.padding(top = 12.dp))
        if (laps.isNotEmpty()) {
            val fastest = laps.minOrNull(); val slowest = laps.maxOrNull()
            LazyColumn(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                items(laps.indices.reversed().toList()) { i ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text("Lap ${i + 1}", Modifier.weight(1f))
                        Text(TimerMath.format(laps[i], true), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.merge(NumericStyle),
                            color = when { laps.size > 1 && laps[i] == fastest -> Portfolio.colors.successText; laps.size > 1 && laps[i] == slowest -> Portfolio.colors.errorText; else -> Portfolio.colors.textPrimary })
                        Text(TimerMath.format(splits[i], true), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = Portfolio.colors.textSecondary)
                    }
                    HorizontalDivider(color = Portfolio.colors.border)
                }
            }
            TertiaryButton("Copy laps", { host.copy("Laps", laps.mapIndexed { i, l -> "Lap ${i + 1}: ${TimerMath.format(l, true)}" }.joinToString("\n")) })
        }
    }
}

// ================================================================ Multi Timer

private val TimerPresets = listOf(1, 3, 5, 10, 15, 25, 30, 45, 60)

@Composable
internal fun TimersScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val timers by vm.timers.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    val now = rememberNow(250)
    WithFab("New timer", { adding = true }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { RingingChecks(vm, alarms = false) }
            val list = timers.orEmpty()
            if (timers != null && list.isEmpty()) item { EmptyState("No timers", "Run several timers at once — cooking, laundry, study breaks — each with its own label.", icon = Icons.Outlined.Timer) }
            items(list, key = { it.id }) { t ->
                val left = TimerMath.remaining(t.endsAtWall, t.remainingMs, now)
                val running = t.endsAtWall != null && left > 0
                PortfolioCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.label.ifBlank { "Timer" }, style = MaterialTheme.typography.titleSmall)
                            Text(if (t.finished || (t.endsAtWall != null && left == 0L)) "Done" else TimerMath.format(left),
                                style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), color = if (t.finished) Portfolio.colors.successText else Portfolio.colors.textPrimary)
                            Text("of ${TimerMath.format(t.durationMs)}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        if (running) IconButton(onClick = { vm.pauseTimer(t) }) { Icon(Icons.Outlined.Pause, "Pause ${t.label}") }
                        else IconButton(onClick = { vm.startTimer(t) }) { Icon(Icons.Outlined.PlayArrow, if (t.finished) "Restart ${t.label}" else "Start ${t.label}") }
                        IconButton(onClick = { vm.resetTimer(t) }) { Icon(Icons.Outlined.Refresh, "Reset ${t.label}") }
                        IconButton(onClick = { vm.deleteTimer(t) }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${t.label}") }
                    }
                    LinearProgressIndicator({ if (t.durationMs == 0L) 0f else 1f - left / t.durationMs.toFloat() }, Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = Portfolio.colors.primary, trackColor = Portfolio.colors.surfaceMuted)
                }
            }
        }
    }
    if (adding) {
        var label by remember { mutableStateOf("") }
        var h by remember { mutableStateOf("") }; var m by remember { mutableStateOf("") }; var s by remember { mutableStateOf("") }
        val ms = ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000
        BottomSheet({ adding = false }, "New timer") {
            InputField(label, { label = it.take(40) }, "Label (e.g. Rice, Laundry)")
            ChipPicker(TimerPresets, null, { "$it min" }, { h = ""; m = "$it"; s = "" })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(h, { h = it.take(2) }, "Hours", Modifier.weight(1f), allowDecimal = false)
                NumberInput(m, { m = it.take(3) }, "Minutes", Modifier.weight(1f), allowDecimal = false)
                NumberInput(s, { s = it.take(3) }, "Seconds", Modifier.weight(1f), allowDecimal = false)
            }
            if (ms > 24 * 3_600_000L) InfoBanner("Timers can be up to 24 hours.", tone = BannerTone.Error)
            PrimaryButton("Start timer", { vm.addTimer(label, ms, start = true); adding = false }, enabled = ms in 1_000..(24 * 3_600_000L))
            SecondaryButton("Save without starting", { vm.addTimer(label, ms, start = false); adding = false }, Modifier.fillMaxWidth(), enabled = ms in 1_000..(24 * 3_600_000L))
        }
    }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Alarm Manager

@Composable
internal fun AlarmsScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var toDelete by remember { mutableStateOf<AlarmEntity?>(null) }
    val permission = rememberNotificationPermission("Alarms ring through a notification, so Time Tools needs permission to show notifications.")
    fun announce(at: LocalDateTime?) { if (at != null) host.toast("Alarm in " + AlarmMath.untilText(LocalDateTime.now(), at)) }

    WithFab("New alarm", { editing = AlarmEntity(hour = 7, minute = 0) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { RingingChecks(vm, alarms = true) }
            val list = alarms.orEmpty()
            if (alarms != null && list.isEmpty()) item { EmptyState("No alarms", "Set one-time or repeating alarms with a label and snooze length.", icon = Icons.Outlined.AlarmAdd) }
            items(list, key = { it.id }) { a ->
                val next = if (a.enabled) AlarmMath.next(a.hour, a.minute, a.days, LocalDateTime.now()) else null
                Surface(onClick = { editing = a }, shape = MaterialTheme.shapes.large, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(formatTime(LocalTime.of(a.hour, a.minute), use24), style = MaterialTheme.typography.headlineMedium.merge(NumericStyle),
                                color = if (a.enabled) Portfolio.colors.textPrimary else Portfolio.colors.textSecondary)
                            Text(listOf(a.label, AlarmMath.describeDays(a.days), next?.let { "in " + AlarmMath.untilText(LocalDateTime.now(), it) }.orEmpty())
                                .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        Switch(a.enabled, { on -> vm.setEnabled(a, on, ::announce); if (on && !permission.isGranted()) permission.request() },
                            Modifier.semantics { contentDescription = "Alarm ${formatTime(LocalTime.of(a.hour, a.minute), use24)} on" })
                    }
                }
            }
        }
    }
    editing?.let { e ->
        var time by remember { mutableStateOf(LocalTime.of(e.hour, e.minute)) }
        var days by remember { mutableStateOf(AlarmMath.daysOf(e.days)) }
        var label by remember { mutableStateOf(e.label) }
        var snooze by remember { mutableStateOf(e.snoozeMinutes) }
        BottomSheet({ editing = null }, if (e.id == 0L) "New alarm" else "Edit alarm") {
            TimeField(time, { time = it }, "Time", use24)
            Text("Repeat", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DayOfWeek.entries.forEach { d -> FilterChip(d in days, { days = if (d in days) days - d else days + d }, label = { Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault())) }) }
            }
            Text(if (days.isEmpty()) "Rings once" else AlarmMath.describeDays(AlarmMath.maskOf(days)), style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            InputField(label, { label = it.take(40) }, "Label (optional)")
            Text("Snooze: $snooze min", style = MaterialTheme.typography.labelLarge)
            ChipPicker(listOf(5, 10, 15, 20, 30), snooze, { "$it" }, { snooze = it })
            PrimaryButton("Save", {
                vm.saveAlarm(e.copy(hour = time.hour, minute = time.minute, days = AlarmMath.maskOf(days), label = label.trim(), snoozeMinutes = snooze, enabled = true), ::announce)
                if (!permission.isGranted()) permission.request()
                editing = null
            })
            if (e.id != 0L) SecondaryButton("Delete alarm", { toDelete = e; editing = null }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
    }
    toDelete?.let { a -> ConfirmationDialog("Delete alarm?", "It won't ring again.", "Delete", { vm.deleteAlarm(a) }, { toDelete = null }, destructive = true) }
}

// ================================================================ Pomodoro

@Composable
internal fun PomodoroScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val r by vm.pomodoro.collectAsStateWithLifecycle()
    val sessions by vm.pomodoroSessions.collectAsStateWithLifecycle()
    val now = rememberNow(500)
    LaunchedEffect(now / 2000) { vm.refreshPomodoro() } // picks up phase changes made by the alarm receiver
    var settings by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val total = r.minutesFor(r.phase) * 60_000L
    val left = r.endsAtWall?.let { (it - now).coerceAtLeast(0) } ?: r.remainingMs ?: total
    val running = r.endsAtWall != null
    val today = LocalDate.now()
    val todayWork = sessions.filter { it.kind == PomodoroPhase.Work.name && Instant.ofEpochMilli(it.endedAt).atZone(ZoneId.systemDefault()).toLocalDate() == today }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item { RingingChecks(vm, alarms = false) }
        item {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(240.dp)) {
                CircularProgressIndicator({ if (total == 0L) 0f else 1f - left / total.toFloat() }, Modifier.size(240.dp), strokeWidth = 10.dp,
                    color = if (r.phase == PomodoroPhase.Work) Portfolio.colors.primary else Portfolio.colors.success, trackColor = Portfolio.colors.surfaceMuted)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(r.phase.label, style = MaterialTheme.typography.titleMedium, color = Portfolio.colors.textSecondary)
                    Text(TimerMath.format(left), style = MaterialTheme.typography.displaySmall.merge(NumericStyle))
                    Text("Session ${r.completedWork % r.longEvery + if (r.phase == PomodoroPhase.Work) 1 else 0} of ${r.longEvery}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Reset", vm::pomodoroReset, Modifier.weight(1f), icon = Icons.Outlined.Refresh)
                if (running) PrimaryButton("Pause", vm::pomodoroPause, Modifier.weight(1f), icon = Icons.Outlined.Pause)
                else PrimaryButton(if (r.remainingMs != null && r.remainingMs != total) "Resume" else "Start", vm::pomodoroStart, Modifier.weight(1f), icon = Icons.Outlined.PlayArrow)
                SecondaryButton("Skip", vm::pomodoroSkip, Modifier.weight(1f), icon = Icons.Outlined.SkipNext)
            }
        }
        item {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Text("Today: ${todayWork.size} focus session${if (todayWork.size == 1) "" else "s"} · ${todayWork.sumOf { it.minutes }} min", style = MaterialTheme.typography.titleSmall)
                Text("${r.workMin} min focus · ${r.shortMin} min short break · ${r.longMin} min long break every ${r.longEvery}" + if (r.autoStart) " · auto-start" else "",
                    style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                TertiaryButton("Change durations", { settings = true })
            }
        }
        if (sessions.isNotEmpty()) {
            item { SectionTitle("History", action = { TertiaryButton("Clear", { confirmClear = true }) }) }
            val byDay = sessions.filter { it.kind == PomodoroPhase.Work.name }.groupBy { Instant.ofEpochMilli(it.endedAt).atZone(ZoneId.systemDefault()).toLocalDate() }.toList().take(14)
            items(byDay) { (d, list) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(d.format(DateTimeFormatter.ofPattern("EEE, d MMM")), Modifier.weight(1f))
                    Text("${list.size} × focus · ${list.sumOf { it.minutes }} min", style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
                }
            }
        }
    }
    if (settings) {
        var work by remember { mutableStateOf(r.workMin.toFloat()) }; var short by remember { mutableStateOf(r.shortMin.toFloat()) }
        var long by remember { mutableStateOf(r.longMin.toFloat()) }; var every by remember { mutableStateOf(r.longEvery.toFloat()) }
        var auto by remember { mutableStateOf(r.autoStart) }
        BottomSheet({ settings = false }, "Pomodoro durations") {
            Text("Focus: ${work.toInt()} min"); Slider(work, { work = it }, valueRange = 5f..90f, steps = 16)
            Text("Short break: ${short.toInt()} min"); Slider(short, { short = it }, valueRange = 1f..30f, steps = 28)
            Text("Long break: ${long.toInt()} min"); Slider(long, { long = it }, valueRange = 5f..60f, steps = 10)
            Text("Long break after every ${every.toInt()} focus sessions"); Slider(every, { every = it }, valueRange = 2f..8f, steps = 5)
            SwitchRow("Start the next phase automatically", auto, { auto = it })
            PrimaryButton("Save", { vm.pomodoroSettings(work.toInt(), short.toInt(), long.toInt(), every.toInt(), auto); settings = false })
        }
    }
    if (confirmClear) ConfirmationDialog("Clear Pomodoro history?", "All recorded sessions are deleted.", "Clear", vm::clearPomodoroHistory, { confirmClear = false }, destructive = true)
    @Suppress("UNUSED_EXPRESSION") host
}

/** Full-screen body with an "Add" button pinned bottom-right. */
@Composable
internal fun WithFab(label: String, onAdd: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        content()
        androidx.compose.material3.ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text(label) },
            containerColor = Portfolio.colors.primary, contentColor = Portfolio.colors.onPrimary, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
}

