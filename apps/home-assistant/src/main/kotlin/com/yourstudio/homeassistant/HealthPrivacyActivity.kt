package com.yourstudio.homeassistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.designsystem.theme.PortfolioTheme

/** Shown by Health Connect when the user asks why Home & Daily wants access. Required for the permission to be grantable. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PortfolioTheme {
                Surface(Modifier.fillMaxSize(), color = Portfolio.colors.background) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("How Home & Daily uses Health Connect", style = MaterialTheme.typography.headlineSmall)
                        Text("If you turn on “Save to Health Connect” in Water Intake, each drink you log is also saved to Health Connect as hydration, so your other health and fitness apps can count it. Removing a drink in the app removes it there too.")
                        Text("The app only writes hydration. It never reads any of your health data, and it doesn't send it anywhere else.")
                        Text("You can turn this off in Water Intake, or remove access in Health Connect, at any time.", color = Portfolio.colors.textSecondary)
                        PrimaryButton("Close", { finish() })
                    }
                }
            }
        }
    }
}
