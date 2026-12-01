package com.paranoidtv.app.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.paranoidtv.app.ui.Routes

private fun NavController.navigateMobileTab(route: String) {
    if (currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) return
    if (currentDestination?.route == route) return
    navigate(route) {
        popUpTo(Routes.DASHBOARD) { inclusive = false }
        launchSingleTop = true
    }
}

private fun NavController.navigateMobileSub(route: String) {
    if (currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        navigate(route) { launchSingleTop = true }
    }
}

private fun NavController.popMobileSafe() {
    if (currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        popBackStack()
    }
}

@Composable
fun MobileNavigation(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReleaseKillSwitch: () -> Unit,
    onMeasurePing: () -> Unit,
    onPickConfigFile: () -> Unit,
    onImportRawText: (raw: String, suggestedName: String?) -> Unit,
    importBanner: String?,
    onClearImportBanner: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: Routes.DASHBOARD
    val showBottomBar = currentRoute in setOf(Routes.DASHBOARD, Routes.PROFILES, Routes.SETTINGS, Routes.LOGS)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            NavHost(
                navController = navController,
                startDestination = Routes.DASHBOARD,
            ) {
                composable(Routes.DASHBOARD) {
                    MobileDashboardScreen(
                        onConnect = onConnect,
                        onDisconnect = onDisconnect,
                        onReleaseKillSwitch = onReleaseKillSwitch,
                        onMeasurePing = onMeasurePing,
                        onNavigate = { route -> navController.navigateMobileTab(route) },
                    )
                }
                composable(Routes.PROFILES) {
                    MobileProfilesScreen(
                        onPickConfigFile = onPickConfigFile,
                        onImportRawText = onImportRawText,
                        onOpenQrImport = { navController.navigateMobileSub(Routes.LAN_IMPORT) },
                        importBanner = importBanner,
                        onClearImportBanner = onClearImportBanner,
                    )
                }
                composable(Routes.SETTINGS) {
                    MobileSettingsScreen(
                        onOpenSplitTunneling = { navController.navigateMobileSub(Routes.SPLIT_TUNNELING) },
                    )
                }
                composable(Routes.LOGS) {
                    MobileLogsScreen()
                }
                composable(Routes.SPLIT_TUNNELING) {
                    MobileSplitTunnelingScreen(
                        onBack = { navController.popMobileSafe() },
                    )
                }
                composable(Routes.LAN_IMPORT) {
                    MobileLanImportScreen(
                        onBack = { navController.popMobileSafe() },
                        onImported = { navController.popBackStack(Routes.DASHBOARD, inclusive = false) },
                    )
                }
            }
        }

        if (showBottomBar) {
            MobileBottomNavBar(
                currentRoute = currentRoute,
                onNavigate = { route -> navController.navigateMobileTab(route) },
            )
        }
    }
}
