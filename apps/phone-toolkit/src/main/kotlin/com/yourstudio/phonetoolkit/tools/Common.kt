package com.yourstudio.phonetoolkit.tools

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Runs [onResume] now and every time the screen comes back (e.g. from Settings after granting access). */
@Composable
internal fun OnResume(onResume: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onResume)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) latest() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

/** Runs [onStop] when the app goes to the background — sensors, mic and camera work stop there. */
@Composable
internal fun OnStop(onStop: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onStop)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) latest() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

internal fun Context.has(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** State of one or more runtime permissions, refreshed on resume. */
internal class PermissionState(val granted: Boolean, val request: () -> Unit, val deniedOnce: Boolean)

@Composable
internal fun rememberPermissions(vararg permissions: String, onResult: (Boolean) -> Unit = {}): PermissionState {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(permissions.all { context.has(it) }) }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted = permissions.all { result[it] == true || context.has(it) }
        denied = !granted
        onResult(granted)
    }
    OnResume { granted = permissions.all { context.has(it) } }
    return PermissionState(granted, { launcher.launch(arrayOf(*permissions)) }, denied)
}

internal fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Explains why a permission is needed and asks for it; after a refusal, offers app settings instead. */
@Composable
internal fun PermissionCard(title: String, body: String, state: PermissionState, button: String = "Allow") {
    val context = LocalContext.current
    PortfolioCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        if (state.deniedOnce) {
            InfoBanner("Permission was refused. If Android no longer asks, turn it on in app settings.", tone = BannerTone.Warning)
            PrimaryButton("Open app settings", { openAppSettings(context) })
        } else PrimaryButton(button, state.request)
    }
}

// ---------------------------------------------------------------- usage access (special permission)

internal object UsageAccess {
    fun granted(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) context.has(android.Manifest.permission.PACKAGE_USAGE_STATS) else mode == AppOpsManager.MODE_ALLOWED
    }

    fun open(context: Context) {
        // Some phones accept a package URI and jump straight to this app's switch; others need the plain list.
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(direct) }.onFailure {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
internal fun rememberUsageAccess(): Boolean {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(UsageAccess.granted(context)) }
    OnResume { granted = UsageAccess.granted(context) }
    return granted
}

@Composable
internal fun UsageAccessCard(why: String) {
    val context = LocalContext.current
    PortfolioCard {
        Text("Usage access needed", style = MaterialTheme.typography.titleMedium)
        Text(why, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        Text(
            "In the list that opens, find Phone Toolkit and switch on “Permit usage access”. The data stays on this phone — it is never uploaded.",
            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary,
        )
        PrimaryButton("Open usage access settings", { UsageAccess.open(context) })
    }
}

// ---------------------------------------------------------------- small shared visuals

/** A label/value row inside cards. */
@Composable
internal fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = Portfolio.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun InfoCard(title: String, rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    PortfolioCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { rows.forEach { (l, v) -> InfoRow(l, v) } }
    }
}

/** Horizontal bar with a label and value, for usage and storage breakdowns. */
@Composable
internal fun UsageBar(label: String, value: String, fraction: Float, color: Color = Portfolio.colors.primary) {
    val track = Portfolio.colors.surfaceMuted
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$label, $value" }) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = Portfolio.colors.textSecondary)
        }
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
            val w = size.width * fraction.coerceIn(0f, 1f)
            if (w > 0) drawRoundRect(color, size = Size(maxOf(w, size.height), size.height), cornerRadius = CornerRadius(size.height / 2))
        }
    }
}

/** Simple vertical bar chart (days of the week, etc.). */
@Composable
internal fun BarChart(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier, highlight: Int = -1, description: String) {
    val primary = Portfolio.colors.primary
    val muted = Portfolio.colors.primary.copy(alpha = 0.45f)
    val max = (values.maxOrNull() ?: 0f).coerceAtLeast(1e-6f)
    Column(modifier.semantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val n = values.size.coerceAtLeast(1)
            val slot = size.width / n; val bw = slot * 0.6f
            values.forEachIndexed { i, v ->
                val h = size.height * (v / max)
                drawRoundRect(
                    if (i == highlight) primary else muted,
                    topLeft = Offset(i * slot + (slot - bw) / 2, size.height - h),
                    size = Size(bw, h), cornerRadius = CornerRadius(6f),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Portfolio.colors.textSecondary, modifier = Modifier.weight(1f), maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

private val whenFmt = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
internal fun whenText(millis: Long): String {
    val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return if (dt.toLocalDate() == LocalDate.now()) "Today, " + dt.toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) else dt.format(whenFmt)
}

internal fun appLabel(context: Context, pkg: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

/**
 * Keeps the screen on and the layout in portrait while a sensor or camera tool is open: the level,
 * compass and ruler read the phone's own axes, so a rotating layout would point the wrong way.
 */
@android.annotation.SuppressLint("SourceLockedOrientationActivity")
@Composable
internal fun SensorScreenMode(keepOn: Boolean = true) {
    val view = androidx.compose.ui.platform.LocalView.current
    val activity = view.context.findActivity()
    DisposableEffect(Unit) {
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (keepOn) view.keepScreenOn = true
        onDispose {
            if (keepOn) view.keepScreenOn = false
            if (before != null) activity.requestedOrientation = before
        }
    }
}

internal fun Context.findActivity(): android.app.Activity? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) { if (c is android.app.Activity) return c; c = c.baseContext }
    return null
}

/** The UI locale, re-read when the user changes language. */
@Composable
internal fun currentLocale(): java.util.Locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
