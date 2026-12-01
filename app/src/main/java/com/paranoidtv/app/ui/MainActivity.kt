package com.paranoidtv.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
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
    private val importBannerState = mutableStateOf<String?>(null)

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
        super.onCreate(savedInstanceState)

        handleViewIntent(intent)

        setContent {
            ParanoidTVTheme {
                ParanoidNavigation(
                    onConnect = { requestConnect() },
                    onDisconnect = { ParanoidVpnService.stop(this) },
                    onReleaseKillSwitch = { ParanoidVpnService.releaseKillSwitch(this) },
                    onPickConfigFile = { launchConfigPicker() },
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
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastBackEventTime < 300L) return true
            lastBackEventTime = now
        }
        return super.dispatchKeyEvent(event)
    }

    private fun requestConnect() {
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
            importBannerState.value = "Brak systemowego menedżera plików na TV — użyj opcji Importuj przez QR."
        }
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        if (uri.scheme == "file" || uri.scheme == "content") {
            importFromUri(uri)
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
