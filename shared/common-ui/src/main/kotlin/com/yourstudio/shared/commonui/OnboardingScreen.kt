package com.yourstudio.shared.commonui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.designsystem.component.IconTile
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.theme.Portfolio

/** One screen: what the app does, the privacy promise, Get started / Skip. No account. */
@Composable
internal fun OnboardingScreen(app: AppInfo, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TertiaryButton("Skip", onDone) }
            IconTile(app.logo, app.brandColor, size = 72.dp)
            Text(app.appName, style = MaterialTheme.typography.displaySmall)
            Text(app.tagline, style = MaterialTheme.typography.bodyLarge, color = Portfolio.colors.textSecondary)
            Spacer(Modifier.height(4.dp))
            app.onboardingPoints.forEach { point ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = Portfolio.colors.success, modifier = Modifier.size(22.dp))
                    Text(point, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                }
            }
            PortfolioCard {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.Lock, null, tint = Portfolio.colors.primary)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text("Your data stays on this phone", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "No account needed. What you enter is stored only on your device and is never uploaded. " +
                                "You can delete everything at any time from Settings.",
                            style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Get started", onDone)
        }
    }
}
