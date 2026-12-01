package com.yourstudio.shared.commonui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yourstudio.shared.ads.AdsManager
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.designsystem.component.AppHeader
import com.yourstudio.shared.designsystem.component.BottomNavItem
import com.yourstudio.shared.designsystem.component.BottomNavigation
import com.yourstudio.shared.designsystem.component.ErrorState
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.designsystem.theme.PortfolioTheme

object Routes {
    const val HOME = "home"
    const val FAVORITES = "favorites"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val PREMIUM = "premium"
    const val PRIVACY = "privacy"
    const val TOOL = "tool/{toolId}?historyId={historyId}"
    fun tool(id: String, historyId: Long? = null) = "tool/$id" + (historyId?.let { "?historyId=$it" } ?: "")
}

private val TopLevel = listOf(
    BottomNavItem(Routes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    BottomNavItem(Routes.FAVORITES, "Favourites", Icons.Outlined.StarOutline, Icons.Filled.Star),
    BottomNavItem(Routes.HISTORY, "History", Icons.Outlined.History, Icons.Filled.History),
    BottomNavItem(Routes.SETTINGS, "Settings", Icons.Outlined.Settings, Icons.Filled.Settings),
)

/**
 * The whole app shell, shared by all seven apps: theme, onboarding, dashboard, search,
 * favourites, history, settings and the tool screen. An app supplies [AppInfo] and a
 * [ToolContentProvider]. [startRoute] comes from a notification tap.
 */
@Composable
fun PortfolioAppHost(
    app: AppInfo,
    tools: ToolContentProvider,
    ads: AdsManager,
    startRoute: String? = null,
    onRouteHandled: () -> Unit = {},
    vm: AppViewModel = hiltViewModel(),
) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val p = prefs ?: return // DataStore still loading (a few ms); the splash screen covers this.
    PortfolioTheme(p.themeMode) {
        if (!p.onboardingCompleted) {
            Box(Modifier.fillMaxSize()) { OnboardingScreen(app, vm::completeOnboarding) }
        } else {
            MainNav(app, tools, ads, startRoute, onRouteHandled)
        }
    }
}

@Composable
private fun MainNav(app: AppInfo, tools: ToolContentProvider, ads: AdsManager, startRoute: String?, onRouteHandled: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val activity = LocalActivity.current
    LaunchedEffect(startRoute) {
        if (startRoute == null) return@LaunchedEffect
        // Only tool routes are accepted from intents; anything else is ignored.
        if (startRoute.startsWith("tool/") && app.tool(startRoute.removePrefix("tool/").substringBefore('?')) != null) {
            nav.navigate(Routes.tool(startRoute.removePrefix("tool/").substringBefore('?'))) { launchSingleTop = true }
        }
        onRouteHandled()
    }

    val topLevel = TopLevel.any { it.route == route }
    Scaffold(
        containerColor = Portfolio.colors.background,
        topBar = {
            when (route) {
                Routes.HOME, Routes.TOOL, null -> Unit // home draws its own brand header; tools draw theirs
                Routes.FAVORITES -> AppHeader("Favourites")
                Routes.HISTORY -> AppHeader("History")
                Routes.SETTINGS -> AppHeader("Settings")
                Routes.PREMIUM -> AppHeader("Premium", onBack = { nav.popBackStack() })
                Routes.PRIVACY -> AppHeader("Privacy", onBack = { nav.popBackStack() })
            }
        },
        bottomBar = {
            if (topLevel) BottomNavigation(TopLevel, route, onSelect = { item -> nav.navigateTopLevel(item.route) })
        },
    ) { padding ->
        // consumeWindowInsets: tool screens have their own Scaffold/top bar and must not add the status bar twice.
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Routes.HOME) { HomeScreen(app, ads, onOpenTool = { nav.navigate(Routes.tool(it)) }) }
            composable(Routes.FAVORITES) { FavoritesScreen(app, onOpenTool = { nav.navigate(Routes.tool(it)) }) }
            composable(Routes.HISTORY) { HistoryScreen(app, onOpen = { t, h -> nav.navigate(Routes.tool(t, h)) }) }
            composable(Routes.SETTINGS) { SettingsScreen(app, ads, onOpenPremium = { nav.navigate(Routes.PREMIUM) }, onOpenPrivacy = { nav.navigate(Routes.PRIVACY) }) }
            composable(Routes.PREMIUM) { PremiumScreen(ads) }
            composable(Routes.PRIVACY) { PrivacyScreen(app) }
            composable(
                Routes.TOOL,
                arguments = listOf(
                    navArgument("toolId") { type = NavType.StringType },
                    navArgument("historyId") { type = NavType.LongType; defaultValue = -1L },
                ),
            ) { backStack ->
                val toolId = backStack.arguments?.getString("toolId").orEmpty()
                val historyId = backStack.arguments?.getLong("historyId")?.takeIf { it >= 0 }
                ToolScreen(app, tools, toolId, historyId, onBack = {
                    nav.popBackStack()
                    // Leaving a tool is a natural break; the ads manager applies frequency caps.
                    activity?.let(ads::onNaturalTransition)
                })
            }
        }
    }
}

private fun NavHostController.navigateTopLevel(route: String) = navigate(route) {
    popUpTo(graph.startDestinationId) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun ToolScreen(app: AppInfo, tools: ToolContentProvider, toolId: String, historyId: Long?, onBack: () -> Unit, vm: ToolViewModel = hiltViewModel()) {
    val tool = app.tool(toolId) ?: run {
        Box(Modifier.fillMaxSize()) {
            ErrorState("Tool not found", "This tool isn't available in this version of ${app.appName}.", onRetry = onBack)
        }
        return
    }
    val context = LocalContext.current
    val favorite by remember(toolId) { vm.isFavorite(toolId) }.collectAsStateWithLifecycle(false)
    val restored by vm.restored.collectAsStateWithLifecycle()
    LaunchedEffect(toolId, historyId) { vm.opened(toolId, historyId) }
    if (historyId != null && restored == null) return // wait for the saved inputs before drawing the form

    val host = remember(tool, restored) {
        object : ToolHost {
            override val tool: com.yourstudio.shared.core.tool.ToolDefinition = tool
            override val restoredPayload = restored
            override fun saveToHistory(summary: String, detail: String, payload: String, announce: Boolean) {
                vm.save(tool.id, summary, detail, payload)
                if (announce) android.widget.Toast.makeText(context, "Saved to History", android.widget.Toast.LENGTH_SHORT).show()
            }
            override fun copy(label: String, text: String) = SystemActions.copy(context, label, text)
            override fun share(text: String, subject: String?) = SystemActions.share(context, text, subject ?: tool.title)
            override fun toast(message: String) = android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    Scaffold(
        containerColor = Portfolio.colors.background,
        topBar = {
            AppHeader(tool.title, onBack = onBack, actions = {
                IconButton(onClick = { vm.setFavorite(tool.id, !favorite) }) {
                    Icon(
                        if (favorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                        tint = if (favorite) Portfolio.colors.warning else Portfolio.colors.textSecondary,
                    )
                }
            })
        },
    ) { padding ->
        Box(Modifier.padding(padding)) { tools.Content(tool.id, host) }
    }
}
