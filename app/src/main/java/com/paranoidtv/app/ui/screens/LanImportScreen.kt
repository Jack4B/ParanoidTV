package com.paranoidtv.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.paranoidtv.app.transfer.ConfigImporter
import com.paranoidtv.app.transfer.LanImportServer
import com.paranoidtv.app.transfer.QrBitmapGenerator
import com.paranoidtv.app.ui.components.AndroidTvBadge
import com.paranoidtv.app.ui.components.ParanoidBrandLogo
import com.paranoidtv.app.ui.components.ParanoidFocusableCard
import com.paranoidtv.app.ui.components.ParanoidPrimaryButton
import com.paranoidtv.app.ui.theme.ParanoidPalette
import com.paranoidtv.app.vpn.KillSwitchPolicy
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.QrPauseStore
import com.paranoidtv.app.vpn.TunnelStateHolder
import com.paranoidtv.app.vpn.TunnelStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Ekran importu konfiguracji `.conf` / linku VPS przez kod QR i lokalny serwer HTTP (60 s).
 */
@Composable
fun LanImportScreen(
    onBack: () -> Unit,
    onImported: (message: String) -> Unit,
) {
    val context = LocalContext.current
    var importedMessage by remember { mutableStateOf<String?>(null) }

    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val server = remember {
        LanImportServer { raw, filename ->
            val result = ConfigImporter.importRaw(raw, filename)
            result.onSuccess { msg -> mainHandler.post { importedMessage = msg } }
            result
        }
    }

    val remainingSeconds by server.remainingSeconds.collectAsState()
    val expired by server.expired.collectAsState()

    val qrSession = remember {
        KillSwitchPolicy.QrProtectionSession(
            initialStatus = TunnelStateHolder.current.status,
            persistPending = { status -> QrPauseStore.savePendingRestore(context, status) },
        )
    }
    var pauseConsentGranted by remember { mutableStateOf(qrSession.consentGranted) }

    fun applyRestore(action: KillSwitchPolicy.QrRestoreAction) {
        when (action) {
            KillSwitchPolicy.QrRestoreAction.RESTART_TUNNEL -> ParanoidVpnService.start(context)
            KillSwitchPolicy.QrRestoreAction.RESTORE_KILL_SWITCH_BLACKHOLE -> ParanoidVpnService.engageKillSwitch(context)
            KillSwitchPolicy.QrRestoreAction.NONE -> {}
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, pauseConsentGranted) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (pauseConsentGranted) server.start()
                Lifecycle.Event.ON_STOP -> {
                    server.stop()
                    val restore = qrSession.onHostStop()
                    if (restore != KillSwitchPolicy.QrRestoreAction.NONE) {
                        pauseConsentGranted = false
                        applyRestore(restore)
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (pauseConsentGranted) {
            server.start()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            server.stop()
        }
    }

    // Po wygaśnięciu 60 s natychmiast przywróć poprzednią ochronę (dokładnie raz) i wymagaj ponownej zgody.
    LaunchedEffect(expired) {
        if (expired) {
            val restore = qrSession.onServerExpired()
            if (restore != KillSwitchPolicy.QrRestoreAction.NONE) {
                pauseConsentGranted = false
                applyRestore(restore)
            }
        }
    }

    // Po każdym wyjściu z ekranu QR przywróć poprzedni stan ochrony (dokładnie raz).
    DisposableEffect(Unit) {
        onDispose {
            applyRestore(qrSession.onDispose())
        }
    }

    var importUrl by remember { mutableStateOf<String?>(null) }
    var probedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(expired) {
        while (true) {
            importUrl = if (expired) null else server.importUrl()
            probedOnce = true
            delay(400)
        }
    }

    LaunchedEffect(importedMessage) {
        val msg = importedMessage ?: return@LaunchedEffect
        delay(1200)
        onImported(msg)
    }

    val qrSizeDp = 240.dp
    val qrPixels = with(LocalDensity.current) { qrSizeDp.roundToPx() }
    val qrBitmap by produceState<Bitmap?>(initialValue = null, importUrl, qrPixels) {
        val url = importUrl
        value = if (url == null) null else withContext(Dispatchers.Default) {
            QrBitmapGenerator.generate(url, qrPixels)
        }
    }

    val actionFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { actionFocus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ParanoidPalette.BgCanvas)
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ParanoidBrandLogo(showTagline = true)
            AndroidTvBadge()
        }

        Spacer(Modifier.height(26.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            when {
                !pauseConsentGranted -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(ParanoidPalette.SurfaceCard)
                            .border(1.dp, ParanoidPalette.StatusWarn.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                            .padding(28.dp),
                    ) {
                        Text(
                            text = "Tymczasowe wstrzymanie ochrony VPN / Kill Switch",
                            color = ParanoidPalette.TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Aby telefon w sieci Wi-Fi mógł przesłać konfigurację przez QR, trzeba chwilowo wyłączyć aktywny VPN / Kill Switch. Po wyjściu z tego ekranu poprzednia ochrona zostanie automatycznie przywrócona.",
                            color = ParanoidPalette.TextSecondary,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            ParanoidFocusableCard(
                                onClick = onBack,
                                modifier = Modifier.focusRequester(actionFocus),
                                containerColor = ParanoidPalette.SurfaceCardElevated,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = "Anuluj",
                                    color = ParanoidPalette.TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                                )
                            }
                            ParanoidPrimaryButton(
                                onClick = {
                                    val liveStatus = TunnelStateHolder.current.status
                                    qrSession.grantPause(liveStatus)
                                    pauseConsentGranted = true
                                    if (KillSwitchPolicy.requiresQrPauseConsent(liveStatus)) {
                                        ParanoidVpnService.pauseTemporarily(context)
                                    }
                                    server.extendWindow()
                                },
                            ) {
                                Text("Wstrzymaj na czas QR", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                importedMessage != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = ParanoidPalette.StatusConnected,
                            modifier = Modifier.size(68.dp),
                        )
                        Text(
                            text = importedMessage!!,
                            color = ParanoidPalette.TextPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Klucze zapisane w zaszyfrowanym magazynie Android Keystore.",
                            color = ParanoidPalette.TextSecondary,
                            fontSize = 15.sp,
                        )
                    }
                }

                expired -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "Sesja importu wygasła (60 s)",
                            color = ParanoidPalette.TextPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Lokalny serwer HTTP został automatycznie wyłączony ze względów bezpieczeństwa.",
                            color = ParanoidPalette.TextSecondary,
                            fontSize = 15.sp,
                        )
                        ParanoidPrimaryButton(
                            onClick = { server.extendWindow() },
                            modifier = Modifier.focusRequester(actionFocus),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Uruchom ponownie na 60 s", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                importUrl == null && probedOnce -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Brak lokalnego adresu IP (Wi-Fi / Ethernet)",
                            color = ParanoidPalette.StatusWarn,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Podłącz Leelbox do tej samej sieci lokalnej co telefon lub użyj importu z pliku USB.",
                            color = ParanoidPalette.TextSecondary,
                            fontSize = 15.sp,
                        )
                    }
                }

                importUrl != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(42.dp),
                    ) {
                        // QR panel on bright card for effortless phone scanning
                        Box(
                            modifier = Modifier
                                .size(qrSizeDp + 28.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            qrBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Kod QR importu ParanoidTV",
                                    modifier = Modifier.size(qrSizeDp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                text = "Importuj przez QR (LAN)",
                                color = ParanoidPalette.TextPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "1. Zeskanuj kod QR aparatem telefonu w tej samej sieci Wi-Fi.\n" +
                                    "2. Wybierz plik .conf (Proton / WireGuard / AmneziaWG) lub wklej link VPS.",
                                color = ParanoidPalette.TextSecondary,
                                fontSize = 16.sp,
                                lineHeight = 23.sp,
                            )

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ParanoidPalette.SurfaceCard)
                                    .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                            ) {
                                Text(
                                    text = importUrl ?: "",
                                    color = ParanoidPalette.AccentCyan,
                                    fontSize = 20.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = if (remainingSeconds <= 15) ParanoidPalette.StatusWarn else ParanoidPalette.AccentCyan,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "Pozostało: ${remainingSeconds} s",
                                        color = if (remainingSeconds <= 15) ParanoidPalette.StatusWarn else ParanoidPalette.TextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                ParanoidFocusableCard(
                                    onClick = { server.extendWindow() },
                                    modifier = Modifier.focusRequester(actionFocus),
                                    shape = RoundedCornerShape(10.dp),
                                    containerColor = ParanoidPalette.SurfaceCardElevated,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, tint = ParanoidPalette.AccentCyan, modifier = Modifier.size(18.dp))
                                        Text("Przedłuż +60 s", color = ParanoidPalette.TextPrimary, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        ParanoidFocusableCard(
            onClick = onBack,
            shape = RoundedCornerShape(10.dp),
            containerColor = Color.Transparent,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = ParanoidPalette.TextSecondary, modifier = Modifier.size(18.dp))
                Text("Wstecz", color = ParanoidPalette.TextSecondary, fontSize = 15.sp)
            }
        }
    }
}
