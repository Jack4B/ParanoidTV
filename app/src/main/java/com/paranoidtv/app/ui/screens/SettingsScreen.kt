package com.paranoidtv.app.ui.screens

import android.content.Intent
import android.provider.Settings as AndroidSettings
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.components.ParanoidFocusableCard
import com.paranoidtv.app.ui.components.ParanoidToggleSwitch
import com.paranoidtv.app.ui.components.TvSidebarNav
import com.paranoidtv.app.ui.theme.ParanoidPalette
import com.paranoidtv.app.update.AppUpdater
import com.paranoidtv.app.vpn.ParanoidVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MTU_PRESETS = listOf(1280, 1320, 1380, 1420)

/**
 * Ekran Ustawienia odwzorowujący makietę nr 3:
 * - Lewy pasek nawigacji ParanoidTV / ANDROID TV
 * - Prawa kolumna: Kill Switch, Tryb maskowania (Anti-DPI), Serwer DoH, Split Tunneling,
 *   Własny VPS (Faza 2 / Chaining), MTU, Blokada IPv6, Omiń LAN, Auto-start i Always-on VPN.
 */
@Composable
fun SettingsScreen(
    onNavigate: (String) -> Unit,
    onOpenSplitTunneling: () -> Unit,
    onOpenQrImport: () -> Unit,
) {
    val context = LocalContext.current
    val settings by SecureStorage.state.collectAsState()

    var showMaskingDialog by remember { mutableStateOf(false) }
    var showDohDialog by remember { mutableStateOf(false) }
    var showMtuDialog by remember { mutableStateOf(false) }
    var showVpsDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    var updateRelease by remember { mutableStateOf<AppUpdater.ReleaseInfo?>(null) }
    var updateSubtitle by remember { mutableStateOf("v${BuildConfig.VERSION_NAME} • Sprawdź ręcznie (pobiera i instaluje z pilota)") }
    var updateLabel by remember { mutableStateOf("Sprawdź") }
    var updateBusy by remember { mutableStateOf(false) }

    val firstSettingFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { firstSettingFocus.requestFocus() }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(ParanoidPalette.BgCanvas),
    ) {
        TvSidebarNav(
            currentRoute = Routes.SETTINGS,
            onNavigate = onNavigate,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 42.dp, vertical = 28.dp),
        ) {
            Text(
                text = "Ustawienia",
                color = ParanoidPalette.TextPrimary,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Dostosuj ochronę i łączność ParanoidTV",
                color = ParanoidPalette.TextSecondary,
                fontSize = 16.sp,
            )
            Spacer(Modifier.height(22.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. Kill Switch
                SettingsToggleRow(
                    modifier = Modifier.focusRequester(firstSettingFocus),
                    icon = Icons.Default.Shield,
                    title = "Kill Switch (aplikacja)",
                    subtitle = "Blokuje ruch po zerwaniu tunelu. Pełną ochronę przy ubiciu procesu daje tylko systemowe Always-on VPN z blokadą.",
                    checked = settings.killSwitchEnabled,
                    onToggle = {
                        SecureStorage.setKillSwitch(!settings.killSwitchEnabled)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )

                // 2. Anti-DPI / Masking Mode Selector
                SettingsActionRow(
                    icon = Icons.Default.VisibilityOff,
                    title = "Tryb maskowania (Anti-DPI)",
                    subtitle = settings.maskingMode.description,
                    valueLabel = settings.maskingMode.shortLabel,
                    onClick = { showMaskingDialog = true },
                )

                // 3. DoH Server
                SettingsActionRow(
                    icon = Icons.Default.Public,
                    title = "DoH server",
                    subtitle = "DNS over HTTPS – szyfruje zapytania DNS (${settings.dohProvider.host})",
                    valueLabel = settings.dohProvider.displayName,
                    onClick = { showDohDialog = true },
                )

                // 4. Split Tunneling
                val splitSummary = if (!settings.splitTunnelingEnabled) {
                    "Wyłączone"
                } else {
                    "Pominięte: ${settings.excludedPackages.size}"
                }
                SettingsActionRow(
                    icon = Icons.Default.FilterAlt,
                    title = "Split Tunneling",
                    subtitle = "Wybierz aplikacje z pominięciem tunelu VPN (np. Netflix, YouTube)",
                    valueLabel = splitSummary,
                    onClick = onOpenSplitTunneling,
                )

                // 5. Own VPS for Phase 2 (Hysteria2 / VLESS+Reality) & Phase 3 (Chaining)
                val vpsSummary = settings.vpsConfig?.let { "${it.protocol.label}" } ?: "Brak"
                SettingsActionRow(
                    icon = Icons.Default.Dns,
                    title = "Własny VPS (Reality / Hysteria2 / Chaining)",
                    subtitle = settings.vpsConfig?.endpointDisplay ?: "Dodaj link vless://, hy2:// lub ss:// przez QR",
                    valueLabel = vpsSummary,
                    onClick = { showVpsDialog = true },
                )

                // 6. MTU
                val mtuValueLabel = settings.manualMtu?.toString()
                    ?: "Auto (${settings.effectiveMtuFor()})"
                SettingsActionRow(
                    icon = Icons.Default.Tune,
                    title = "MTU tunelu",
                    subtitle = "Priorytet: ręczne MTU → MTU z pliku .conf → domyślnie 1280",
                    valueLabel = mtuValueLabel,
                    onClick = { showMtuDialog = true },
                )

                // 7. Block IPv6
                SettingsToggleRow(
                    icon = Icons.Default.Lock,
                    title = "Blokada IPv6",
                    subtitle = "Odrzuca ruch IPv6, gdy profil nie obsługuje IPv6 (brak wycieków)",
                    checked = settings.blockIpv6,
                    onToggle = {
                        SecureStorage.setBlockIpv6(!settings.blockIpv6)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )

                // 8. Bypass LAN
                SettingsToggleRow(
                    icon = Icons.Default.Lan,
                    title = "Omiń sieć lokalną (LAN)",
                    subtitle = "Pozwala na lokalny dostęp do NAS, serwera Plex i przesyłania QR",
                    checked = settings.bypassLan,
                    onToggle = {
                        SecureStorage.setBypassLan(!settings.bypassLan)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )

                // 9. Auto-connect on boot
                SettingsToggleRow(
                    icon = Icons.Default.PowerSettingsNew,
                    title = "Auto-połączenie przy starcie",
                    subtitle = "Automatycznie wznawia połączenie VPN po uruchomieniu Leelbox",
                    checked = settings.autoConnectOnBoot,
                    onToggle = {
                        SecureStorage.setAutoConnectOnBoot(!settings.autoConnectOnBoot)
                    },
                )

                // 10. System Always-on VPN Settings shortcut
                SettingsActionRow(
                    icon = Icons.Default.VpnKey,
                    title = "Systemowe Always-on VPN",
                    subtitle = "Otwórz ustawienia VPN Androida (blokada na poziomie systemu)",
                    valueLabel = "Android",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(AndroidSettings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )

                // 11. In-app APK update from GitHub Releases (100% D-Pad remote, zero telemetry)
                SettingsActionRow(
                    icon = Icons.Default.SystemUpdate,
                    title = "Aktualizacja aplikacji (v${BuildConfig.VERSION_NAME})",
                    subtitle = updateSubtitle,
                    valueLabel = updateLabel,
                    onClick = {
                        if (updateBusy) return@SettingsActionRow
                        val available = updateRelease?.takeIf { it.isNewer }
                        if (available != null) {
                            updateBusy = true
                            updateLabel = "0%"
                            updateSubtitle = "Pobieranie ${available.tag} na boxa…"
                            scope.launch {
                                val res = AppUpdater.downloadAndInstall(context, available) { pct ->
                                    scope.launch(Dispatchers.Main) {
                                        updateLabel = "$pct%"
                                        updateSubtitle = "Pobieranie ${available.tag}… $pct%"
                                    }
                                }
                                updateBusy = false
                                when (res) {
                                    AppUpdater.InstallResult.Launched -> {
                                        updateLabel = "Zainstaluj"
                                        updateSubtitle = "Uruchomiono instalator ${available.tag} — potwierdź pilotem"
                                    }

                                    AppUpdater.InstallResult.PermissionRequired -> {
                                        updateLabel = "Zainstaluj"
                                        updateSubtitle = "Włącz zgodę „Nieznane aplikacje” dla ParanoidTV i kliknij ponownie"
                                    }

                                    is AppUpdater.InstallResult.Failed -> {
                                        updateLabel = "Ponów"
                                        updateSubtitle = res.reason
                                    }
                                }
                            }
                            return@SettingsActionRow
                        }

                        updateBusy = true
                        updateLabel = "…"
                        updateSubtitle = "Sprawdzam najnowsze wydanie na GitHubie…"
                        scope.launch {
                            val latest = AppUpdater.checkLatest()
                            updateBusy = false
                            if (latest == null) {
                                updateLabel = "Ponów"
                                updateSubtitle = "Brak połączenia z GitHub (spróbuj ponownie)"
                            } else if (latest.isNewer) {
                                updateRelease = latest
                                updateLabel = "Zainstaluj"
                                updateSubtitle = "Dostępna nowa wersja ${latest.tag} — naciśnij OK, aby pobrać i zainstalować"
                            } else {
                                updateRelease = latest
                                updateLabel = "Aktualna"
                                updateSubtitle = "Masz najnowszą wersję (${latest.tag})"
                            }
                        }
                    },
                )

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // ── Anti-DPI Masking Mode Dialog ─────────────────────────────────────────
    if (showMaskingDialog) {
        MaskingModePickerDialog(
            current = settings.maskingMode,
            hasVps = settings.vpsConfig != null,
            onSelect = { mode ->
                SecureStorage.setMaskingMode(mode)
                ParanoidVpnService.reloadIfRunning(context)
                showMaskingDialog = false
            },
            onDismiss = { showMaskingDialog = false },
        )
    }

    // ── DoH Server Picker Dialog ─────────────────────────────────────────────
    if (showDohDialog) {
        DohPickerDialog(
            current = settings.dohProvider,
            onSelect = { provider ->
                SecureStorage.setDohProvider(provider)
                ParanoidVpnService.reloadIfRunning(context)
                showDohDialog = false
            },
            onDismiss = { showDohDialog = false },
        )
    }

    // ── MTU Picker Dialog ────────────────────────────────────────────────────
    if (showMtuDialog) {
        MtuPickerDialog(
            current = settings.manualMtu,
            profileMtu = settings.activeProfile?.mtu,
            onSelect = { mtu ->
                SecureStorage.setManualMtu(mtu)
                ParanoidVpnService.reloadIfRunning(context)
                showMtuDialog = false
            },
            onDismiss = { showMtuDialog = false },
        )
    }

    // ── Own VPS Dialog ───────────────────────────────────────────────────────
    if (showVpsDialog) {
        VpsDialog(
            current = settings.vpsConfig,
            onImportViaQr = {
                showVpsDialog = false
                onOpenQrImport()
            },
            onClear = {
                SecureStorage.setVpsConfig(null)
                if (settings.maskingMode.requiresVps) {
                    SecureStorage.setMaskingMode(MaskingMode.OFF)
                }
                ParanoidVpnService.reloadIfRunning(context)
                showVpsDialog = false
            },
            onDismiss = { showVpsDialog = false },
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ParanoidFocusableCard(
        onClick = onToggle,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) ParanoidPalette.AccentCyan else ParanoidPalette.TextSecondary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = ParanoidPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = ParanoidPalette.TextSecondary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(16.dp))
            ParanoidToggleSwitch(checked = checked)
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    valueLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ParanoidFocusableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ParanoidPalette.AccentCyan,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = ParanoidPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = ParanoidPalette.TextSecondary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(16.dp))
            Text(
                text = valueLabel,
                color = ParanoidPalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = ParanoidPalette.TextSecondary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun MaskingModePickerDialog(
    current: MaskingMode,
    hasVps: Boolean,
    onSelect: (MaskingMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { selectedFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(620.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ParanoidPalette.SurfaceCard)
                .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(18.dp))
                .padding(26.dp),
        ) {
            Text(
                text = "Tryb maskowania (Anti-DPI)",
                color = ParanoidPalette.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Wybierz metodę ukrywania ruchu VPN przed systemami DPI",
                color = ParanoidPalette.TextSecondary,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.height(360.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(MaskingMode.entries) { _, mode ->
                    val isSelected = mode == current
                    ParanoidFocusableCard(
                        onClick = { onSelect(mode) },
                        selected = isSelected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier),
                        containerColor = ParanoidPalette.BgCanvas,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = mode.title,
                                        color = ParanoidPalette.TextPrimary,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ParanoidPalette.SurfaceCardElevated)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = mode.phaseBadge,
                                            color = ParanoidPalette.AccentCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (mode.requiresVps && !hasVps) {
                                        Text(
                                            text = "• wymaga VPS",
                                            color = ParanoidPalette.StatusWarn,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = mode.description,
                                    color = ParanoidPalette.TextSecondary,
                                    fontSize = 13.sp,
                                )
                            }
                            if (isSelected) {
                                Spacer(Modifier.width(12.dp))
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Wybrany",
                                    tint = ParanoidPalette.AccentCyan,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DohPickerDialog(
    current: DohProvider,
    onSelect: (DohProvider) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { selectedFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ParanoidPalette.SurfaceCard)
                .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Serwer DNS over HTTPS (DoH)", color = ParanoidPalette.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Bootstrap po bezpośrednim IP — zero pętli i wycieków DNS.", color = ParanoidPalette.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))

            DohProvider.entries.forEach { provider ->
                val isSelected = provider == current
                ParanoidFocusableCard(
                    onClick = { onSelect(provider) },
                    selected = isSelected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier),
                    containerColor = ParanoidPalette.BgCanvas,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${provider.displayName} (${provider.host})", color = ParanoidPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(provider.description, color = ParanoidPalette.TextSecondary, fontSize = 13.sp)
                        }
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = ParanoidPalette.AccentCyan, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MtuPickerDialog(
    current: Int?,
    profileMtu: Int?,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { selectedFocus.requestFocus() }
    }

    val options: List<Int?> = listOf(null) + MTU_PRESETS

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ParanoidPalette.SurfaceCard)
                .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Rozmiar MTU tunelu", color = ParanoidPalette.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            options.forEach { preset ->
                val isSelected = preset == current
                ParanoidFocusableCard(
                    onClick = { onSelect(preset) },
                    selected = isSelected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier),
                    containerColor = ParanoidPalette.BgCanvas,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val hint = when (preset) {
                            null -> if (profileMtu != null) {
                                "Auto (z profilu .conf: $profileMtu)"
                            } else {
                                "Auto (z profilu .conf lub 1280)"
                            }
                            1280 -> "1280 (ręcznie — stabilne pod Anti-DPI)"
                            1380 -> "1380 (ręcznie — zbalansowane WireGuard)"
                            1420 -> "1420 (ręcznie — domyślne WireGuard)"
                            else -> "$preset"
                        }
                        Text(hint, color = ParanoidPalette.TextPrimary, fontSize = 15.sp)
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = ParanoidPalette.AccentCyan, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VpsDialog(
    current: com.paranoidtv.app.model.VpsConfig?,
    onImportViaQr: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(500.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ParanoidPalette.SurfaceCard)
                .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Własny VPS (Anti-DPI / Chaining)", color = ParanoidPalette.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                text = current?.let {
                    "Aktywny VPS: ${it.label}\nProtokół: ${it.protocol.label} • ${it.endpointDisplay}"
                } ?: "Nie skonfigurowano własnego VPS. Wyślij link vless://, hy2:// lub ss:// przez lokalny serwer QR.",
                color = ParanoidPalette.TextSecondary,
                fontSize = 14.sp,
            )
            ParanoidFocusableCard(
                onClick = onImportViaQr,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(firstFocus),
                containerColor = ParanoidPalette.SurfaceCardElevated,
            ) {
                Text(
                    text = "Prześlij link VPS przez QR (60 s)",
                    color = ParanoidPalette.AccentCyan,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                )
            }
            if (current != null) {
                ParanoidFocusableCard(
                    onClick = onClear,
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = ParanoidPalette.StatusDangerContainer,
                ) {
                    Text(
                        text = "Usuń konfigurację VPS",
                        color = ParanoidPalette.StatusDanger,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                }
            }
            ParanoidFocusableCard(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                containerColor = ParanoidPalette.BgCanvas,
            ) {
                Text(
                    text = "Zamknij",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                )
            }
        }
    }
}
