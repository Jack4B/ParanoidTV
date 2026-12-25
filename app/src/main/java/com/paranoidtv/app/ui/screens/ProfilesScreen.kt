package com.paranoidtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.AutoConfigBundle
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.components.AndroidTvBadge
import com.paranoidtv.app.ui.components.ParanoidBrandLogo
import com.paranoidtv.app.ui.components.ParanoidFocusableCard
import com.paranoidtv.app.ui.theme.ParanoidPalette
import com.paranoidtv.app.vpn.ParanoidVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ekran Profile odwzorowujący makietę nr 1:
 * - Nagłówek: ParanoidTV ("PRIVACY. CONTROL. FREEDOM.") + Android TV
 * - Lewa kolumna: lista zaszyfrowanych profili WireGuard (Proton / własny serwer)
 * - Prawa kolumna: "Dodaj nowy profil" → Importuj przez QR (60 s) / Importuj z pliku (.conf)
 * - Dolny pasek podpowiedzi pilota (Wstecz / Wybierz / Ustawienia)
 */
@Composable
fun ProfilesScreen(
    onBack: () -> Unit,
    onImportQr: () -> Unit,
    onImportFile: () -> Unit,
    onOpenSettings: () -> Unit,
    importBanner: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by SecureStorage.state.collectAsState()
    var actionTarget by remember { mutableStateOf<WireGuardProfile?>(null) }
    var showAutoConfigDialog by remember { mutableStateOf(false) }
    var localImportBanner by remember { mutableStateOf<String?>(null) }
    val effectiveBanner = localImportBanner ?: importBanner

    val firstProfileFocus = remember { FocusRequester() }
    val qrButtonFocus = remember { FocusRequester() }

    LaunchedEffect(settings.profiles.isEmpty()) {
        delay(120)
        if (settings.profiles.isNotEmpty()) {
            runCatching { firstProfileFocus.requestFocus() }
        } else {
            runCatching { qrButtonFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ParanoidPalette.BgCanvas)
            .padding(horizontal = 42.dp, vertical = 22.dp),
    ) {
        // ── Top Bar ──────────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ParanoidBrandLogo(showTagline = true)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (!effectiveBanner.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ParanoidPalette.SurfaceCard)
                            .border(1.dp, ParanoidPalette.AccentCyan.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = effectiveBanner,
                            color = ParanoidPalette.AccentCyan,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                AndroidTvBadge()
            }
        }

        Spacer(Modifier.height(18.dp))

        // ── Main Two-Column Content ──────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            // Left Column: PROFILE list
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Text(
                    text = "PROFILE",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 13.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(14.dp))

                if (settings.profiles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ParanoidPalette.SurfaceCard)
                            .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(14.dp))
                            .padding(24.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Brak zapisanych profili",
                                color = ParanoidPalette.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Zaimportuj plik .conf z Proton VPN lub własnego serwera WireGuard za pomocą kodu QR albo pamięci USB.",
                                color = ParanoidPalette.TextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(settings.profiles, key = { _, p -> p.id }) { idx, profile ->
                            val isSelected = profile.id == settings.activeProfile?.id
                            ParanoidFocusableCard(
                                onClick = { actionTarget = profile },
                                selected = isSelected,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (idx == 0) Modifier.focusRequester(firstProfileFocus) else Modifier),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(
                                                (if (isSelected) ParanoidPalette.AccentCyan else ParanoidPalette.TextSecondary).copy(alpha = 0.14f),
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = profile.flagEmoji,
                                            fontSize = 26.sp,
                                        )
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = profile.displayLabelIn(settings.profiles),
                                            color = ParanoidPalette.TextPrimary,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${profile.provider} • ${profile.endpointHost}",
                                            color = ParanoidPalette.TextSecondary,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Aktywny",
                                            tint = ParanoidPalette.AccentCyan,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = ParanoidPalette.TextSecondary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = ParanoidPalette.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Użyj pilota, aby wybrać lub usunąć profil",
                        color = ParanoidPalette.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }

            // Center vertical divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(ParanoidPalette.BorderSubtle),
            )

            // Right Column: Dodaj nowy profil
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Top,
            ) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Dodaj nowy profil",
                    color = ParanoidPalette.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Zaimportuj plik .conf (Proton / WireGuard / AmneziaWG) lub link VPS.",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(16.dp))

                ImportOptionCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(qrButtonFocus),
                    icon = Icons.Default.AutoFixHigh,
                    title = "Auto-konfiguracja (Kod)",
                    subtitle = "Wpisz kod dostępu — pobierze profile i VPS",
                    onClick = { showAutoConfigDialog = true },
                )
                Spacer(Modifier.height(10.dp))
                ImportOptionCard(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Default.QrCode2,
                    title = "Importuj przez QR",
                    subtitle = "Skanuj kod QR z telefonu (serwer LAN 60 s)",
                    onClick = onImportQr,
                )
                Spacer(Modifier.height(10.dp))
                ImportOptionCard(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Default.Description,
                    title = "Importuj z pliku",
                    subtitle = "Wybierz plik .conf z pamięci TV lub USB",
                    onClick = onImportFile,
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // ── Bottom D-Pad Action Bar ──────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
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
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = ParanoidPalette.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Wstecz", color = ParanoidPalette.TextSecondary, fontSize = 15.sp)
                }
            }

            ParanoidFocusableCard(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(10.dp),
                containerColor = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Ustawienia", color = ParanoidPalette.TextSecondary, fontSize = 15.sp)
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = ParanoidPalette.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }

    // ── Auto-Config by Access Code Dialog (TV D-Pad) ─────────────────────────
    if (showAutoConfigDialog) {
        var accessCode by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var errorText by remember { mutableStateOf<String?>(null) }
        val fetchFocus = remember { FocusRequester() }

        Dialog(onDismissRequest = { if (!busy) showAutoConfigDialog = false }) {
            Column(
                modifier = Modifier
                    .width(480.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ParanoidPalette.SurfaceCard)
                    .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(18.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Auto-konfiguracja (Kod)", color = ParanoidPalette.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Wpisz kod dostępu. Aplikacja pobierze zaszyfrowane profile i konfigurację VPS.",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 14.sp,
                )
                OutlinedTextField(
                    value = accessCode,
                    onValueChange = {
                        accessCode = it
                        errorText = null
                    },
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Wpisz kod dostępu", fontFamily = FontFamily.Monospace) },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = ParanoidPalette.TextPrimary,
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ParanoidPalette.AccentCyan,
                        unfocusedBorderColor = ParanoidPalette.BorderSubtle,
                        focusedContainerColor = ParanoidPalette.BgCanvas,
                        unfocusedContainerColor = ParanoidPalette.BgCanvas,
                    ),
                )
                if (errorText != null) {
                    Text(errorText!!, color = ParanoidPalette.StatusDanger, fontSize = 13.sp)
                }
                if (busy) {
                    Text("Pobieranie i odszyfrowywanie AES-256…", color = ParanoidPalette.AccentCyan, fontSize = 13.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ParanoidFocusableCard(
                        onClick = {
                            if (busy || accessCode.isBlank()) return@ParanoidFocusableCard
                            busy = true
                            errorText = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    AutoConfigBundle.fetchByAccessCode(
                                        codeOrLink = accessCode,
                                        serverBaseUrlOverride = BuildConfig.AUTOCONFIG_BASE_URL.takeIf { it.isNotBlank() },
                                    )
                                }
                                busy = false
                                res.fold(
                                    onSuccess = { msg ->
                                        localImportBanner = "✓ $msg"
                                        showAutoConfigDialog = false
                                        ParanoidVpnService.reloadIfRunning(context)
                                    },
                                    onFailure = { err ->
                                        errorText = err.message ?: "Błąd pobierania konfiguracji."
                                    },
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(fetchFocus),
                        containerColor = ParanoidPalette.SurfaceCardElevated,
                    ) {
                        Text(
                            text = if (busy) "Pobieranie…" else "Pobierz",
                            color = ParanoidPalette.AccentCyan,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        )
                    }
                    ParanoidFocusableCard(
                        onClick = { if (!busy) showAutoConfigDialog = false },
                        modifier = Modifier.weight(1f),
                        containerColor = ParanoidPalette.BgCanvas,
                    ) {
                        Text(
                            text = "Anuluj",
                            color = ParanoidPalette.TextSecondary,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        }
    }

    // ── Profile Actions Dialog (Select / Delete) ─────────────────────────────
    actionTarget?.let { profile ->
        val isActive = profile.id == settings.activeProfile?.id
        val firstBtnFocus = remember(profile.id) { FocusRequester() }
        LaunchedEffect(profile.id) {
            delay(80)
            runCatching { firstBtnFocus.requestFocus() }
        }
        Dialog(onDismissRequest = { actionTarget = null }) {
            Column(
                modifier = Modifier
                    .width(440.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ParanoidPalette.SurfaceCard)
                    .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(18.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = profile.displayLabelWithFlagIn(settings.profiles),
                    color = ParanoidPalette.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${profile.provider} • ${profile.endpointDisplay}",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(6.dp))

                if (!isActive) {
                    ParanoidFocusableCard(
                        onClick = {
                            SecureStorage.selectProfile(profile.id)
                            ParanoidVpnService.reloadIfRunning(context)
                            actionTarget = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(firstBtnFocus),
                        containerColor = ParanoidPalette.SurfaceCardElevated,
                    ) {
                        Text(
                            text = "Ustaw jako aktywny profil",
                            color = ParanoidPalette.AccentCyan,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        )
                    }
                }

                ParanoidFocusableCard(
                    onClick = {
                        SecureStorage.deleteProfile(profile.id)
                        if (isActive) {
                            if (SecureStorage.current.activeProfile == null && !SecureStorage.current.maskingMode.requiresVps) {
                                ParanoidVpnService.stop(context)
                            } else {
                                ParanoidVpnService.reloadIfRunning(context)
                            }
                        }
                        actionTarget = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isActive) Modifier.focusRequester(firstBtnFocus) else Modifier),
                    containerColor = ParanoidPalette.StatusDangerContainer,
                ) {
                    Text(
                        text = "Usuń profil",
                        color = ParanoidPalette.StatusDanger,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                }

                ParanoidFocusableCard(
                    onClick = { actionTarget = null },
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = ParanoidPalette.BgCanvas,
                ) {
                    Text(
                        text = "Anuluj",
                        color = ParanoidPalette.TextSecondary,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ParanoidFocusableCard(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ParanoidPalette.BgCanvas)
                    .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ParanoidPalette.AccentCyan,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = ParanoidPalette.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
