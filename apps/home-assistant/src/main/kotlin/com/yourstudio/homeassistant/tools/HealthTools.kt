package com.yourstudio.homeassistant.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.homeassistant.data.DoseLogEntity
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.data.MedicineEntity
import com.yourstudio.homeassistant.data.WaterLogEntity
import com.yourstudio.homeassistant.data.WaterSettings
import com.yourstudio.homeassistant.data.WaterSettingsStore
import com.yourstudio.homeassistant.domain.DoseStatus
import com.yourstudio.homeassistant.domain.MedicineMath
import com.yourstudio.homeassistant.domain.WaterMath
import com.yourstudio.homeassistant.reminders.HomeReminderGate
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.time.StreakMath
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.DateField
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.TimeField
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.component.formatTime
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

// ================================================================ Water Intake

@HiltViewModel
class WaterViewModel @Inject constructor(
    private val db: HomeDatabase,
    private val store: WaterSettingsStore,
    private val gate: HomeReminderGate,
    val health: com.yourstudio.homeassistant.data.HealthConnectWater,
) : ViewModel() {
    private val today = LocalDate.now()

    /** Health Connect switch: on only when the user turned it on and access is still granted. */
    val healthOn = kotlinx.coroutines.flow.MutableStateFlow(false)
    val healthMessage = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    fun refreshHealth() = viewModelScope.launch { healthOn.value = health.enabled && runCatching { health.hasPermission() }.getOrDefault(false) }

    /** Called with the permissions the user granted; turns saving on and sends today's drinks so far. */
    fun onHealthPermission(granted: Set<String>) = viewModelScope.launch {
        if (!granted.containsAll(health.permissions)) { healthMessage.value = "Health Connect access wasn't given, so drinks stay in this app only."; return@launch }
        health.enabled = true; healthOn.value = true
        val sent = runCatching { health.write(db.dao().waterLogsOn(LocalDate.now().toString())) }
        healthMessage.value = sent.fold({ "Saving drinks to Health Connect." + if (it > 0) " Today's $it drink${if (it == 1) "" else "s"} sent." else "" }, { "Couldn't reach Health Connect: ${it.message}" })
    }
    fun turnOffHealth() { health.enabled = false; healthOn.value = false; healthMessage.value = "Stopped saving to Health Connect. Drinks already there stay until you remove them in Health Connect." }
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val todayLogs = db.dao().waterOn(today.toString()).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val totals = db.dao().waterTotals(today.minusDays(59).toString())
        .map { list -> list.associate { LocalDate.parse(it.date) to it.total } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun add(ml: Int) = viewModelScope.launch {
        if (ml !in 1..5000) return@launch
        val log = WaterLogEntity(at = System.currentTimeMillis(), date = LocalDate.now().toString(), ml = ml)
        val id = db.dao().addWater(log)
        runCatching { health.write(listOf(log.copy(id = id))) }.onFailure { healthMessage.value = "Saved here, but Health Connect didn't take it: ${it.message}" }
    }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteWater(id); runCatching { health.delete(id) } }
    fun save(s: WaterSettings) = viewModelScope.launch { store.save(s); gate.syncWater() }
}

@Composable
private fun HealthConnectCard(vm: WaterViewModel) {
    val on by vm.healthOn.collectAsStateWithLifecycle()
    val message by vm.healthMessage.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val status = remember { vm.health.status() }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()) { vm.onHealthPermission(it) }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshHealth() }
    SectionTitle("Health Connect")
    when (status) {
        com.yourstudio.homeassistant.data.HealthConnectWater.Status.AVAILABLE ->
            SwitchRow("Save drinks to Health Connect", on, { want -> if (want) ask.launch(vm.health.permissions) else vm.turnOffHealth() },
                supporting = "So Google Fit, Samsung Health and other apps count the water you log here. Write only: the app never reads your health data.")
        com.yourstudio.homeassistant.data.HealthConnectWater.Status.NEEDS_UPDATE -> {
            Text("Health Connect needs installing or updating before drinks can be saved there.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            SecondaryButton("Get Health Connect", { runCatching { context.startActivity(vm.health.installIntent()) } })
        }
        com.yourstudio.homeassistant.data.HealthConnectWater.Status.NOT_SUPPORTED ->
            Text("Health Connect isn't available on this phone.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WaterScreen(host: ToolHost, vm: WaterViewModel = hiltViewModel(), prefs: PrefsViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val logs by vm.todayLogs.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val use24 by prefs.use24h.collectAsStateWithLifecycle()
    val s = settings ?: return
    val total = logs.sumOf { it.ml }
    var custom by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    ToolBody("Log what you drink and see today's progress. Water needs vary with weather, activity and health — this is a tracker, not medical advice.") {
        PortfolioCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { WaterMath.progress(total, s.targetMl) }, modifier = Modifier.size(112.dp), strokeWidth = 10.dp,
                        color = Portfolio.colors.primary, trackColor = Portfolio.colors.surfaceMuted)
                    Text("${(WaterMath.progress(total, s.targetMl) * 100).toInt()}%", style = MaterialTheme.typography.titleLarge.merge(NumericStyle))
                }
                Column(Modifier.padding(start = 20.dp).weight(1f)) {
                    Text(WaterMath.formatMl(total), style = MaterialTheme.typography.headlineMedium.merge(NumericStyle))
                    Text("of ${WaterMath.formatMl(s.targetMl)} today", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
                    val left = s.targetMl - total
                    Text(if (left > 0) "${WaterMath.formatMl(left)} to go" else "Goal reached", style = MaterialTheme.typography.labelLarge,
                        color = if (left > 0) Portfolio.colors.textSecondary else Portfolio.colors.successText)
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.cups.forEach { ml -> SecondaryButton("+ $ml ml", { vm.add(ml) }) }
            SecondaryButton("Custom", { custom = true })
        }

        SectionTitle("Today")
        if (logs.isEmpty()) Text("Nothing logged yet today.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        logs.forEach { l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(millisToLocal(l.at).toLocalTime(), use24), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
                Text("${l.ml} ml", style = MaterialTheme.typography.bodyLarge.merge(NumericStyle))
                IconButton(onClick = { vm.delete(l.id) }) { Icon(Icons.Outlined.Close, "Remove ${l.ml} ml") }
            }
        }

        SectionTitle("Last 7 days")
        val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
        WeekBars(week.map { (totals[it] ?: 0).toFloat() }, s.targetMl.toFloat(), week.map { it.dayOfWeek.getDisplayName(TextStyle.NARROW, currentLocale()) })
        val stats = StreakMath.stats(WaterMath.goalDays(totals, s.targetMl), today, today.minusDays(29))
        Text("Goal reached on ${week.count { (totals[it] ?: 0) >= s.targetMl }} of the last 7 days · current streak ${stats.current} day${if (stats.current == 1) "" else "s"}",
            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)

        SectionTitle("Goal & reminders", action = { TertiaryButton("Edit", { editing = true }) })
        Text("Target ${WaterMath.formatMl(s.targetMl)} · " + if (s.remind) "reminders every ${s.everyMinutes / 60.0} h, ${formatTime(s.from, use24)}–${formatTime(s.to, use24)}".replace(".0 h", " h") else "reminders off",
            style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        if (s.remind) NotificationsOffCard("water reminders")

        HealthConnectCard(vm)
    }

    if (custom) {
        var ml by remember { mutableStateOf("") }
        val v = ml.toIntOrNull()
        BottomSheet({ custom = false }, "Add a drink") {
            NumberInput(ml, { ml = it }, "Amount", suffix = "ml", allowDecimal = false, error = if (v != null && v !in 1..5000) "Between 1 and 5000 ml" else null)
            PrimaryButton("Add", { vm.add(v!!); custom = false }, enabled = v != null && v in 1..5000)
        }
    }
    if (editing) WaterSettingsSheet(s, use24, { vm.save(it); editing = false }, { editing = false })
}

@Composable
private fun WaterSettingsSheet(s: WaterSettings, use24: Boolean, onSave: (WaterSettings) -> Unit, onDismiss: () -> Unit) {
    var target by remember { mutableStateOf(s.targetMl.toString()) }
    var cups by remember { mutableStateOf(s.cups.map { it.toString() }) }
    var remind by remember { mutableStateOf(s.remind) }
    var from by remember { mutableStateOf(s.from) }
    var to by remember { mutableStateOf(s.to) }
    var every by remember { mutableIntStateOf(s.everyMinutes) }
    var quiet by remember { mutableStateOf(s.quietWhenDone) }
    val askPermission = rememberReminderPermission("Home & Daily reminds you to drink water during the hours you choose.")
    val t = target.toIntOrNull()
    val cupValues = cups.mapNotNull { it.toIntOrNull()?.takeIf { v -> v in 1..5000 } }
    val slots = WaterMath.reminderTimes(from, to, every)
    BottomSheet(onDismiss, "Goal & reminders") {
        NumberInput(target, { target = it }, "Daily target", suffix = "ml", allowDecimal = false,
            error = if (t != null && t !in 250..10_000) "Between 250 and 10,000 ml" else null)
        GoalFromWeight { target = it.toString() }
        Text("Quick-add sizes", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cups.forEachIndexed { i, c -> NumberInput(c, { v -> cups = cups.toMutableList().also { it[i] = v } }, "Cup ${i + 1}", Modifier.weight(1f), suffix = "ml", allowDecimal = false) }
        }
        SwitchRow("Remind me to drink", remind, { remind = it; askPermission(it) })
        if (remind) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeField(from, { from = it }, "From", use24, Modifier.weight(1f))
                TimeField(to, { to = it }, "Until", use24, Modifier.weight(1f))
            }
            ChipPicker(listOf(30, 60, 90, 120, 180), every, { if (it < 60) "$it min" else "${it / 60.0} h".replace(".0", "") }, { every = it })
            InfoBanner(if (slots.isEmpty()) "“Until” must be later than “From”." else "${slots.size} reminders a day: " + slots.take(6).joinToString(", ") { formatTime(it, use24) } + if (slots.size > 6) "…" else "",
                tone = if (slots.isEmpty()) BannerTone.Error else BannerTone.Info)
            SwitchRow("Stop once the goal is reached", quiet, { quiet = it })
        }
        PrimaryButton("Save", {
            onSave(WaterSettings(t!!, cupValues, remind, from, to, every, quiet))
        }, enabled = t != null && t in 250..10_000 && cupValues.size == cups.size && (!remind || slots.isNotEmpty()))
    }
}

/** Works out a target from body weight, exercise and weather, then fills the target field. */
@Composable
private fun GoalFromWeight(onUse: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var weight by rememberSaveable { mutableStateOf("") }
    var exercise by rememberSaveable { mutableStateOf(0) }
    var hot by rememberSaveable { mutableStateOf(false) }
    if (!open) { TertiaryButton("Work out my target from my weight", { open = true }); return }
    val w = weight.toDoubleOrNull()
    val suggested = w?.takeIf { it in 20.0..300.0 }?.let { WaterMath.suggestedGoal(it, exercise, hot) }
    NumberInput(weight, { weight = it }, "Your weight", suffix = "kg", error = if (w != null && suggested == null) "Between 20 and 300 kg" else null)
    Text("Exercise on a typical day", style = MaterialTheme.typography.labelLarge)
    ChipPicker(listOf(0, 30, 60, 90), exercise, { if (it == 0) "None" else "$it min" }, { exercise = it })
    SwitchRow("Hot weather or lots of sweating", hot, { hot = it })
    if (suggested != null) {
        InfoBanner("Suggested: ${WaterMath.formatMl(suggested)} a day. Based on 35 ml per kg, plus extra for exercise and heat. Not medical advice; if you have a heart or kidney condition, ask your doctor.", tone = BannerTone.Info)
        PrimaryButton("Use ${WaterMath.formatMl(suggested)}", { onUse(suggested); open = false })
    }
}

/** Simple bar chart with a dashed goal line. */
@Composable
internal fun WeekBars(values: List<Float>, goal: Float, labels: List<String>) {
    val max = maxOf(goal, values.maxOrNull() ?: 0f).takeIf { it > 0 } ?: 1f
    val bar = Portfolio.colors.primary; val met = Portfolio.colors.success; val line = Portfolio.colors.textSecondary
    Column {
        Canvas(Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = "Daily totals: " + values.joinToString { "${it.toInt()} ml" } }) {
            val w = size.width / values.size
            values.forEachIndexed { i, v ->
                val h = size.height * (v / max)
                drawRoundRect(if (v >= goal && goal > 0) met else bar, Offset(i * w + w * 0.2f, size.height - h), Size(w * 0.6f, h), CornerRadius(6f, 6f))
            }
            val gy = size.height * (1 - goal / max)
            var x = 0f
            while (x < size.width) { drawLine(line, Offset(x, gy), Offset(x + 8f, gy), 2f); x += 16f }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = Portfolio.colors.textSecondary) }
        }
    }
}

/** 24-hour preference from shared settings, for formatting times. */
@HiltViewModel
class PrefsViewModel @Inject constructor(prefs: UserPreferencesRepository) : ViewModel() {
    val use24h = prefs.preferences.map { it.use24HourClock }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}

// ================================================================ Medicine Reminder

data class DoseRow(val medicine: MedicineEntity, val date: LocalDate, val time: LocalTime, val status: DoseStatus)

internal fun doseRows(meds: List<MedicineEntity>, logs: List<DoseLogEntity>, date: LocalDate, now: LocalDateTime): List<DoseRow> {
    val byKey = logs.associateBy { Triple(it.medicineId, it.date, it.time) }
    return meds.flatMap { m ->
        MedicineMath.dosesOn(HomeReminderGate.schedule(m), date).map { t ->
            val logged = byKey[Triple(m.id, date.toString(), HomeReminderGate.slot(t))]?.status?.let { runCatching { DoseStatus.valueOf(it) }.getOrNull() }
            DoseRow(m, date, t, MedicineMath.status(date.atTime(t), logged, now))
        }
    }.sortedWith(compareBy({ it.time }, { it.medicine.name.lowercase() }))
}

@HiltViewModel
class MedicineViewModel @Inject constructor(private val db: HomeDatabase, private val gate: HomeReminderGate) : ViewModel() {
    val medicines = db.dao().medicines().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val logs = db.dao().doseLogs(LocalDate.now().minusDays(31).toString()).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(m: MedicineEntity) = viewModelScope.launch {
        val previous = if (m.id != 0L) db.dao().medicine(m.id) else null
        val id = db.dao().upsertMedicine(m).let { if (m.id != 0L) m.id else it }
        gate.syncMedicine(previous, db.dao().medicine(id))
    }
    fun delete(m: MedicineEntity) = viewModelScope.launch { gate.syncMedicine(m, null); db.dao().deleteMedicine(m.id) }

    /** [status] Taken/Skipped records it; null clears the mark (undo). */
    fun mark(row: DoseRow, status: DoseStatus?) = viewModelScope.launch {
        val time = HomeReminderGate.slot(row.time)
        if (status == null) db.dao().clearDose(row.medicine.id, row.date.toString(), time)
        else db.dao().logDose(DoseLogEntity(medicineId = row.medicine.id, date = row.date.toString(), time = time, status = status.name, at = System.currentTimeMillis()))
    }
}

private enum class MedTab(val label: String) { Today("Today"), Medicines("Medicines"), History("History") }

@Composable
internal fun MedicineScreen(host: ToolHost, vm: MedicineViewModel = hiltViewModel(), prefs: PrefsViewModel = hiltViewModel()) {
    val meds by vm.medicines.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val use24 by prefs.use24h.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MedTab.Today) }
    var editing by remember { mutableStateOf<MedicineEntity?>(null) }
    val now = rememberNow(30_000).let(::millisToLocal)
    val today = now.toLocalDate()
    val list = meds.orEmpty()

    WithFab("Add medicine", { editing = MedicineEntity(name = "", dosage = "", times = "08:00", startDate = today.toString()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                InfoBanner("A reminder tool only. It doesn't recommend medicines or doses — follow your doctor's or pharmacist's instructions.", tone = BannerTone.Warning)
            }
            item { SegmentedPicker(MedTab.entries, tab, { it.label }, { tab = it }) }
            if (meds != null && list.isEmpty()) {
                item { EmptyState("No medicines yet", "Add a medicine with the times you take it, and mark each dose as taken.", icon = Icons.Outlined.Medication) }
            } else when (tab) {
                MedTab.Today -> {
                    item { NotificationsOffCard("medicine reminders") }
                    val rows = doseRows(list, logs, today, now)
                    if (rows.isEmpty()) item { Text("No doses scheduled today.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary) }
                    items(rows, key = { "${it.medicine.id}-${it.time}" }) { r -> DoseCard(r, use24, vm) }
                }
                MedTab.Medicines -> items(list, key = { it.id }) { m ->
                    val past = (0..29).flatMap { doseRows(listOf(m), logs, today.minusDays(it.toLong()), now) }
                    val adherence = MedicineMath.adherence(past.map { it.status })
                    val s = HomeReminderGate.schedule(m)
                    ItemCard({ editing = m }) {
                        TitleBlock(m.name, listOfNotNull(
                            m.dosage.takeIf { it.isNotBlank() },
                            s.times.joinToString(", ") { formatTime(it, use24) } + " · " + daysLabel(s.days),
                            s.endDate?.let { if (it.isBefore(today)) "Course ended" else "Until ${it.format(MediumDate)}" },
                            adherence?.let { "Taken $it% of doses (30 days)" },
                        ).joinToString("\n"))
                        if (m.remind) Text("🔔", Modifier.padding(end = 10.dp))
                    }
                }
                MedTab.History -> (1..14).forEach { back ->
                    val d = today.minusDays(back.toLong())
                    val rows = doseRows(list, logs, d, now)
                    if (rows.isNotEmpty()) {
                        item(key = "h$back") { SectionTitle(d.label(today)) }
                        items(rows, key = { "h$back-${it.medicine.id}-${it.time}" }) { r -> DoseCard(r, use24, vm) }
                    }
                }
            }
        }
    }
    editing?.let { m -> MedicineEditor(m, use24, { vm.save(it); editing = null }, { vm.delete(it); editing = null }, { editing = null }) }
}

@Composable
private fun DoseCard(r: DoseRow, use24: Boolean, vm: MedicineViewModel) {
    val tone = when (r.status) {
        DoseStatus.Taken -> BannerTone.Success; DoseStatus.Missed -> BannerTone.Error; DoseStatus.Due -> BannerTone.Warning; else -> BannerTone.Info
    }
    ItemCard(null, highlight = r.status == DoseStatus.Due) {
        Column(Modifier.weight(1f)) {
            Text("${formatTime(r.time, use24)} · ${r.medicine.name}", style = MaterialTheme.typography.titleSmall)
            if (r.medicine.dosage.isNotBlank()) Text(r.medicine.dosage, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            Text(r.status.label, style = MaterialTheme.typography.labelMedium, color = toneColor(tone))
        }
        when (r.status) {
            DoseStatus.Taken, DoseStatus.Skipped -> IconButton(onClick = { vm.mark(r, null) }) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo ${r.medicine.name} at ${formatTime(r.time, use24)}") }
            else -> {
                TertiaryButton("Skip", { vm.mark(r, DoseStatus.Skipped) })
                TertiaryButton("Taken", { vm.mark(r, DoseStatus.Taken) })
            }
        }
    }
}

private fun daysLabel(days: Set<DayOfWeek>) = when {
    days.isEmpty() || days.size == 7 -> "every day"
    else -> days.sorted().joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DaysPicker(days: Set<DayOfWeek>, onChange: (Set<DayOfWeek>) -> Unit) {
    val locale = currentLocale()
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DayOfWeek.entries.forEach { d ->
            val on = d in days
            FilterChip(selected = on, onClick = { onChange(if (on) days - d else days + d) },
                label = { Text(d.getDisplayName(TextStyle.SHORT, locale)) })
        }
    }
}

@Composable
private fun MedicineEditor(m: MedicineEntity, use24: Boolean, onSave: (MedicineEntity) -> Unit, onDelete: (MedicineEntity) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(m.name) }
    var dosage by remember { mutableStateOf(m.dosage) }
    var times by remember { mutableStateOf(MedicineMath.decodeTimes(m.times)) }
    var everyDay by remember { mutableStateOf(m.days.isBlank()) }
    var days by remember { mutableStateOf(MedicineMath.decodeDays(m.days)) }
    var start by remember { mutableStateOf(LocalDate.parse(m.startDate)) }
    var hasEnd by remember { mutableStateOf(m.endDate != null) }
    var end by remember { mutableStateOf(m.endDate?.let(LocalDate::parse) ?: LocalDate.now().plusDays(7)) }
    var remind by remember { mutableStateOf(m.remind) }
    var notes by remember { mutableStateOf(m.notes) }
    var confirmDelete by remember { mutableStateOf(false) }
    val askPermission = rememberReminderPermission("Home & Daily reminds you at each dose time you set.")
    val endError = if (hasEnd && end.isBefore(start)) "Ends before it starts" else null
    val valid = name.isNotBlank() && times.isNotEmpty() && (everyDay || days.isNotEmpty()) && endError == null
    BottomSheet(onDismiss, if (m.id == 0L) "Add medicine" else "Edit medicine") {
        InputField(name, { name = it }, "Medicine name")
        InputField(dosage, { dosage = it }, "Dose (as prescribed)", supporting = "e.g. 1 tablet after breakfast — type what your prescription says")
        Text("Times", style = MaterialTheme.typography.labelLarge)
        times.forEachIndexed { i, t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TimeField(t, { nt -> times = times.toMutableList().also { it[i] = nt }.distinct().sorted() }, "Dose ${i + 1}", use24, Modifier.weight(1f))
                if (times.size > 1) IconButton(onClick = { times = times.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Outlined.DeleteOutline, "Remove dose ${i + 1}") }
            }
        }
        if (times.size < 8) TertiaryButton("Add another time", {
            val next = (times.maxOrNull() ?: LocalTime.of(8, 0)).plusHours(4)
            times = (times + next).distinct().sorted()
        })
        SwitchRow("Every day", everyDay, { everyDay = it })
        if (!everyDay) DaysPicker(days) { days = it }
        DateField(start, { start = it }, "Start date")
        SwitchRow("Has an end date", hasEnd, { hasEnd = it })
        if (hasEnd) DateField(end, { end = it }, "Last day", error = endError)
        SwitchRow("Remind me", remind, { remind = it; askPermission(it) }, supporting = "With Taken and Snooze buttons on the notification")
        InputField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
        PrimaryButton("Save", {
            onSave(m.copy(name = name.trim(), dosage = dosage.trim(), times = MedicineMath.encodeTimes(times), days = if (everyDay) "" else MedicineMath.encodeDays(days),
                startDate = start.toString(), endDate = if (hasEnd) end.toString() else null, remind = remind, notes = notes.trim()))
        }, enabled = valid)
        if (m.id != 0L) SecondaryButton("Delete medicine", { confirmDelete = true }, Modifier.fillMaxWidth())
    }
    if (confirmDelete) ConfirmationDialog("Delete ${m.name}?", "Its reminders and dose history are deleted too.", "Delete", { onDelete(m) }, { confirmDelete = false }, destructive = true)
}

