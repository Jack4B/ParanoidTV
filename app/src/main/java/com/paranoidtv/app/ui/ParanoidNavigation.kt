package com.paranoidtv.app.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.paranoidtv.app.ui.screens.DashboardScreen
import com.paranoidtv.app.ui.screens.LanImportScreen
import com.paranoidtv.app.ui.screens.LogsScreen
import com.paranoidtv.app.ui.screens.ProfilesScreen
import com.paranoidtv.app.ui.screens.SettingsScreen
import com.paranoidtv.app.ui.screens.SplitTunnelingScreen

object Routes {
    const val DASHBOARD = "dashboard"
    const val PROFILES = "profiles"
    const val SETTINGS = "settings"
    const val LOGS = "logs"
    const val LAN_IMPORT = "lan_import"
    const val SPLIT_TUNNELING = "split_tunneling"
}

private fun NavController.navigateSafe(route: String) {
    if (currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        navigate(route) {
            launchSingleTop = true
        }
    }
}

private fun NavController.navigateTopLevel(route: String) {
    if (currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return
    if (currentDestination?.route == route) return
    navigate(route) {
        popUpTo(Routes.DASHBOARD) {
            inclusive = false
        }
        launchSingleTop = true
    }
}

private fun NavController.popSafe() {
    if (currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        popBackStack()
    }
}

@Composable
fun ParanoidNavigation(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReleaseKillSwitch: () -> Unit,
    onMeasurePing: () -> Unit,
    onPickConfigFile: () -> Unit,
    importBanner: String?,
    onClearImportBanner: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = Routes.DASHBOARD,
    ) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                onConnect = onConnect,
                onDisconnect = onDisconnect,
                onReleaseKillSwitch = onReleaseKillSwitch,
                onMeasurePing = onMeasurePing,
                onNavigate = { route -> navController.navigateTopLevel(route) },
            )
        }
        composable(Routes.PROFILES) {
            ProfilesScreen(
                onBack = {
                    onClearImportBanner()
                    navController.popSafe()
                },
                onImportQr = { navController.navigateSafe(Routes.LAN_IMPORT) },
                onImportFile = onPickConfigFile,
                onOpenSettings = { navController.navigateTopLevel(Routes.SETTINGS) },
                importBanner = importBanner,
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onNavigate = { route -> navController.navigateTopLevel(route) },
                onOpenSplitTunneling = { navController.navigateSafe(Routes.SPLIT_TUNNELING) },
                onOpenQrImport = { navController.navigateSafe(Routes.LAN_IMPORT) },
            )
        }
        composable(Routes.LOGS) {
            LogsScreen(
                onNavigate = { route -> navController.navigateTopLevel(route) },
            )
        }
        composable(Routes.LAN_IMPORT) {
            LanImportScreen(
                onBack = { navController.popSafe() },
                onImported = { navController.popBackStack(Routes.DASHBOARD, inclusive = false) },
            )
        }
        composable(Routes.SPLIT_TUNNELING) {
            SplitTunnelingScreen(
                onBack = { navController.popSafe() },
            )
        }
    }
}
