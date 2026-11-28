package com.wifilogger.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wifilogger.app.appContainer
import com.wifilogger.app.data.repository.AppSettings
import com.wifilogger.app.service.WifiScanService
import com.wifilogger.app.ui.detail.NetworkDetailScreen
import com.wifilogger.app.ui.networks.NetworksScreen
import com.wifilogger.app.ui.onboarding.OnboardingScreen
import com.wifilogger.app.ui.settings.SettingsScreen
import com.wifilogger.app.ui.settings.SsidRulesScreen
import com.wifilogger.app.ui.stats.StatsScreen
import com.wifilogger.app.util.PermissionUtils
import kotlinx.coroutines.launch

object Routes {
    const val NETWORKS = "networks"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val DETAIL = "network/{bssid}"
    const val RULES = "rules"
    const val PERMISSIONS = "permissions"

    fun detail(bssid: String) = "network/${Uri.encode(bssid)}"
}

private data class TopDestination(val route: String, val label: String, val icon: ImageVector)

private val topDestinations = listOf(
    TopDestination(Routes.NETWORKS, "Reti", Icons.Filled.Wifi),
    TopDestination(Routes.STATS, "Statistiche", Icons.Filled.BarChart),
    TopDestination(Routes.SETTINGS, "Impostazioni", Icons.Filled.Settings),
)

/** Radice dell'interfaccia: onboarding al primo avvio, poi le tre schede. */
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = context.appContainer
    val settingsFlow = remember { container.settingsRepository.settings }
    val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()

    // Se l'utente aveva attivato il servizio, lo (ri)avviamo all'apertura dell'app
    LaunchedEffect(settings?.serviceEnabled) {
        if (settings?.serviceEnabled == true && PermissionUtils.canScan(context)) {
            WifiScanService.start(context)
        }
    }

    val current = settings
    when {
        current == null -> Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        !current.onboardingDone -> OnboardingScreen(
            onFinished = {
                scope.launch { container.settingsRepository.setOnboardingDone(true) }
                container.wifiScanner.kick()
            },
        )
        else -> MainScaffold()
    }
}

@Composable
private fun MainScaffold() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showBottomBar = topDestinations.any { it.route == destination?.route }
    val container = LocalContext.current.appContainer

    Scaffold(
        // Solo il margine della barra di sistema in basso: i TopAppBar gestiscono quella in alto
        contentWindowInsets = WindowInsets.navigationBars,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    topDestinations.forEach { item ->
                        val selected = destination?.hierarchy?.any { it.route == item.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.NETWORKS,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.NETWORKS) {
                NetworksScreen(
                    onOpenNetwork = { navController.navigate(Routes.detail(it)) },
                    onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) },
                )
            }
            composable(Routes.STATS) {
                StatsScreen(onOpenNetwork = { navController.navigate(Routes.detail(it)) })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenRules = { navController.navigate(Routes.RULES) },
                    onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) },
                )
            }
            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument("bssid") { type = NavType.StringType }),
            ) {
                NetworkDetailScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.RULES) {
                SsidRulesScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.PERMISSIONS) {
                OnboardingScreen(
                    fromSettings = true,
                    onFinished = {
                        container.wifiScanner.kick()
                        navController.popBackStack()
                    },
                )
            }
        }
    }
}
