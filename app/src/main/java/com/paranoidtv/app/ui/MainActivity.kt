package com.paranoidtv.app.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.transfer.ConfigImporter
import com.paranoidtv.app.ui.theme.ParanoidTVTheme
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.TunnelStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var lastBackEventTime = 0L
    private var requestedNotifications = false
    private val importBannerState = mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        // Proceed regardless; VPN ForegroundService runs even without notification display.
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ParanoidVpnService.start(this)
        } else {
            val msg = "Odrzucono uprawnienie systemowe Android VpnService."
            MemoryLogStore.warn(msg)
            TunnelStateHolder.update { it.copy(errorMessage = msg) }
        }
    }

    private val configFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            importFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        if (BuildConfig.IS_MOBILE_UI) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            )
        }
        super.onCreate(savedInstanceState)

        handleViewIntent(intent)

        setContent {
            ParanoidTVTheme {
                PlatformRoot(
                    onConnect = { requestConnect() },
                    onDisconnect = { ParanoidVpnService.stop(this) },
                    onReleaseKillSwitch = { ParanoidVpnService.releaseKillSwitch(this) },
                    onMeasurePing = { ParanoidVpnService.measurePing(this) },
                    onPickConfigFile = { launchConfigPicker() },
                    onImportRawText = { raw, name -> importRawConfig(raw, name) },
                    importBanner = importBannerState.value,
                    onClearImportBanner = { importBannerState.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    /**
     * Debounce podwójnego kliknięcia przycisku BACK na pilotach Android TV (300 ms).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!BuildConfig.IS_MOBILE_UI &&
            event.keyCode == KeyEvent.KEYCODE_BACK &&
            event.action == KeyEvent.ACTION_DOWN
        ) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastBackEventTime < 300L) return true
            lastBackEventTime = now
        }
        return super.dispatchKeyEvent(event)
    }

    private fun maybeRequestNotificationPermission() {
        if (!BuildConfig.IS_MOBILE_UI || requestedNotifications) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestedNotifications = true
                runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    private fun requestConnect() {
        maybeRequestNotificationPermission()
        TunnelStateHolder.update { it.copy(errorMessage = null) }
        val prepareIntent = runCatching { VpnService.prepare(this) }.getOrElse { err ->
            val msg = "Brak obsługi VpnService na tym urządzeniu: ${err.message}"
            MemoryLogStore.error(msg)
            TunnelStateHolder.update { it.copy(errorMessage = msg) }
            return
        }
        if (prepareIntent != null) {
            runCatching { vpnPermissionLauncher.launch(prepareIntent) }.onFailure { err ->
                val msg = "Nie można otworzyć okna zgody VPN: ${err.message}"
                MemoryLogStore.error(msg)
                TunnelStateHolder.update { it.copy(errorMessage = msg) }
            }
        } else {
            ParanoidVpnService.start(this)
        }
    }

    private fun launchConfigPicker() {
        runCatching {
            configFilePickerLauncher.launch(
                arrayOf("text/plain", "application/octet-stream", "application/x-wireguard-config", "*/*"),
            )
        }.onFailure {
            importBannerState.value = "Brak systemowego menedżera plików — użyj opcji Importuj przez QR lub Schowek."
        }
    }

    private fun importRawConfig(rawText: String, suggestedName: String? = null) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = ConfigImporter.importRaw(rawText, suggestedName)
            withContext(Dispatchers.Main) {
                importBannerState.value = result.fold(
                    onSuccess = { "✓ $it" },
                    onFailure = { "✗ ${it.message ?: "Błąd importu konfiguracji"}" },
                )
            }
        }
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        when (uri.scheme?.lowercase()) {
            "paranoid", "paranoids" -> importRawConfig(uri.toString(), null)
            "file", "content" -> importFromUri(uri)
        }
    }

    private fun importFromUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val maxBytes = 512 * 1024
                val text = contentResolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(maxBytes + 1)
                    var read = 0
                    while (read < buf.size) {
                        val n = input.read(buf, read, buf.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read > maxBytes) error("Plik jest zbyt duży (max 512 KB).")
                    String(buf, 0, read, Charsets.UTF_8)
                } ?: error("Nie udało się odczytać wybranego pliku.")
                val filename = resolveDisplayName(uri)
                ConfigImporter.importRaw(text, filename).getOrThrow()
            }
            withContext(Dispatchers.Main) {
                importBannerState.value = result.fold(
                    onSuccess = { "✓ $it" },
                    onFailure = { "✗ ${it.message ?: "Błąd importu pliku"}" },
                )
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) return cursor.getString(0)
            }
        }
        return uri.lastPathSegment
    }
}
