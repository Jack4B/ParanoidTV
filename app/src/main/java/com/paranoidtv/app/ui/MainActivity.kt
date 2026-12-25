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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Text
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.privacy.LogPrivacy
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.ConfigImporter
import com.paranoidtv.app.ui.components.ParanoidFocusableCard
import com.paranoidtv.app.ui.theme.ParanoidPalette
import com.paranoidtv.app.ui.theme.ParanoidTVTheme
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.TunnelStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    internal sealed class PendingImportAction(val summary: ViewImportHelper.PendingSummary) {
        class DeepLink(val rawUri: String, summary: ViewImportHelper.PendingSummary) : PendingImportAction(summary)
        class FileUri(val uri: Uri, summary: ViewImportHelper.PendingSummary) : PendingImportAction(summary)
    }

    internal class MainImportViewModel : ViewModel() {
        val pendingImportStore = ViewImportHelper.PendingImportStore<PendingImportAction>()
        val importBannerState = mutableStateOf<String?>(null)
    }

    private val importViewModel: MainImportViewModel by lazy {
        ViewModelProvider(this)[MainImportViewModel::class.java]
    }

    private var lastBackEventTime = 0L
    private var requestedNotifications = false
    private var lastHandledViewIntentSignature: String? = null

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

        lastHandledViewIntentSignature = savedInstanceState?.getString(STATE_LAST_VIEW_INTENT_SIG)
        if (savedInstanceState == null) {
            handleViewIntent(intent)
        }

        setContent {
            ParanoidTVTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PlatformRoot(
                        onConnect = { requestConnect() },
                        onDisconnect = { ParanoidVpnService.stop(this@MainActivity) },
                        onReleaseKillSwitch = { ParanoidVpnService.releaseKillSwitch(this@MainActivity) },
                        onMeasurePing = { ParanoidVpnService.measurePing(this@MainActivity) },
                        onPickConfigFile = { launchConfigPicker() },
                        onImportRawText = { raw, name -> importRawConfig(raw, name) },
                        importBanner = null,
                        onClearImportBanner = { importViewModel.importBannerState.value = null },
                    )

                    // Globalny baner wyniku importu — widoczny niezależnie od otwartego ekranu (TV i Mobile)
                    val banner = importViewModel.importBannerState.value
                    if (!banner.isNullOrBlank()) {
                        GlobalImportResultBanner(
                            message = banner,
                            isMobile = BuildConfig.IS_MOBILE_UI,
                            onDismiss = { importViewModel.importBannerState.value = null },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .then(if (BuildConfig.IS_MOBILE_UI) Modifier.statusBarsPadding() else Modifier)
                                .padding(horizontal = if (BuildConfig.IS_MOBILE_UI) 16.dp else 48.dp, vertical = 14.dp),
                        )
                    }

                    // Ekran potwierdzenia importu z linku paranoid(s):// lub pliku ACTION_VIEW
                    // Stan w ViewModel przetrwa obrót ekranu bez ponownego importu i bez zapisywania kodu dostępu w Bundle/logach.
                    val pending by importViewModel.pendingImportStore.pending.collectAsState()
                    if (pending != null) {
                        ViewImportConfirmDialog(
                            summary = pending!!.summary,
                            onCancel = { importViewModel.pendingImportStore.clear() },
                            onConfirm = {
                                val action = importViewModel.pendingImportStore.consumeOnce() ?: return@ViewImportConfirmDialog
                                when (action) {
                                    is PendingImportAction.DeepLink -> importRawConfig(action.rawUri, null)
                                    is PendingImportAction.FileUri -> importFromUri(action.uri)
                                }
                            },
                        )
                    }

                    // Trwały błąd Android Keystore — nigdy nie kasuje danych automatycznie; reset tylko za zgodą użytkownika
                    val vaultErr by SecureStorage.vaultError.collectAsState()
                    var vaultDialogDismissed by remember(vaultErr) { mutableStateOf(false) }
                    if (vaultErr != null && !vaultDialogDismissed) {
                        VaultKeystoreErrorDialog(
                            errorMessage = vaultErr!!,
                            onRetry = {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    val ok = SecureStorage.retryOpenVault(this@MainActivity)
                                    withContext(Dispatchers.Main) {
                                        importViewModel.importBannerState.value = if (ok) {
                                            "✓ Przywrócono dostęp do zaszyfrowanego magazynu."
                                        } else {
                                            "✗ Keystore nadal niedostępny — dane nie zostały usunięte."
                                        }
                                    }
                                }
                            },
                            onConfirmReset = {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    val res = SecureStorage.resetVaultWithUserConsent(this@MainActivity)
                                    withContext(Dispatchers.Main) {
                                        importViewModel.importBannerState.value = res.fold(
                                            onSuccess = { "✓ Utworzono nowy zaszyfrowany magazyn." },
                                            onFailure = { "✗ ${it.message ?: "Reset magazynu nie powiódł się."}" },
                                        )
                                    }
                                }
                            },
                            onDismissTemporary = { vaultDialogDismissed = true },
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        lastHandledViewIntentSignature?.let { outState.putString(STATE_LAST_VIEW_INTENT_SIG, it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Nowy jawny intent od użytkownika może mieć nawet taki sam URI — wyczyść poprzednią sygnaturę,
        // jeśli sam intent nie był wcześniej oznaczony jako obsłużony.
        if (!intent.getBooleanExtra(EXTRA_VIEW_INTENT_HANDLED, false)) {
            lastHandledViewIntentSignature = null
        }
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
            importViewModel.importBannerState.value = "✗ Brak systemowego menedżera plików — użyj opcji Importuj przez QR lub Schowek."
        }
    }

    private fun importRawConfig(rawText: String, suggestedName: String? = null) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = ConfigImporter.importRaw(rawText, suggestedName)
            withContext(Dispatchers.Main) {
                importViewModel.importBannerState.value = result.fold(
                    onSuccess = { "✓ ${LogPrivacy.redact(it)}" },
                    onFailure = { "✗ ${LogPrivacy.redact(it.message ?: "Błąd importu konfiguracji")}" },
                )
            }
        }
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent == null) return
        val dataStr = intent.dataString
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        val alreadyHandled = intent.getBooleanExtra(EXTRA_VIEW_INTENT_HANDLED, false)

        if (!ViewImportHelper.shouldHandleViewIntent(
                action = intent.action,
                dataString = dataStr,
                launchedFromHistory = fromHistory,
                alreadyMarkedHandled = alreadyHandled,
                lastHandledSignature = lastHandledViewIntentSignature,
            )
        ) {
            return
        }

        val uri = intent.data ?: return
        val displayName = if (uri.scheme.equals("content", ignoreCase = true) ||
            uri.scheme.equals("file", ignoreCase = true)
        ) {
            resolveDisplayName(uri)
        } else {
            null
        }
        val summary = ViewImportHelper.describeUri(uri.toString(), displayName) ?: return

        // Oznacz intent jako obsłużony zanim użytkownik potwierdzi lub odrzuci — brak ponownego przetwarzania przy odtworzeniu.
        lastHandledViewIntentSignature = ViewImportHelper.intentSignature(intent.action, dataStr)
        intent.putExtra(EXTRA_VIEW_INTENT_HANDLED, true)
        intent.data = null

        importViewModel.pendingImportStore.setPending(
            when (summary.kind) {
                ViewImportHelper.SourceKind.DEEP_LINK -> PendingImportAction.DeepLink(uri.toString(), summary)
                ViewImportHelper.SourceKind.FILE_URI -> PendingImportAction.FileUri(uri, summary)
            },
        )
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
                importViewModel.importBannerState.value = result.fold(
                    onSuccess = { "✓ ${LogPrivacy.redact(it)}" },
                    onFailure = { "✗ ${LogPrivacy.redact(it.message ?: "Błąd importu pliku")}" },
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

    companion object {
        private const val STATE_LAST_VIEW_INTENT_SIG = "state_last_view_intent_sig"
        private const val EXTRA_VIEW_INTENT_HANDLED = "com.paranoidtv.app.EXTRA_VIEW_INTENT_HANDLED"
    }
}

@Composable
private fun GlobalImportResultBanner(
    message: String,
    isMobile: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isErr = message.startsWith("✗")
    val accent = if (isErr) ParanoidPalette.StatusDanger else ParanoidPalette.StatusConnected
    val bg = if (isErr) ComposeColor(0xFF281216) else ComposeColor(0xFF0E241C)

    LaunchedEffect(message) {
        delay(8_000)
        onDismiss()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = message,
            color = ParanoidPalette.TextPrimary,
            fontSize = if (isMobile) 13.sp else 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "OK",
            color = accent,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ViewImportConfirmDialog(
    summary: ViewImportHelper.PendingSummary,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(summary) {
        delay(80)
        runCatching { cancelFocus.requestFocus() }
    }

    val isLink = summary.kind == ViewImportHelper.SourceKind.DEEP_LINK
    val sourceHeading = if (isLink) "Serwer (host)" else "Nazwa pliku"

    Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ParanoidPalette.SurfaceCard)
                .border(1.dp, ParanoidPalette.StatusWarn.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Potwierdź import konfiguracji VPN",
                color = ParanoidPalette.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ParanoidPalette.BgCanvas)
                    .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = sourceHeading,
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = summary.displayTarget,
                    color = ParanoidPalette.AccentCyan,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = "Uwaga: import tej konfiguracji zmieni serwer VPN oraz sposób kierowania całego ruchu sieciowego. Kontynuuj wyłącznie dla zaufanego źródła.",
                color = ParanoidPalette.StatusWarn,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ParanoidFocusableCard(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cancelFocus),
                    containerColor = ParanoidPalette.SurfaceCardElevated,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Anuluj",
                            color = ParanoidPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                ParanoidFocusableCard(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    containerColor = ComposeColor(0xFF15382B),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Importuj",
                            color = ParanoidPalette.StatusConnected,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultKeystoreErrorDialog(
    errorMessage: String,
    onRetry: () -> Unit,
    onConfirmReset: () -> Unit,
    onDismissTemporary: () -> Unit,
) {
    var confirmResetStep by remember { mutableStateOf(false) }
    val safeFocus = remember { FocusRequester() }
    LaunchedEffect(confirmResetStep) {
        delay(80)
        runCatching { safeFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismissTemporary) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ParanoidPalette.SurfaceCard)
                .border(1.dp, ParanoidPalette.StatusDanger.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!confirmResetStep) {
                Text(
                    text = "Błąd zaszyfrowanego magazynu (Keystore)",
                    color = ParanoidPalette.StatusDanger,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = errorMessage,
                    color = ParanoidPalette.TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                Text(
                    text = "Aplikacja działa w trybie awaryjnym w pamięci RAM i NIE usunęła automatycznie zapisanych profili. Spróbuj ponowić odczyt (np. po odblokowaniu ekranu / restarcie urządzenia) albo zresetuj magazyn ręcznie.",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ParanoidFocusableCard(
                        onClick = onRetry,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(safeFocus),
                        containerColor = ComposeColor(0xFF15382B),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Ponów",
                                color = ParanoidPalette.StatusConnected,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    ParanoidFocusableCard(
                        onClick = onDismissTemporary,
                        modifier = Modifier.weight(1f),
                        containerColor = ParanoidPalette.SurfaceCardElevated,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Później",
                                color = ParanoidPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                ParanoidFocusableCard(
                    onClick = { confirmResetStep = true },
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = ComposeColor(0xFF33151B),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Resetuj magazyn (usunie zapisane profile)...",
                            color = ParanoidPalette.StatusDanger,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else {
                Text(
                    text = "Potwierdź trwałe wyczyszczenie magazynu",
                    color = ParanoidPalette.StatusDanger,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Ta operacja usunie zaszyfrowany plik magazynu i klucz Android Keystore. Wszystkie zapisane profile VPN oraz konfigurację VPS trzeba będzie zaimportować ponownie.",
                    color = ParanoidPalette.TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ParanoidFocusableCard(
                        onClick = { confirmResetStep = false },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(safeFocus),
                        containerColor = ParanoidPalette.SurfaceCardElevated,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Anuluj",
                                color = ParanoidPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    ParanoidFocusableCard(
                        onClick = {
                            confirmResetStep = false
                            onConfirmReset()
                        },
                        modifier = Modifier.weight(1f),
                        containerColor = ComposeColor(0xFF3D141C),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Wyczyść",
                                color = ParanoidPalette.StatusDanger,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
