package com.paranoidtv.app

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.PowerManager
import androidx.core.content.getSystemService
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.vpn.KillSwitchPolicy
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.QrPauseStore
import com.paranoidtv.app.vpn.TunnelStateHolder
import com.paranoidtv.app.vpn.TunnelStatus
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.SetupOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ParanoidApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        application = this
    }

    override fun onCreate() {
        super.onCreate()
        SecureStorage.init(this)

        // Jeśli proces został ubity w trakcie tymczasowej pauzy VPN dla ekranu QR,
        // przywróć poprzednią ochronę (tunel lub blokujący Kill Switch) przy kolejnym starcie aplikacji.
        if (TunnelStateHolder.current.status == TunnelStatus.STOPPED) {
            val pendingRestore = QrPauseStore.consumePendingRestoreAction(this)
            if (pendingRestore != KillSwitchPolicy.QrRestoreAction.NONE && runCatching { VpnService.prepare(this) == null }.getOrDefault(false)) {
                when (pendingRestore) {
                    KillSwitchPolicy.QrRestoreAction.RESTART_TUNNEL -> {
                        MemoryLogStore.info("Przywracanie tunelu VPN po ubiciu procesu w trakcie pauzy QR")
                        runCatching { ParanoidVpnService.start(this) }
                    }
                    KillSwitchPolicy.QrRestoreAction.RESTORE_KILL_SWITCH_BLACKHOLE -> {
                        MemoryLogStore.warn("Przywracanie blokady Kill Switch po ubiciu procesu w trakcie pauzy QR")
                        runCatching { ParanoidVpnService.engageKillSwitch(this) }
                    }
                    KillSwitchPolicy.QrRestoreAction.NONE -> {}
                }
            }
        }

        // Initialize libbox off the main thread so TV cold start never triggers ANR.
        // Zero crash files on disk, zero external telemetry.
        appScope.launch {
            try {
                runCatching { Libbox.setLocale(Locale.getDefault().toLanguageTag()) }
                val baseDir = filesDir.apply { mkdirs() }
                val tempDir = cacheDir.apply { mkdirs() }
                val options = SetupOptions().apply {
                    basePath = baseDir.path
                    workingPath = baseDir.path
                    tempPath = tempDir.path
                    fixAndroidStack = false
                    logMaxLines = MemoryLogStore.MAX_LINES.toLong()
                    debug = BuildConfig.DEBUG
                    crashLogPath = ""
                }
                Libbox.setup(options)
                val coreStatus = if (BuildConfig.HAS_LIBBOX_NATIVE) {
                    "Rdzeń libbox gotowy (${Libbox.version()?.value.orEmpty()})"
                } else {
                    "Tryb UI / stub (brak app/libs/libbox.aar — dodaj natywny AAR do tunelowania)"
                }
                MemoryLogStore.info(coreStatus)
            } catch (t: Throwable) {
                MemoryLogStore.error("Inicjalizacja libbox nie powiodła się: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                libboxReady.countDown()
            }
        }
    }

    companion object {
        lateinit var application: ParanoidApplication
            private set

        val connectivity: ConnectivityManager by lazy {
            application.getSystemService<ConnectivityManager>()!!
        }
        val notificationManager: NotificationManager by lazy {
            application.getSystemService<NotificationManager>()!!
        }
        val powerManager: PowerManager by lazy {
            application.getSystemService<PowerManager>()!!
        }

        private val libboxReady = CountDownLatch(1)

        fun awaitLibboxReady(timeoutMs: Long = 30_000L): Boolean =
            libboxReady.await(timeoutMs, TimeUnit.MILLISECONDS)
    }
}
