package com.yourstudio.shared.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yourstudio.shared.designsystem.component.ConfirmationDialog

/** Handle returned by [rememberNotificationPermission]. */
class NotificationPermissionRequester internal constructor(
    val isGranted: () -> Boolean,
    val request: () -> Unit,
)

/**
 * Explains why notifications are needed before Android asks, then requests
 * POST_NOTIFICATIONS on Android 13+. [onResult] receives whether posting is allowed.
 */
@Composable
fun rememberNotificationPermission(rationale: String, onResult: (Boolean) -> Unit = {}): NotificationPermissionRequester {
    val context = LocalContext.current
    var showRationale by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> onResult(granted) }
    if (showRationale) {
        ConfirmationDialog(
            title = "Allow notifications?",
            body = rationale,
            confirmLabel = "Continue",
            onConfirm = {
                if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else openNotificationSettings(context)
            },
            onDismiss = { showRationale = false },
        )
    }
    return remember(context) {
        NotificationPermissionRequester(
            isGranted = { ReminderWorker.canPost(context) },
            request = { if (ReminderWorker.canPost(context)) onResult(true) else showRationale = true },
        )
    }
}

fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
