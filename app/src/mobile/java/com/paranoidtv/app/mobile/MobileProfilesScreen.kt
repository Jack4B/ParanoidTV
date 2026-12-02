package com.paranoidtv.app.mobile

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.AutoConfigBundle
import com.paranoidtv.app.vpn.ParanoidVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MobileProfilesScreen(
    onPickConfigFile: () -> Unit,
    onImportRawText: (raw: String, suggestedName: String?) -> Unit,
    onOpenQrImport: () -> Unit,
    importBanner: String?,
    onClearImportBanner: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by SecureStorage.state.collectAsState()
    var showPasteDialog by remember { mutableStateOf(false) }
    var showAutoConfigDialog by remember { mutableStateOf(false) }
    var localStatusBanner by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<WireGuardProfile?>(null) }
    val activeBanner = localStatusBanner ?: importBanner

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(
            text = "Profile & Klucze",
            color = MobilePalette.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Szyfrowany magazyn Android Keystore • AES-256",
            color = MobilePalette.TextMuted,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
        )

        if (!activeBanner.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            val isErr = activeBanner.startsWith("✗")
            val bannerColor = if (isErr) MobilePalette.Danger else MobilePalette.Emerald
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bannerColor.copy(alpha = 0.12f))
                    .border(1.dp, bannerColor.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .clickable {
                        localStatusBanner = null
                        onClearImportBanner()
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(activeBanner, color = MobilePalette.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("OK", color = bannerColor, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── One-Tap Auto-Config by Access Code (e.g. MARIAN) ─────────────────
        MobileTechCard(
            onClick = { showAutoConfigDialog = true },
            borderColor = MobilePalette.Cyan.copy(alpha = 0.6f),
            backgroundColor = MobilePalette.BgSurfaceElevated,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MobilePalette.Cyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = MobilePalette.Cyan, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-konfiguracja (Kod dostępu)",
                        color = MobilePalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Wpisz hasło (np. MARIAN), aby pobrać profile Proton + VLESS",
                        color = MobilePalette.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MobilePalette.Cyan, modifier = Modifier.size(22.dp))
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── Quick Import Action Row (File / Clipboard / Paste / QR LAN) ──────
        Text(
            text = "SZYBKI IMPORT (.CONF / VPS URI)",
            color = MobilePalette.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.1.sp,
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuickImportTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Description,
                tint = MobilePalette.Cyan,
                label = "Plik .conf",
                onClick = onPickConfigFile,
            )
            QuickImportTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.ContentPaste,
                tint = MobilePalette.Emerald,
                label = "Schowek",
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                    if (clipText.isNotEmpty()) {
                        onImportRawText(clipText, null)
                    } else {
                        showPasteDialog = true
                    }
                },
            )
            QuickImportTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.EditNote,
                tint = MobilePalette.Violet,
                label = "Wklej",
                onClick = { showPasteDialog = true },
            )
            QuickImportTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.QrCode2,
                tint = MobilePalette.Amber,
                label = "QR LAN",
                onClick = onOpenQrImport,
            )
        }

        Spacer(Modifier.height(18.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = "PROFILE WIREGUARD / AMNEZIAWG (${settings.profiles.size})",
                    color = MobilePalette.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.1.sp,
                )
                Spacer(Modifier.height(4.dp))
            }

            if (settings.profiles.isEmpty()) {
                item {
                    MobileTechCard {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Brak zapisanych profili", color = MobilePalette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Wybierz plik .conf z Proton VPN / AmneziaWG z pamięci telefonu albo wklej jego treść jednym kliknięciem ze schowka.",
                                color = MobilePalette.TextSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            } else {
                items(settings.profiles, key = { it.id }) { profile ->
                    val isSelected = profile.id == settings.activeProfile?.id
                    MobileTechCard(
                        onClick = {
                            if (!isSelected) {
                                SecureStorage.selectProfile(profile.id)
                                ParanoidVpnService.reloadIfRunning(context)
                            }
                        },
                        borderColor = if (isSelected) MobilePalette.Cyan.copy(alpha = 0.65f) else MobilePalette.Border,
                        backgroundColor = if (isSelected) MobilePalette.BgSurfaceElevated else MobilePalette.BgSurface,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        (if (isSelected) MobilePalette.Cyan else MobilePalette.TextSecondary).copy(alpha = 0.13f),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (profile.provider.contains("Proton", ignoreCase = true)) {
                                        Icons.Rounded.Public
                                    } else {
                                        Icons.Rounded.Dns
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) MobilePalette.Cyan else MobilePalette.TextSecondary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = profile.name,
                                        color = MobilePalette.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (profile.hasNativeAmneziaParams) {
                                        ProtocolMiniTag("AWG", MobilePalette.Cyan)
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Aktywny",
                                            tint = MobilePalette.Emerald,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${profile.provider} • ${profile.country}",
                                    color = MobilePalette.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${profile.endpointDisplay}  |  ${profile.ipv4Address()}",
                                    color = MobilePalette.TextMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { deleteCandidate = profile }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Usuń profil",
                                    tint = MobilePalette.TextMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            // ── Own VPS Section ──────────────────────────────────────────────
            item {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "WŁASNY VPS (REALITY / HYSTERIA2 / CHAINING)",
                    color = MobilePalette.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.1.sp,
                )
                Spacer(Modifier.height(6.dp))
                val vps = settings.vpsConfig
                MobileTechCard(
                    onClick = { showPasteDialog = true },
                    borderColor = if (vps != null) MobilePalette.Violet.copy(alpha = 0.5f) else MobilePalette.Border,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MobilePalette.Violet.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, tint = MobilePalette.Violet, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vps?.label ?: "Dodaj własny serwer VPS",
                                color = MobilePalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = vps?.let { "${it.protocol.label} • ${it.endpointDisplay}" }
                                    ?: "Wklej URI vless://, hy2:// lub ss://",
                                color = MobilePalette.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (vps != null) {
                            IconButton(
                                onClick = {
                                    SecureStorage.setVpsConfig(null)
                                    if (settings.maskingMode.requiresVps) {
                                        SecureStorage.setMaskingMode(MaskingMode.OFF)
                                    }
                                    ParanoidVpnService.reloadIfRunning(context)
                                },
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń VPS", tint = MobilePalette.Danger, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // ── Auto-Config by Access Code Dialog (e.g. MARIAN) ──────────────────────
    if (showAutoConfigDialog) {
        val defaultServer = BuildConfig.AUTOCONFIG_BASE_URL
        var accessCode by remember { mutableStateOf("") }
        var customServer by remember { mutableStateOf(defaultServer) }
        var showServerField by remember { mutableStateOf(defaultServer.isBlank()) }
        var busy by remember { mutableStateOf(false) }
        var dialogError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!busy) showAutoConfigDialog = false },
            containerColor = MobilePalette.BgSurfaceElevated,
            titleContentColor = MobilePalette.TextPrimary,
            textContentColor = MobilePalette.TextSecondary,
            title = { Text("Auto-konfiguracja", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Wpisz kod dostępu otrzymany od administratora (np. MARIAN). Aplikacja pobierze zaszyfrowane profile Proton i VPS.",
                        fontSize = 13.sp,
                    )
                    OutlinedTextField(
                        value = accessCode,
                        onValueChange = {
                            accessCode = it
                            dialogError = null
                        },
                        enabled = !busy,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Kod dostępu (hasło)") },
                        placeholder = { Text("np. MARIAN", fontFamily = FontFamily.Monospace) },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MobilePalette.TextPrimary,
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MobilePalette.Cyan,
                            unfocusedBorderColor = MobilePalette.BorderBright,
                            focusedContainerColor = MobilePalette.BgOled,
                            unfocusedContainerColor = MobilePalette.BgOled,
                        ),
                    )
                    if (showServerField) {
                        OutlinedTextField(
                            value = customServer,
                            onValueChange = { customServer = it },
                            enabled = !busy,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Adres serwera (opcjonalnie)") },
                            placeholder = { Text("http://IP:8443", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                color = MobilePalette.TextPrimary,
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MobilePalette.Cyan,
                                unfocusedBorderColor = MobilePalette.BorderBright,
                                focusedContainerColor = MobilePalette.BgOled,
                                unfocusedContainerColor = MobilePalette.BgOled,
                            ),
                        )
                    } else {
                        Text(
                            text = "Zmień adres serwera…",
                            color = MobilePalette.TextMuted,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { showServerField = true },
                        )
                    }
                    if (dialogError != null) {
                        Text(dialogError!!, color = MobilePalette.Danger, fontSize = 12.sp)
                    }
                    if (busy) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MobilePalette.Cyan)
                            Text("Pobieranie i odszyfrowywanie AES-256…", fontSize = 12.sp, color = MobilePalette.Cyan)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy && accessCode.isNotBlank(),
                    onClick = {
                        busy = true
                        dialogError = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                AutoConfigBundle.fetchByAccessCode(
                                    codeOrLink = accessCode,
                                    serverBaseUrlOverride = customServer.takeIf { it.isNotBlank() },
                                )
                            }
                            busy = false
                            res.fold(
                                onSuccess = { msg ->
                                    localStatusBanner = "✓ $msg"
                                    showAutoConfigDialog = false
                                    ParanoidVpnService.reloadIfRunning(context)
                                },
                                onFailure = { err ->
                                    dialogError = err.message ?: "Nie udało się pobrać konfiguracji."
                                },
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MobilePalette.Cyan,
                        contentColor = MobilePalette.BgOled,
                    ),
                ) {
                    Text("Pobierz", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showAutoConfigDialog = false }) {
                    Text("Anuluj", color = MobilePalette.TextSecondary)
                }
            },
        )
    }

    // ── Manual Paste Dialog (.conf or VPS URI) ───────────────────────────────
    if (showPasteDialog) {
        var textInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = MobilePalette.BgSurfaceElevated,
            titleContentColor = MobilePalette.TextPrimary,
            textContentColor = MobilePalette.TextSecondary,
            title = { Text("Wklej konfigurację", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Wklej treść pliku WireGuard (.conf) lub link VPS (vless://, hy2://, ss://).",
                        fontSize = 13.sp,
                    )
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        placeholder = { Text("[Interface]\nPrivateKey = ...\n\n[Peer]\n...", fontSize = 12.sp, fontFamily = FontFamily.Monospace) },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = MobilePalette.TextPrimary,
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MobilePalette.Cyan,
                            unfocusedBorderColor = MobilePalette.BorderBright,
                            focusedContainerColor = MobilePalette.BgOled,
                            unfocusedContainerColor = MobilePalette.BgOled,
                        ),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (textInput.isNotBlank()) {
                            onImportRawText(textInput, null)
                            showPasteDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MobilePalette.Cyan,
                        contentColor = MobilePalette.BgOled,
                    ),
                ) {
                    Text("Importuj", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("Anuluj", color = MobilePalette.TextSecondary)
                }
            },
        )
    }

    // ── Delete Confirmation Dialog ───────────────────────────────────────────
    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = MobilePalette.BgSurfaceElevated,
            titleContentColor = MobilePalette.TextPrimary,
            textContentColor = MobilePalette.TextSecondary,
            title = { Text("Usunąć profil?", fontWeight = FontWeight.Bold) },
            text = { Text("Profil „${target.name}” oraz jego klucze zostaną trwale usunięte z Android Keystore.") },
            confirmButton = {
                Button(
                    onClick = {
                        val wasActive = target.id == settings.activeProfile?.id
                        SecureStorage.deleteProfile(target.id)
                        if (wasActive) {
                            if (SecureStorage.current.activeProfile == null && !SecureStorage.current.maskingMode.requiresVps) {
                                ParanoidVpnService.stop(context)
                            } else {
                                ParanoidVpnService.reloadIfRunning(context)
                            }
                        }
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MobilePalette.Danger, contentColor = Color.White),
                ) {
                    Text("Usuń", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Anuluj", color = MobilePalette.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun QuickImportTile(
    icon: ImageVector,
    tint: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MobilePalette.BgSurface,
        border = BorderStroke(1.dp, MobilePalette.Border),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            }
            Text(
                text = label,
                color = MobilePalette.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProtocolMiniTag(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(tint.copy(alpha = 0.15f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            color = tint,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}
