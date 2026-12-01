package com.yourstudio.phonetoolkit.tools

import android.Manifest
import android.annotation.SuppressLint
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.phonetoolkit.data.PhoneDatabase
import com.yourstudio.phonetoolkit.data.SpeedResultEntity
import com.yourstudio.phonetoolkit.domain.Bytes
import com.yourstudio.phonetoolkit.domain.SpeedMath
import com.yourstudio.phonetoolkit.domain.WifiBand
import com.yourstudio.phonetoolkit.domain.WifiMath
import com.yourstudio.phonetoolkit.speed.SpeedLimits
import com.yourstudio.phonetoolkit.speed.SpeedPhase
import com.yourstudio.phonetoolkit.speed.SpeedProgress
import com.yourstudio.phonetoolkit.speed.SpeedResult
import com.yourstudio.phonetoolkit.speed.SpeedTestProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

// ================================================================ network type

data class NetType(val label: String, val metered: Boolean, val connected: Boolean)

internal fun currentNetwork(context: Context): NetType {
    val cm = context.getSystemService<ConnectivityManager>() ?: return NetType("Unknown", true, false)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return NetType("No connection", true, false)
    val label = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        else -> "Other"
    }
    return NetType(label, cm.isActiveNetworkMetered, caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
}

// ================================================================ 61. speed test

sealed interface SpeedUi {
    data object Idle : SpeedUi
    data class Running(val progress: SpeedProgress, val ping: Double?, val down: Double?) : SpeedUi
    data class Done(val result: SpeedResult, val network: String) : SpeedUi
    data class Failed(val message: String) : SpeedUi
}

@HiltViewModel
class SpeedViewModel @Inject constructor(
    private val db: PhoneDatabase,
    private val provider: SpeedTestProvider,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val history = db.dao().speedResults().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _ui = MutableStateFlow<SpeedUi>(SpeedUi.Idle)
    val ui = _ui.asStateFlow()
    private var job: Job? = null
    val providerName get() = provider.name

    fun network() = currentNetwork(context)

    fun start(light: Boolean) {
        if (job?.isActive == true) return
        val net = network()
        if (!net.connected) { _ui.value = SpeedUi.Failed("You're offline. Connect to Wi-Fi or mobile data and try again."); return }
        var ping: Double? = null; var down: Double? = null
        _ui.value = SpeedUi.Running(SpeedProgress(SpeedPhase.Latency), null, null)
        job = viewModelScope.launch {
            try {
                val result = provider.run(if (light) SpeedLimits.Light else SpeedLimits.Full) { p ->
                    if (p.phase == SpeedPhase.Latency) ping = p.pingMs
                    if (p.phase == SpeedPhase.Download) down = p.mbps
                    _ui.value = SpeedUi.Running(p, ping, down)
                }
                db.dao().insertSpeed(
                    SpeedResultEntity(
                        at = System.currentTimeMillis(), downloadMbps = result.downloadMbps, uploadMbps = result.uploadMbps,
                        pingMs = result.pingMs, jitterMs = result.jitterMs, network = net.label, server = result.server, bytesUsed = result.bytesUsed,
                    ),
                )
                _ui.value = SpeedUi.Done(result, net.label)
            } catch (e: CancellationException) {
                _ui.value = SpeedUi.Idle
                throw e
            } catch (e: Exception) {
                _ui.value = SpeedUi.Failed("The test couldn't finish (${e.message ?: e.javaClass.simpleName}). Check your connection and try again. No result was saved.")
            }
        }
    }

    fun cancel() { job?.cancel(); job = null; _ui.value = SpeedUi.Idle }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteSpeed(id) }
}

internal fun speedShareText(down: Double, up: Double, ping: Double, jitter: Double, network: String, server: String, provider: String) = buildString {
    appendLine("Internet speed test ($network)")
    appendLine("Download: ${SpeedMath.format(down)} Mbps")
    appendLine("Upload: ${SpeedMath.format(up)} Mbps")
    appendLine("Ping: ${ping.toInt()} ms (jitter ${jitter.toInt()} ms)")
    append("Server: $provider${if (server.isNotBlank()) " $server" else ""}")
}

@Composable
fun SpeedTestScreen(host: ToolHost, vm: SpeedViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    var net by remember { mutableStateOf(vm.network()) }
    OnResume { net = vm.network() }
    var light by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val useLight = light ?: net.metered
    // Leaving the screen stops a running test so it doesn't keep using data.
    val activity = LocalContext.current.findActivity()
    DisposableEffect(Unit) { onDispose { if (activity?.isChangingConfigurations != true) vm.cancel() } }

    ToolBody("Measures your real download and upload speed and ping against ${vm.providerName}'s nearest speed-test server.") {
        PortfolioCard {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val (value, label) = when (val s = ui) {
                    is SpeedUi.Running -> when (s.progress.phase) {
                        SpeedPhase.Latency -> (s.ping?.let { "${it.toInt()}" } ?: "…") to "Ping (ms)"
                        else -> (s.progress.mbps?.let { SpeedMath.format(it) } ?: "…") to "${s.progress.phase.label} (Mbps)"
                    }
                    is SpeedUi.Done -> SpeedMath.format(s.result.downloadMbps) to "Download (Mbps)"
                    else -> "—" to "Mbps"
                }
                val fraction = when (val s = ui) {
                    is SpeedUi.Running -> ((s.progress.mbps ?: 0.0) / 200.0).toFloat().coerceIn(0f, 1f)
                    is SpeedUi.Done -> (s.result.downloadMbps / 200.0).toFloat().coerceIn(0f, 1f)
                    else -> 0f
                }
                Gauge(fraction, Modifier.size(220.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(value, style = MaterialTheme.typography.displaySmall.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
                }
            }
            (ui as? SpeedUi.Running)?.let { s ->
                Text("Testing ${s.progress.phase.label.lowercase()}…", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                LinearProgressIndicator(progress = { s.progress.fraction }, modifier = Modifier.fillMaxWidth())
            }
            val done = ui as? SpeedUi.Done
            val running = ui as? SpeedUi.Running
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat("Ping", (done?.result?.pingMs ?: running?.ping)?.let { "${it.toInt()} ms" } ?: "—")
                Stat("Download", (done?.result?.downloadMbps ?: running?.down)?.let { "${SpeedMath.format(it)} Mbps" } ?: "—")
                Stat("Upload", done?.result?.uploadMbps?.let { "${SpeedMath.format(it)} Mbps" } ?: (running?.takeIf { it.progress.phase == SpeedPhase.Upload }?.progress?.mbps?.let { "${SpeedMath.format(it)} Mbps" } ?: "—"))
            }
        }

        when (val s = ui) {
            is SpeedUi.Running -> SecondaryButton("Stop test", vm::cancel, Modifier.fillMaxWidth(), icon = Icons.Outlined.Stop)
            else -> {
                if (net.metered) InfoBanner("You're on ${net.label.lowercase()}, which may count against your data plan.", tone = BannerTone.Warning)
                SegmentedPicker(listOf(true, false), useLight, { if (it) "Light (≤ 120 MB)" else "Full (≤ 1 GB)" }, { light = it })
                PrimaryButton(if (s is SpeedUi.Done) "Test again" else "Start test", { vm.start(useLight) }, icon = Icons.Outlined.NetworkCheck, enabled = net.connected)
                if (!net.connected) InfoBanner("No internet connection.", tone = BannerTone.Error)
            }
        }

        (ui as? SpeedUi.Failed)?.let { InfoBanner(it.message, tone = BannerTone.Error) }
        (ui as? SpeedUi.Done)?.let { d ->
            val r = d.result
            PortfolioCard {
                Text(SpeedMath.verdict(r.downloadMbps), style = MaterialTheme.typography.titleSmall)
                InfoRow("Jitter", "${r.jitterMs.toInt()} ms")
                InfoRow("Connection", d.network)
                InfoRow("Server", listOf(vm.providerName, r.server).filter { it.isNotBlank() }.joinToString(" · "))
                InfoRow("Data used by test", Bytes.format(r.bytesUsed))
                SecondaryButton("Share result", { host.share(speedShareText(r.downloadMbps, r.uploadMbps, r.pingMs, r.jitterMs, d.network, r.server, vm.providerName), "Speed test result") }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Share)
            }
        }
        Text(
            "Speeds change with time of day, distance from the router or tower, and other devices using the connection. Results are real measurements, never estimates.",
            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary,
        )

        SectionTitle("History")
        when {
            history == null -> {}
            history!!.isEmpty() -> Text("Your past tests will appear here.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            else -> PortfolioCard {
                history!!.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = Portfolio.colors.border)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                            Text("↓ ${SpeedMath.format(r.downloadMbps)}  ↑ ${SpeedMath.format(r.uploadMbps)} Mbps · ${r.pingMs.toInt()} ms", style = MaterialTheme.typography.bodyLarge.merge(NumericStyle))
                            Text("${r.network} · ${whenText(r.at)}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        IconButton({ host.share(speedShareText(r.downloadMbps, r.uploadMbps, r.pingMs, r.jitterMs, r.network, r.server, vm.providerName), "Speed test result") }) { Icon(Icons.Outlined.Share, "Share this result") }
                        IconButton({ vm.delete(r.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete this result") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
        Text(value, style = MaterialTheme.typography.titleSmall.merge(NumericStyle))
    }
}

/** 270° arc gauge. */
@Composable
internal fun Gauge(fraction: Float, modifier: Modifier = Modifier) {
    val track = Portfolio.colors.surfaceMuted
    val fill = Portfolio.colors.primary
    Canvas(modifier) {
        val stroke = 18.dp.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(track, 135f, 270f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        if (fraction > 0) drawArc(fill, 135f, 270f * fraction, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

// ================================================================ 62. wi-fi analyzer

internal data class WifiNetwork(val ssid: String, val bssid: String, val rssi: Int, val freq: Int, val security: String, val widthMhz: Int?) {
    val band get() = WifiMath.band(freq)
    val channel get() = WifiMath.channel(freq)
}

internal data class ConnectedWifi(
    val ssid: String?, val rssi: Int, val freq: Int, val linkMbps: Int, val standard: String?,
    val ip: String?, val gateway: String?, val dns: List<String>,
)

@HiltViewModel
class WifiViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    private val wifi = context.applicationContext.getSystemService<WifiManager>()
    private val _networks = MutableStateFlow<List<WifiNetwork>>(emptyList())
    internal val networks = _networks.asStateFlow()
    private val _connected = MutableStateFlow<ConnectedWifi?>(null)
    internal val connected = _connected.asStateFlow()
    private val _lastScan = MutableStateFlow<Long?>(null)
    val lastScan = _lastScan.asStateFlow()

    val supported get() = wifi != null
    val wifiOn get() = wifi?.isWifiEnabled == true
    fun locationOn(): Boolean = context.getSystemService<LocationManager>()?.let { if (Build.VERSION.SDK_INT >= 28) it.isLocationEnabled else true } ?: false

    @SuppressLint("MissingPermission")
    fun readResults() {
        val w = wifi ?: return
        val list = runCatching { w.scanResults }.getOrDefault(emptyList())
        _networks.value = list.map { it.toNetwork() }.sortedByDescending { it.rssi }
        if (list.isNotEmpty()) _lastScan.value = System.currentTimeMillis()
        readConnected()
    }

    /** Asks Android for a fresh scan. Android limits apps to 4 scans every 2 minutes; false = throttled. */
    @Suppress("DEPRECATION")
    fun scan(): Boolean = runCatching { wifi?.startScan() == true }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun ScanResult.toNetwork(): WifiNetwork {
        val name = (if (Build.VERSION.SDK_INT >= 33) wifiSsid?.toString()?.trim('"') else SSID).orEmpty()
        val width = when (channelWidth) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20; ScanResult.CHANNEL_WIDTH_40MHZ -> 40; ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            else -> if (Build.VERSION.SDK_INT >= 33 && channelWidth == ScanResult.CHANNEL_WIDTH_320MHZ) 320 else null
        }
        return WifiNetwork(name.ifBlank { "(hidden network)" }, BSSID.orEmpty(), level, frequency, WifiMath.security(capabilities.orEmpty()), width)
    }

    @Suppress("DEPRECATION")
    private fun readConnected() {
        val w = wifi ?: return
        val cm = context.getSystemService<ConnectivityManager>()
        val net = cm?.allNetworks?.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        if (net == null) { _connected.value = null; return }
        val info = w.connectionInfo ?: return
        val link = cm.getLinkProperties(net)
        val ssid = info.ssid?.trim('"')?.takeUnless { it == "<unknown ssid>" || it.isBlank() }
        val standard = if (Build.VERSION.SDK_INT >= 30) when (info.wifiStandard) {
            ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"; ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
            ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"; ScanResult.WIFI_STANDARD_11AD -> "WiGig (802.11ad)"
            ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7 (802.11be)"; ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"; else -> null
        } else null
        _connected.value = ConnectedWifi(
            ssid = ssid, rssi = info.rssi, freq = info.frequency, linkMbps = info.linkSpeed, standard = standard,
            ip = link?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress,
            gateway = link?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress,
            dns = link?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty(),
        )
    }
}

@Composable
fun WifiAnalyzerScreen(host: ToolHost, vm: WifiViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scanPerm = if (Build.VERSION.SDK_INT >= 33) rememberPermissions(Manifest.permission.NEARBY_WIFI_DEVICES) { if (it) vm.scan() }
    else rememberPermissions(Manifest.permission.ACCESS_FINE_LOCATION) { if (it) vm.scan() }
    val locationPerm = rememberPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
    val networks by vm.networks.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val lastScan by vm.lastScan.collectAsStateWithLifecycle()
    var wifiOn by remember { mutableStateOf(vm.wifiOn) }
    var locationOn by remember { mutableStateOf(vm.locationOn()) }
    var throttled by remember { mutableStateOf(false) }
    var band by rememberSaveable { mutableStateOf<WifiBand?>(null) }

    OnResume { wifiOn = vm.wifiOn; locationOn = vm.locationOn(); if (scanPerm.granted) vm.readResults() }
    // New scan results arrive as a broadcast while this screen is open.
    DisposableEffect(scanPerm.granted) {
        if (!scanPerm.granted) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { vm.readResults() } }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION).apply { addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION) }
        androidx.core.content.ContextCompat.registerReceiver(context, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        vm.scan(); vm.readResults()
        onDispose { context.unregisterReceiver(receiver) }
    }

    ToolBody("Signal strength, channels and security of the Wi-Fi networks around you.") {
        if (!vm.supported) { EmptyState("No Wi-Fi", "This device doesn't report Wi-Fi hardware."); return@ToolBody }
        if (!wifiOn) {
            InfoBanner("Wi-Fi is off. Turn it on to see networks.", tone = BannerTone.Warning)
            SecondaryButton("Open Wi-Fi settings", {
                val i = if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, Modifier.fillMaxWidth())
        }
        if (!scanPerm.granted) {
            PermissionCard(
                if (Build.VERSION.SDK_INT >= 33) "Allow nearby devices" else "Allow location",
                if (Build.VERSION.SDK_INT >= 33) "Android needs the “Nearby devices” permission to list Wi-Fi networks. Phone Toolkit doesn't use it to work out where you are."
                else "On this Android version, listing Wi-Fi networks requires location permission (Wi-Fi networks can reveal location). Phone Toolkit doesn't store or upload your location.",
                scanPerm,
            )
            return@ToolBody
        }
        if (Build.VERSION.SDK_INT < 33 && !locationOn) {
            InfoBanner("Location is switched off, so Android returns no Wi-Fi networks. Turn on Location in quick settings.", tone = BannerTone.Warning)
        }

        connected?.let { c ->
            PortfolioCard {
                Text("Connected network", style = MaterialTheme.typography.titleMedium)
                InfoRow("Name", c.ssid ?: "Hidden by Android")
                InfoRow("Signal", "${c.rssi} dBm · ${WifiMath.quality(c.rssi)}")
                InfoRow("Band / channel", "${WifiMath.band(c.freq).label} · ${WifiMath.channel(c.freq)?.let { "ch $it" } ?: "—"} (${c.freq} MHz)")
                if (c.linkMbps > 0) InfoRow("Link speed", "${c.linkMbps} Mbps")
                c.standard?.let { InfoRow("Standard", it) }
                c.ip?.let { InfoRow("IP address", it) }
                c.gateway?.let { InfoRow("Router (gateway)", it) }
                if (c.dns.isNotEmpty()) InfoRow("DNS", c.dns.take(2).joinToString(", "))
                if (c.ssid == null && Build.VERSION.SDK_INT >= 33 && !locationPerm.granted) {
                    Text("Android only reveals the connected network's name to apps with location permission.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                    SecondaryButton("Show network name", locationPerm.request, Modifier.fillMaxWidth())
                }
            }
        }

        SectionTitle("Nearby networks (${networks.size})", action = {
            IconButton({ throttled = !vm.scan(); vm.readResults() }) { Icon(Icons.Outlined.Refresh, "Scan again") }
        })
        if (throttled) InfoBanner("Android allows only a few scans every 2 minutes. Showing the latest results.", tone = BannerTone.Info)
        lastScan?.let { Text("Updated ${whenText(it)}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary) }
        val bands = networks.map { it.band }.distinct().filter { it != WifiBand.Unknown }.sortedBy { it.ordinal }
        if (bands.size > 1) ChipPicker(listOf<WifiBand?>(null) + bands, band, { it?.label ?: "All" }, { band = it })
        val shown = networks.filter { band == null || it.band == band }
        if (shown.isEmpty()) {
            Text("No networks found yet. Scanning can take a few seconds.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        } else {
            val others = networks.mapNotNull { n -> n.channel?.let { it to n.band } }
            PortfolioCard {
                shown.forEachIndexed { i, n ->
                    if (i > 0) HorizontalDivider(color = Portfolio.colors.border)
                    val busy = n.channel?.let { WifiMath.congestion(it, n.band, others) - 1 } ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                        SignalBars(WifiMath.bars(n.rssi))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(n.ssid, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                listOfNotNull(n.band.label, n.channel?.let { "ch $it" }, n.widthMhz?.let { "$it MHz wide" }, n.security).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary,
                            )
                            if (busy >= 3) Text("$busy other networks on this channel", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.warningText)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${n.rssi} dBm", style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
                            Text("${WifiMath.percent(n.rssi)}%", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                    }
                }
            }
        }
        Text("Signal (dBm): −50 is excellent, −70 is fair, below −80 is weak. Crowded 2.4 GHz channels slow everyone down — 5 GHz is usually faster nearby.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
    }
}

@Composable
private fun SignalBars(bars: Int) {
    val on = Portfolio.colors.primary; val off = Portfolio.colors.surfaceMuted
    Canvas(Modifier.size(24.dp).semantics { contentDescription = "$bars of 4 bars" }) {
        val w = size.width / 5
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4
            drawRect(if (i < bars) on else off, topLeft = Offset(i * w * 1.3f, size.height - h), size = Size(w, h))
        }
    }
}

// ================================================================ 63. data usage

internal data class DayUsage(val date: LocalDate, val wifi: Long, val mobile: Long)
internal data class AppUsage(val name: String, val bytes: Long)
internal data class DataUsage(
    val days: List<DayUsage>,
    val monthWifi: Long, val monthMobile: Long,
    val topApps: List<AppUsage>,
    val mobileAvailable: Boolean,
)
internal data class BootCounters(val total: Long, val mobile: Long, val thisApp: Long)

@HiltViewModel
class DataUsageViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    private val _usage = MutableStateFlow<DataUsage?>(null)
    internal val usage = _usage.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    /** Counters every app can read, no permission: since the phone was last restarted. */
    internal fun counters(): BootCounters {
        fun ok(v: Long) = if (v == TrafficStats.UNSUPPORTED.toLong()) 0L else v
        val uid = Process.myUid()
        return BootCounters(
            total = ok(TrafficStats.getTotalRxBytes()) + ok(TrafficStats.getTotalTxBytes()),
            mobile = ok(TrafficStats.getMobileRxBytes()) + ok(TrafficStats.getMobileTxBytes()),
            thisApp = ok(TrafficStats.getUidRxBytes(uid)) + ok(TrafficStats.getUidTxBytes(uid)),
        )
    }

    fun load(cycleStartDay: Int) {
        if (_loading.value) return
        _loading.value = true
        viewModelScope.launch {
            _usage.value = withContext(Dispatchers.IO) { runCatching { query(cycleStartDay) }.getOrNull() }
            _loading.value = false
        }
    }

    private fun query(cycleStartDay: Int): DataUsage {
        val nsm = context.getSystemService<NetworkStatsManager>()!!
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        fun device(type: Int, from: Long, to: Long): Long? = runCatching {
            nsm.querySummaryForDevice(type, null, from, to)?.let { it.rxBytes + it.txBytes } ?: 0L
        }.getOrNull()
        val now = System.currentTimeMillis()
        var mobileOk = true
        val days = (0L until 30L).map { back ->
            val d = today.minusDays(back)
            val to = if (back == 0L) now else ms(d.plusDays(1))
            val mobile = device(ConnectivityManager.TYPE_MOBILE, ms(d), to)
            if (mobile == null) mobileOk = false
            DayUsage(d, device(ConnectivityManager.TYPE_WIFI, ms(d), to) ?: 0, mobile ?: 0)
        }
        val cycleStart = today.withDayOfMonth(1).plusDays((cycleStartDay - 1).toLong()).let { if (it.isAfter(today)) it.minusMonths(1) else it }
        val monthWifi = device(ConnectivityManager.TYPE_WIFI, ms(cycleStart), now) ?: 0
        val monthMobile = device(ConnectivityManager.TYPE_MOBILE, ms(cycleStart), now) ?: 0

        val perUid = HashMap<Int, Long>()
        listOf(ConnectivityManager.TYPE_MOBILE, ConnectivityManager.TYPE_WIFI).forEach { type ->
            runCatching {
                val stats = nsm.querySummary(type, null, ms(cycleStart), now)
                try {
                    val b = NetworkStats.Bucket()
                    while (stats.hasNextBucket()) { stats.getNextBucket(b); perUid[b.uid] = (perUid[b.uid] ?: 0) + b.rxBytes + b.txBytes }
                } finally { stats.close() }
            }
        }
        val pm = context.packageManager
        val top = perUid.entries.sortedByDescending { it.value }.take(8).map { (uid, bytes) ->
            val name = when (uid) {
                NetworkStats.Bucket.UID_REMOVED -> "Removed apps"
                NetworkStats.Bucket.UID_TETHERING -> "Hotspot & tethering"
                Process.SYSTEM_UID, 0 -> "Android system"
                else -> pm.getPackagesForUid(uid)?.firstOrNull()?.let { appLabel(context, it) } ?: "Other apps and services"
            }
            AppUsage(name, bytes)
        }
        return DataUsage(days, monthWifi, monthMobile, top, mobileOk)
    }
}

@Composable
fun DataUsageScreen(host: ToolHost, vm: DataUsageViewModel = hiltViewModel()) {
    val access = rememberUsageAccess()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    var cycleDay by rememberSaveable { mutableStateOf(1) }
    var counters by remember { mutableStateOf(vm.counters()) }
    val locale = currentLocale()
    LaunchedEffect(access, cycleDay) { if (access) vm.load(cycleDay) }
    OnResume { counters = vm.counters() }

    ToolBody("How much mobile data and Wi-Fi this phone has used, by day and by month.") {
        if (!access) {
            UsageAccessCard("Android keeps a record of data used by all apps. Phone Toolkit can read it only after you allow usage access.")
        } else {
            val u = usage
            when {
                u == null && loading -> Text("Reading Android's usage records…", color = Portfolio.colors.textSecondary)
                u == null -> InfoBanner("Android didn't return usage records on this device.", tone = BannerTone.Warning)
                else -> {
                    PortfolioCard {
                        Text("Whole phone, all apps", style = MaterialTheme.typography.titleMedium)
                        Text("From Android's own records", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        val today = u.days.first()
                        InfoRow("Today — mobile", Bytes.format(today.mobile))
                        InfoRow("Today — Wi-Fi", Bytes.format(today.wifi))
                        InfoRow("This cycle — mobile", Bytes.format(u.monthMobile))
                        InfoRow("This cycle — Wi-Fi", Bytes.format(u.monthWifi))
                        Text("Cycle starts on day $cycleDay of each month", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        ChipPicker(listOf(1, 5, 10, 15, 20, 25), cycleDay, { "Day $it" }, { cycleDay = it })
                    }
                    if (!u.mobileAvailable) InfoBanner("This Android version doesn't share mobile-data totals with apps without phone permission, so mobile figures may show as zero.", tone = BannerTone.Warning)

                    SectionTitle("Last 7 days")
                    val week = u.days.take(7).reversed()
                    val metric = remember { mutableStateOf(true) }
                    SegmentedPicker(listOf(true, false), metric.value, { if (it) "Mobile data" else "Wi-Fi" }, { metric.value = it })
                    BarChart(
                        week.map { (if (metric.value) it.mobile else it.wifi).toFloat() },
                        week.map { it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) },
                        highlight = week.lastIndex,
                        description = "Daily ${if (metric.value) "mobile data" else "Wi-Fi"} use for the last 7 days: " +
                            week.joinToString { "${it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} ${Bytes.format(if (metric.value) it.mobile else it.wifi)}" },
                    )

                    if (u.topApps.isNotEmpty()) {
                        SectionTitle("Top apps this cycle")
                        PortfolioCard {
                            val max = u.topApps.first().bytes.toFloat().coerceAtLeast(1f)
                            u.topApps.forEach { UsageBar(it.name, Bytes.format(it.bytes), it.bytes / max) }
                        }
                    }

                    SectionTitle("Daily history (30 days)")
                    PortfolioCard {
                        val fmt = DateTimeFormatter.ofPattern("EEE d MMM", locale)
                        u.days.filter { it.wifi + it.mobile > 0 }.forEach { d ->
                            InfoRow(d.date.format(fmt), "${Bytes.format(d.mobile)} mobile · ${Bytes.format(d.wifi)} Wi-Fi")
                        }
                        if (u.days.all { it.wifi + it.mobile == 0L }) Text("No usage recorded in the last 30 days.", color = Portfolio.colors.textSecondary)
                    }
                    SecondaryButton("Refresh", { vm.load(cycleDay) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Refresh)
                }
            }
        }

        InfoCard(
            "Since the phone last restarted",
            listOf(
                "All apps, all networks" to Bytes.format(counters.total),
                "All apps, mobile data" to Bytes.format(counters.mobile),
                "Phone Toolkit itself" to Bytes.format(counters.thisApp),
            ),
        )
        Text(
            "Your carrier measures billing data on its own network and may count differently (rounding, free apps, roaming). Use your carrier's app for exact plan balance.",
            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary,
        )
    }
}
