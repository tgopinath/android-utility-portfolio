package com.yourstudio.calculatorhub.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.calculatorhub.domain.AgeMath
import com.yourstudio.calculatorhub.domain.DateMath
import com.yourstudio.calculatorhub.domain.TimeMath
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.DateField
import com.yourstudio.shared.designsystem.component.FormActions
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.ListRow
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.TimeField
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.component.formatDate
import com.yourstudio.shared.designsystem.component.formatTime
import com.yourstudio.shared.designsystem.theme.Portfolio
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private fun n(v: Long) = NumberFormats.indian(BigDecimal.valueOf(v))
private fun plural(v: Long, one: String, many: String = one + "s") = "${n(v)} ${if (v == 1L || v == -1L) one else many}"
private fun day(d: LocalDate) = formatDate(d) + " (" + d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + ")"
internal fun List<ResultLine>.text(title: String) = title + "\n" + joinToString("\n") { "${it.label}: ${it.value}" }

@Composable
internal fun SaveRow(onClick: () -> Unit) = SecondaryButton("Save to history", onClick, Modifier.fillMaxWidth(), icon = Icons.Outlined.BookmarkAdd)

// ---------------------------------------------------------------- Age

@Composable
internal fun AgeScreen(host: ToolHost, vm: ToolsViewModel = hiltViewModel()) {
    val p = host.restoredPayload.readPayload()
    var dob by rememberSaveable { mutableStateOf(p.str("dob").takeIf { it.isNotEmpty() }?.let(LocalDate::parse)) }
    var asOf by rememberSaveable { mutableStateOf(p.str("asOf").takeIf { it.isNotEmpty() }?.let(LocalDate::parse) ?: LocalDate.now()) }
    var name by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(p != null) }
    var toDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    val profiles by vm.ageProfiles.collectAsStateWithLifecycle()

    val dobError = when { dob == null -> "Choose a date of birth"; dob!!.isAfter(asOf) -> "Date of birth can't be after ${formatDate(asOf)}"; else -> null }
    val r = if (submitted && dobError == null) AgeMath.age(dob!!, asOf) else null

    ToolBody(host.tool.description) {
        DateField(dob, { dob = it; submitted = true }, "Date of birth", error = dobError.takeIf { submitted })
        DateField(asOf, { asOf = it }, "Age on", supporting = "Today by default")
        FormActions(onPrimary = { submitted = true }, onReset = { dob = null; asOf = LocalDate.now(); submitted = false })
        if (r != null) {
            val lines = listOf(
                ResultLine("Age", "${r.years} years ${r.months} months ${r.days} days", true),
                ResultLine("Total days", n(r.totalDays)),
                ResultLine("Total weeks", n(r.totalWeeks)),
                ResultLine("Total months", n(r.totalMonths)),
                ResultLine("Next birthday", day(r.nextBirthday)),
                ResultLine("Countdown", if (r.daysToNextBirthday == 0L) "Today! Happy birthday 🎉" else "${plural(r.daysToNextBirthday, "day")} (turns ${r.turningAge})"),
            )
            ResultCard(lines, onCopy = { host.copy("Age", lines.text("Age")) }, onShare = { host.share(lines.text("Age")) })
            SaveRow { host.saveToHistory("Age ${r.years}y ${r.months}m ${r.days}d (born ${formatDate(dob!!)})", "Age", payloadOf("dob" to dob.toString(), "asOf" to asOf.toString())) }
            PortfolioCard(Modifier.fillMaxWidth()) {
                Text("Save as a profile", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InputField(name, { name = it }, "Name", Modifier.weight(1f))
                    IconButton(onClick = {
                        if (name.isBlank()) notice = "Enter a name for this profile"
                        else vm.saveAgeProfile(name, dob!!) { added -> notice = if (added) "Saved $name" else "$name with this date is already saved"; if (added) name = "" }
                    }) { Icon(Icons.Outlined.PersonAdd, "Save profile") }
                }
                notice?.let { InfoBanner(it) }
            }
        }
        if (profiles.isNotEmpty()) {
            Text("Saved profiles", style = MaterialTheme.typography.titleSmall)
            PortfolioCard(Modifier.fillMaxWidth()) {
                profiles.forEach { pr ->
                    val d = LocalDate.parse(pr.dob)
                    val a = if (!d.isAfter(LocalDate.now())) AgeMath.age(d, LocalDate.now()) else null
                    ListRow(
                        title = pr.name,
                        subtitle = formatDate(d) + (a?.let { " · ${it.years} yrs · birthday in ${plural(it.daysToNextBirthday, "day")}" } ?: ""),
                        onClick = { dob = d; asOf = LocalDate.now(); submitted = true },
                        trailing = { IconButton(onClick = { toDelete = pr.id }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${pr.name}") } },
                    )
                }
            }
        }
    }
    toDelete?.let { id ->
        ConfirmationDialog("Delete profile?", "This removes the saved profile from this phone.", "Delete", { vm.deleteAgeProfile(id) }, { toDelete = null }, destructive = true)
    }
}

// ---------------------------------------------------------------- Date

private enum class DateMode(val label: String) { Between("Between dates"), Add("Add / subtract"), Countdown("Countdown") }

@Composable
internal fun DateScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var mode by rememberSaveable { mutableStateOf(DateMode.valueOf(p.str("mode", DateMode.Between.name))) }
    var start by rememberSaveable { mutableStateOf(p.str("start").takeIf { it.isNotEmpty() }?.let(LocalDate::parse) ?: LocalDate.now()) }
    var end by rememberSaveable { mutableStateOf(p.str("end").takeIf { it.isNotEmpty() }?.let(LocalDate::parse)) }
    var includeEnd by rememberSaveable { mutableStateOf(p.bool("incl")) }
    var days by rememberSaveable { mutableStateOf(p.str("days")) }
    var subtract by rememberSaveable { mutableStateOf(p.bool("sub")) }
    var workingOnly by rememberSaveable { mutableStateOf(p.bool("work")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    ToolBody(host.tool.description) {
        ChipPicker(DateMode.entries, mode, { it.label }, { mode = it; submitted = false })
        val lines: List<ResultLine>? = when (mode) {
            DateMode.Between -> {
                DateField(start, { start = it }, "Start date")
                DateField(end, { end = it }, "End date", error = if (submitted && end == null) "Choose an end date" else null)
                ToggleLine("Include the end date", includeEnd) { includeEnd = it }
                FormActions(onPrimary = { submitted = true }, onReset = { start = LocalDate.now(); end = null; submitted = false })
                end?.takeIf { submitted }?.let { e ->
                    val d = DateMath.difference(start, e, includeEnd)
                    listOf(
                        ResultLine("Difference", plural(d.days, "day"), true),
                        ResultLine("In weeks", "${plural(d.weeks, "week")} ${plural(d.remainderDays, "day")}"),
                        ResultLine("In years, months, days", "${d.period.years} y ${d.period.months} m ${d.period.days} d"),
                        ResultLine("Working days (Mon–Fri)", n(d.workingDays)),
                        ResultLine("Weekend days", n(d.weekendDays)),
                    )
                }
            }
            DateMode.Add -> {
                DateField(start, { start = it }, "Start date")
                SegmentedPicker(listOf(false, true), subtract, { if (it) "Subtract" else "Add" }, { subtract = it })
                val v = com.yourstudio.shared.core.validation.Validate.number(days, "number of days", BigDecimal.ZERO, BigDecimal(100_000))
                NumberInput(days, { days = it }, "Days", allowDecimal = false, error = v.error.takeIf { submitted })
                ToggleLine("Count working days only (skip Sat & Sun)", workingOnly) { workingOnly = it }
                FormActions(onPrimary = { submitted = true }, onReset = { days = ""; submitted = false })
                v.value?.takeIf { submitted }?.let { amount ->
                    val k = amount.toLong().let { if (subtract) -it else it }
                    val result = DateMath.addDays(start, k, workingOnly)
                    listOf(ResultLine("Result", day(result), true), ResultLine("Calendar days apart", n(kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(start, result)))))
                }
            }
            DateMode.Countdown -> {
                DateField(end, { end = it; submitted = true }, "Event date", error = if (submitted && end == null) "Choose a date" else null)
                FormActions(onPrimary = { submitted = true }, onReset = { end = null; submitted = false })
                end?.takeIf { submitted }?.let { e ->
                    val today = LocalDate.now()
                    val d = DateMath.difference(today, e, includeEnd = false)
                    val past = e.isBefore(today)
                    listOf(
                        ResultLine(if (past) "Days since" else if (d.days == 0L) "It's today" else "Days to go", plural(d.days, "day"), true),
                        ResultLine("Working days", n(d.workingDays)),
                        ResultLine("Date", day(e)),
                    )
                }
            }
        }
        if (lines != null) {
            ResultCard(lines, title = mode.label, onCopy = { host.copy("Date", lines.text(mode.label)) }, onShare = { host.share(lines.text(mode.label)) },
                note = "Working days skip Saturdays and Sundays only; public holidays aren't included.")
            SaveRow { host.saveToHistory("${mode.label}: ${lines.first().value}", mode.label, payloadOf("mode" to mode.name, "start" to start.toString(), "end" to end?.toString(), "incl" to includeEnd, "days" to days, "sub" to subtract, "work" to workingOnly)) }
        }
    }
}

@Composable
internal fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    com.yourstudio.shared.designsystem.component.SwitchRow(label, checked, onChange)

// ---------------------------------------------------------------- Time

private enum class TimeMode(val label: String) { Durations("Add / subtract"), Clock("Clock time ±"), Elapsed("Elapsed"), Convert("Convert") }
private enum class TimeUnitKind(val label: String, val seconds: Long) { Seconds("Seconds", 1), Minutes("Minutes", 60), Hours("Hours", 3600), Days("Days", 86_400) }

@Composable
private fun HmsRow(h: String, m: String, s: String, onH: (String) -> Unit, onM: (String) -> Unit, onS: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberInput(h, onH, "Hours", Modifier.weight(1f), allowDecimal = false)
        NumberInput(m, onM, "Minutes", Modifier.weight(1f), allowDecimal = false)
        NumberInput(s, onS, "Seconds", Modifier.weight(1f), allowDecimal = false)
    }
}

private fun secs(h: String, m: String, s: String) = TimeMath.toSeconds(h.toLongOrNull() ?: 0, m.toLongOrNull() ?: 0, s.toLongOrNull() ?: 0)

@Composable
internal fun TimeScreen(host: ToolHost, vm: ToolsViewModel = hiltViewModel()) {
    val pref24 by vm.use24h.collectAsStateWithLifecycle()
    val p = host.restoredPayload.readPayload()
    var mode by rememberSaveable { mutableStateOf(TimeMode.valueOf(p.str("mode", TimeMode.Durations.name))) }
    var h1 by rememberSaveable { mutableStateOf(p.str("h1")) }; var m1 by rememberSaveable { mutableStateOf(p.str("m1")) }; var s1 by rememberSaveable { mutableStateOf(p.str("s1")) }
    var h2 by rememberSaveable { mutableStateOf(p.str("h2")) }; var m2 by rememberSaveable { mutableStateOf(p.str("m2")) }; var s2 by rememberSaveable { mutableStateOf(p.str("s2")) }
    var subtract by rememberSaveable { mutableStateOf(p.bool("sub")) }
    var t1 by rememberSaveable { mutableStateOf(p.str("t1").takeIf { it.isNotEmpty() }?.let(LocalTime::parse) ?: LocalTime.of(9, 0)) }
    var t2 by rememberSaveable { mutableStateOf(p.str("t2").takeIf { it.isNotEmpty() }?.let(LocalTime::parse) ?: LocalTime.of(17, 30)) }
    var value by rememberSaveable { mutableStateOf(p.str("value")) }
    var unit by rememberSaveable { mutableStateOf(TimeUnitKind.valueOf(p.str("unit", TimeUnitKind.Minutes.name))) }
    var use24 by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val is24 = use24 ?: pref24
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    ToolBody(host.tool.description) {
        ChipPicker(TimeMode.entries, mode, { it.label }, { mode = it; submitted = false })
        if (mode == TimeMode.Clock || mode == TimeMode.Elapsed) SegmentedPicker(listOf(false, true), is24, { if (it) "24-hour" else "12-hour" }, { use24 = it })
        val lines: List<ResultLine>? = when (mode) {
            TimeMode.Durations -> {
                Text("First duration", style = MaterialTheme.typography.labelLarge); HmsRow(h1, m1, s1, { h1 = it }, { m1 = it }, { s1 = it })
                SegmentedPicker(listOf(false, true), subtract, { if (it) "− Subtract" else "+ Add" }, { subtract = it })
                Text("Second duration", style = MaterialTheme.typography.labelLarge); HmsRow(h2, m2, s2, { h2 = it }, { m2 = it }, { s2 = it })
                FormActions(onPrimary = { submitted = true }, onReset = { h1 = ""; m1 = ""; s1 = ""; h2 = ""; m2 = ""; s2 = ""; submitted = false })
                if (submitted) {
                    val total = secs(h1, m1, s1) + (if (subtract) -1 else 1) * secs(h2, m2, s2)
                    listOf(ResultLine("Result", TimeMath.formatDuration(total), true), ResultLine("In minutes", NumberFormats.decimal(total / 60.0, 2)), ResultLine("In seconds", n(total)))
                } else null
            }
            TimeMode.Clock -> {
                TimeField(t1, { t1 = it }, "Start time", is24)
                SegmentedPicker(listOf(false, true), subtract, { if (it) "− Subtract" else "+ Add" }, { subtract = it })
                HmsRow(h2, m2, s2, { h2 = it }, { m2 = it }, { s2 = it })
                FormActions(onPrimary = { submitted = true }, onReset = { h2 = ""; m2 = ""; s2 = ""; submitted = false })
                if (submitted) {
                    val (t, dayShift) = TimeMath.addToClock(t1, (if (subtract) -1 else 1) * secs(h2, m2, s2))
                    val shift = when { dayShift == 0L -> "Same day"; dayShift > 0 -> "+${plural(dayShift, "day")}"; else -> "−${plural(-dayShift, "day")}" }
                    listOf(ResultLine("Time", formatTime(t, is24) + if (t.second != 0) ":%02d".format(t.second) else "", true), ResultLine("Day", shift))
                } else null
            }
            TimeMode.Elapsed -> {
                TimeField(t1, { t1 = it }, "From", is24)
                TimeField(t2, { t2 = it }, "To", is24)
                FormActions(onPrimary = { submitted = true }, onReset = { t1 = LocalTime.of(9, 0); t2 = LocalTime.of(17, 30); submitted = false })
                if (submitted) {
                    val e = TimeMath.elapsed(t1, t2)
                    listOfNotNull(ResultLine("Elapsed", TimeMath.formatDuration(e), true), ResultLine("In hours", NumberFormats.decimal(e / 3600.0, 2)),
                        if (t2.isBefore(t1)) ResultLine("Note", "Ends the next day") else null)
                } else null
            }
            TimeMode.Convert -> {
                NumberInput(value, { value = it }, "Value")
                ChipPicker(TimeUnitKind.entries, unit, { it.label }, { unit = it })
                FormActions(onPrimary = { submitted = true }, onReset = { value = ""; submitted = false })
                val v = value.toDoubleOrNull()
                if (submitted && v == null) { InfoBanner("Enter a number", tone = BannerTone.Error); null }
                else if (submitted && v != null) {
                    val seconds = v * unit.seconds
                    TimeUnitKind.entries.map { ResultLine(it.label, NumberFormats.decimal(seconds / it.seconds, 4), it == unit) }.sortedByDescending { it.emphasized } +
                        ResultLine("As h m s", TimeMath.formatDuration(seconds.toLong()))
                } else null
            }
        }
        if (lines != null) {
            ResultCard(lines, title = mode.label, onCopy = { host.copy("Time", lines.text(mode.label)) }, onShare = { host.share(lines.text(mode.label)) })
            SaveRow { host.saveToHistory("${mode.label}: ${lines.first().value}", mode.label, payloadOf("mode" to mode.name, "h1" to h1, "m1" to m1, "s1" to s1, "h2" to h2, "m2" to m2, "s2" to s2, "sub" to subtract, "t1" to t1.toString(), "t2" to t2.toString(), "value" to value, "unit" to unit.name)) }
        }
    }
}

