package com.paranoidtv.app.vpn

import android.net.Network
import android.net.NetworkCapabilities
import com.paranoidtv.app.ParanoidApplication
import io.nekohasekai.libbox.InterfaceUpdateListener
import java.net.NetworkInterface

object DefaultNetworkMonitor {
    @Volatile
    var defaultNetwork: Network? = null

    @Volatile
    private var listener: InterfaceUpdateListener? = null

    private fun isVpnNetwork(network: Network?): Boolean {
        if (network == null) return false
        val caps = ParanoidApplication.connectivity.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    suspend fun start() {
        DefaultNetworkListener.start(this) { network ->
            if (!isVpnNetwork(network)) {
                defaultNetwork = network
                checkDefaultInterfaceUpdate(network)
            }
        }
        val active = ParanoidApplication.connectivity.activeNetwork
        if (active != null && !isVpnNetwork(active)) {
            defaultNetwork = active
        }
    }

    suspend fun stop() {
        DefaultNetworkListener.stop(this)
    }

    suspend fun require(): Network = defaultNetwork ?: DefaultNetworkListener.get()

    fun setListener(listener: InterfaceUpdateListener?) {
        this.listener = listener
        checkDefaultInterfaceUpdate(defaultNetwork)
    }

    private fun checkDefaultInterfaceUpdate(newNetwork: Network?) {
        val currentListener = listener ?: return
        if (newNetwork != null) {
            for (attempt in 0 until 10) {
                val linkProperties = ParanoidApplication.connectivity.getLinkProperties(newNetwork)
                val ifName = linkProperties?.interfaceName
                if (ifName == null) {
                    Thread.sleep(100)
                    continue
                }
                val ifIndex = runCatching { NetworkInterface.getByName(ifName)?.index }.getOrNull()
                if (ifIndex == null) {
                    Thread.sleep(100)
                    continue
                }
                currentListener.updateDefaultInterface(ifName, ifIndex, false, false)
                return
            }
        } else {
            currentListener.updateDefaultInterface("", -1, false, false)
        }
    }
}
