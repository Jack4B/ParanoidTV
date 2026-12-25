package com.paranoidtv.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.ParanoidApplication
import com.paranoidtv.app.R
import com.paranoidtv.app.config.ParanoidConfigBuilder
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.ui.MainActivity
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.InetAddress

class ParanoidVpnService :
    VpnService(),
    PlatformInterfaceWrapper,
    CommandServerHandler {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()

    @Volatile
    private var tunFd: ParcelFileDescriptor? = null

    @Volatile
    private var commandServer: CommandServer? = null

    @Volatile
    private var commandClient: LibboxCommandClient? = null

    @Volatile
    private var pingMonitorJob: Job? = null

    @Volatile
    private var stopping = false

    private val lifecycleCoordinator = KillSwitchPolicy.ServiceLifecycleCoordinator()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // System restart after memory kill (e.g. Xiaomi HyperOS PowerKeeper)
        if (intent == null) {
            val pendingQrRestore = QrPauseStore.consumePendingRestoreAction(this)
            if (pendingQrRestore == KillSwitchPolicy.QrRestoreAction.RESTORE_KILL_SWITCH_BLACKHOLE) {
                val seq = lifecycleCoordinator.onStartRequested(startId)
                MemoryLogStore.warn("Przywracanie blokady Kill Switch po ubiciu procesu w trakcie pauzy QR…")
                promoteToForeground(getString(R.string.status_kill_switch_blocked))
                serviceScope.launch {
                    lifecycleMutex.withLock {
                        closeCoreLocked()
                        failStart(
                            reason = "Przywrócono blokadę Kill Switch po przerwanej sesji QR.",
                            allowKillSwitchBlackhole = true,
                            cmdSeq = seq,
                        )
                    }
                }
                return START_STICKY
            }
            if (pendingQrRestore == KillSwitchPolicy.QrRestoreAction.RESTART_TUNNEL || SecureStorage.startedByUser) {
                val seq = lifecycleCoordinator.onStartRequested(startId)
                MemoryLogStore.info("Wznawianie ochrony VPN po restarcie procesu przez system…")
                promoteToForeground(getString(R.string.status_connecting))
                serviceScope.launch {
                    if (SecureStorage.isVaultInFallbackMode) {
                        SecureStorage.retryOpenVault(this@ParanoidVpnService)
                    }
                    when (
                        KillSwitchPolicy.recoveryStartDecision(
                            vaultInFallbackMode = SecureStorage.isVaultInFallbackMode,
                            startedByUser = true,
                            killSwitchEnabled = SecureStorage.current.killSwitchEnabled,
                        )
                    ) {
                        KillSwitchPolicy.RecoveryStartDecision.ENGAGE_KILL_SWITCH_BLACKHOLE -> {
                            lifecycleMutex.withLock {
                                closeCoreLocked()
                                failStart(
                                    reason = "Magazyn Keystore niedostępny po restarcie — aktywna blokada Kill Switch.",
                                    allowKillSwitchBlackhole = true,
                                    cmdSeq = seq,
                                )
                            }
                        }
                        KillSwitchPolicy.RecoveryStartDecision.START_TUNNEL -> {
                            startTunnel(cmdSeq = seq)
                        }
                        KillSwitchPolicy.RecoveryStartDecision.STOP_SERVICE -> {
                            stopServiceIfCurrent(seq)
                        }
                    }
                }
                return START_STICKY
            }
            val stopSeq = lifecycleCoordinator.onStopRequested(startId)
            stopServiceIfCurrent(stopSeq)
            return START_NOT_STICKY
        }

        return when (intent.action) {
            ACTION_STOP, ACTION_RELEASE_KILL_SWITCH -> {
                val seq = lifecycleCoordinator.onStopRequested(startId)
                QrPauseStore.savePendingRestore(this, null)
                serviceScope.launch {
                    stopTunnel(userInitiated = true, systemRevoked = false, stopSeq = seq)
                }
                START_NOT_STICKY
            }

            ACTION_PAUSE_TEMPORARY -> {
                val seq = lifecycleCoordinator.onStopRequested(startId)
                serviceScope.launch {
                    stopTunnel(userInitiated = false, systemRevoked = false, stopSeq = seq)
                }
                START_NOT_STICKY
            }

            ACTION_ENGAGE_KILL_SWITCH -> {
                val seq = lifecycleCoordinator.onStartRequested(startId)
                QrPauseStore.savePendingRestore(this, null)
                promoteToForeground(getString(R.string.status_kill_switch_blocked))
                serviceScope.launch {
                    lifecycleMutex.withLock {
                        closeCoreLocked()
                        failStart(
                            reason = "Przywrócono blokadę Kill Switch.",
                            allowKillSwitchBlackhole = true,
                            cmdSeq = seq,
                        )
                    }
                }
                START_STICKY
            }

            ACTION_RELOAD -> {
                // Komenda pomocnicza: NIE zwiększa lifecycleSeq (nie może zablokować wcześniejszego ACTION_STOP)
                if (lifecycleCoordinator.onAuxiliaryCommand(startId)) {
                    if (TunnelStateHolder.current.status == TunnelStatus.STOPPED) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                    }
                    START_NOT_STICKY
                } else {
                    val seq = lifecycleCoordinator.currentSeq()
                    serviceScope.launch { reloadTunnel(cmdSeq = seq) }
                    START_STICKY
                }
            }

            ACTION_PING -> {
                // Komenda pomocnicza: NIE zwiększa lifecycleSeq (nie może zablokować wcześniejszego ACTION_STOP)
                if (lifecycleCoordinator.onAuxiliaryCommand(startId)) {
                    if (TunnelStateHolder.current.status == TunnelStatus.STOPPED) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                    }
                    START_NOT_STICKY
                } else {
                    serviceScope.launch { triggerUrlTest() }
                    START_STICKY
                }
            }

            else -> {
                val seq = lifecycleCoordinator.onStartRequested(startId)
                QrPauseStore.savePendingRestore(this, null)
                promoteToForeground(getString(R.string.status_connecting))
                serviceScope.launch { startTunnel(cmdSeq = seq) }
                START_STICKY
            }
        }
    }

    override fun onRevoke() {
        MemoryLogStore.warn("System odebrał uprawnienie VPN")
        QrPauseStore.savePendingRestore(this, null)
        val seq = lifecycleCoordinator.onStopRequested()
        serviceScope.launch { stopTunnel(userInitiated = false, systemRevoked = true, stopSeq = seq) }
    }

    override fun onDestroy() {
        runCatching { closeCoreSync() }
        runCatching { closeTunLocked() }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun autoDetectInterfaceControl(fd: Int) {
        if (!protect(fd)) {
            MemoryLogStore.warn("VpnService.protect(fd) odrzucone przez system")
        }
    }

    override fun openTun(options: TunOptions): Int {
        if (prepare(this) != null) error("Brak uprawnienia Android VpnService")
        val settings = SecureStorage.current

        val builder = Builder()
            .setSession("ParanoidTV")
            .setMtu(options.mtu.takeIf { it > 0 } ?: settings.effectiveMtuFor(settings.activeProfile))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Kill Switch ON: NEVER allow apps to bypass the VPN tunnel.
        if (!settings.killSwitchEnabled) {
            builder.allowBypass()
        }

        val inet4 = options.inet4Address
        while (inet4.hasNext()) {
            val prefix = inet4.next()
            val addr = prefix.address()?.value ?: continue
            builder.addAddress(addr, prefix.prefix())
        }

        val inet6 = options.inet6Address
        while (inet6.hasNext()) {
            val prefix = inet6.next()
            val addr = prefix.address()?.value ?: continue
            builder.addAddress(addr, prefix.prefix())
        }

        if (options.autoRoute) {
            val dns = options.dnsServerAddress
            while (dns.hasNext()) {
                builder.addDnsServer(dns.next())
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                var addedV4 = false
                val r4 = options.inet4RouteAddress
                while (r4.hasNext()) {
                    val p = r4.next()
                    val addr = p.address()?.value ?: continue
                    builder.addRoute(IpPrefix(InetAddress.getByName(addr), p.prefix()))
                    addedV4 = true
                }
                if (!addedV4) builder.addRoute("0.0.0.0", 0)

                var addedV6 = false
                val r6 = options.inet6RouteAddress
                while (r6.hasNext()) {
                    val p = r6.next()
                    val addr = p.address()?.value ?: continue
                    builder.addRoute(IpPrefix(InetAddress.getByName(addr), p.prefix()))
                    addedV6 = true
                }
                if (!addedV6) builder.addRoute("::", 0)

                val ex4 = options.inet4RouteExcludeAddress
                while (ex4.hasNext()) {
                    val p = ex4.next()
                    val addr = p.address()?.value ?: continue
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(addr), p.prefix()))
                }
                val ex6 = options.inet6RouteExcludeAddress
                while (ex6.hasNext()) {
                    val p = ex6.next()
                    val addr = p.address()?.value ?: continue
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(addr), p.prefix()))
                }
            } else {
                var addedV4 = false
                val r4 = options.inet4RouteRange
                while (r4.hasNext()) {
                    val p = r4.next()
                    val addr = p.address()?.value ?: continue
                    builder.addRoute(addr, p.prefix())
                    addedV4 = true
                }
                if (!addedV4) builder.addRoute("0.0.0.0", 0)

                var addedV6 = false
                val r6 = options.inet6RouteRange
                while (r6.hasNext()) {
                    val p = r6.next()
                    val addr = p.address()?.value ?: continue
                    builder.addRoute(addr, p.prefix())
                    addedV6 = true
                }
                if (!addedV6) builder.addRoute("::", 0)
            }

            // Split Tunneling: exclude selected apps (e.g. Netflix / YouTube)
            val excludeIt = options.excludePackage
            while (excludeIt.hasNext()) {
                val pkg = excludeIt.next()
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }

        val established = builder.establish()
            ?: error("Nie udało się utworzyć interfejsu TUN (brak uprawnienia lub konflikt VPN)")

        // Close previous TUN (including blackhole Kill Switch TUN if present)
        runCatching { tunFd?.close() }
        tunFd = established
        updateAlwaysOnFlag()
        return established.fd
    }

    private suspend fun startTunnel(cmdSeq: Long = lifecycleCoordinator.currentSeq()) = lifecycleMutex.withLock {
        stopping = false
        SecureStorage.startedByUser = true

        // Jeśli zaszyfrowany magazyn jest w trybie awaryjnym RAM, ponów jego otwarcie przed założeniem blokady
        if (SecureStorage.isVaultInFallbackMode) {
            SecureStorage.retryOpenVault(this@ParanoidVpnService)
        }
        val settings = SecureStorage.current
        if (SecureStorage.isVaultInFallbackMode && settings.activeProfile == null && settings.vpsConfig == null) {
            if (settings.killSwitchEnabled) {
                closeCoreLocked()
                failStart(
                    reason = "Magazyn Keystore niedostępny — aktywna blokada Kill Switch.",
                    allowKillSwitchBlackhole = true,
                    cmdSeq = cmdSeq,
                )
            } else {
                failStart(
                    reason = "Magazyn Keystore niedostępny — brak zapisanych profili.",
                    allowKillSwitchBlackhole = false,
                    cmdSeq = cmdSeq,
                )
            }
            return@withLock
        }
        val profile = settings.activeProfile
        val activeLabel = profile?.displayLabelIn(settings.profiles) ?: settings.vpsConfig?.label
        val activeLabelWithFlag = profile?.displayLabelWithFlagIn(settings.profiles) ?: settings.vpsConfig?.label

        TunnelStateHolder.update {
            it.copy(
                status = TunnelStatus.STARTING,
                activeProfileName = activeLabelWithFlag,
                activeMode = settings.maskingMode,
                pingMs = null,
                errorMessage = null,
            )
        }

        if (!ParanoidApplication.awaitLibboxReady(30_000L)) {
            failStart("Przekroczono czas inicjalizacji rdzenia libbox.", settings.killSwitchEnabled, cmdSeq)
            return@withLock
        }

        val effectiveMtu = settings.effectiveMtuFor(profile)
        val generated = ParanoidConfigBuilder.build(
            profile = profile,
            options = ParanoidConfigBuilder.Options(
                maskingMode = settings.maskingMode,
                dohProvider = settings.dohProvider,
                mtu = settings.manualMtu,
                blockIpv6 = settings.blockIpv6,
                bypassLan = settings.bypassLan,
                vpsConfig = settings.vpsConfig,
                wgBridgePort = settings.wgBridgePort,
                debugLogging = BuildConfig.DEBUG,
                bundleDefaultMtu = settings.bundleDefaultMtu,
            ),
        ).getOrElse { err ->
            failStart(err.message ?: "Błąd generowania konfiguracji.", settings.killSwitchEnabled, cmdSeq)
            return@withLock
        }

        MemoryLogStore.info(
            "Start tunelu: profil=${profile?.name ?: "VPS"}, tryb=${generated.activeMode.shortLabel}, " +
                "DoH=${settings.dohProvider.displayName}, MTU=$effectiveMtu, KillSwitch=${settings.killSwitchEnabled}",
        )

        if (!BuildConfig.HAS_LIBBOX_NATIVE) {
            failStart(
                "Brak pliku app/libs/libbox.aar w tej kompilacji. Umieść natywny libbox.aar w app/libs/ i przebuduj APK.",
                allowKillSwitchBlackhole = false,
                cmdSeq = cmdSeq,
            )
            return@withLock
        }

        try {
            closeCoreLocked()
            DefaultNetworkMonitor.start()

            // Start CommandServer BEFORE WgBridge so libbox registers our PlatformInterface
            // (VpnService.protect) before wireproxy-awg opens its outer UDP socket.
            val server = CommandServer(this, this)
            server.start()
            commandServer = server

            // Start AmneziaWG local bridge when AmneziaWG mode is selected
            if (generated.wgBridgeJson != null) {
                val securedSidecar = BridgeAuth.applyToWgSidecar(
                    generated.wgBridgeJson,
                    bootstrapDnsIps = listOf(settings.dohProvider.bootstrapIp),
                )
                WgBridge.start(securedSidecar)
            } else {
                WgBridge.stop()
            }

            val securedSingbox = BridgeAuth.applyToSingbox(generated.singboxJson)
            server.startOrReloadService(securedSingbox, buildOverrideOptions())

            SecureStorage.startedByUser = true
            startTelemetryClient()
            promoteToForeground(formatConnectedNotificationText(getString(R.string.status_connected), activeLabel))
            TunnelStateHolder.update {
                it.copy(
                    status = TunnelStatus.STARTED,
                    activeProfileName = activeLabelWithFlag,
                    activeMode = generated.activeMode,
                    activeEndpoint = profile?.endpointDisplay ?: settings.vpsConfig?.endpointDisplay,
                    tunIp = profile?.ipv4Address() ?: "172.19.0.1",
                    connectedAtElapsedMs = SystemClock.elapsedRealtime(),
                    downlinkHistory = emptyList(),
                    uplinkHistory = emptyList(),
                    errorMessage = null,
                )
            }
            MemoryLogStore.info("Tunel ParanoidTV aktywny (${generated.activeMode.title})")

            // Periodic + immediate latency probe through the active VPN tunnel
            startPingMonitor()
        } catch (t: Throwable) {
            MemoryLogStore.error("Start tunelu nie powiódł się: ${t.message ?: t.javaClass.simpleName}")
            closeCoreLocked()
            failStart(t.message ?: t.javaClass.simpleName, settings.killSwitchEnabled, cmdSeq)
        }
    }

    private suspend fun reloadTunnel(cmdSeq: Long = lifecycleCoordinator.currentSeq()) = lifecycleMutex.withLock {
        if (TunnelStateHolder.current.status != TunnelStatus.STARTED) return@withLock
        MemoryLogStore.info("Przeładowuję tunel po zmianie ustawień…")
        val settings = SecureStorage.current
        val profile = settings.activeProfile

        val generated = ParanoidConfigBuilder.build(
            profile = profile,
            options = ParanoidConfigBuilder.Options(
                maskingMode = settings.maskingMode,
                dohProvider = settings.dohProvider,
                mtu = settings.manualMtu,
                blockIpv6 = settings.blockIpv6,
                bypassLan = settings.bypassLan,
                vpsConfig = settings.vpsConfig,
                wgBridgePort = settings.wgBridgePort,
                debugLogging = BuildConfig.DEBUG,
                bundleDefaultMtu = settings.bundleDefaultMtu,
            ),
        ).getOrElse { err ->
            MemoryLogStore.error("Przeładowanie przerwane: ${err.message}")
            TunnelStateHolder.update { it.copy(errorMessage = err.message) }
            return@withLock
        }

        try {
            if (generated.wgBridgeJson != null) {
                val securedSidecar = BridgeAuth.applyToWgSidecar(
                    generated.wgBridgeJson,
                    bootstrapDnsIps = listOf(settings.dohProvider.bootstrapIp),
                )
                WgBridge.start(securedSidecar)
            } else {
                WgBridge.stop()
            }

            val securedSingbox = BridgeAuth.applyToSingbox(generated.singboxJson)
            commandServer?.startOrReloadService(securedSingbox, buildOverrideOptions())
            val reloadedLabel = profile?.displayLabelIn(settings.profiles) ?: settings.vpsConfig?.label
            val reloadedLabelWithFlag = profile?.displayLabelWithFlagIn(settings.profiles) ?: settings.vpsConfig?.label
            promoteToForeground(formatConnectedNotificationText(getString(R.string.status_connected), reloadedLabel))
            TunnelStateHolder.update {
                it.copy(
                    activeProfileName = reloadedLabelWithFlag,
                    activeMode = generated.activeMode,
                    activeEndpoint = profile?.endpointDisplay ?: settings.vpsConfig?.endpointDisplay,
                    tunIp = profile?.ipv4Address() ?: "172.19.0.1",
                    pingMs = null,
                    errorMessage = null,
                )
            }
            MemoryLogStore.info("Konfiguracja przeładowana (${generated.activeMode.shortLabel})")
            startPingMonitor()
        } catch (t: Throwable) {
            MemoryLogStore.error("Błąd przeładowania: ${t.message}")
            failStart(t.message ?: "Błąd przeładowania konfiguracji", settings.killSwitchEnabled, cmdSeq)
        }
    }

    private fun stopServiceIfCurrent(cmdSeq: Long) {
        val decision = lifecycleCoordinator.stopDecision(cmdSeq)
        if (!decision.shouldStop) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (decision.stopStartId > 0) {
            stopSelf(decision.stopStartId)
        } else {
            stopSelf()
        }
    }

    private suspend fun stopTunnel(
        userInitiated: Boolean,
        systemRevoked: Boolean = false,
        stopSeq: Long = lifecycleCoordinator.currentSeq(),
    ) = lifecycleMutex.withLock {
        stopping = true
        if (KillSwitchPolicy.shouldClearStartedByUser(
                userInitiatedStop = userInitiated,
                systemRevoked = systemRevoked,
                startFailed = false,
            )
        ) {
            SecureStorage.startedByUser = false
        }
        TunnelStateHolder.update { it.copy(status = TunnelStatus.STOPPING) }
        closeCoreLocked()
        closeTunLocked()
        TunnelStateHolder.update {
            TunnelState(
                status = TunnelStatus.STOPPED,
                alwaysOnLockdown = false,
            )
        }
        MemoryLogStore.info("Tunel zatrzymany")
        // Zatrzymuje usługę z użyciem latestStartId (uwzględnia ewentualne nowsze startId z ACTION_PING/ACTION_RELOAD),
        // ale NIE zabija usługi, jeśli nadeszła nowsza komenda ACTION_START lub ACTION_ENGAGE_KILL_SWITCH.
        stopServiceIfCurrent(stopSeq)
    }

    private fun failStart(
        reason: String,
        allowKillSwitchBlackhole: Boolean,
        cmdSeq: Long = lifecycleCoordinator.currentSeq(),
    ) {
        if (KillSwitchPolicy.shouldClearStartedByUser(
                userInitiatedStop = false,
                systemRevoked = false,
                startFailed = true,
            )
        ) {
            SecureStorage.startedByUser = false
        }
        if (allowKillSwitchBlackhole && engageKillSwitchBlackhole()) {
            promoteToForeground(getString(R.string.status_kill_switch_blocked))
            TunnelStateHolder.update {
                it.copy(
                    status = TunnelStatus.KILL_SWITCH_BLOCKED,
                    pingMs = null,
                    errorMessage = reason,
                )
            }
            MemoryLogStore.warn("Kill Switch aktywny — cały ruch poza tunelem zablokowany (powód: $reason)")
        } else {
            closeTunLocked()
            TunnelStateHolder.update {
                it.copy(
                    status = TunnelStatus.STOPPED,
                    pingMs = null,
                    errorMessage = reason,
                )
            }
            stopServiceIfCurrent(cmdSeq)
        }
    }

    /**
     * Twardy Kill Switch na poziomie aplikacji: przejmuje routing 0.0.0.0/0 oraz ::/0
     * na czarny interfejs TUN bez przekazywania pakietów i bez `allowBypass()`,
     * gwarantując brak wycieków IP/DNS po zerwaniu lub błędzie tunelu.
     */
    private fun engageKillSwitchBlackhole(): Boolean {
        if (prepare(this) != null) return false
        return try {
            val builder = Builder()
                .setSession("ParanoidTV Kill Switch")
                .setMtu(1280)
                .addAddress("172.19.0.1", 30)
                .addAddress("fdfe:dcba:9876::1", 126)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
                .addDnsServer("172.19.0.2")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }
            val pfd = builder.establish() ?: return false
            runCatching { tunFd?.close() }
            tunFd = pfd
            true
        } catch (e: Exception) {
            MemoryLogStore.error("Nie udało się uruchomić blokady Kill Switch: ${e.message}")
            false
        }
    }

    private fun buildOverrideOptions(): OverrideOptions = OverrideOptions().apply {
        autoRedirect = false
        val settings = SecureStorage.current
        if (settings.splitTunnelingEnabled && settings.excludedPackages.isNotEmpty()) {
            val filtered = settings.excludedPackages - packageName
            excludePackage = PlatformInterfaceWrapper.StringArray(filtered.iterator())
        }
    }

    private fun startPingMonitor() {
        pingMonitorJob?.cancel()
        pingMonitorJob = serviceScope.launch {
            delay(1500)
            triggerUrlTest()
            if (TunnelStateHolder.current.pingMs == null && TunnelStateHolder.current.status == TunnelStatus.STARTED) {
                delay(3000)
                triggerUrlTest()
            }
            while (TunnelStateHolder.current.status == TunnelStatus.STARTED) {
                delay(45_000)
                triggerUrlTest()
            }
        }
    }

    private fun triggerUrlTest() {
        if (TunnelStateHolder.current.status != TunnelStatus.STARTED) return
        // Real end-to-end TLS handshake RTT through the full VPN tunnel (Oracle -> Proton -> 1.1.1.1)
        val probeMs = TunnelDiagnostics.measureEndToEndTlsRttMs()
        if (probeMs != null && TunnelStateHolder.current.status == TunnelStatus.STARTED) {
            TunnelStateHolder.update { it.copy(pingMs = probeMs) }
        }
    }

    private fun startTelemetryClient() {
        commandClient?.disconnect()
        commandClient = LibboxCommandClient(
            onStatus = { upTotal, downTotal, upBps, downBps ->
                TunnelStateHolder.recordTrafficSample(upTotal, downTotal, upBps, downBps)
            },
            onDelay = { delayMs ->
                TunnelStateHolder.update { it.copy(pingMs = delayMs) }
            },
        ).also { it.connect() }
    }

    private suspend fun closeCoreLocked() {
        closeCoreSync()
        runCatching { DefaultNetworkMonitor.stop() }
    }

    private fun closeCoreSync() {
        pingMonitorJob?.cancel()
        pingMonitorJob = null
        commandClient?.disconnect()
        commandClient = null
        runCatching { DefaultNetworkMonitor.setListener(null) }
        commandServer?.let { srv ->
            runCatching { srv.closeService() }
            runCatching { srv.close() }
        }
        commandServer = null
        WgBridge.stop()
    }

    private fun closeTunLocked() {
        runCatching { tunFd?.close() }
        tunFd = null
    }

    private fun updateAlwaysOnFlag() {
        val lockdown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { isAlwaysOn && isLockdownEnabled }.getOrDefault(false)
        } else {
            false
        }
        TunnelStateHolder.update { it.copy(alwaysOnLockdown = lockdown) }
    }

    private fun promoteToForeground(statusText: String) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_vpn),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_vpn_desc)
        }
        ParanoidApplication.notificationManager.createNotificationChannel(channel)

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ParanoidVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_stat_paranoid)
            .setColor(ContextCompat.getColor(this, R.color.brand))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.action_disconnect), stopIntent)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        }
    }

    // ── CommandServerHandler ────────────────────────────────────────────────

    override fun serviceStop() {
        val seq = lifecycleCoordinator.onStopRequested()
        serviceScope.launch { stopTunnel(userInitiated = false, systemRevoked = false, stopSeq = seq) }
    }

    override fun serviceReload() {
        serviceScope.launch { reloadTunnel() }
    }

    override fun connectSSHAgent(): Int = -1

    override fun getSystemProxyStatus(): SystemProxyStatus = SystemProxyStatus().apply {
        available = false
        enabled = false
    }

    override fun setSystemProxyEnabled(isEnabled: Boolean) {}

    override fun writeDebugMessage(message: String?) {
        if (!message.isNullOrBlank()) MemoryLogStore.info(message)
    }

    override fun triggerNativeCrash() {}

    companion object {
        private const val CHANNEL_ID = "paranoidtv_vpn"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.paranoidtv.app.ACTION_START"
        const val ACTION_STOP = "com.paranoidtv.app.ACTION_STOP"
        const val ACTION_PAUSE_TEMPORARY = "com.paranoidtv.app.ACTION_PAUSE_TEMPORARY"
        const val ACTION_ENGAGE_KILL_SWITCH = "com.paranoidtv.app.ACTION_ENGAGE_KILL_SWITCH"
        const val ACTION_RELOAD = "com.paranoidtv.app.ACTION_RELOAD"
        const val ACTION_PING = "com.paranoidtv.app.ACTION_PING"
        const val ACTION_RELEASE_KILL_SWITCH = "com.paranoidtv.app.ACTION_RELEASE_KILL_SWITCH"

        internal fun formatConnectedNotificationText(
            connectedLabel: String,
            profileLabel: String?,
        ): String {
            val clean = profileLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return connectedLabel
            return "$connectedLabel • $clean"
        }

        fun start(context: Context) {
            val intent = Intent(context, ParanoidVpnService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ParanoidVpnService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun pauseTemporarily(context: Context) {
            val intent = Intent(context, ParanoidVpnService::class.java).setAction(ACTION_PAUSE_TEMPORARY)
            context.startService(intent)
        }

        fun engageKillSwitch(context: Context) {
            val intent = Intent(context, ParanoidVpnService::class.java).setAction(ACTION_ENGAGE_KILL_SWITCH)
            ContextCompat.startForegroundService(context, intent)
        }

        fun releaseKillSwitch(context: Context) {
            val intent = Intent(context, ParanoidVpnService::class.java).setAction(ACTION_RELEASE_KILL_SWITCH)
            context.startService(intent)
        }

        fun reloadIfRunning(context: Context) {
            if (TunnelStateHolder.current.status == TunnelStatus.STARTED) {
                val intent = Intent(context, ParanoidVpnService::class.java).setAction(ACTION_RELOAD)
                context.startService(intent)
            }
        }

        fun measurePing(context: Context) {
            if (TunnelStateHolder.current.status == TunnelStatus.STARTED) {
                val intent = Intent(context, ParanoidVpnService::class.java).setAction(ACTION_PING)
                context.startService(intent)
            }
        }
    }
}
