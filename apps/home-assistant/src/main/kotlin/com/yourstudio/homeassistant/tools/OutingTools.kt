package com.yourstudio.homeassistant.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.location.LocationManagerCompat
import android.os.CancellationSignal
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.data.LaundryTimerEntity
import com.yourstudio.homeassistant.data.ParkingEntity
import com.yourstudio.homeassistant.domain.LaundryMath
import com.yourstudio.homeassistant.domain.ParkingMath
import com.yourstudio.homeassistant.reminders.HomeReminderGate
import com.yourstudio.homeassistant.reminders.LaundryAlarms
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
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.component.formatTime
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.notifications.ReminderWorker
import com.yourstudio.shared.notifications.rememberNotificationPermission
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.coroutines.resume

// ================================================================ Laundry Timer

@HiltViewModel
class LaundryViewModel @Inject constructor(private val db: HomeDatabase, val alarms: LaundryAlarms) : ViewModel() {
    val timers = db.dao().timers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun add(label: String, drying: Boolean, ms: Long, start: Boolean) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val id = db.dao().upsertTimer(LaundryTimerEntity(label = label.trim().ifBlank { if (drying) "Drying" else "Washing" }, drying = drying,
            durationMs = ms, remainingMs = ms, endsAtWall = if (start) now + ms else null, createdAt = now))
        if (start) alarms.schedule(id, now + ms)
    }
    fun start(t: LaundryTimerEntity) = viewModelScope.launch {
        val left = if (t.finished || t.remainingMs <= 0) t.durationMs else t.remainingMs
        val ends = System.currentTimeMillis() + left
        db.dao().upsertTimer(t.copy(endsAtWall = ends, remainingMs = left, finished = false)); alarms.schedule(t.id, ends)
    }
    fun pause(t: LaundryTimerEntity) = viewModelScope.launch {
        alarms.cancel(t.id)
        db.dao().upsertTimer(t.copy(endsAtWall = null, remainingMs = LaundryMath.remaining(t.endsAtWall, t.remainingMs, System.currentTimeMillis())))
    }
    fun reset(t: LaundryTimerEntity) = viewModelScope.launch { alarms.cancel(t.id); db.dao().upsertTimer(t.copy(endsAtWall = null, remainingMs = t.durationMs, finished = false)) }
    fun delete(t: LaundryTimerEntity) = viewModelScope.launch { alarms.cancel(t.id); db.dao().deleteTimer(t.id) }
}

/** Notification permission and exact alarms: the two things that stop a timer from alerting on time. */
@Composable
private fun TimerChecks(vm: LaundryViewModel) {
    val context = LocalContext.current
    var notify by remember { mutableStateOf(ReminderWorker.canPost(context)) }
    var exact by remember { mutableStateOf(vm.alarms.canScheduleExact()) }
    OnResume { notify = ReminderWorker.canPost(context); exact = vm.alarms.canScheduleExact() }
    val permission = rememberNotificationPermission("Home & Daily shows a notification when a laundry timer finishes.") { notify = it }
    if (!notify) PortfolioCard(Modifier.fillMaxWidth()) {
        InfoBanner("Notifications are off, so you won't be told when a timer finishes.", tone = BannerTone.Error)
        TertiaryButton("Allow notifications", permission.request)
    } else if (!exact) PortfolioCard(Modifier.fillMaxWidth()) {
        InfoBanner("“Alarms & reminders” access is off, so Android may tell you a few minutes late.", tone = BannerTone.Warning)
        TertiaryButton("Allow exact timing", { vm.alarms.exactSettingsIntent()?.let(context::startActivity) })
    }
}

@Composable
internal fun LaundryScreen(host: ToolHost, vm: LaundryViewModel = hiltViewModel(), prefs: PrefsViewModel = hiltViewModel()) {
    val timers by vm.timers.collectAsStateWithLifecycle()
    val use24 by prefs.use24h.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    val now = rememberNow(1_000)
    WithFab("New timer", { adding = true }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { TimerChecks(vm) }
            val list = timers.orEmpty()
            if (timers != null && list.isEmpty()) item { EmptyState("No timers", "Start a washing or drying timer — run several at once, each with its own name.", icon = Icons.Outlined.LocalLaundryService) }
            items(list, key = { it.id }) { t ->
                val left = LaundryMath.remaining(t.endsAtWall, t.remainingMs, now)
                val running = t.endsAtWall != null && left > 0
                val done = t.finished || (t.endsAtWall != null && left == 0L)
                PortfolioCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text((if (t.drying) "Dry · " else "Wash · ") + t.label, style = MaterialTheme.typography.titleSmall)
                            Text(if (done) "Done" else LaundryMath.format(left), style = MaterialTheme.typography.headlineMedium.merge(NumericStyle),
                                color = if (done) Portfolio.colors.successText else Portfolio.colors.textPrimary,
                                modifier = Modifier.semantics { contentDescription = if (done) "${t.label} done" else "${t.label}: ${LaundryMath.format(left)} left" })
                            Text(if (running) "Ends at ${formatTime(millisToLocal(t.endsAtWall).toLocalTime(), use24)}" else if (done) "Set for ${LaundryMath.format(t.durationMs)}" else "Paused · ${LaundryMath.format(t.durationMs)} total",
                                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        if (running) IconButton(onClick = { vm.pause(t) }) { Icon(Icons.Outlined.Pause, "Pause ${t.label}") }
                        else IconButton(onClick = { vm.start(t) }) { Icon(Icons.Outlined.PlayArrow, if (done) "Restart ${t.label}" else "Start ${t.label}") }
                        IconButton(onClick = { vm.reset(t) }) { Icon(Icons.Outlined.Refresh, "Reset ${t.label}") }
                        IconButton(onClick = { vm.delete(t) }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${t.label}") }
                    }
                    LinearProgressIndicator(progress = { LaundryMath.progress(t.durationMs, left) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        color = if (done) Portfolio.colors.success else Portfolio.colors.primary, trackColor = Portfolio.colors.surfaceMuted)
                }
            }
        }
    }
    if (adding) {
        var drying by remember { mutableStateOf(false) }
        var label by remember { mutableStateOf("") }
        var h by remember { mutableStateOf("1") }
        var m by remember { mutableStateOf("0") }
        val ms = ((h.toLongOrNull() ?: 0) * 60 + (m.toLongOrNull() ?: 0)) * 60_000
        val valid = ms in 60_000..(12 * 3_600_000L)
        BottomSheet({ adding = false }, "New laundry timer") {
            SegmentedPicker(listOf(false, true), drying, { if (it) "Drying" else "Washing" }, { drying = it })
            ChipPicker(LaundryMath.presets.filter { it.drying == drying }, null, { "${it.label} · ${if (it.minutes >= 60) "${it.minutes / 60} h${if (it.minutes % 60 > 0) " ${it.minutes % 60} min" else ""}" else "${it.minutes} min"}" },
                { p -> label = p.label; h = (p.minutes / 60).toString(); m = (p.minutes % 60).toString() })
            InfoBanner("Preset times are typical — check your machine's display and adjust.")
            InputField(label, { label = it }, "Name", supporting = "e.g. Whites, towels")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(h, { h = it }, "Hours", Modifier.weight(1f), allowDecimal = false)
                NumberInput(m, { m = it }, "Minutes", Modifier.weight(1f), allowDecimal = false)
            }
            if (!valid) InfoBanner("Between 1 minute and 12 hours.", tone = BannerTone.Error)
            PrimaryButton("Start timer", { vm.add(label, drying, ms, start = true); adding = false }, enabled = valid)
            SecondaryButton("Save without starting", { vm.add(label, drying, ms, start = false); adding = false }, Modifier.fillMaxWidth(), enabled = valid)
        }
    }
}

// ================================================================ Parking Reminder

@HiltViewModel
class ParkingViewModel @Inject constructor(private val db: HomeDatabase, private val gate: HomeReminderGate, @ApplicationContext private val context: Context) : ViewModel() {
    val parkings = db.dao().parkings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(p: ParkingEntity) = viewModelScope.launch {
        // Only one active spot: saving a new one ends the previous.
        parkings.value.orEmpty().filter { it.endedAt == null && it.id != p.id }.forEach { leave(it) }
        val id = db.dao().upsertParking(p).let { if (p.id != 0L) p.id else it }
        db.dao().parking(id)?.let { gate.syncParking(it) }
    }
    fun leave(p: ParkingEntity) = viewModelScope.launch { gate.cancelParking(p.id); db.dao().upsertParking(p.copy(endedAt = System.currentTimeMillis())) }
    fun delete(p: ParkingEntity) = viewModelScope.launch { gate.cancelParking(p.id); db.dao().deleteParking(p.id) }

    fun locationEnabled(): Boolean = context.getSystemService<LocationManager>()?.let(LocationManagerCompat::isLocationEnabled) == true

    /** One fresh fix (no tracking). Null if none arrives within 20 s. Callers check permission first. */
    @SuppressLint("MissingPermission")
    suspend fun locate(precise: Boolean): Location? {
        val lm = context.getSystemService<LocationManager>() ?: return null
        val providers = buildList {
            if (precise && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) add(LocationManager.FUSED_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        val provider = providers.firstOrNull() ?: return null
        val executor = Executors.newSingleThreadExecutor()
        return try {
            kotlinx.coroutines.withTimeoutOrNull(20_000) {
                suspendCancellableCoroutine { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    LocationManagerCompat.getCurrentLocation(lm, provider, signal, executor) { loc -> if (cont.isActive) cont.resume(loc) }
                }
            }
        } finally { executor.shutdown() }
    }
}

private val MeterChoices = listOf(30, 60, 120, 180, 240)

@Composable
internal fun ParkingScreen(host: ToolHost, vm: ParkingViewModel = hiltViewModel(), prefs: PrefsViewModel = hiltViewModel()) {
    val parkings by vm.parkings.collectAsStateWithLifecycle()
    val use24 by prefs.use24h.collectAsStateWithLifecycle()
    val list = parkings ?: return
    val active = list.firstOrNull { it.endedAt == null }
    val past = list.filter { it.endedAt != null }.take(10)
    val now = rememberNow(30_000)
    var toDelete by remember { mutableStateOf<ParkingEntity?>(null) }
    ToolBody("Remember where you parked. Location is read once when you tap the button — never tracked in the background.") {
        if (active != null) ActiveParking(active, now, use24, host, vm) else NewParkingForm(vm)
        if (past.isNotEmpty()) {
            SectionTitle("Earlier")
            past.forEach { p ->
                ItemCard(null) {
                    TitleBlock(parkingWhere(p).ifBlank { "Parked" },
                        millisToLocal(p.savedAt).let { it.toLocalDate().label() + " " + formatTime(it.toLocalTime(), use24) } +
                            " · " + ParkingMath.elapsed(p.savedAt, p.endedAt!!))
                    IconButton(onClick = { toDelete = p }) { Icon(Icons.Outlined.DeleteOutline, "Delete parking from ${millisToLocal(p.savedAt).toLocalDate().label()}") }
                }
            }
        }
    }
    toDelete?.let { p -> ConfirmationDialog("Delete this parking record?", "It's removed from your history.", "Delete", { vm.delete(p) }, { toDelete = null }, destructive = true) }
}

private fun parkingWhere(p: ParkingEntity) = listOfNotNull(
    p.place.takeIf { it.isNotBlank() },
    p.floor.takeIf { it.isNotBlank() }?.let { "Floor $it" },
    p.slot.takeIf { it.isNotBlank() }?.let { "Slot $it" },
).joinToString(" · ")

internal fun parkingShareText(p: ParkingEntity): String = buildString {
    appendLine("My car is parked here:")
    parkingWhere(p).takeIf { it.isNotBlank() }?.let { appendLine(it) }
    if (p.lat != null && p.lng != null) appendLine("https://maps.google.com/?q=" + ParkingMath.coords(p.lat, p.lng).replace(" ", ""))
    if (p.notes.isNotBlank()) appendLine(p.notes)
}.trim()

@Composable
private fun ActiveParking(p: ParkingEntity, now: Long, use24: Boolean, host: ToolHost, vm: ParkingViewModel) {
    val context = LocalContext.current
    var confirmMaps by remember { mutableStateOf(false) }
    PortfolioCard(Modifier.fillMaxWidth()) {
        Text("Parked " + ParkingMath.elapsed(p.savedAt, now).let { if (it == "Just now") "just now" else "$it ago" }, style = MaterialTheme.typography.titleLarge)
        Text("Since " + millisToLocal(p.savedAt).let { it.toLocalDate().label() + ", " + formatTime(it.toLocalTime(), use24) },
            style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        parkingWhere(p).takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        if (p.lat != null && p.lng != null) Text(ParkingMath.coords(p.lat, p.lng) + (p.accuracyM?.let { " · ±${it.toInt()} m" } ?: ""),
            style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = Portfolio.colors.textSecondary)
        if (p.notes.isNotBlank()) Text(p.notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        p.meterEndsAt?.let { ends ->
            val left = (ends - now) / 60_000
            InfoBanner(if (left > 0) "Paid parking ends at ${formatTime(millisToLocal(ends).toLocalTime(), use24)} — $left min left" else "Paid parking time is over",
                Modifier.padding(top = 8.dp), tone = when { left <= 0 -> BannerTone.Error; left <= 15 -> BannerTone.Warning; else -> BannerTone.Info })
        }
    }
    if (p.meterEndsAt != null) NotificationsOffCard("the parking-time reminder")
    if (p.lat != null && p.lng != null) PrimaryButton("Open in maps", { confirmMaps = true })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Share", { host.share(parkingShareText(p), "Parking spot") }, Modifier.weight(1f))
        SecondaryButton("I've left", { vm.leave(p) }, Modifier.weight(1f))
    }
    if (confirmMaps) ConfirmationDialog("Open your maps app?", "Your parking spot is sent to the maps app on this phone to show directions.", "Open", {
        val intent = Intent(Intent.ACTION_VIEW, ParkingMath.geoUri(p.lat!!, p.lng!!).toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { host.toast("No maps app found") }
    }, { confirmMaps = false })
}

@Composable
private fun NewParkingForm(vm: ParkingViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var place by rememberSaveable { mutableStateOf("") }
    var floor by rememberSaveable { mutableStateOf("") }
    var slot by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var paid by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableIntStateOf(60) }
    var fix by remember { mutableStateOf<Location?>(null) }
    var locating by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var askingPermission by remember { mutableStateOf(false) }
    val askReminder = rememberReminderPermission("Home & Daily reminds you 10 minutes before your paid parking runs out.")

    fun locate() {
        if (!vm.locationEnabled()) { problem = "Location is turned off on this phone."; return }
        val precise = context.has(Manifest.permission.ACCESS_FINE_LOCATION)
        locating = true; problem = null
        scope.launch {
            fix = vm.locate(precise)
            locating = false
            if (fix == null) problem = "Couldn't get a location fix. Indoors or underground this is common — type the place instead."
        }
    }

    SectionTitle("Save where you parked")
    when {
        askingPermission -> PermissionAsk("Use your location?", "Your current location is read once and stored only on this phone, so you can find your car later.",
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) { ok -> askingPermission = false; if (ok) locate() }
        fix != null -> {
            val f = fix!!
            InfoBanner("Location saved: ${ParkingMath.coords(f.latitude, f.longitude)} (±${f.accuracy.toInt()} m)" +
                if (!context.has(Manifest.permission.ACCESS_FINE_LOCATION)) ". Approximate only — allow precise location for a closer fix." else "", tone = BannerTone.Success)
            TertiaryButton("Remove location", { fix = null })
        }
        else -> SecondaryButton(if (locating) "Finding your location…" else "Use my current location", {
            if (context.has(Manifest.permission.ACCESS_COARSE_LOCATION)) locate() else askingPermission = true
        }, Modifier.fillMaxWidth(), enabled = !locating)
    }
    problem?.let {
        InfoBanner(it, tone = BannerTone.Warning)
        if (!vm.locationEnabled()) TertiaryButton("Open location settings", { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
    }
    InputField(place, { place = it }, "Place", supporting = "Street, mall or car park name")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InputField(floor, { floor = it }, "Floor / level", Modifier.weight(1f))
        InputField(slot, { slot = it }, "Slot / bay", Modifier.weight(1f))
    }
    InputField(notes, { notes = it }, "Vehicle notes", singleLine = false, minLines = 2, supporting = "e.g. Near pillar C4, blue lift. Which car.")
    SwitchRow("Paid parking", paid, { paid = it; askReminder(it) }, supporting = "Reminder 10 minutes before time runs out")
    if (paid) ChipPicker(MeterChoices, minutes, { if (it < 60) "$it min" else "${it / 60} h" }, { minutes = it })
    PrimaryButton("Save parking spot", {
        val f = fix
        vm.save(ParkingEntity(savedAt = System.currentTimeMillis(), lat = f?.latitude, lng = f?.longitude, accuracyM = f?.accuracy,
            place = place.trim(), floor = floor.trim(), slot = slot.trim(), notes = notes.trim(),
            meterEndsAt = if (paid) System.currentTimeMillis() + minutes * 60_000L else null))
        place = ""; floor = ""; slot = ""; notes = ""; paid = false; fix = null
    }, enabled = fix != null || listOf(place, floor, slot, notes).any { it.isNotBlank() })
}
