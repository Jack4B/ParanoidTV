package com.paranoidtv.app.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.AccessStatusChecker
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.components.ParanoidBrandLogo
import com.paranoidtv.app.ui.components.ParanoidFocusableCard
import com.paranoidtv.app.ui.components.ParanoidPrimaryButton
import com.paranoidtv.app.ui.components.TvBottomNavBar
import com.paranoidtv.app.ui.theme.ParanoidPalette
import com.paranoidtv.app.vpn.TunnelStateHolder
import com.paranoidtv.app.vpn.TunnelStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Ekran główny (Dashboard) odwzorowujący makietę ParanoidTV:
 * - Pasek górny: logo ParanoidTV + aktywny profil (przejście do ekranu Profile)
 * - Sekcja główna: wielki tytuł stanu, opis profilu i maskowania, duży przycisk POŁĄCZ / ROZŁĄCZ
 * - 4 kafelki statusu: ADRES IP, KRAJ, DOH, PING
 * - Dolny pasek nawigacji D-Pad
 */
@Composable
fun DashboardScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReleaseKillSwitch: () -> Unit,
    onMeasurePing: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val settings by SecureStorage.state.collectAsState()
    val tunnel by TunnelStateHolder.state.collectAsState()

    val connectFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { connectFocus.requestFocus() }
    }

    val activeProfile = settings.activeProfile
    val hasProfileOrVps = activeProfile != null || (settings.maskingMode.requiresVps && settings.vpsConfig != null)

    val scope = rememberCoroutineScope()
    var accessStatus by remember(settings.accessStatusUrl) { mutableStateOf<AccessStatusChecker.AccessStatus?>(null) }
    var checkingAccessStatus by remember(settings.accessStatusUrl) { mutableStateOf(false) }

    // Automatyczne sprawdzenie statusu WYŁĄCZNIE przez aktywny tunel VPN (STARTED)
    LaunchedEffect(settings.accessStatusUrl, tunnel.status) {
        val url = settings.accessStatusUrl
        if (url == null) {
            accessStatus = null
        } else if (AccessStatusChecker.shouldAutoCheck(tunnel.status)) {
            val fetched = AccessStatusChecker.check(url, timeoutMs = 2_500)
            if (fetched != null) accessStatus = fetched
        }
    }

    val heroTitle = when (tunnel.status) {
        TunnelStatus.STOPPED -> "POŁĄCZ"
        TunnelStatus.STARTING -> "ŁĄCZENIE…"
        TunnelStatus.STARTED -> "POŁĄCZONO"
        TunnelStatus.STOPPING -> "ROZŁĄCZANIE…"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "KILL SWITCH"
    }

    val heroSubtitle = when (tunnel.status) {
        TunnelStatus.STOPPED -> if (activeProfile != null) {
            "Kraj: ${activeProfile.displayLabelWithFlagIn(settings.profiles)} • Maskowanie: ${settings.maskingMode.shortLabel} • Kill Switch: ${if (settings.killSwitchEnabled) "Wł." else "Wył."}"
        } else {
            "Połącz się z bezpieczną siecią prywatną. Zaimportuj profil WireGuard (.conf) lub wpisz kod dostępu."
        }

        TunnelStatus.STARTING -> "Zestawianie szyfrowanego tunelu (${settings.maskingMode.shortLabel})…"
        TunnelStatus.STARTED -> "Tunel chroniony • ${tunnel.activeProfileName ?: activeProfile?.displayLabelWithFlagIn(settings.profiles) ?: "VPS"} • Anti-DPI: ${(tunnel.activeMode ?: settings.maskingMode).shortLabel}"
        TunnelStatus.STOPPING -> "Zamykanie bezpiecznego połączenia…"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "Ruch internetowy zablokowany — brak wycieków IP i DNS."
    }

    val ctaLabel = when (tunnel.status) {
        TunnelStatus.STOPPED -> if (hasProfileOrVps) "POŁĄCZ" else "DODAJ PROFIL"
        TunnelStatus.STARTING -> "ŁĄCZENIE…"
        TunnelStatus.STARTED -> "ROZŁĄCZ"
        TunnelStatus.STOPPING -> "ROZŁĄCZANIE…"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "POŁĄCZ PONOWNIE"
    }

    val ctaColor = when (tunnel.status) {
        TunnelStatus.STARTED -> ParanoidPalette.StatusDanger
        TunnelStatus.KILL_SWITCH_BLOCKED -> ParanoidPalette.StatusWarn
        TunnelStatus.STARTING, TunnelStatus.STOPPING -> ParanoidPalette.SurfaceCardElevated
        TunnelStatus.STOPPED -> ParanoidPalette.AccentTeal
    }

    val ctaFocusedColor = when (tunnel.status) {
        TunnelStatus.STARTED -> Color(0xFFEF6C6C)
        TunnelStatus.KILL_SWITCH_BLOCKED -> Color(0xFFFCD34D)
        TunnelStatus.STARTING, TunnelStatus.STOPPING -> ParanoidPalette.SurfaceCardFocused
        TunnelStatus.STOPPED -> ParanoidPalette.AccentTealFocused
    }

    val ctaTextColor = when (tunnel.status) {
        TunnelStatus.KILL_SWITCH_BLOCKED -> ParanoidPalette.OnAccentDark
        else -> Color.White
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ParanoidPalette.BgCanvas)
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        // ── Top Bar ──────────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ParanoidBrandLogo()

            ParanoidFocusableCard(
                onClick = { onNavigate(Routes.PROFILES) },
                shape = RoundedCornerShape(28.dp),
                focusedScale = 1.04f,
                containerColor = ParanoidPalette.SurfaceCard,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(ParanoidPalette.SurfaceCardElevated)
                            .border(1.dp, ParanoidPalette.BorderSubtle, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (activeProfile != null) {
                            Text(
                                text = activeProfile.flagEmoji,
                                fontSize = 18.sp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = ParanoidPalette.AccentCyan,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.widthIn(max = 260.dp)) {
                        Text(
                            text = activeProfile?.displayLabelIn(settings.profiles)
                                ?: settings.vpsConfig?.label
                                ?: "Brak profilu",
                            color = ParanoidPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (activeProfile != null) activeProfile.displayProvider else if (settings.vpsConfig != null) "Własny VPS" else "Profil",
                            color = ParanoidPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = ParanoidPalette.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // ── Hero Area ────────────────────────────────────────────────────────
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = heroTitle,
                color = when (tunnel.status) {
                    TunnelStatus.STARTED -> ParanoidPalette.StatusConnected
                    TunnelStatus.KILL_SWITCH_BLOCKED -> ParanoidPalette.StatusDanger
                    else -> ParanoidPalette.TextPrimary
                },
                fontSize = 52.sp,
                lineHeight = 58.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = heroSubtitle,
                color = ParanoidPalette.TextSecondary,
                fontSize = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(24.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ParanoidPrimaryButton(
                    onClick = {
                        when (tunnel.status) {
                            TunnelStatus.STOPPED -> {
                                if (hasProfileOrVps) onConnect() else onNavigate(Routes.PROFILES)
                            }

                            TunnelStatus.STARTED -> onDisconnect()
                            TunnelStatus.KILL_SWITCH_BLOCKED -> onConnect()
                            TunnelStatus.STARTING, TunnelStatus.STOPPING -> {}
                        }
                    },
                    modifier = Modifier
                        .focusRequester(connectFocus)
                        .width(276.dp)
                        .height(66.dp),
                    containerColor = ctaColor,
                    focusedColor = ctaFocusedColor,
                    contentColor = ctaTextColor,
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = ctaLabel,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    )
                }

                if (tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED) {
                    ParanoidFocusableCard(
                        onClick = onReleaseKillSwitch,
                        shape = RoundedCornerShape(14.dp),
                        containerColor = ParanoidPalette.StatusDangerContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = ParanoidPalette.StatusDanger,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Wyłącz blokadę Kill Switch",
                                color = ParanoidPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                if (!settings.accessStatusUrl.isNullOrBlank() && tunnel.status != TunnelStatus.STARTED) {
                    ParanoidFocusableCard(
                        onClick = {
                            if (checkingAccessStatus) return@ParanoidFocusableCard
                            val url = settings.accessStatusUrl ?: return@ParanoidFocusableCard
                            checkingAccessStatus = true
                            scope.launch {
                                val fetched = AccessStatusChecker.check(url, timeoutMs = 2_500)
                                if (fetched != null) accessStatus = fetched
                                checkingAccessStatus = false
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = ParanoidPalette.SurfaceCard,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (checkingAccessStatus) "Sprawdzam status…" else "Sprawdź status pakietu",
                                color = ParanoidPalette.TextSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Error, access expiry/quota, or missing native libbox.aar banner
            val blockedMsg = accessStatus?.takeIf { it.isBlockedOrExpired }?.displayReason
            val activeAccessNote = accessStatus?.activeSummaryOrNull()
            val noticeText = blockedMsg
                ?: tunnel.errorMessage
                ?: if (!BuildConfig.HAS_LIBBOX_NATIVE) {
                    "Tryb podglądu UI (brak app/libs/libbox.aar). Dodaj natywny libbox.aar, aby zestawić tunel VPN."
                } else {
                    activeAccessNote
                }
            val isDangerNotice = blockedMsg != null || tunnel.errorMessage != null
            if (noticeText != null) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isDangerNotice) ParanoidPalette.StatusDangerContainer
                            else ParanoidPalette.SurfaceCard,
                        )
                        .border(
                            1.dp,
                            if (isDangerNotice) ParanoidPalette.StatusDanger.copy(alpha = 0.5f)
                            else ParanoidPalette.BorderSubtle,
                            RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (isDangerNotice) ParanoidPalette.StatusDanger else ParanoidPalette.AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = noticeText,
                        color = ParanoidPalette.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))

        // ── 4 Metric Cards (IP, KRAJ, DOH, PING) ─────────────────────────────
        val ipValue = activeProfile?.ipv4Address()
            ?: if (tunnel.status == TunnelStatus.STARTED) "172.19.0.1" else "—"
        val countryValue = activeProfile?.displayLabelWithFlagIn(settings.profiles) ?: settings.vpsConfig?.label ?: "Brak profilu"
        val countryCaption = "${settings.maskingMode.shortLabel} • ${activeProfile?.endpointHost ?: settings.vpsConfig?.host ?: "Nie wybrano"}"

        val pingMs = tunnel.pingMs
        val (pingValue, pingCaption, pingDotColor) = when {
            tunnel.status == TunnelStatus.STARTED && pingMs != null -> when {
                pingMs < 60 -> Triple("$pingMs ms", "Bardzo dobry", ParanoidPalette.StatusGood)
                pingMs < 140 -> Triple("$pingMs ms", "Dobry", ParanoidPalette.StatusWarn)
                else -> Triple("$pingMs ms", "Wysoki", ParanoidPalette.StatusDanger)
            }

            tunnel.status == TunnelStatus.STARTED -> Triple("…", "Pomiar opóźnienia", ParanoidPalette.AccentCyan)
            tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED -> Triple("BLOK", "Kill Switch", ParanoidPalette.StatusDanger)
            else -> Triple("—", "Rozłączono", ParanoidPalette.TextMuted)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MetricCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.Wifi,
                label = "ADRES IP",
                value = ipValue,
                caption = "Twoje IP w sieci ParanoidTV",
                onClick = { onNavigate(Routes.PROFILES) },
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.Public,
                label = "KRAJ",
                value = countryValue,
                caption = countryCaption,
                onClick = { onNavigate(Routes.PROFILES) },
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.Lock,
                label = "DOH",
                value = "Włączone",
                caption = "${settings.dohProvider.displayName} • ${settings.dohProvider.host}",
                onClick = { onNavigate(Routes.SETTINGS) },
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.MonitorHeart,
                label = "PING",
                value = pingValue,
                caption = if (tunnel.status == TunnelStatus.STARTED) "$pingCaption • OK = odśwież" else pingCaption,
                statusDotColor = pingDotColor,
                onClick = {
                    if (tunnel.status == TunnelStatus.STARTED) onMeasurePing() else onNavigate(Routes.LOGS)
                },
            )
        }

        Spacer(Modifier.weight(1f))

        // ── Bottom Navigation Bar ────────────────────────────────────────────
        TvBottomNavBar(
            currentRoute = Routes.DASHBOARD,
            onNavigate = onNavigate,
        )
    }
}

@Composable
private fun MetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    caption: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusDotColor: Color? = null,
) {
    ParanoidFocusableCard(
        onClick = onClick,
        modifier = modifier.height(114.dp),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.03f,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ParanoidPalette.TextSecondary,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = value,
                    color = ParanoidPalette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = caption,
                        color = ParanoidPalette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (statusDotColor != null) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(statusDotColor),
                        )
                    }
                }
            }
        }
    }
}
