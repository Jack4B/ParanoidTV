package com.paranoidtv.app.mobile

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.ui.MainActivity
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.TunnelStateHolder
import com.paranoidtv.app.vpn.TunnelStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Kafelek szybkich ustawień (Quick Settings Tile) dla Androida 15 / Realme UI 6 —
 * pozwala włączyć lub wyłączyć ParanoidVPN jednym tapnięciem z górnej belki telefonu.
 */
class ParanoidTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collectorJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        collectorJob?.cancel()
        collectorJob = scope.launch {
            TunnelStateHolder.state.collect { syncTile(it.status) }
        }
    }

    override fun onStopListening() {
        collectorJob?.cancel()
        collectorJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        SecureStorage.init(applicationContext)
        when (TunnelStateHolder.current.status) {
            TunnelStatus.STARTED, TunnelStatus.STARTING -> ParanoidVpnService.stop(this)
            TunnelStatus.KILL_SWITCH_BLOCKED -> ParanoidVpnService.releaseKillSwitch(this)
            TunnelStatus.STOPPED, TunnelStatus.STOPPING -> {
                val settings = SecureStorage.current
                val ready = settings.activeProfile != null ||
                    (settings.maskingMode.requiresVps && settings.vpsConfig != null)
                if (!ready || VpnService.prepare(this) != null) {
                    val intent = Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(intent)
                } else {
                    ParanoidVpnService.start(this)
                }
            }
        }
    }

    private fun syncTile(status: TunnelStatus) {
        val tile = qsTile ?: return
        tile.label = "ParanoidVPN"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (status) {
                TunnelStatus.STARTED -> TunnelStateHolder.current.activeProfileName ?: "Chroniony"
                TunnelStatus.STARTING -> "Łączenie…"
                TunnelStatus.STOPPING -> "Rozłączanie…"
                TunnelStatus.KILL_SWITCH_BLOCKED -> "Kill Switch"
                TunnelStatus.STOPPED -> "Wyłączony"
            }
        }
        tile.state = when (status) {
            TunnelStatus.STARTED, TunnelStatus.STARTING -> Tile.STATE_ACTIVE
            TunnelStatus.KILL_SWITCH_BLOCKED -> Tile.STATE_ACTIVE
            TunnelStatus.STOPPED, TunnelStatus.STOPPING -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}
