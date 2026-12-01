package com.yourstudio.homeassistant.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.notifications.ReminderWorker
import com.yourstudio.shared.notifications.rememberNotificationPermission
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Full-screen list with an "Add" button pinned bottom-right. */
@Composable
internal fun WithFab(label: String, onAdd: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        content()
        ExtendedFloatingActionButton(
            onClick = onAdd,
            icon = { Icon(Icons.Outlined.Add, null) },
            text = { Text(label) },
            containerColor = Portfolio.colors.primary,
            contentColor = Portfolio.colors.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/** A bordered, tappable row card used by every list in the app. */
@Composable
internal fun ItemCard(onClick: (() -> Unit)?, highlight: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val color = if (highlight) Portfolio.colors.primaryContainer else Portfolio.colors.surface
    val border = BorderStroke(1.dp, Portfolio.colors.border)
    val body: @Composable () -> Unit = { Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, content = content) }
    if (onClick != null) Surface(onClick = onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color, border = border) { body() }
    else Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color, border = border) { body() }
}

@Composable
internal fun RowScope.TitleBlock(title: String, subtitle: String?, subtitleColor: Color = Portfolio.colors.textSecondary) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor)
    }
}

/** Status text colour: overdue/expired in red, soon in amber, fine in green. */
@Composable
internal fun toneColor(tone: BannerTone): Color = when (tone) {
    BannerTone.Error -> Portfolio.colors.errorText
    BannerTone.Warning -> Portfolio.colors.warningText
    BannerTone.Success -> Portfolio.colors.successText
    BannerTone.Info -> Portfolio.colors.textSecondary
}

internal val MediumDate: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
internal val ShortTime: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

internal fun LocalDate.label(today: LocalDate = LocalDate.now()): String = when (this) {
    today -> "Today"; today.plusDays(1) -> "Tomorrow"; today.minusDays(1) -> "Yesterday"; else -> format(MediumDate)
}

internal fun millisToLocal(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()

/** The app's current locale, re-read when the user changes language. */
@Composable
internal fun currentLocale(): java.util.Locale = LocalConfiguration.current.locales[0]

/** Current time, refreshed every [periodMs] while the screen is shown. */
@Composable
internal fun rememberNow(periodMs: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) { while (true) { now = System.currentTimeMillis(); delay(periodMs) } }
    return now
}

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

internal fun Context.has(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

internal fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Asks for notification permission (with an explanation first) when the user switches a reminder on. */
@Composable
internal fun rememberReminderPermission(why: String): (Boolean) -> Unit {
    val permission = rememberNotificationPermission(why)
    return { on -> if (on && !permission.isGranted()) permission.request() }
}

/** Shown on reminder tools when notifications are blocked, so a reminder that can't appear doesn't look set. */
@Composable
internal fun NotificationsOffCard(what: String) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(ReminderWorker.canPost(context)) }
    OnResume { allowed = ReminderWorker.canPost(context) }
    val permission = rememberNotificationPermission("Home & Daily shows notifications for $what.") { allowed = it }
    if (!allowed) PortfolioCard(Modifier.fillMaxWidth()) {
        InfoBanner("Notifications are off, so $what can't appear.", tone = BannerTone.Warning)
        TertiaryButton("Allow notifications", permission.request)
    }
}

/** Explains a runtime permission and asks for it; after a refusal, offers app settings instead. */
@Composable
internal fun PermissionAsk(title: String, body: String, permissions: Array<String>, onResult: (Boolean) -> Unit) {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val ok = r.values.any { it } || permissions.any { context.has(it) }
        refused = !ok; onResult(ok)
    }
    PortfolioCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        if (refused) {
            InfoBanner("Permission was refused. If Android no longer asks, turn it on in app settings.", tone = BannerTone.Warning)
            PrimaryButton("Open app settings", { openAppSettings(context) })
        } else PrimaryButton("Allow", { launcher.launch(permissions) })
    }
}
