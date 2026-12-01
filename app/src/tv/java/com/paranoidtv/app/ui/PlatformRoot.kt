package com.paranoidtv.app.ui

import androidx.compose.runtime.Composable

@Composable
fun PlatformRoot(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReleaseKillSwitch: () -> Unit,
    onMeasurePing: () -> Unit,
    onPickConfigFile: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onImportRawText: (raw: String, suggestedName: String?) -> Unit,
    importBanner: String?,
    onClearImportBanner: () -> Unit,
) {
    ParanoidNavigation(
        onConnect = onConnect,
        onDisconnect = onDisconnect,
        onReleaseKillSwitch = onReleaseKillSwitch,
        onMeasurePing = onMeasurePing,
        onPickConfigFile = onPickConfigFile,
        importBanner = importBanner,
        onClearImportBanner = onClearImportBanner,
    )
}
