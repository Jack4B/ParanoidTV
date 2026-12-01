package com.paranoidtv.app.vpn

import android.annotation.TargetApi
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.paranoidtv.app.ParanoidApplication
import com.paranoidtv.app.privacy.MemoryLogStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ObsoleteCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.actor
import kotlinx.coroutines.runBlocking

object DefaultNetworkListener {
    private sealed class NetworkMessage {
        class Start(val key: Any, val listener: (Network?) -> Unit) : NetworkMessage()
        class Get : NetworkMessage() {
            val response = CompletableDeferred<Network>()
        }
        class Stop(val key: Any) : NetworkMessage()
        class Put(val network: Network) : NetworkMessage()
        class Update(val network: Network) : NetworkMessage()
        class Lost(val network: Network) : NetworkMessage()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @OptIn(ObsoleteCoroutinesApi::class)
    private val networkActor = scope.actor<NetworkMessage> {
        val listeners = mutableMapOf<Any, (Network?) -> Unit>()
        var network: Network? = null
        val pendingRequests = arrayListOf<NetworkMessage.Get>()
        for (message in channel) {
            when (message) {
                is NetworkMessage.Start -> {
                    if (listeners.isEmpty()) register()
                    listeners[message.key] = message.listener
                    if (network != null) message.listener(network)
                }

                is NetworkMessage.Get -> {
                    if (network == null) {
                        pendingRequests += message
                    } else {
                        message.response.complete(network)
                    }
                }

                is NetworkMessage.Stop -> {
                    if (listeners.remove(message.key) != null && listeners.isEmpty()) {
                        network = null
                        unregister()
                    }
                }

                is NetworkMessage.Put -> {
                    network = message.network
                    pendingRequests.forEach { it.response.complete(message.network) }
                    pendingRequests.clear()
                    listeners.values.forEach { it(network) }
                }

                is NetworkMessage.Update -> {
                    if (network == message.network) {
                        listeners.values.forEach { it(network) }
                    }
                }

                is NetworkMessage.Lost -> {
                    if (network == message.network) {
                        network = null
                        listeners.values.forEach { it(null) }
                    }
                }
            }
        }
    }

    suspend fun start(key: Any, listener: (Network?) -> Unit) =
        networkActor.send(NetworkMessage.Start(key, listener))

    suspend fun get(): Network = if (fallback) {
        ParanoidApplication.connectivity.activeNetwork ?: error("Brak aktywnej sieci")
    } else {
        NetworkMessage.Get().run {
            networkActor.send(this)
            response.await()
        }
    }

    suspend fun stop(key: Any) = networkActor.send(NetworkMessage.Stop(key))

    private object Callback : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runBlocking {
            networkActor.send(NetworkMessage.Put(network))
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = runBlocking {
            networkActor.send(NetworkMessage.Update(network))
        }

        override fun onLost(network: Network) = runBlocking {
            networkActor.send(NetworkMessage.Lost(network))
        }
    }

    @Volatile
    private var fallback = false

    private val request = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun register() {
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    @TargetApi(31)
                    ParanoidApplication.connectivity.registerBestMatchingNetworkCallback(
                        request,
                        Callback,
                        mainHandler,
                    )
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    ParanoidApplication.connectivity.requestNetwork(request, Callback, mainHandler)
                }

                else -> {
                    ParanoidApplication.connectivity.registerDefaultNetworkCallback(Callback, mainHandler)
                }
            }
        } catch (e: Exception) {
            MemoryLogStore.warn("Monitor sieci przeszedł w tryb fallback: ${e.javaClass.simpleName}")
            fallback = true
        }
    }

    private fun unregister() {
        runCatching { ParanoidApplication.connectivity.unregisterNetworkCallback(Callback) }
    }
}
