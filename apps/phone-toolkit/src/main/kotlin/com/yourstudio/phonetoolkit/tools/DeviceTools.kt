package com.yourstudio.phonetoolkit.tools

import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.phonetoolkit.domain.Bytes
import com.yourstudio.phonetoolkit.domain.Durations
import com.yourstudio.phonetoolkit.domain.StorageMath
import com.yourstudio.phonetoolkit.domain.StorageSlice
import com.yourstudio.phonetoolkit.domain.UsageEvent
import com.yourstudio.phonetoolkit.domain.UsageMath
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

// ================================================================ 64. battery

internal data class BatteryInfo(
    val percent: Int,
    val status: String,
    val charging: Boolean,
    val source: String?,
    val health: String?,
    val tempC: Double?,
    val voltageMv: Int?,
    val technology: String?,
    val currentMa: Int?,
    val chargeMah: Int?,
    val cycles: Int?,
    val timeToFullMs: Long?,
)

internal object BatteryReader {
    fun read(context: Context, sticky: Intent?): BatteryInfo? {
        val i = sticky ?: return null
        val bm = context.getSystemService<BatteryManager>()
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val statusCode = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING || statusCode == BatteryManager.BATTERY_STATUS_FULL
        val status = when (statusCode) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "On battery"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Plugged in, not charging"
            else -> "Unknown"
        }
        val source = when {
            plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "Charger (AC)"
            plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "USB"
            plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> "Wireless"
            Build.VERSION.SDK_INT >= 33 && plugged and BatteryManager.BATTERY_PLUGGED_DOCK != 0 -> "Dock"
            else -> null
        }
        val health = when (i.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure reported"
            BatteryManager.BATTERY_HEALTH_COLD -> "Too cold"
            else -> null
        }
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE && it != 0 }?.let { it / 10.0 }
        val voltage = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).takeIf { it > 0 }
        val tech = i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() }
        val cycles = if (Build.VERSION.SDK_INT >= 34) i.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it >= 0 } else null
        fun prop(id: Int): Int? = bm?.getIntProperty(id)?.takeIf { it != Int.MIN_VALUE && it != 0 }
        val current = prop(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)?.let { currentToMa(it) }
        val charge = prop(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.let { it / 1000 }
        val toFull = if (Build.VERSION.SDK_INT >= 28 && charging) bm?.computeChargeTimeRemaining()?.takeIf { it > 0 } else null
        return BatteryInfo(level * 100 / scale, status, charging, source, health, temp, voltage, tech, current, charge, cycles, toFull)
    }

    /** Android documents microamps, but some phones report milliamps. Real phone currents are 10 mA – 10 A. */
    fun currentToMa(raw: Int): Int = if (abs(raw) >= 20_000) raw / 1000 else raw
}

@Composable
fun BatteryScreen(host: ToolHost) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<BatteryInfo?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { info = BatteryReader.read(c, i) }
        }
        val sticky = ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        info = BatteryReader.read(context, sticky)
        onDispose { context.unregisterReceiver(receiver) }
    }
    // Current draw changes without a broadcast, so re-read it every 2 seconds while on screen.
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000); tick++
            info = BatteryReader.read(context, context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        }
    }

    ToolBody("Battery level, charging and temperature as reported by Android.") {
        val b = info
        if (b == null) { InfoBanner("This device didn't report battery information.", tone = BannerTone.Warning); return@ToolBody }
        PortfolioCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    Gauge(b.percent / 100f, Modifier.size(140.dp))
                    Text("${b.percent}%", style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(b.status, style = MaterialTheme.typography.titleMedium)
                    b.source?.let { Text(it, color = Portfolio.colors.textSecondary) }
                    b.timeToFullMs?.let { Text("Full in about ${Durations.short(it)}", color = Portfolio.colors.textSecondary) }
                }
            }
        }
        b.tempC?.let { t ->
            when {
                t >= 45 -> InfoBanner("Battery is hot (${"%.1f".format(t)} °C). Unplug, close heavy apps and keep the phone out of the sun.", tone = BannerTone.Error)
                t >= 40 -> InfoBanner("Battery is warm (${"%.1f".format(t)} °C). Charging may slow down to protect it.", tone = BannerTone.Warning)
                t < 0 -> InfoBanner("Battery is below freezing. Avoid charging until it warms up.", tone = BannerTone.Warning)
                else -> {}
            }
        }
        InfoCard("Details", buildList {
            add("Health status" to (b.health ?: "Not reported"))
            b.tempC?.let { add("Temperature" to "%.1f °C".format(it)) }
            b.voltageMv?.let { add("Voltage" to "%.2f V".format(it / 1000.0)) }
            b.currentMa?.let { add((if (b.charging) "Charging current" else "Current draw") to "${abs(it)} mA") }
            if (b.currentMa != null && b.voltageMv != null) add("Power" to "%.1f W".format(abs(b.currentMa) * b.voltageMv / 1_000_000.0))
            b.chargeMah?.let { add("Charge remaining" to "$it mAh") }
            b.cycles?.let { add("Charge cycles" to "$it") }
            b.technology?.let { add("Technology" to it) }
        })
        Text(
            "“Health status” is Android's own good/overheating/failure flag. Most phones don't share remaining capacity (wear %) with apps, so it isn't shown. Current is as reported by the phone and can lag a few seconds.",
            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary,
        )
        SecondaryButton("Android battery settings", {
            context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Settings)
    }
}

// ================================================================ 65. storage

internal data class StorageReport(
    val total: Long, val free: Long,
    val slices: List<StorageSlice>?,
    val topApps: List<Pair<String, Long>>,
    val removable: List<Triple<String, Long, Long>>,
)

@HiltViewModel
class StorageViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    private val _report = MutableStateFlow<StorageReport?>(null)
    internal val report = _report.asStateFlow()

    fun load(withUsageAccess: Boolean) = viewModelScope.launch { _report.value = withContext(Dispatchers.IO) { read(withUsageAccess) } }

    private fun read(access: Boolean): StorageReport {
        val ssm = context.getSystemService<StorageStatsManager>()
        val uuid = StorageManager.UUID_DEFAULT
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = runCatching { ssm!!.getTotalBytes(uuid) }.getOrElse { stat.totalBytes }
        val free = runCatching { ssm!!.getFreeBytes(uuid) }.getOrElse { stat.availableBytes }
        var slices: List<StorageSlice>? = null
        var top = emptyList<Pair<String, Long>>()
        if (access && ssm != null) {
            val user = Process.myUserHandle()
            runCatching {
                val apps = ssm.queryStatsForUser(uuid, user)
                val media = ssm.queryExternalStatsForUser(uuid, user)
                slices = StorageMath.slices(total, free, listOf(
                    StorageSlice("Apps & app data", apps.appBytes + apps.dataBytes),
                    StorageSlice("Photos", media.imageBytes),
                    StorageSlice("Videos", media.videoBytes),
                    StorageSlice("Audio", media.audioBytes),
                ))
            }
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val pkgs = pm.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }.distinct()
            top = pkgs.mapNotNull { p ->
                runCatching { ssm.queryStatsForPackage(uuid, p, user).let { appLabel(context, p) to (it.appBytes + it.dataBytes) } }.getOrNull()
            }.sortedByDescending { it.second }.take(10)
        }
        val removable = context.getSystemService<StorageManager>()?.storageVolumes.orEmpty()
            .filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
            .mapNotNull { v ->
                val dir: File? = if (Build.VERSION.SDK_INT >= 30) v.directory else null
                dir?.let { runCatching { StatFs(it.path) }.getOrNull() }?.let { Triple(v.getDescription(context), it.totalBytes, it.availableBytes) }
            }
        return StorageReport(total, free, slices, top, removable)
    }
}

private val sliceColors = listOf(Color(0xFF0B7285), Color(0xFF7048E8), Color(0xFFD9480F), Color(0xFF2F9E44), Color(0xFF868E96))

@Composable
fun StorageScreen(host: ToolHost, vm: StorageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val access = rememberUsageAccess()
    val report by vm.report.collectAsStateWithLifecycle()
    LaunchedEffect(access) { vm.load(access) }

    ToolBody("How full your phone is and what's taking the space.") {
        val r = report
        if (r == null) { Text("Measuring…", color = Portfolio.colors.textSecondary); return@ToolBody }
        val used = (r.total - r.free).coerceAtLeast(0)
        PortfolioCard {
            Text("${Bytes.format(used)} used of ${Bytes.format(r.total)}", style = MaterialTheme.typography.titleMedium.merge(NumericStyle))
            UsageBar("Internal storage", "${Bytes.format(r.free)} free", used.toFloat() / r.total.coerceAtLeast(1))
        }
        StorageMath.warning(r.total, r.free)?.let { InfoBanner(it, tone = BannerTone.Warning) }

        if (r.slices == null) {
            UsageAccessCard("To break storage down into apps, photos, videos and audio, Android requires usage access.")
        } else {
            SectionTitle("By category")
            PortfolioCard {
                r.slices.forEachIndexed { i, s -> UsageBar(s.label, Bytes.format(s.bytes), s.bytes.toFloat() / r.total.coerceAtLeast(1), sliceColors[i % sliceColors.size]) }
            }
            if (r.topApps.isNotEmpty()) {
                SectionTitle("Largest apps")
                PortfolioCard {
                    val max = r.topApps.first().second.toFloat().coerceAtLeast(1f)
                    r.topApps.forEach { (name, bytes) -> UsageBar(name, Bytes.format(bytes), bytes / max) }
                }
            }
        }
        r.removable.forEach { (name, total, free) ->
            PortfolioCard { UsageBar(name, "${Bytes.format(free)} free of ${Bytes.format(total)}", (total - free).toFloat() / total.coerceAtLeast(1)) }
        }
        Text("Phone Toolkit only reads sizes; it never deletes files. Free space in Android's own storage settings.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        SecondaryButton("Open Android storage settings", {
            context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Settings)
    }
}

// ================================================================ 66. screen time

internal data class ScreenTimeData(
    /** Index 0 = today, 1 = yesterday… 13. */
    val perDay: List<Map<String, Long>>,
    val unlocks: List<Int>,
    val labels: Map<String, String>,
    val oldestEvent: LocalDate?,
)

@HiltViewModel
class ScreenTimeViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    private val _data = MutableStateFlow<ScreenTimeData?>(null)
    internal val data = _data.asStateFlow()

    fun load() = viewModelScope.launch { _data.value = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() } }

    private fun read(): ScreenTimeData {
        val usm = context.getSystemService<UsageStatsManager>()!!
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        // Start half a day early so apps already open at midnight are counted from midnight.
        val events = usm.queryEvents(ms(today.minusDays(13)) - 12 * 3_600_000L, now)
        val list = ArrayList<UsageEvent>(4096)
        val unlockTimes = ArrayList<Long>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> list += UsageEvent(e.packageName, e.className.orEmpty(), UsageMath.RESUMED, e.timeStamp)
                UsageEvents.Event.MOVE_TO_BACKGROUND -> list += UsageEvent(e.packageName, e.className.orEmpty(), UsageMath.PAUSED, e.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> list += UsageEvent("", "", UsageMath.SCREEN_OFF, e.timeStamp)
                UsageEvents.Event.DEVICE_SHUTDOWN -> list += UsageEvent("", "", UsageMath.SHUTDOWN, e.timeStamp)
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlockTimes += e.timeStamp
            }
        }
        // The home screen isn't "screen time".
        val home = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val filtered = list.filter { it.pkg != home }
        val perDay = (0L..13L).map { back ->
            val d = today.minusDays(back)
            UsageMath.foreground(filtered, ms(d), if (back == 0L) now else ms(d.plusDays(1)))
        }
        val unlocks = (0L..13L).map { back -> val d = today.minusDays(back); unlockTimes.count { it >= ms(d) && it < ms(d.plusDays(1)) } }
        val labels = perDay.flatMap { it.keys }.distinct().associateWith { appLabel(context, it) }
        val oldest = list.minOfOrNull { it.time }?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        return ScreenTimeData(perDay, unlocks, labels, oldest)
    }
}

@Composable
fun ScreenTimeScreen(host: ToolHost, vm: ScreenTimeViewModel = hiltViewModel()) {
    val access = rememberUsageAccess()
    val data by vm.data.collectAsStateWithLifecycle()
    var weekly by rememberSaveable { mutableStateOf(false) }
    var dayBack by rememberSaveable { mutableIntStateOf(0) }
    val locale = currentLocale()
    OnResume { if (access) vm.load() }
    LaunchedEffect(access) { if (access && vm.data.value == null) vm.load() }

    ToolBody("How long you spend in each app, per day and per week.") {
        if (!access) { UsageAccessCard("Screen time comes from Android's app usage records, which need usage access."); return@ToolBody }
        val d = data
        if (d == null) { Text("Reading usage…", color = Portfolio.colors.textSecondary); return@ToolBody }
        SegmentedPicker(listOf(false, true), weekly, { if (it) "This week" else "Day" }, { weekly = it })
        fun label(pkg: String) = d.labels[pkg] ?: pkg

        if (!weekly) {
            val day = LocalDate.now().minusDays(dayBack.toLong())
            val usage = d.perDay[dayBack]
            val total = usage.values.sum()
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ dayBack++ }, enabled = dayBack < 13) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous day") }
                Text(
                    when (dayBack) { 0 -> "Today"; 1 -> "Yesterday"; else -> day.format(DateTimeFormatter.ofPattern("EEEE d MMM", locale)) },
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                )
                IconButton({ dayBack-- }, enabled = dayBack > 0) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next day") }
            }
            PortfolioCard {
                Text(Durations.short(total), style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                Text("Screen time · ${d.unlocks[dayBack]} unlocks", color = Portfolio.colors.textSecondary)
            }
            if (usage.isEmpty()) {
                Text(
                    if (d.oldestEvent != null && day.isBefore(d.oldestEvent)) "Android has no usage records this far back." else "No app use recorded.",
                    color = Portfolio.colors.textSecondary,
                )
            } else {
                PortfolioCard {
                    val sorted = usage.entries.sortedByDescending { it.value }
                    val max = sorted.first().value.toFloat()
                    sorted.take(15).forEach { (pkg, ms) -> UsageBar(label(pkg), Durations.short(ms), ms / max) }
                }
            }
        } else {
            val week = (6 downTo 0).map { it }
            val totals = week.map { d.perDay[it].values.sum() }
            PortfolioCard {
                val sum = totals.sum()
                Text(Durations.short(sum), style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                Text("Last 7 days · daily average ${Durations.short(sum / 7)}", color = Portfolio.colors.textSecondary)
                BarChart(
                    totals.map { it / 60_000f },
                    week.map { LocalDate.now().minusDays(it.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, locale) },
                    highlight = 6,
                    description = "Daily screen time: " + week.mapIndexed { i, back -> "${LocalDate.now().minusDays(back.toLong()).dayOfWeek.getDisplayName(TextStyle.FULL, locale)} ${Durations.short(totals[i])}" }.joinToString(),
                )
            }
            // Compare each app with the 7 days before.
            fun sumRange(r: IntRange): Map<String, Long> = r.flatMap { d.perDay[it].entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
            val thisWeek = sumRange(0..6); val lastWeek = sumRange(7..13)
            val hasLastWeek = lastWeek.isNotEmpty() && (d.oldestEvent?.let { !it.isAfter(LocalDate.now().minusDays(13)) } ?: false)
            SectionTitle("Apps this week")
            if (thisWeek.isEmpty()) Text("No app use recorded.", color = Portfolio.colors.textSecondary)
            else PortfolioCard {
                val sorted = thisWeek.entries.sortedByDescending { it.value }
                val max = sorted.first().value.toFloat()
                sorted.take(12).forEach { (pkg, ms) ->
                    val before = lastWeek[pkg] ?: 0
                    val change = if (!hasLastWeek) "" else if (before == 0L) " · new" else {
                        val pct = ((ms - before) * 100 / before).toInt()
                        if (pct >= 0) " · ↑ $pct%" else " · ↓ ${-pct}%"
                    }
                    UsageBar(label(pkg), Durations.short(ms) + change, ms / max)
                }
            }
            if (!hasLastWeek) Text("Comparison with the previous week appears once Android has two weeks of records.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        Text("Time counts while an app is on screen. The home screen is left out. Records stay on this phone.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
    }
}

// ================================================================ 75. device information

internal object DeviceReport {
    fun sections(context: Context): List<Pair<String, List<Pair<String, String>>>> {
        val am = context.getSystemService<ActivityManager>()
        val mem = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val wm = context.getSystemService<WindowManager>()
        val metrics: DisplayMetrics = context.resources.displayMetrics
        @Suppress("DEPRECATION") val display = wm?.defaultDisplay
        val mode = display?.mode
        val (w, h) = mode?.let { it.physicalWidth to it.physicalHeight } ?: (metrics.widthPixels to metrics.heightPixels)
        val inches = Math.hypot(w / metrics.xdpi.toDouble(), h / metrics.ydpi.toDouble())
        val battery = BatteryReader.read(context, context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        val stat = StatFs(Environment.getDataDirectory().path)
        val cores = Runtime.getRuntime().availableProcessors()
        val maxFreq = (0 until cores).mapNotNull { runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull() }.maxOrNull()
        val sensors = context.getSystemService<SensorManager>()?.getSensorList(Sensor.TYPE_ALL).orEmpty()
        val refresh = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: display?.refreshRate
        return listOf(
            "Device" to listOf(
                "Model" to Build.MODEL,
                "Manufacturer" to Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
                "Brand" to Build.BRAND.replaceFirstChar { it.uppercase() },
                "Device code" to Build.DEVICE,
            ),
            "Software" to listOfNotNull(
                "Android version" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                Build.VERSION.SECURITY_PATCH.takeIf { it.isNotBlank() }?.let { "Security patch" to it },
                "Build" to Build.DISPLAY,
            ),
            "Processor" to listOfNotNull(
                if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != Build.UNKNOWN) "Chipset" to "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else "Hardware" to Build.HARDWARE,
                "Cores" to "$cores",
                maxFreq?.let { "Max clock" to "%.2f GHz".format(it / 1_000_000.0) },
                "Architecture" to Build.SUPPORTED_ABIS.joinToString(", "),
            ),
            "Memory" to listOf(
                "RAM" to Bytes.format(mem.totalMem),
                "Available now" to Bytes.format(mem.availMem),
            ),
            "Screen" to listOfNotNull(
                "Resolution" to "$w × $h px",
                "Density" to "${metrics.densityDpi} dpi",
                "Size (approx.)" to "%.1f in".format(inches),
                refresh?.let { "Max refresh rate" to "%.0f Hz".format(it) },
            ),
            "Battery" to listOfNotNull(
                battery?.let { "Level" to "${it.percent}%" },
                battery?.let { "Status" to it.status },
                battery?.tempC?.let { "Temperature" to "%.1f °C".format(it) },
            ),
            "Storage" to listOf(
                "Total" to Bytes.format(stat.totalBytes),
                "Free" to Bytes.format(stat.availableBytes),
            ),
            "Sensors" to listOf("Count" to "${sensors.size}") + sensors.map { it.name }.distinct().take(30).map { "" to it },
        )
    }

    fun text(sections: List<Pair<String, List<Pair<String, String>>>>) = sections.joinToString("\n\n") { (title, rows) ->
        title + "\n" + rows.joinToString("\n") { (l, v) -> if (l.isBlank()) "  $v" else "  $l: $v" }
    }
}

@Composable
fun DeviceInfoScreen(host: ToolHost) {
    val context = LocalContext.current
    var sections by remember { mutableStateOf(DeviceReport.sections(context)) }
    OnResume { sections = DeviceReport.sections(context) }
    ToolBody("Model, Android version, processor, memory, screen, battery and storage.") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Copy all", { host.copy("Device information", DeviceReport.text(sections)) }, Modifier.weight(1f), icon = Icons.Outlined.ContentCopy)
            SecondaryButton("Share", { host.share(DeviceReport.text(sections), "Device information") }, Modifier.weight(1f), icon = Icons.Outlined.Share)
        }
        sections.forEach { (title, rows) ->
            PortfolioCard {
                Text(title, style = MaterialTheme.typography.titleMedium)
                rows.forEach { (l, v) ->
                    if (l.isBlank()) Text(v, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, modifier = Modifier.semantics {})
                    else InfoRow(l, v)
                }
            }
        }
        Text("Values come straight from Android. Anything this phone doesn't report to apps is left out.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
    }
}
