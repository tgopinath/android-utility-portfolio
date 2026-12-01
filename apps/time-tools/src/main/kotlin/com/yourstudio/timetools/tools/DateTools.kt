package com.yourstudio.timetools.tools

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.time.StreakMath
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.DateField
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.MonthCalendar
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.TimeField
import com.yourstudio.shared.designsystem.component.formatDate
import com.yourstudio.shared.designsystem.component.formatTime
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.notifications.rememberNotificationPermission
import com.yourstudio.shared.preferences.UserPreferencesRepository
import com.yourstudio.timetools.data.AnniversaryEntity
import com.yourstudio.timetools.data.BirthdayEntity
import com.yourstudio.timetools.data.CountdownEntity
import com.yourstudio.timetools.data.EventEntity
import com.yourstudio.timetools.data.MilestoneEntity
import com.yourstudio.timetools.data.StreakActivityEntity
import com.yourstudio.timetools.data.StreakCheckEntity
import com.yourstudio.timetools.data.TimeDatabase
import com.yourstudio.timetools.data.TimeReminderGate
import com.yourstudio.timetools.domain.DateMath
import com.yourstudio.timetools.domain.MilestoneMath
import com.yourstudio.timetools.domain.MilestoneUnit
import com.yourstudio.timetools.widget.CountdownWidget
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

private fun plural(n: Long, one: String) = "$n $one" + if (n == 1L) "" else "s"
private fun daysText(n: Long) = when (n) { 0L -> "Today"; 1L -> "Tomorrow"; else -> "In $n days" }

@HiltViewModel
class DatesViewModel @Inject constructor(
    private val db: TimeDatabase,
    private val gate: TimeReminderGate,
    prefs: UserPreferencesRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
    val use24h = prefs.preferences.map { it.use24HourClock }.state(false)

    val birthdays = db.dates().birthdays().state(null)
    fun saveBirthday(b: BirthdayEntity) = viewModelScope.launch {
        val id = db.dates().upsertBirthday(b).let { if (b.id != 0L) b.id else it }
        gate.sync("bday-$id", db.dates().birthday(id)?.takeIf { it.remind }?.let(TimeReminderGate::spec))
    }
    fun deleteBirthday(b: BirthdayEntity) = viewModelScope.launch { gate.sync("bday-${b.id}", null); db.dates().deleteBirthday(b.id) }

    val anniversaries = db.dates().anniversaries().state(null)
    fun saveAnniversary(a: AnniversaryEntity) = viewModelScope.launch {
        val id = db.dates().upsertAnniversary(a).let { if (a.id != 0L) a.id else it }
        gate.sync("anniv-$id", db.dates().anniversary(id)?.takeIf { it.remind }?.let(TimeReminderGate::spec))
    }
    fun deleteAnniversary(a: AnniversaryEntity) = viewModelScope.launch { gate.sync("anniv-${a.id}", null); db.dates().deleteAnniversary(a.id) }

    val countdowns = db.dates().countdowns().state(null)
    private fun widget() = viewModelScope.launch { runCatching { CountdownWidget().updateAll(context) } }
    fun saveCountdown(c: CountdownEntity) = viewModelScope.launch { db.dates().upsertCountdown(c); widget() }
    fun deleteCountdown(c: CountdownEntity) = viewModelScope.launch { db.dates().deleteCountdown(c.id); widget() }

    val month = MutableStateFlow(YearMonth.now())
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val monthEvents = month.flatMapLatest { m -> db.dates().events(m.atDay(1).toString(), m.atEndOfMonth().toString()) }.state(emptyList())
    fun saveEvent(e: EventEntity) = viewModelScope.launch {
        val id = db.dates().upsertEvent(e).let { if (e.id != 0L) e.id else it }
        gate.sync("event-$id", db.dates().event(id)?.let(TimeReminderGate::spec))
    }
    fun deleteEvent(e: EventEntity) = viewModelScope.launch { gate.sync("event-${e.id}", null); db.dates().deleteEvent(e.id) }

    val milestones = db.dates().milestones().state(emptyList())
    fun addMilestone(label: String, amount: Long, unit: MilestoneUnit) = viewModelScope.launch { db.dates().addMilestone(MilestoneEntity(label = label, amount = amount, unit = unit.name)) }
    fun deleteMilestone(id: Long) = viewModelScope.launch { db.dates().deleteMilestone(id) }

    val activities = combine(db.dates().activities(), db.dates().checks()) { acts, checks ->
        val by = checks.groupBy({ it.activityId }, { LocalDate.parse(it.date) })
        acts.map { it to by[it.id].orEmpty().toSet() }
    }.state(null)
    fun addActivity(name: String) = viewModelScope.launch { db.dates().addActivity(StreakActivityEntity(name = name.trim(), createdOn = LocalDate.now().toString())) }
    fun renameActivity(id: Long, name: String) = viewModelScope.launch { db.dates().renameActivity(id, name.trim()) }
    fun deleteActivity(id: Long) = viewModelScope.launch { db.dates().deleteActivity(id) }
    fun toggleDay(id: Long, d: LocalDate, done: Boolean) = viewModelScope.launch {
        if (d.isAfter(LocalDate.now())) return@launch
        val c = StreakCheckEntity(id, d.toString()); if (done) db.dates().uncheck(c) else db.dates().check(c)
    }
}

/** Reminder on/off plus "how many days before"; asks for notification permission when switched on. */
@Composable
private fun ReminderControls(remind: Boolean, daysBefore: Int, onRemind: (Boolean) -> Unit, onDays: (Int) -> Unit) {
    val permission = rememberNotificationPermission("Time Tools reminds you at 9 am so you don't miss the day.")
    SwitchRow("Remind me", remind, { on -> onRemind(on); if (on && !permission.isGranted()) permission.request() }, supporting = "At 9:00 am")
    if (remind) ChipPicker(listOf(0, 1, 3, 7), daysBefore, { if (it == 0) "On the day" else "$it day${if (it == 1) "" else "s"} before" }, onDays)
}

// ================================================================ Birthdays

@Composable
internal fun BirthdaysScreen(host: ToolHost, vm: DatesViewModel = hiltViewModel()) {
    val list by vm.birthdays.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<BirthdayEntity?>(null) }
    var toDelete by remember { mutableStateOf<BirthdayEntity?>(null) }
    val today = LocalDate.now()
    val sorted = list.orEmpty().map { it to DateMath.nextOccurrence(it.month, it.day, today) }.sortedBy { it.second }
    WithFab("Add birthday", { editing = BirthdayEntity(name = "", month = today.monthValue, day = today.dayOfMonth) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list != null && sorted.isEmpty()) item { EmptyState("No birthdays yet", "Add family and friends and get a reminder on the day — or a few days before.", icon = Icons.Outlined.Cake) }
            items(sorted, key = { it.first.id }) { (b, next) ->
                val days = DateMath.daysUntil(next, today)
                val age = DateMath.yearsOn(b.year, next)
                Surface(onClick = { editing = b }, shape = MaterialTheme.shapes.large, color = if (days == 0L) Portfolio.colors.primaryContainer else Portfolio.colors.surface,
                    border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.name, style = MaterialTheme.typography.titleSmall)
                            Text(next.format(DateTimeFormatter.ofPattern("EEE, d MMM")) + (age?.let { " · turns $it" } ?: "") + if (b.remind) " · 🔔" else "",
                                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        Text(daysText(days), style = MaterialTheme.typography.titleSmall, color = if (days <= 7) Portfolio.colors.primary else Portfolio.colors.textSecondary)
                    }
                }
            }
        }
    }
    editing?.let { e ->
        var name by remember { mutableStateOf(e.name) }
        var month by remember { mutableStateOf(e.month) }; var day by remember { mutableStateOf(e.day.toString()) }
        var year by remember { mutableStateOf(if (e.year > 0) e.year.toString() else "") }
        var remind by remember { mutableStateOf(e.remind) }; var before by remember { mutableStateOf(e.daysBefore) }
        val maxDay = Month.of(month).maxLength()
        val d = day.toIntOrNull()
        val y = year.toIntOrNull()
        val dayErr = if (d == null || d !in 1..maxDay) "1–$maxDay" else if (y != null && !java.time.Year.isLeap(y.toLong()) && month == 2 && d == 29) "${y} isn't a leap year" else null
        val yearErr = if (year.isNotBlank() && (y == null || y < 1900 || y > today.year)) "1900–${today.year}" else null
        BottomSheet({ editing = null }, if (e.id == 0L) "Add birthday" else "Edit birthday") {
            InputField(name, { name = it.take(60) }, "Name")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(day, { day = it.take(2) }, "Day", Modifier.weight(0.6f), allowDecimal = false, error = dayErr)
                DropdownPicker((1..12).toList(), month, "Month", { Month.of(it).getDisplayName(TextStyle.SHORT, Locale.getDefault()) }, { month = it }, Modifier.weight(1f))
                NumberInput(year, { year = it.take(4) }, "Year (optional)", Modifier.weight(1f), allowDecimal = false, error = yearErr)
            }
            ReminderControls(remind, before, { remind = it }, { before = it })
            PrimaryButton("Save", { vm.saveBirthday(e.copy(name = name.trim(), month = month, day = d!!, year = y ?: 0, remind = remind, daysBefore = before)); editing = null },
                enabled = name.isNotBlank() && dayErr == null && yearErr == null)
            if (e.id != 0L) SecondaryButton("Delete", { toDelete = e; editing = null }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
    }
    toDelete?.let { b -> ConfirmationDialog("Delete ${b.name}'s birthday?", "Its reminder is cancelled too.", "Delete", { vm.deleteBirthday(b) }, { toDelete = null }, destructive = true) }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Anniversaries

@Composable
internal fun AnniversariesScreen(host: ToolHost, vm: DatesViewModel = hiltViewModel()) {
    val list by vm.anniversaries.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<AnniversaryEntity?>(null) }
    var toDelete by remember { mutableStateOf<AnniversaryEntity?>(null) }
    val today = LocalDate.now()
    val sorted = list.orEmpty().map { a -> val d = LocalDate.parse(a.date); Triple(a, d, DateMath.nextOccurrence(d.monthValue, d.dayOfMonth, today)) }.sortedBy { it.third }
    WithFab("Add event", { editing = AnniversaryEntity(title = "", date = today.toString()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list != null && sorted.isEmpty()) item { EmptyState("No anniversaries yet", "Weddings, work anniversaries, special days — remembered every year.", icon = Icons.Outlined.Celebration) }
            items(sorted, key = { it.first.id }) { (a, start, next) ->
                val years = next.year - start.year
                val days = DateMath.daysUntil(next, today)
                Surface(onClick = { editing = a }, shape = MaterialTheme.shapes.large, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.title, style = MaterialTheme.typography.titleSmall)
                            Text("Since ${formatDate(start)}" + (if (years > 0) " · $years ${if (years == 1) "year" else "years"} on ${next.format(DateTimeFormatter.ofPattern("d MMM"))}" else "") + if (a.remind) " · 🔔" else "",
                                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        Text(daysText(days), style = MaterialTheme.typography.titleSmall, color = if (days <= 7) Portfolio.colors.primary else Portfolio.colors.textSecondary)
                    }
                }
            }
        }
    }
    editing?.let { e ->
        var title by remember { mutableStateOf(e.title) }; var date by remember { mutableStateOf(LocalDate.parse(e.date)) }
        var remind by remember { mutableStateOf(e.remind) }; var before by remember { mutableStateOf(e.daysBefore) }
        BottomSheet({ editing = null }, if (e.id == 0L) "Add anniversary" else "Edit anniversary") {
            InputField(title, { title = it.take(60) }, "What (e.g. Wedding anniversary)")
            DateField(date, { date = it }, "Original date")
            ReminderControls(remind, before, { remind = it }, { before = it })
            PrimaryButton("Save", { vm.saveAnniversary(e.copy(title = title.trim(), date = date.toString(), remind = remind, daysBefore = before)); editing = null }, enabled = title.isNotBlank())
            if (e.id != 0L) SecondaryButton("Delete", { toDelete = e; editing = null }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
    }
    toDelete?.let { a -> ConfirmationDialog("Delete “${a.title}”?", "Its reminder is cancelled too.", "Delete", { vm.deleteAnniversary(a) }, { toDelete = null }, destructive = true) }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Countdowns

@Composable
internal fun CountdownsScreen(host: ToolHost, vm: DatesViewModel = hiltViewModel()) {
    val list by vm.countdowns.collectAsStateWithLifecycle()
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<CountdownEntity?>(null) }
    var toDelete by remember { mutableStateOf<CountdownEntity?>(null) }
    val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(rememberNow(1_000)), java.time.ZoneId.systemDefault())
    WithFab("New countdown", { editing = CountdownEntity(title = "", target = LocalDate.now().plusDays(30).atStartOfDay().toString()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { InfoBanner("Add the “Countdowns” widget from your home screen's widget list to see these at a glance.") }
            if (list != null && list.orEmpty().isEmpty()) item { EmptyState("No countdowns", "Count down to trips, exams, festivals or launches.", icon = Icons.Outlined.HourglassTop) }
            items(list.orEmpty(), key = { it.id }) { c ->
                val target = LocalDateTime.parse(c.target)
                val r = DateMath.remaining(target, now)
                PortfolioCard(Modifier.fillMaxWidth(), onClick = { editing = c }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (c.pinned) Icon(Icons.Filled.PushPin, "Pinned", tint = Portfolio.colors.primary)
                    }
                    Text(if (r.passed) "${plural(r.days, "day")} ago" else "${r.days} d  ${r.hours} h  ${r.minutes} m",
                        style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), color = if (r.passed) Portfolio.colors.textSecondary else Portfolio.colors.textPrimary)
                    Text(formatDate(target.toLocalDate()) + (if (target.toLocalTime() != LocalTime.MIDNIGHT) ", " + formatTime(target.toLocalTime(), use24) else ""),
                        style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                }
            }
        }
    }
    editing?.let { e ->
        val t0 = LocalDateTime.parse(e.target)
        var title by remember { mutableStateOf(e.title) }; var date by remember { mutableStateOf(t0.toLocalDate()) }
        var time by remember { mutableStateOf(t0.toLocalTime()) }; var pinned by remember { mutableStateOf(e.pinned) }
        BottomSheet({ editing = null }, if (e.id == 0L) "New countdown" else "Edit countdown") {
            InputField(title, { title = it.take(60) }, "Event")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(date, { date = it }, "Date", Modifier.weight(1f)); TimeField(time, { time = it }, "Time", use24, Modifier.weight(1f))
            }
            SwitchRow("Pin to the top and the widget", pinned, { pinned = it })
            PrimaryButton("Save", { vm.saveCountdown(e.copy(title = title.trim(), target = LocalDateTime.of(date, time).toString(), pinned = pinned)); editing = null }, enabled = title.isNotBlank())
            if (e.id != 0L) SecondaryButton("Delete", { toDelete = e; editing = null }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
    }
    toDelete?.let { c -> ConfirmationDialog("Delete “${c.title}”?", "The countdown is removed.", "Delete", { vm.deleteCountdown(c) }, { toDelete = null }, destructive = true) }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Calendar Planner

private val RemindOptions = listOf<Int?>(null, 0, 10, 30, 60, 1440)
private fun remindLabel(m: Int?) = when (m) { null -> "No reminder"; 0 -> "At start"; 1440 -> "1 day before"; 60 -> "1 hour before"; else -> "$m min before" }

@Composable
internal fun CalendarScreen(host: ToolHost, vm: DatesViewModel = hiltViewModel()) {
    val month by vm.month.collectAsStateWithLifecycle()
    val events by vm.monthEvents.collectAsStateWithLifecycle()
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var editing by remember { mutableStateOf<EventEntity?>(null) }
    val today = LocalDate.now()
    val dayEvents = events.filter { it.date == selected.toString() }
    WithFab("New event", { editing = EventEntity(date = selected.toString(), title = "") }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PortfolioCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { vm.month.value = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous month") }
                        Text(month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = { vm.month.value = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next month") }
                    }
                    MonthCalendar(month, emptySet(), today, dotted = events.map { LocalDate.parse(it.date) }.toSet(), selected = selected, allowFuture = true) { selected = it }
                    if (month != YearMonth.now()) TertiaryButton("Today", { vm.month.value = YearMonth.now(); selected = today })
                }
            }
            item { SectionTitle(selected.format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))) }
            if (dayEvents.isEmpty()) item { Text("No events. Tap “New event” to add one.", color = Portfolio.colors.textSecondary) }
            items(dayEvents, key = { it.id }) { e ->
                Surface(onClick = { editing = e }, shape = MaterialTheme.shapes.medium, color = Portfolio.colors.primaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(12.dp)) {
                        Column(Modifier.padding(end = 12.dp)) {
                            Text(e.start?.let { formatTime(LocalTime.parse(it), use24) } ?: "All day", style = MaterialTheme.typography.labelLarge)
                            e.end?.let { Text(formatTime(LocalTime.parse(it), use24), style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = MaterialTheme.typography.titleSmall)
                            if (e.notes.isNotBlank()) Text(e.notes, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (e.remindBefore != null) Text("🔔 " + remindLabel(e.remindBefore), style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
                        }
                    }
                }
            }
            item { InfoBanner("Events are stored only in Time Tools, not in your Google or phone calendar.") }
        }
    }
    editing?.let { e ->
        var title by remember { mutableStateOf(e.title) }; var notes by remember { mutableStateOf(e.notes) }
        var date by remember { mutableStateOf(LocalDate.parse(e.date)) }
        var allDay by remember { mutableStateOf(e.start == null) }
        var start by remember { mutableStateOf(e.start?.let(LocalTime::parse) ?: LocalTime.of(10, 0)) }
        var end by remember { mutableStateOf(e.end?.let(LocalTime::parse) ?: LocalTime.of(11, 0)) }
        var remind by remember { mutableStateOf(e.remindBefore) }
        var confirmDelete by remember { mutableStateOf(false) }
        val permission = rememberNotificationPermission("Time Tools needs notifications to remind you before events.")
        val endErr = if (!allDay && !end.isAfter(start)) "End must be after the start" else null
        BottomSheet({ editing = null }, if (e.id == 0L) "New event" else "Edit event") {
            InputField(title, { title = it.take(80) }, "Title")
            DateField(date, { date = it }, "Date")
            SwitchRow("All day", allDay, { allDay = it })
            if (!allDay) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeField(start, { start = it }, "Start", use24, Modifier.weight(1f)); TimeField(end, { end = it }, "End", use24, Modifier.weight(1f), error = endErr)
            }
            DropdownPicker(if (allDay) listOf(null, 0) else RemindOptions, remind, "Reminder", { if (allDay && it == 0) "At 9:00 am that day" else remindLabel(it) }, { remind = it })
            InputField(notes, { notes = it.take(300) }, "Notes (optional)", singleLine = false, minLines = 2)
            PrimaryButton("Save", {
                vm.saveEvent(e.copy(title = title.trim(), notes = notes.trim(), date = date.toString(), start = if (allDay) null else start.toString(), end = if (allDay) null else end.toString(),
                    remindBefore = if (allDay && remind != null) 0 else remind))
                if (remind != null && !permission.isGranted()) permission.request()
                selected = date; editing = null
            }, enabled = title.isNotBlank() && endErr == null)
            if (e.id != 0L) SecondaryButton("Delete event", { confirmDelete = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
        if (confirmDelete) ConfirmationDialog("Delete event?", "“${e.title}” and its reminder are removed.", "Delete", { vm.deleteEvent(e); editing = null }, { confirmDelete = false }, destructive = true)
    }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Age Milestones

@Composable
internal fun MilestonesScreen(host: ToolHost, vm: DatesViewModel = hiltViewModel()) {
    val custom by vm.milestones.collectAsStateWithLifecycle()
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    val p = host.restoredPayload?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
    var birthDate by rememberSaveable { mutableStateOf(p?.optString("date")?.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)) }
    var birthTime by rememberSaveable { mutableStateOf(p?.optString("time")?.takeIf { it.isNotEmpty() }?.let(LocalTime::parse) ?: LocalTime.MIDNIGHT) }
    var adding by remember { mutableStateOf(false) }
    val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(rememberNow(1_000)), java.time.ZoneId.systemDefault())

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(host.tool.description, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(birthDate, { birthDate = it }, "Date of birth", Modifier.weight(1f))
                TimeField(birthTime, { birthTime = it }, "Time (optional)", use24, Modifier.weight(1f))
            }
        }
        val b = birthDate
        if (b == null) { item { InfoBanner("Choose a date of birth to see your milestones.") }; return@LazyColumn }
        val birth = b.atTime(birthTime)
        if (birth.isAfter(now)) { item { InfoBanner("The date of birth is in the future.", tone = BannerTone.Error) }; return@LazyColumn }
        val lived = MilestoneMath.lived(birth, now)
        item {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Text("You've lived", style = MaterialTheme.typography.labelLarge, color = Portfolio.colors.textSecondary)
                listOf(MilestoneUnit.Days, MilestoneUnit.Weeks, MilestoneUnit.Months, MilestoneUnit.Hours, MilestoneUnit.Minutes, MilestoneUnit.Seconds).forEach { u ->
                    Row { Text(u.label.replaceFirstChar { it.uppercase() }, Modifier.weight(1f)); Text("%,d".format(lived.getValue(u)), style = MaterialTheme.typography.titleSmall.merge(NumericStyle)) }
                }
            }
        }
        val all = MilestoneMath.Builtin.map { (a, u) -> com.yourstudio.timetools.domain.Milestone(MilestoneMath.label(a, u), a, u, MilestoneMath.reachedAt(birth, a, u)) } +
            custom.mapNotNull { m -> runCatching { MilestoneUnit.valueOf(m.unit) }.getOrNull()?.let { u -> com.yourstudio.timetools.domain.Milestone(m.label, m.amount, u, MilestoneMath.reachedAt(birth, m.amount, u), true, m.id) } }
        val upcoming = all.filter { it.at.isAfter(now) }.sortedBy { it.at }
        val past = all.filter { !it.at.isAfter(now) }.sortedByDescending { it.at }
        item {
            SectionTitle("Coming up", action = { TertiaryButton("Add your own", { adding = true }) })
        }
        items(upcoming.take(8)) { m -> MilestoneRow(m, now, onDelete = if (m.custom) ({ vm.deleteMilestone(m.id) }) else null) }
        if (past.isNotEmpty()) {
            item { SectionTitle("Already reached") }
            items(past.take(8)) { m -> MilestoneRow(m, now, onDelete = if (m.custom) ({ vm.deleteMilestone(m.id) }) else null) }
        }
        item {
            SecondaryButton("Save to history", { host.saveToHistory("Born ${formatDate(b)} · ${"%,d".format(lived.getValue(MilestoneUnit.Days))} days lived", "Age milestones",
                org.json.JSONObject().put("date", b.toString()).put("time", birthTime.toString()).toString()) }, Modifier.fillMaxWidth())
        }
    }
    if (adding) {
        var label by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }; var unit by remember { mutableStateOf(MilestoneUnit.Days) }
        val a = amount.toLongOrNull()
        BottomSheet({ adding = false }, "Custom milestone") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(amount, { amount = it.take(12) }, "Amount", Modifier.weight(1f), allowDecimal = false)
                DropdownPicker(MilestoneUnit.entries, unit, "Unit", { it.label }, { unit = it }, Modifier.weight(1f))
            }
            InputField(label, { label = it.take(40) }, "Name (optional)")
            PrimaryButton("Add", { vm.addMilestone(label.trim().ifEmpty { MilestoneMath.label(a!!, unit) }, a!!, unit); adding = false }, enabled = a != null && a > 0)
        }
    }
}

@Composable
private fun MilestoneRow(m: com.yourstudio.timetools.domain.Milestone, now: LocalDateTime, onDelete: (() -> Unit)?) {
    val days = java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), m.at.toLocalDate())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(m.label, style = MaterialTheme.typography.bodyLarge)
            Text(m.at.toLocalDate().format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")) + when { days > 0 -> " · in ${"%,d".format(days)} days"; days < 0 -> ""; else -> " · today!" },
                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, "Delete ${m.label}") }
    }
}

// ================================================================ Daily Streak Counter

@Composable
internal fun StreaksScreen(host: ToolHost, vm: DatesViewModel = hiltViewModel()) {
    val acts by vm.activities.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val today = LocalDate.now()
    val open = acts?.firstOrNull { it.first.id == openId }
    if (open != null) { StreakDetail(open.first, open.second, vm) { openId = null }; return }
    WithFab("New activity", { adding = true }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val list = acts.orEmpty()
            if (acts != null && list.isEmpty()) item { EmptyState("No activities yet", "Track a daily activity — practice, workout, no sugar — and keep the streak alive.", icon = Icons.Outlined.Whatshot) }
            items(list, key = { it.first.id }) { (a, done) ->
                val s = StreakMath.stats(done, today, LocalDate.parse(a.createdOn))
                PortfolioCard(Modifier.fillMaxWidth(), onClick = { openId = a.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleSmall)
                            Text("🔥 ${s.current} · best ${s.longest}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        Text("${s.current}", style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), color = Portfolio.colors.primary, modifier = Modifier.padding(end = 8.dp))
                        Checkbox(today in done, { vm.toggleDay(a.id, today, today in done) }, Modifier.semantics { contentDescription = "Done today: ${a.name}" })
                    }
                }
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        BottomSheet({ adding = false }, "New activity") {
            InputField(name, { name = it.take(60) }, "Activity")
            PrimaryButton("Add", { vm.addActivity(name); adding = false }, enabled = name.isNotBlank())
        }
    }
    @Suppress("UNUSED_EXPRESSION") host
}

@Composable
private fun StreakDetail(a: StreakActivityEntity, done: Set<LocalDate>, vm: DatesViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    var renaming by remember { mutableStateOf(false) }; var confirmDelete by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val s = StreakMath.stats(done, today, LocalDate.parse(a.createdOn))
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "All activities") }
                Text(a.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, "Rename") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete") }
            }
        }
        item {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Row {
                    listOf("Current" to s.current, "Longest" to s.longest, "Total days" to s.totalDays).forEach { (l, v) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$v", style = MaterialTheme.typography.headlineMedium.merge(NumericStyle)); Text(l, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
                        }
                    }
                }
            }
        }
        item {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous month") }
                    Text(month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.now()) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next month") }
                }
                MonthCalendar(month, done, today) { d -> vm.toggleDay(a.id, d, d in done) }
                Text("Tap a day to mark it done or not done.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(a.name) }
        BottomSheet({ renaming = false }, "Rename") {
            InputField(name, { name = it.take(60) }, "Activity")
            PrimaryButton("Save", { vm.renameActivity(a.id, name); renaming = false }, enabled = name.isNotBlank())
        }
    }
    if (confirmDelete) ConfirmationDialog("Delete “${a.name}”?", "Its whole history is deleted.", "Delete", { vm.deleteActivity(a.id); onBack() }, { confirmDelete = false }, destructive = true)
}

