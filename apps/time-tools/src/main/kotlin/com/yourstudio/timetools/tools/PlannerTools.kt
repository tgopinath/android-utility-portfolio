package com.yourstudio.timetools.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.core.validation.Validate
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.DateField
import com.yourstudio.shared.designsystem.component.FormActions
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.ListRow
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.TimeField
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.component.formatDate
import com.yourstudio.shared.designsystem.component.formatTime
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.timetools.domain.MeetingMath
import com.yourstudio.timetools.domain.SleepMath
import com.yourstudio.timetools.domain.TransportMode
import com.yourstudio.timetools.domain.TravelMath
import com.yourstudio.timetools.domain.WorkHoursMath
import com.yourstudio.timetools.domain.WorkSession
import com.yourstudio.timetools.domain.WorldClockMath
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun json(s: String?) = s?.let { runCatching { JSONObject(it) }.getOrNull() }
private fun List<ResultLine>.text(title: String) = title + "\n" + joinToString("\n") { "${it.label}: ${it.value}" }
@Composable private fun SaveRow(onClick: () -> Unit) = SecondaryButton("Save to history", onClick, Modifier.fillMaxWidth(), icon = Icons.Outlined.BookmarkAdd)

// ================================================================ Work Hours

private val SessionsSaver = listSaver<MutableList<Pair<String, String>>, String>(
    save = { l -> l.flatMap { listOf(it.first, it.second) } },
    restore = { f -> mutableStateListOf<Pair<String, String>>().apply { f.chunked(2).forEach { add(it[0] to it[1]) } } },
)

@Composable
internal fun WorkHoursScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    val p = json(host.restoredPayload)
    val sessions = rememberSaveable(saver = SessionsSaver) {
        mutableStateListOf<Pair<String, String>>().apply {
            val arr = p?.optJSONArray("sessions")
            if (arr != null && arr.length() > 0) for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); add(o.getString("s") to o.getString("e")) } else add("09:00" to "18:00")
        }
    }
    var brk by rememberSaveable { mutableStateOf(p?.optString("break") ?: "60") }
    var std by rememberSaveable { mutableStateOf(p?.optString("std") ?: "8") }
    var submitted by rememberSaveable { mutableStateOf(p != null) }
    val vBreak = Validate.nonNegative(brk, "break", BigDecimal(1440))
    val vStd = Validate.nonNegative(std, "standard hours", BigDecimal(24))
    val result = if (submitted && vBreak.isValid && vStd.isValid) runCatching {
        WorkHoursMath.calculate(sessions.map { WorkSession(LocalTime.parse(it.first), LocalTime.parse(it.second)) }, vBreak.value!!.toLong(), (vStd.value!! * BigDecimal(60)).toLong())
    } else null

    ToolBody(host.tool.description) {
        sessions.forEachIndexed { i, (s, e) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeField(LocalTime.parse(s), { sessions[i] = it.toString() to e }, "Start ${i + 1}", use24, Modifier.weight(1f))
                TimeField(LocalTime.parse(e), { sessions[i] = s to it.toString() }, "End ${i + 1}", use24, Modifier.weight(1f))
                IconButton(onClick = { if (sessions.size > 1) sessions.removeAt(i) }, enabled = sessions.size > 1) { Icon(Icons.Outlined.Close, "Remove session ${i + 1}") }
            }
        }
        TertiaryButton("Add another session", { sessions.add("14:00" to "18:00") })
        InfoBanner("An end time earlier than the start counts as past midnight (night shift).")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberInput(brk, { brk = it }, "Unpaid breaks", Modifier.weight(1f), suffix = "min", allowDecimal = false, error = vBreak.error.takeIf { submitted })
            NumberInput(std, { std = it }, "Standard day", Modifier.weight(1f), suffix = "h", error = vStd.error.takeIf { submitted })
        }
        FormActions({ submitted = true }, { sessions.clear(); sessions.add("09:00" to "18:00"); brk = "60"; std = "8"; submitted = false })
        result?.exceptionOrNull()?.let { InfoBanner(it.message ?: "Check the times", tone = BannerTone.Error) }
        result?.getOrNull()?.let { r ->
            val lines = listOfNotNull(
                ResultLine("Hours worked", WorkHoursMath.hm(r.workedMinutes), true),
                ResultLine("Decimal hours", NumberFormats.decimal(r.workedMinutes / 60.0, 2)),
                ResultLine("Time at work", WorkHoursMath.hm(r.grossMinutes)),
                ResultLine("Breaks", WorkHoursMath.hm(r.breakMinutes)),
                if (r.overtimeMinutes > 0) ResultLine("Overtime", WorkHoursMath.hm(r.overtimeMinutes)) else null,
                if (r.shortfallMinutes > 0) ResultLine("Short of a standard day by", WorkHoursMath.hm(r.shortfallMinutes)) else null,
            )
            ResultCard(lines, onCopy = { host.copy("Work hours", lines.text("Work hours")) }, onShare = { host.share(lines.text("Work hours")) })
            SaveRow {
                host.saveToHistory("Worked ${WorkHoursMath.hm(r.workedMinutes)}" + if (r.overtimeMinutes > 0) " (+${WorkHoursMath.hm(r.overtimeMinutes)} OT)" else "", "Work hours",
                    JSONObject().put("sessions", JSONArray(sessions.map { JSONObject().put("s", it.first).put("e", it.second) })).put("break", brk).put("std", std).toString())
            }
        }
    }
}

// ================================================================ Sleep

@Composable
internal fun SleepScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    var wakeMode by rememberSaveable { mutableStateOf(true) }
    var time by rememberSaveable { mutableStateOf(LocalTime.of(6, 30)) }
    var bed by rememberSaveable { mutableStateOf(LocalTime.of(23, 0)) }
    var wake by rememberSaveable { mutableStateOf(LocalTime.of(7, 0)) }
    ToolBody(host.tool.description) {
        SegmentedPicker(listOf(true, false), wakeMode, { if (it) "I want to wake at…" else "I'm going to bed at…" }, { wakeMode = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeField(time, { time = it }, if (wakeMode) "Wake-up time" else "Bedtime", use24, Modifier.weight(1f))
            if (!wakeMode) TertiaryButton("Now", { time = LocalTime.now().withSecond(0).withNano(0) })
        }
        val options = if (wakeMode) SleepMath.bedtimesFor(time) else SleepMath.wakeTimesFor(time)
        val lines = options.mapIndexed { i, (t, cycles) ->
            ResultLine("${cycles} cycles · ${cycles * 1.5} h of sleep" + if (i == 0 || i == 1) " (recommended)" else "", formatTime(t, use24), i == 0)
        }
        ResultCard(lines, title = if (wakeMode) "Try to fall asleep by" else "Set your alarm for", onCopy = { host.copy("Sleep", lines.text("Sleep times")) },
            note = "Based on ~90-minute sleep cycles plus about 15 minutes to fall asleep. An estimate, not medical advice — sleep needs differ.")
        Text("Sleep duration", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField(bed, { bed = it }, "Bed", use24, Modifier.weight(1f)); TimeField(wake, { wake = it }, "Wake", use24, Modifier.weight(1f))
        }
        val mins = SleepMath.duration(bed, wake)
        InfoBanner("${mins / 60} h ${mins % 60} min in bed" + if (mins < 420) " — less than the 7 hours most adults need." else ".", tone = if (mins < 420) BannerTone.Warning else BannerTone.Info)
    }
}

// ================================================================ Travel

@Composable
internal fun TravelScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    val p = json(host.restoredPayload)
    var distance by rememberSaveable { mutableStateOf(p?.optString("d").orEmpty()) }
    var mode by rememberSaveable { mutableStateOf(runCatching { TransportMode.valueOf(p!!.optString("m")) }.getOrDefault(TransportMode.Highway)) }
    var speed by rememberSaveable { mutableStateOf(p?.optString("s") ?: TransportMode.Highway.typicalKmh.toString()) }
    var stops by rememberSaveable { mutableStateOf(p?.optString("stops") ?: "0") }
    var cost by rememberSaveable { mutableStateOf(p?.optString("c").orEmpty()) }
    var useDeparture by rememberSaveable { mutableStateOf(false) }
    var depDate by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var depTime by rememberSaveable { mutableStateOf(LocalTime.now().withSecond(0).withNano(0)) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }
    val vD = Validate.positive(distance, "distance", BigDecimal(40_000))
    val vS = Validate.positive(speed, "average speed", BigDecimal(1_200))
    val vStops = Validate.nonNegative(stops, "stop time", BigDecimal(10_000))
    val vC = Validate.number(cost, "cost per km", BigDecimal.ZERO, required = false)
    val r = if (submitted && vD.isValid && vS.isValid && vStops.isValid && vC.error == null)
        TravelMath.calculate(vD.value!!, vS.value!!, if (useDeparture) LocalDateTime.of(depDate, depTime) else null, vC.value, vStops.value!!.toLong()) else null

    ToolBody(host.tool.description) {
        NumberInput(distance, { distance = it }, "Distance", suffix = "km", error = vD.error.takeIf { submitted })
        Text("How are you travelling?", style = MaterialTheme.typography.labelLarge)
        ChipPicker(TransportMode.entries, mode, { it.label }, { mode = it; if (it != TransportMode.Custom) speed = it.typicalKmh.toString() })
        NumberInput(speed, { speed = it; mode = TransportMode.Custom }, "Average speed", suffix = "km/h", error = vS.error.takeIf { submitted },
            supporting = if (mode != TransportMode.Custom) "Typical for ${mode.label.lowercase()} — change it for your route" else null)
        NumberInput(stops, { stops = it }, "Stops and breaks", suffix = "min", allowDecimal = false, error = vStops.error.takeIf { submitted })
        NumberInput(cost, { cost = it }, "Cost per km (optional)", prefix = "₹ ", supporting = "Fuel or fare per km, if you want a trip cost", error = vC.error.takeIf { submitted })
        SwitchRow("Show arrival time", useDeparture, { useDeparture = it })
        if (useDeparture) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField(depDate, { depDate = it }, "Leaving", Modifier.weight(1f)); TimeField(depTime, { depTime = it }, "At", use24, Modifier.weight(1f))
        }
        FormActions({ submitted = true }, { distance = ""; cost = ""; stops = "0"; submitted = false })
        if (r != null) {
            val lines = listOfNotNull(
                ResultLine("Travel time", WorkHoursMath.hm(r.minutes).replace(" 00 min", ""), true),
                r.arrival?.let { ResultLine("Arrive", (if (it.toLocalDate() != depDate) it.toLocalDate().format(DateTimeFormatter.ofPattern("EEE d MMM, ")) else "") + formatTime(it.toLocalTime(), use24)) },
                r.cost?.let { ResultLine("Estimated cost", NumberFormats.rupees(it)) },
            )
            ResultCard(lines, onCopy = { host.copy("Travel", lines.text("Travel time")) }, onShare = { host.share(lines.text("Travel time")) },
                note = "Uses a steady average speed. Real journeys vary with traffic, weather and route.")
            SaveRow { host.saveToHistory("$distance km at $speed km/h → ${WorkHoursMath.hm(r.minutes)}", mode.label, JSONObject().put("d", distance).put("m", mode.name).put("s", speed).put("stops", stops).put("c", cost).toString()) }
        }
    }
}

// ================================================================ Meeting Planner

private val ZonesSaver = listSaver<MutableList<String>, String>(save = { it.toList() }, restore = { mutableStateListOf<String>().apply { addAll(it) } })

@Composable
internal fun MeetingScreen(host: ToolHost, vm: ClockViewModel = hiltViewModel()) {
    val use24 by vm.use24h.collectAsStateWithLifecycle()
    val saved by vm.clocks.collectAsStateWithLifecycle()
    val home = ZoneId.systemDefault()
    var date by rememberSaveable { mutableStateOf(LocalDate.now().plusDays(1)) }
    var start by rememberSaveable { mutableStateOf(LocalTime.of(10, 0)) }
    var end by rememberSaveable { mutableStateOf(LocalTime.of(11, 0)) }
    var hostZone by rememberSaveable { mutableStateOf(home.id) }
    val zones = rememberSaveable(saver = ZonesSaver) { mutableStateListOf<String>() }
    var picking by remember { mutableStateOf(false) }
    val all = (listOf(hostZone) + zones).distinct().map(ZoneId::of)
    val result = MeetingMath.convert(date, start, end, ZoneId.of(hostZone), all)
    fun city(z: String) = z.substringAfterLast('/').replace('_', ' ')

    ToolBody(host.tool.description) {
        DateField(date, { date = it }, "Date")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField(start, { start = it }, "Start", use24, Modifier.weight(1f)); TimeField(end, { end = it }, "End", use24, Modifier.weight(1f))
        }
        Text("Times above are in ${city(hostZone)} (${WorldClockMath.offsetLabel(ZoneId.of(hostZone), date.atTime(start).atZone(ZoneId.of(hostZone)).toInstant())})",
            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        val quick = saved.orEmpty().map { it.zoneId }.filter { it !in zones && it != hostZone }
        if (quick.isNotEmpty()) {
            Text("From your world clock", style = MaterialTheme.typography.labelLarge)
            ChipPicker(quick, null, ::city, { zones.add(it) })
        }
        SecondaryButton("Add participant time zone", { picking = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add)
        val lines = result.map { pt ->
            val z = pt.zone.id
            val sameDay = pt.start.toLocalDate() == date
            ResultLine(city(z) + if (z == hostZone) " (host)" else "",
                (if (!sameDay) pt.start.format(DateTimeFormatter.ofPattern("EEE d, ")) else "") + formatTime(pt.start.toLocalTime(), use24) + "–" + formatTime(pt.end.toLocalTime(), use24) + if (pt.withinWorkHours) "" else " ⚠")
        }
        ResultCard(lines, title = "Everyone's local time", onCopy = { host.copy("Meeting", shareText(date, lines)) }, onShare = { host.share(shareText(date, lines), "Meeting time") },
            note = "⚠ = outside 9 am–6 pm on a weekday for that person.")
        zones.toList().forEach { z ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(city(z), Modifier.weight(1f))
                TertiaryButton("Make host", { val old = hostZone; hostZone = z; zones.remove(z); if (old !in zones) zones.add(old) })
                IconButton(onClick = { zones.remove(z) }) { Icon(Icons.Outlined.Close, "Remove ${city(z)}") }
            }
        }
    }
    if (picking) {
        var query by remember { mutableStateOf("") }
        val results = remember(query) { WorldClockMath.search(query).take(60) }
        BottomSheet({ picking = false }, "Add a time zone") {
            SearchBar(query, { query = it }, placeholder = "Search city or time zone")
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(results, key = { it.city + it.zoneId }) { cz ->
                    ListRow(cz.city, subtitle = cz.zoneId.replace('_', ' '), onClick = { if (cz.zoneId != hostZone && cz.zoneId !in zones) zones.add(cz.zoneId); picking = false })
                    HorizontalDivider(color = Portfolio.colors.border)
                }
            }
        }
    }
}

private fun shareText(date: LocalDate, lines: List<ResultLine>) = "Meeting on ${formatDate(date)}\n" + lines.joinToString("\n") { "${it.label}: ${it.value.removeSuffix(" ⚠")}" }

