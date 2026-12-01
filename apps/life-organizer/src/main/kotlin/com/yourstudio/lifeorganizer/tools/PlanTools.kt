package com.yourstudio.lifeorganizer.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.lifeorganizer.data.HabitCheckEntity
import com.yourstudio.lifeorganizer.data.HabitEntity
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.LifeReminderGate
import com.yourstudio.lifeorganizer.data.PlannerBlockEntity
import com.yourstudio.lifeorganizer.data.PlannerCategoryEntity
import com.yourstudio.lifeorganizer.data.PlannerGoalEntity
import com.yourstudio.lifeorganizer.data.ReminderEntity
import com.yourstudio.lifeorganizer.data.TaskEntity
import com.yourstudio.shared.core.time.StreakMath
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.DateField
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.TimeField
import com.yourstudio.shared.designsystem.component.formatTime
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.notifications.Recurrence
import com.yourstudio.shared.notifications.RecurrenceMath
import com.yourstudio.shared.notifications.ReminderScheduler
import com.yourstudio.shared.notifications.rememberNotificationPermission
import com.yourstudio.shared.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

private val PriorityLabels = listOf("Low", "Medium", "High")
private val PriorityColors @Composable get() = listOf(Portfolio.colors.textSecondary, Portfolio.colors.warning, Portfolio.colors.error)

// ================================================================ Daily To-Do

enum class TaskFilter(val label: String) { All("All"), Today("Today"), Upcoming("Upcoming"), Overdue("Overdue"), Done("Completed") }

@HiltViewModel
class TasksViewModel @Inject constructor(private val db: LifeDatabase) : ViewModel() {
    val filter = MutableStateFlow(TaskFilter.All)
    val category = MutableStateFlow<String?>(null)
    val categories = db.tasks().categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tasks = combine(db.tasks().all(), filter, category) { all, f, c ->
        val today = LocalDate.now()
        all.filter { t ->
            val due = t.dueDate?.let(LocalDate::parse)
            (c == null || t.category.equals(c, true)) && when (f) {
                TaskFilter.All -> true
                TaskFilter.Today -> !t.done && due == today
                TaskFilter.Upcoming -> !t.done && due != null && due.isAfter(today)
                TaskFilter.Overdue -> !t.done && due != null && due.isBefore(today)
                TaskFilter.Done -> t.done
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(t: TaskEntity) = viewModelScope.launch { db.tasks().upsert(t) }
    fun toggle(t: TaskEntity) = viewModelScope.launch { db.tasks().upsert(t.copy(done = !t.done, completedAt = if (!t.done) System.currentTimeMillis() else null)) }
    fun delete(id: Long) = viewModelScope.launch { db.tasks().delete(id) }
    fun clearCompleted() = viewModelScope.launch { db.tasks().clearCompleted() }
}

@Composable
internal fun TodoScreen(host: ToolHost, vm: TasksViewModel = hiltViewModel()) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    WithFab("New task", onAdd = { editing = TaskEntity(title = "", createdAt = 0) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ChipPicker(TaskFilter.entries, filter, { it.label }, { vm.filter.value = it }) }
            if (categories.isNotEmpty()) item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(categories) { c -> FilterChip(category == c, { vm.category.value = if (category == c) null else c }, label = { Text(c) }) } }
            }
            val list = tasks
            if (list != null && list.isEmpty()) item {
                EmptyState(if (filter == TaskFilter.All && category == null) "No tasks yet" else "Nothing here", "Add a task with a due date and priority to plan your day.", icon = Icons.Outlined.TaskAlt)
            }
            items(list.orEmpty(), key = { it.id }) { t ->
                val due = t.dueDate?.let(LocalDate::parse)
                Surface(shape = MaterialTheme.shapes.medium, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border), onClick = { editing = t }) {
                    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(t.done, { vm.toggle(t) }, Modifier.semantics { contentDescription = if (t.done) "Mark ${t.title} not done" else "Mark ${t.title} done" })
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(t.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (t.done) TextDecoration.LineThrough else null,
                                color = if (t.done) Portfolio.colors.textSecondary else Portfolio.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val meta = listOfNotNull(
                                due?.let { (if (!t.done && it.isBefore(today)) "Overdue · " else "") + it.label(today) },
                                t.category.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall,
                                color = if (!t.done && due != null && due.isBefore(today)) Portfolio.colors.errorText else Portfolio.colors.textSecondary)
                        }
                        Box(Modifier.size(10.dp).background(PriorityColors[t.priority.coerceIn(0, 2)], CircleShape).semantics { contentDescription = "${PriorityLabels[t.priority.coerceIn(0, 2)]} priority" })
                    }
                }
            }
            if (list?.any { it.done } == true) item { TertiaryButton("Clear completed", { confirmClear = true }) }
        }
    }
    editing?.let { t -> TaskSheet(t, categories, onSave = { vm.save(it); editing = null }, onDelete = { vm.delete(t.id); editing = null }, onDismiss = { editing = null }) }
    if (confirmClear) ConfirmationDialog("Clear completed tasks?", "Completed tasks are deleted permanently.", "Clear", vm::clearCompleted, { confirmClear = false }, destructive = true)
    @Suppress("UNUSED_EXPRESSION") host
}

@Composable
private fun TaskSheet(t: TaskEntity, categories: List<String>, onSave: (TaskEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(t.title) }
    var notes by remember { mutableStateOf(t.notes) }
    var priority by remember { mutableStateOf(t.priority) }
    var due by remember { mutableStateOf(t.dueDate?.let(LocalDate::parse)) }
    var category by remember { mutableStateOf(t.category) }
    var tried by remember { mutableStateOf(false) }
    BottomSheet(onDismiss, if (t.id == 0L) "New task" else "Edit task") {
        InputField(title, { title = it.take(200) }, "Task", error = if (tried && title.isBlank()) "Enter a task" else null)
        InputField(notes, { notes = it }, "Notes (optional)", singleLine = false, minLines = 2)
        Text("Priority", style = MaterialTheme.typography.labelLarge)
        SegmentedPicker(listOf(0, 1, 2), priority, { PriorityLabels[it] }, { priority = it })
        Row(verticalAlignment = Alignment.CenterVertically) {
            DateField(due, { due = it }, "Due date (optional)", Modifier.weight(1f))
            if (due != null) TertiaryButton("Clear", { due = null })
        }
        InputField(category, { category = it.take(40) }, "Category (optional)")
        if (categories.isNotEmpty()) ChipPicker(categories, category.takeIf { it in categories }, { it }, { category = it })
        PrimaryButton("Save", {
            tried = true
            if (title.isNotBlank()) onSave(t.copy(title = title.trim(), notes = notes.trim(), priority = priority, dueDate = due?.toString(), category = category.trim(),
                createdAt = if (t.id == 0L) System.currentTimeMillis() else t.createdAt))
        })
        if (t.id != 0L) SecondaryButton("Delete task", onDelete, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
    }
}

// ================================================================ Habit Tracker

data class HabitRow(val habit: HabitEntity, val done: Set<LocalDate>)

@HiltViewModel
class HabitsViewModel @Inject constructor(private val db: LifeDatabase) : ViewModel() {
    val habits = combine(db.habits().habits(), db.habits().checks()) { hs, checks ->
        val byHabit = checks.groupBy({ it.habitId }, { LocalDate.parse(it.date) })
        hs.map { HabitRow(it, byHabit[it.id].orEmpty().toSet()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun add(name: String) = viewModelScope.launch { db.habits().insert(HabitEntity(name = name.trim(), createdOn = LocalDate.now().toString())) }
    fun rename(h: HabitEntity, name: String) = viewModelScope.launch { db.habits().update(h.copy(name = name.trim())) }
    fun delete(id: Long) = viewModelScope.launch { db.habits().delete(id) }
    /** Future days can't be marked. */
    fun toggle(habitId: Long, date: LocalDate, done: Boolean) = viewModelScope.launch {
        if (date.isAfter(LocalDate.now())) return@launch
        val c = HabitCheckEntity(habitId, date.toString())
        if (done) db.habits().uncheck(c) else db.habits().check(c)
    }
}

@Composable
internal fun HabitsScreen(host: ToolHost, vm: HabitsViewModel = hiltViewModel()) {
    val habits by vm.habits.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val today = LocalDate.now()
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }

    val open = habits?.firstOrNull { it.habit.id == openId }
    if (open != null) { HabitDetail(open, vm, onBack = { openId = null }); return }

    WithFab("New habit", onAdd = { adding = true }) {
        val list = habits ?: return@WithFab
        if (list.isEmpty()) { EmptyState("No habits yet", "Add a habit like “Read 20 minutes” and tick it off each day to build a streak.", icon = Icons.Outlined.Whatshot); return@WithFab }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.habit.id }) { row ->
                val s = StreakMath.stats(row.done, today, LocalDate.parse(row.habit.createdOn))
                PortfolioCard(Modifier.fillMaxWidth(), onClick = { openId = row.habit.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(row.habit.name, style = MaterialTheme.typography.titleSmall)
                            Text("🔥 ${s.current} day streak · ${s.completionPercent}% done", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        Checkbox(today in row.done, { vm.toggle(row.habit.id, today, today in row.done) }, Modifier.semantics { contentDescription = "Done today: ${row.habit.name}" })
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        week.forEach { d -> DayDot(d, d in row.done, d == today) { vm.toggle(row.habit.id, d, d in row.done) } }
                    }
                }
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        BottomSheet({ adding = false }, "New habit") {
            InputField(name, { name = it.take(60) }, "Habit name")
            PrimaryButton("Add habit", { vm.add(name); adding = false }, enabled = name.isNotBlank())
        }
    }
    @Suppress("UNUSED_EXPRESSION") host
}

@Composable
private fun DayDot(d: LocalDate, done: Boolean, today: Boolean, onClick: () -> Unit) {
    val dow = d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(dow, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
        Box(
            Modifier.size(32.dp).background(if (done) Portfolio.colors.success else Portfolio.colors.surfaceMuted, CircleShape)
                .clickable(onClick = onClick).semantics { contentDescription = "${d.label()}: ${if (done) "done" else "not done"}" },
            contentAlignment = Alignment.Center,
        ) { Text("${d.dayOfMonth}", style = MaterialTheme.typography.labelMedium, color = if (done) Color.White else if (today) Portfolio.colors.primary else Portfolio.colors.textPrimary) }
    }
}

@Composable
private fun HabitDetail(row: HabitRow, vm: HabitsViewModel, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val s = StreakMath.stats(row.done, today, LocalDate.parse(row.habit.createdOn))
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "All habits") }
                Text(row.habit.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, "Rename habit") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete habit") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Current streak", "${s.current}", Modifier.weight(1f)); Stat("Longest", "${s.longest}", Modifier.weight(1f))
                Stat("Done", "${s.completionPercent}%", Modifier.weight(1f)); Stat("Total days", "${s.totalDays}", Modifier.weight(1f))
            }
        }
        item {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous month") }
                    Text(month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.now()) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next month") }
                }
                com.yourstudio.shared.designsystem.component.MonthCalendar(month, row.done, today) { d -> vm.toggle(row.habit.id, d, d in row.done) }
                Text("Tap a day to mark it done or not done.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
        }
        item { SectionTitle("History") }
        val recent = row.done.sortedDescending().take(30)
        if (recent.isEmpty()) item { Text("No days marked yet.", color = Portfolio.colors.textSecondary) }
        items(recent) { d -> Text("✓  " + d.format(ShortDate) + " (" + d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + ")", style = MaterialTheme.typography.bodyMedium) }
    }
    if (renaming) {
        var name by remember { mutableStateOf(row.habit.name) }
        BottomSheet({ renaming = false }, "Rename habit") {
            InputField(name, { name = it.take(60) }, "Habit name")
            PrimaryButton("Save", { vm.rename(row.habit, name); renaming = false }, enabled = name.isNotBlank())
        }
    }
    if (confirmDelete) ConfirmationDialog("Delete habit?", "This deletes “${row.habit.name}” and its whole history.", "Delete", { vm.delete(row.habit.id); onBack() }, { confirmDelete = false }, destructive = true)
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    PortfolioCard(modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary, maxLines = 2)
    }
}

// ================================================================ Daily Planner

private val DefaultPlannerCategories = listOf("Work", "Personal", "Health", "Study", "Family")

@HiltViewModel
class PlannerViewModel @Inject constructor(private val db: LifeDatabase, prefs: UserPreferencesRepository) : ViewModel() {
    val date = MutableStateFlow(LocalDate.now())
    val use24h = prefs.preferences.map { it.use24HourClock }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val blocks = date.flatMapLatest { db.planner().blocks(it.toString()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val goals = date.flatMapLatest { db.planner().goals(it.toString()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val categories = db.planner().categories().map { (DefaultPlannerCategories + it).distinct() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DefaultPlannerCategories)

    fun saveBlock(b: PlannerBlockEntity) = viewModelScope.launch { db.planner().upsertBlock(b) }
    fun deleteBlock(id: Long) = viewModelScope.launch { db.planner().deleteBlock(id) }
    fun saveGoal(g: PlannerGoalEntity) = viewModelScope.launch { db.planner().upsertGoal(g) }
    fun deleteGoal(id: Long) = viewModelScope.launch { db.planner().deleteGoal(id) }
    fun addCategory(name: String) = viewModelScope.launch { db.planner().addCategory(PlannerCategoryEntity(name.trim())) }
}

@Composable
internal fun PlannerScreen(host: ToolHost, vm: PlannerViewModel = hiltViewModel()) {
    val date by vm.date.collectAsStateWithLifecycle()
    val blocks by vm.blocks.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<PlannerBlockEntity?>(null) }
    var newGoal by rememberSaveable { mutableStateOf("") }
    val b = blocks.orEmpty(); val g = goals.orEmpty()
    val total = b.size + g.size; val done = b.count { it.done } + g.count { it.done }

    WithFab("Add time block", onAdd = { editing = PlannerBlockEntity(date = date.toString(), start = "09:00", end = "10:00", title = "", category = categories.first()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.date.value = date.minusDays(1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous day") }
                    DateField(date, { vm.date.value = it }, "Day", Modifier.weight(1f))
                    IconButton(onClick = { vm.date.value = date.plusDays(1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next day") }
                }
            }
            item {
                PortfolioCard(Modifier.fillMaxWidth()) {
                    Text(if (total == 0) "Nothing planned for ${date.label().lowercase().let { if (it[0].isDigit()) it else it }}" else "$done of $total done", style = MaterialTheme.typography.titleSmall)
                    if (total > 0) LinearProgressIndicator({ done / total.toFloat() }, Modifier.fillMaxWidth().padding(top = 8.dp), color = Portfolio.colors.success, trackColor = Portfolio.colors.surfaceMuted)
                }
            }
            item { SectionTitle("Goals for the day") }
            items(g, key = { "g${it.id}" }) { goal ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(goal.done, { vm.saveGoal(goal.copy(done = it)) })
                    Text(goal.text, Modifier.weight(1f), textDecoration = if (goal.done) TextDecoration.LineThrough else null)
                    IconButton(onClick = { vm.deleteGoal(goal.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete goal ${goal.text}") }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InputField(newGoal, { newGoal = it.take(120) }, "Add a goal", Modifier.weight(1f), onImeAction = {
                        if (newGoal.isNotBlank()) { vm.saveGoal(PlannerGoalEntity(date = date.toString(), text = newGoal.trim())); newGoal = "" }
                    })
                    TertiaryButton("Add", { if (newGoal.isNotBlank()) { vm.saveGoal(PlannerGoalEntity(date = date.toString(), text = newGoal.trim())); newGoal = "" } })
                }
            }
            item { SectionTitle("Schedule") }
            if (b.isEmpty()) item { Text("No time blocks yet. Use “Add time block” to plan your hours.", color = Portfolio.colors.textSecondary, style = MaterialTheme.typography.bodyMedium) }
            items(b, key = { "b${it.id}" }) { block ->
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.width(76.dp).padding(top = 12.dp)) {
                        Text(formatTime(LocalTime.parse(block.start), use24), style = MaterialTheme.typography.labelLarge)
                        Text(formatTime(LocalTime.parse(block.end), use24), style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
                    }
                    Surface(onClick = { editing = block }, shape = MaterialTheme.shapes.medium, color = Portfolio.colors.primaryContainer, modifier = Modifier.weight(1f)) {
                        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(block.title, style = MaterialTheme.typography.titleSmall, textDecoration = if (block.done) TextDecoration.LineThrough else null)
                                Text(block.category, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
                            }
                            Checkbox(block.done, { vm.saveBlock(block.copy(done = it)) }, Modifier.semantics { contentDescription = "Done: ${block.title}" })
                        }
                    }
                }
            }
        }
    }
    editing?.let { e ->
        var title by remember { mutableStateOf(e.title) }
        var start by remember { mutableStateOf(LocalTime.parse(e.start)) }
        var end by remember { mutableStateOf(LocalTime.parse(e.end)) }
        var cat by remember { mutableStateOf(e.category) }
        var newCat by remember { mutableStateOf("") }
        val timeError = if (!end.isAfter(start)) "End must be after the start" else null
        val overlap = b.firstOrNull { it.id != e.id && LocalTime.parse(it.start) < end && LocalTime.parse(it.end) > start }
        BottomSheet({ editing = null }, if (e.id == 0L) "New time block" else "Edit time block") {
            InputField(title, { title = it.take(80) }, "What")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeField(start, { start = it }, "Start", use24, Modifier.weight(1f))
                TimeField(end, { end = it }, "End", use24, Modifier.weight(1f), error = timeError)
            }
            if (overlap != null && timeError == null) InfoBanner("Overlaps with “${overlap.title}”.", tone = BannerTone.Warning)
            Text("Category", style = MaterialTheme.typography.labelLarge)
            ChipPicker(categories, cat, { it }, { cat = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                InputField(newCat, { newCat = it.take(30) }, "New category", Modifier.weight(1f))
                TertiaryButton("Add", { if (newCat.isNotBlank()) { vm.addCategory(newCat); cat = newCat.trim(); newCat = "" } })
            }
            PrimaryButton("Save", { vm.saveBlock(e.copy(title = title.trim(), start = start.toString(), end = end.toString(), category = cat)); editing = null },
                enabled = title.isNotBlank() && timeError == null)
            if (e.id != 0L) SecondaryButton("Delete", { vm.deleteBlock(e.id); editing = null }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
    }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Reminders

enum class RepeatKind(val label: String) { None("Once"), Daily("Daily"), Weekly("Weekly"), Monthly("Monthly"), Yearly("Yearly") }

@HiltViewModel
class RemindersViewModel @Inject constructor(
    private val db: LifeDatabase,
    private val scheduler: ReminderScheduler,
    prefs: UserPreferencesRepository,
) : ViewModel() {
    val reminders = db.reminders().all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val use24h = prefs.preferences.map { it.use24HourClock }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val notificationsOn = prefs.preferences.map { it.notificationsEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** Saves, then (re)schedules. Returns the next trigger time, or null if it's already in the past. */
    fun save(r: ReminderEntity, onScheduled: (LocalDateTime?) -> Unit) = viewModelScope.launch {
        val id = db.reminders().upsert(r).let { if (r.id != 0L) r.id else it }
        val saved = db.reminders().get(id) ?: return@launch
        onScheduled(if (saved.done) null else scheduler.schedule(LifeReminderGate.spec(saved)))
    }
    fun setDone(r: ReminderEntity, done: Boolean) = viewModelScope.launch {
        db.reminders().upsert(r.copy(done = done))
        if (done) scheduler.cancel(LifeReminderGate.key(r.id)) else scheduler.schedule(LifeReminderGate.spec(r.copy(done = false)))
    }
    fun delete(r: ReminderEntity) = viewModelScope.launch { scheduler.cancel(LifeReminderGate.key(r.id)); scheduler.cancel(LifeReminderGate.key(r.id) + "#snooze"); db.reminders().delete(r.id) }
}

private fun recurrenceOf(kind: RepeatKind, days: Set<DayOfWeek>): Recurrence = when (kind) {
    RepeatKind.None -> Recurrence.None; RepeatKind.Daily -> Recurrence.Daily
    RepeatKind.Weekly -> Recurrence.Weekly(days.ifEmpty { setOf(LocalDate.now().dayOfWeek) })
    RepeatKind.Monthly -> Recurrence.Monthly; RepeatKind.Yearly -> Recurrence.Yearly
}
private fun kindOf(r: Recurrence) = when (r) {
    Recurrence.None -> RepeatKind.None; Recurrence.Daily -> RepeatKind.Daily; is Recurrence.Weekly -> RepeatKind.Weekly
    Recurrence.Monthly -> RepeatKind.Monthly; Recurrence.Yearly -> RepeatKind.Yearly; is Recurrence.EveryNDays -> RepeatKind.Daily
}
private fun describe(r: Recurrence) = when (r) {
    Recurrence.None -> "Once"; Recurrence.Daily -> "Every day"; is Recurrence.EveryNDays -> "Every ${r.days} days"
    is Recurrence.Weekly -> "Weekly on " + r.days.sorted().joinToString { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
    Recurrence.Monthly -> "Every month"; Recurrence.Yearly -> "Every year"
}

@Composable
internal fun RemindersScreen(host: ToolHost, vm: RemindersViewModel = hiltViewModel()) {
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    val notificationsOn by vm.notificationsOn.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ReminderEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<ReminderEntity?>(null) }
    val now = LocalDateTime.now()

    fun doSave(r: ReminderEntity) = vm.save(r) { next ->
        host.toast(if (next == null) "Saved. That time has already passed, so it won't ring." else "Reminder set for " + next.toLocalDate().label() + " " + formatTime(next.toLocalTime(), use24))
    }
    // The reminder is always saved first; permission is asked afterwards, so nothing is lost if the user declines
    // (or, on Android 12 and older, goes to system settings and never comes back with an answer).
    val permission = rememberNotificationPermission("Life Organizer needs notifications to alert you at the time you choose.") { granted ->
        if (!granted) host.toast("Saved, but notifications are off, so you won't be alerted.")
    }

    WithFab("New reminder", onAdd = { editing = ReminderEntity(title = "", startAt = now.plusHours(1).withMinute(0).withSecond(0).withNano(0).toString(), recurrence = "none", createdAt = 0) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!notificationsOn) item { InfoBanner("Notifications are turned off in Settings, so reminders won't ring.", tone = BannerTone.Warning) }
            item { InfoBanner("Android may delay reminders by a few minutes to save battery.") }
            val list = reminders
            if (list != null && list.isEmpty()) item { EmptyState("No reminders", "Set one-time or repeating reminders. Notifications have Done and Snooze buttons.", icon = Icons.Outlined.NotificationsActive) }
            items(list.orEmpty(), key = { it.id }) { r ->
                val rec = Recurrence.decode(r.recurrence)
                val next = if (r.done) null else RecurrenceMath.next(LocalDateTime.parse(r.startAt), rec, now)
                Surface(onClick = { editing = r }, shape = MaterialTheme.shapes.medium, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(r.done, { vm.setDone(r, it) }, Modifier.semantics { contentDescription = if (r.done) "Mark ${r.title} not completed" else "Mark ${r.title} completed" })
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(r.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (r.done) TextDecoration.LineThrough else null)
                            Text(
                                when {
                                    r.done -> "Completed"
                                    next == null -> "Time has passed"
                                    else -> next.toLocalDate().label() + ", " + formatTime(next.toLocalTime(), use24) + " · " + describe(rec)
                                },
                                style = MaterialTheme.typography.bodySmall, color = if (!r.done && next == null) Portfolio.colors.errorText else Portfolio.colors.textSecondary,
                            )
                        }
                        IconButton(onClick = { confirmDelete = r }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${r.title}") }
                    }
                }
            }
        }
    }
    editing?.let { e ->
        val startAt = LocalDateTime.parse(e.startAt)
        var title by remember { mutableStateOf(e.title) }
        var notes by remember { mutableStateOf(e.notes) }
        var date by remember { mutableStateOf(startAt.toLocalDate()) }
        var time by remember { mutableStateOf(startAt.toLocalTime()) }
        val rec0 = Recurrence.decode(e.recurrence)
        var kind by remember { mutableStateOf(kindOf(rec0)) }
        var days by remember { mutableStateOf((rec0 as? Recurrence.Weekly)?.days ?: setOf(date.dayOfWeek)) }
        val past = kind == RepeatKind.None && !LocalDateTime.of(date, time).isAfter(LocalDateTime.now())
        BottomSheet({ editing = null }, if (e.id == 0L) "New reminder" else "Edit reminder") {
            InputField(title, { title = it.take(100) }, "Remind me to…")
            InputField(notes, { notes = it.take(300) }, "Notes (optional)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(date, { date = it }, if (kind == RepeatKind.None) "Date" else "Starting", Modifier.weight(1f))
                TimeField(time, { time = it }, "Time", use24, Modifier.weight(1f))
            }
            Text("Repeat", style = MaterialTheme.typography.labelLarge)
            ChipPicker(RepeatKind.entries, kind, { it.label }, { kind = it })
            if (kind == RepeatKind.Weekly) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DayOfWeek.entries.forEach { d ->
                    FilterChip(d in days, { days = if (d in days && days.size > 1) days - d else days + d }, label = { Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault())) })
                }
            }
            if (past) InfoBanner("That time has already passed.", tone = BannerTone.Warning)
            PrimaryButton("Save reminder", enabled = title.isNotBlank(), onClick = {
                val r = e.copy(title = title.trim(), notes = notes.trim(), startAt = LocalDateTime.of(date, time.withSecond(0).withNano(0)).toString(),
                    recurrence = recurrenceOf(kind, days).encode(), done = false, createdAt = if (e.id == 0L) System.currentTimeMillis() else e.createdAt)
                editing = null
                doSave(r)
                if (!permission.isGranted()) permission.request()
            })
        }
    }
    confirmDelete?.let { r -> ConfirmationDialog("Delete reminder?", "“${r.title}” will no longer ring.", "Delete", { vm.delete(r) }, { confirmDelete = null }, destructive = true) }
}

