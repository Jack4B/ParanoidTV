package com.paranoidtv.app.ui

import androidx.compose.runtime.Composable
import com.paranoidtv.app.mobile.MobileNavigation

@Composable
fun PlatformRoot(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReleaseKillSwitch: () -> Unit,
    onMeasurePing: () -> Unit,
    onPickConfigFile: () -> Unit,
    onImportRawText: (raw: String, suggestedName: String?) -> Unit,
    importBanner: String?,
    onClearImportBanner: () -> Unit,
) {
    MobileNavigation(
        onConnect = onConnect,
        onDisconnect = onDisconnect,
        onReleaseKillSwitch = onReleaseKillSwitch,
        onMeasurePing = onMeasurePing,
        onPickConfigFile = onPickConfigFile,
        onImportRawText = onImportRawText,
        importBanner = importBanner,
        onClearImportBanner = onClearImportBanner,
    )
}
