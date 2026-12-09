package com.yourstudio.homeassistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.yourstudio.shared.commonui.PortfolioAppHost
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.notifications.ReminderWorker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var app: AppInfo
    @Inject lateinit var tools: ToolContentProvider

    /** Route requested by a notification tap; null once the host has navigated to it. */
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pendingRoute.value = intent.getStringExtra(ReminderWorker.EXTRA_ROUTE)
        setContent { PortfolioAppHost(app, tools, pendingRoute.value, onRouteHandled = { pendingRoute.value = null }) }
    }

    /** A notification tapped while the app is already open arrives here, not in onCreate. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(ReminderWorker.EXTRA_ROUTE)?.let { pendingRoute.value = it }
    }
}
