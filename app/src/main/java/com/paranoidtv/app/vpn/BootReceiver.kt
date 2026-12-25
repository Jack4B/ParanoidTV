package com.paranoidtv.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.storage.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                SecureStorage.init(context)
                if (SecureStorage.isVaultInFallbackMode) {
                    SecureStorage.retryOpenVault(context)
                }
                val settings = SecureStorage.current
                if (!settings.autoConnectOnBoot || !SecureStorage.startedByUser) return@launch
                if (VpnService.prepare(context) != null) {
                    MemoryLogStore.warn("Auto-połączenie przy starcie pominięte: brak zgody VpnService")
                    return@launch
                }
                var waitedMs = 0
                while (!hasNetwork(context) && waitedMs < 25_000) {
                    delay(1000)
                    waitedMs += 1000
                }
                val networkReady = hasNetwork(context)
                val action = KillSwitchPolicy.bootAction(
                    autoConnectOnBoot = settings.autoConnectOnBoot,
                    startedByUser = SecureStorage.startedByUser,
                    killSwitchEnabled = settings.killSwitchEnabled,
                    hasNetwork = networkReady,
                )
                if (action == KillSwitchPolicy.BootAction.START_VPN_SERVICE) {
                    if (networkReady) {
                        MemoryLogStore.info("Auto-połączenie przy starcie systemu")
                    } else {
                        MemoryLogStore.warn("Start systemu bez sieci przy aktywnym Kill Switch — uruchamiam usługę ochrony VPN")
                    }
                    ParanoidVpnService.start(context)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun hasNetwork(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
