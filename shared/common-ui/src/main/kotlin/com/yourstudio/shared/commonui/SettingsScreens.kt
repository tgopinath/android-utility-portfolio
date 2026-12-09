package com.yourstudio.shared.commonui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarRate
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.ListRow
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.ThemeSelector
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.notifications.rememberNotificationPermission

/** The SettingsScreen component from the spec: theme, notifications, privacy, about, contact, rate, share, premium. */
@Composable
fun SettingsScreen(app: AppInfo, onOpenPremium: () -> Unit, onOpenPrivacy: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var deleted by remember { mutableStateOf(false) }
    val notificationPermission = rememberNotificationPermission(
        "${app.appName} uses notifications only for reminders and timers you set up yourself.",
    ) { granted -> vm.setNotifications(granted) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Group("Appearance") { ThemeSelector(prefs.themeMode, vm::setTheme) }
        Group("General") {
            if (app.usesNotifications) {
                ToggleRow(Icons.Outlined.Notifications, "Notifications", "Reminders and timer alerts", prefs.notificationsEnabled && notificationPermission.isGranted()) { on ->
                    if (on) notificationPermission.request() else vm.setNotifications(false)
                }
            }
            ToggleRow(Icons.Outlined.Schedule, "24-hour time", "Show times like 18:30", prefs.use24HourClock, vm::set24h)
            ToggleRow(Icons.Outlined.Analytics, "Share anonymous usage", "Which tools are opened and crash reports. Never what you type.", prefs.analyticsEnabled, vm::setAnalytics)
        }
        Group("Premium") {
            ListRow("Premium", subtitle = if (prefs.premiumPurchased) "Active" else null, leading = { Icon(Icons.Outlined.WorkspacePremium, null) }, onClick = onOpenPremium)
        }
        Group("Privacy") {
            ListRow("Privacy policy", leading = { Icon(Icons.Outlined.Policy, null) }, onClick = onOpenPrivacy)
            ListRow("Delete all my data", subtitle = if (deleted) "Deleted" else "History, favourites, saved records and settings", leading = { Icon(Icons.Outlined.DeleteForever, null, tint = Portfolio.colors.errorText) }, onClick = { confirmDelete = true })
        }
        Group("About") {
            ListRow("Rate ${app.appName}", leading = { Icon(Icons.Outlined.StarRate, null) }, onClick = { openPlayStore(context, app.packageName) })
            ListRow("Share ${app.appName}", leading = { Icon(Icons.Outlined.Share, null) }, onClick = {
                SystemActions.share(context, "${app.appName} — ${app.tagline}\nhttps://play.google.com/store/apps/details?id=${app.packageName}", app.appName)
            })
            if (app.contactEmail != null) {
                ListRow("Contact us", subtitle = app.contactEmail, leading = { Icon(Icons.Outlined.Email, null) }, onClick = {
                    openUri(context, Uri.parse("mailto:${app.contactEmail}?subject=" + Uri.encode("${app.appName} ${app.versionName}")))
                })
            }
            ListRow("Version", subtitle = app.versionName, leading = { Icon(Icons.Outlined.Info, null) })
        }
    }
    if (confirmDelete) {
        ConfirmationDialog(
            "Delete all data?",
            "This permanently deletes everything ${app.appName} has stored on this phone: history, favourites, saved records, reminders and settings. It can't be undone.",
            "Delete everything",
            onConfirm = { vm.deleteAllData { deleted = true } },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}

@Composable
internal fun PremiumScreen(vm: SettingsViewModel = hiltViewModel()) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PortfolioCard {
            Text("What Premium includes", style = MaterialTheme.typography.titleMedium)
            Text("• Every tool stays free — Premium never locks a basic feature", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        }
        if (prefs.premiumPurchased) InfoBanner("Premium is active. Thank you!")
        else InfoBanner("A one-time Premium purchase will be offered through Google Play once it's set up for this app.")
    }
}

@Composable
internal fun PrivacyScreen(app: AppInfo) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PrivacySection("What stays on your phone", "Everything you type, save or scan in ${app.appName} is stored only on this device. There is no account and nothing is uploaded by the app.")
        PrivacySection("No advertising", "${app.appName} shows no ads and contains no advertising SDK. It does not use your device's advertising ID.")
        PrivacySection("Anonymous usage and crash reports", "If enabled in Settings, Firebase Analytics and Crashlytics receive which tools are opened and crash details — never your inputs or files. You can turn this off at any time.")
        PrivacySection("Permissions", "Each permission (notifications, camera, microphone, location, files, usage access) is asked for only when you use the feature that needs it, with an explanation first.")
        PrivacySection("Deleting your data", "Settings → Delete all my data removes everything the app stored. Uninstalling the app also removes it.")
        if (app.privacyPolicyUrl != null) {
            PrimaryButton("Read the full privacy policy", { openUri(context, Uri.parse(app.privacyPolicyUrl)) })
        }
        SectionTitle("Open-source software")
        (com.yourstudio.shared.core.OpenSourceNotice.COMMON + app.openSourceNotices).forEach { notice ->
            PortfolioCard(onClick = { openUri(context, Uri.parse(notice.url)) }) {
                Text(notice.name, style = MaterialTheme.typography.titleSmall)
                Text("${notice.copyright}. ${notice.licence}.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun PrivacySection(title: String, body: String) = PortfolioCard {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Text(body, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    SectionTitle(title, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    content()
    HorizontalDivider(Modifier.padding(top = 4.dp), color = Portfolio.colors.border)
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListRow(title, subtitle = subtitle, leading = { Icon(icon, null) }, trailing = { Switch(checked, onCheckedChange = null) },
        modifier = Modifier.toggleable(checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange))
}

private fun openPlayStore(context: Context, pkg: String) {
    if (!openUri(context, Uri.parse("market://details?id=$pkg"))) openUri(context, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
}

internal fun openUri(context: Context, uri: Uri): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
} catch (_: ActivityNotFoundException) { false }

