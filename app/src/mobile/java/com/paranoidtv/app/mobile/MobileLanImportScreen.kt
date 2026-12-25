package com.paranoidtv.app.mobile

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paranoidtv.app.transfer.ConfigImporter
import com.paranoidtv.app.transfer.LanImportServer
import com.paranoidtv.app.transfer.QrBitmapGenerator
import com.paranoidtv.app.vpn.KillSwitchPolicy
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.QrPauseStore
import com.paranoidtv.app.vpn.TunnelStateHolder
import com.paranoidtv.app.vpn.TunnelStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun MobileLanImportScreen(
    onBack: () -> Unit,
    onImported: (message: String) -> Unit,
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var importedMessage by remember { mutableStateOf<String?>(null) }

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
    LaunchedEffect(expired) {
        while (true) {
            importUrl = if (expired) null else server.importUrl()
            delay(400)
        }
    }

    LaunchedEffect(importedMessage) {
        val msg = importedMessage ?: return@LaunchedEffect
        delay(1100)
        onImported(msg)
    }

    val qrSizeDp = 220.dp
    val qrPixels = with(LocalDensity.current) { qrSizeDp.roundToPx() }
    val qrBitmap by produceState<Bitmap?>(initialValue = null, importUrl, qrPixels) {
        val url = importUrl
        value = if (url == null) null else withContext(Dispatchers.Default) {
            QrBitmapGenerator.generate(url, qrPixels)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wstecz", tint = MobilePalette.TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Column {
                Text("Import QR (LAN 60 s)", color = MobilePalette.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Prześlij plik .conf z komputera w tej samej sieci Wi-Fi", color = MobilePalette.TextMuted, fontSize = 11.sp)
            }
        }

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
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MobilePalette.BgSurface)
                            .border(1.dp, MobilePalette.AmberBorder, RoundedCornerShape(16.dp))
                            .padding(20.dp),
                    ) {
                        Text(
                            text = "Tymczasowe wstrzymanie VPN / Kill Switch",
                            color = MobilePalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Import QR wymaga połączenia po lokalnym Wi-Fi. Wyłączenie ochrony będzie tymczasowe — po wyjściu z tego ekranu VPN / Kill Switch zostanie automatycznie przywrócony.",
                            color = MobilePalette.TextSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onBack,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MobilePalette.BgSurfaceElevated,
                                    contentColor = MobilePalette.TextPrimary,
                                ),
                            ) {
                                Text("Anuluj", fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = {
                                    val liveStatus = TunnelStateHolder.current.status
                                    qrSession.grantPause(liveStatus)
                                    pauseConsentGranted = true
                                    if (KillSwitchPolicy.requiresQrPauseConsent(liveStatus)) {
                                        ParanoidVpnService.pauseTemporarily(context)
                                    }
                                    server.extendWindow()
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MobilePalette.Amber,
                                    contentColor = MobilePalette.IvoryCtaText,
                                ),
                            ) {
                                Text("Wstrzymaj", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                importedMessage != null -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MobilePalette.Emerald, modifier = Modifier.size(64.dp))
                        Text(importedMessage!!, color = MobilePalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }

                expired -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Sesja wygasła (60 s)", color = MobilePalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = { server.extendWindow() },
                            colors = ButtonDefaults.buttonColors(containerColor = MobilePalette.Cyan, contentColor = MobilePalette.BgOled),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Uruchom ponownie na 60 s", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                importUrl != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(qrSizeDp + 24.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            qrBitmap?.let { bmp ->
                                Image(bitmap = bmp.asImageBitmap(), contentDescription = "Kod QR", modifier = Modifier.size(qrSizeDp))
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MobilePalette.BgSurface)
                                .border(1.dp, MobilePalette.Border, RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = importUrl ?: "",
                                color = MobilePalette.Cyan,
                                fontSize = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = MobilePalette.Cyan, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Pozostało: ${remainingSeconds} s",
                                color = MobilePalette.TextPrimary,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }

                        Button(
                            onClick = { server.extendWindow() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MobilePalette.BgSurfaceElevated,
                                contentColor = MobilePalette.Cyan,
                            ),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Przedłuż +60 s")
                        }
                    }
                }

                else -> {
                    Text(
                        text = "Połącz telefon z siecią Wi-Fi lub użyj opcji Plik .conf / Schowek.",
                        color = MobilePalette.TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
