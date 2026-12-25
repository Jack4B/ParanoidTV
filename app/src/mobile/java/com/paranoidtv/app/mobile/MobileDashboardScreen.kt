package com.paranoidtv.app.mobile

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.AccessStatusChecker
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.components.ParanoidShieldIcon
import com.paranoidtv.app.vpn.BatteryOptimizationHelper
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.TunnelDiagnostics
import com.paranoidtv.app.vpn.TunnelStateHolder
import com.paranoidtv.app.vpn.TunnelStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MobileDashboardScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReleaseKillSwitch: () -> Unit,
    onMeasurePing: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val settings by SecureStorage.state.collectAsState()
    val tunnel by TunnelStateHolder.state.collectAsState()

    var batteryUnrestricted by remember {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryUnrestricted = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(tunnel.status, tunnel.connectedAtElapsedMs) {
        while (tunnel.status == TunnelStatus.STARTED && tunnel.connectedAtElapsedMs != null) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }

    var showDiagDialog by remember { mutableStateOf(false) }
    var diagRunning by remember { mutableStateOf(false) }
    var diagReport by remember { mutableStateOf<TunnelDiagnostics.Report?>(null) }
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

    fun launchDiagnostics() {
        showDiagDialog = true
        diagRunning = true
        diagReport = null
        scope.launch {
            diagReport = TunnelDiagnostics.run(context, settings, tunnel)
            diagRunning = false
        }
    }

    val activeProfile = settings.activeProfile
    val hasProfileOrVps = activeProfile != null || (settings.maskingMode.requiresVps && settings.vpsConfig != null)
    val isConnected = tunnel.status == TunnelStatus.STARTED
    val isBusy = tunnel.status == TunnelStatus.STARTING || tunnel.status == TunnelStatus.STOPPING
    val sessionDuration = if (isConnected && tunnel.connectedAtElapsedMs != null) {
        MobileFormatters.formatDuration(nowElapsed - tunnel.connectedAtElapsedMs!!)
    } else {
        null
    }

    val sniLabel = settings.vpsConfig?.sni
        ?.removePrefix("www.")
        ?.substringBefore('.')
        ?.let { raw ->
            when (raw.lowercase()) {
                "youtube" -> "YouTube"
                "microsoft" -> "Microsoft"
                "cloudflare" -> "Cloudflare"
                "google" -> "Google"
                "apple" -> "Apple"
                else -> raw.replaceFirstChar { it.uppercase() }
            }
        }
        ?: "Reality"

    // 3-węzłowa / 2-węzłowa wizualna trasa dopasowana do aktywnego trybu
    val (routeNodes, routeEdges) = remember(settings.maskingMode, activeProfile?.id, settings.profiles, settings.vpsConfig?.sni) {
        val exitTitle = activeProfile?.displayLabelIn(settings.profiles) ?: "Wyjście"
        val exitSub = activeProfile?.displayProvider?.substringBefore(' ') ?: "VPN"
        when (settings.maskingMode) {
            MaskingMode.CHAINING -> Pair(
                listOf(
                    RouteHopNode("Telefon", "uTLS", active = true),
                    RouteHopNode("Oracle VPS", sniLabel, active = true),
                    RouteHopNode(exitTitle, exitSub, active = true),
                ),
                listOf("TLS1.3", "WG"),
            )

            MaskingMode.VLESS_REALITY -> Pair(
                listOf(
                    RouteHopNode("Telefon", "uTLS", active = true),
                    RouteHopNode("Oracle VPS", sniLabel, active = true),
                    RouteHopNode("Internet", "Bezpośrednio", active = true),
                ),
                listOf("TLS 1.3", "HTTPS"),
            )

            MaskingMode.HYSTERIA2, MaskingMode.SHADOWSOCKS -> Pair(
                listOf(
                    RouteHopNode("Telefon", "Klient", active = true),
                    RouteHopNode("Własny VPS", settings.maskingMode.shortLabel, active = true),
                    RouteHopNode("Internet", "Wyjście", active = true),
                ),
                listOf("Szyfr", "HTTPS"),
            )

            MaskingMode.AMNEZIA_WG -> Pair(
                listOf(
                    RouteHopNode("Telefon", "AWG", active = true),
                    RouteHopNode(exitTitle, exitSub, active = true),
                    RouteHopNode("Internet", "Wyjście", active = true),
                ),
                listOf("Junk UDP", "HTTPS"),
            )

            MaskingMode.OFF -> Pair(
                listOf(
                    RouteHopNode("Telefon", "WG", active = true),
                    RouteHopNode(exitTitle, exitSub, active = true),
                    RouteHopNode("Internet", "Wyjście", active = true),
                ),
                listOf("WireGuard", "HTTPS"),
            )
        }
    }

    MobileObsidianBackdrop(isConnected = isConnected) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── 1. Top Header (Logo + Kompaktowa kapsuła LED z czasem) ───────
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ParanoidShieldIcon(
                        modifier = Modifier.size(22.dp),
                        tint = if (isConnected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = "ParanoidVPN",
                        color = MobilePalette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                val pillBg = when (tunnel.status) {
                    TunnelStatus.STARTED -> MobilePalette.EmeraldBg
                    TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.AmberBg
                    TunnelStatus.KILL_SWITCH_BLOCKED, TunnelStatus.STOPPED -> MobilePalette.DangerBg
                }
                val pillBorder = when (tunnel.status) {
                    TunnelStatus.STARTED -> MobilePalette.EmeraldBorder
                    TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.AmberBorder
                    TunnelStatus.KILL_SWITCH_BLOCKED, TunnelStatus.STOPPED -> MobilePalette.DangerBorder
                }
                val pillDot = when (tunnel.status) {
                    TunnelStatus.STARTED -> MobilePalette.EmeraldSoft
                    TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.Amber
                    TunnelStatus.KILL_SWITCH_BLOCKED, TunnelStatus.STOPPED -> MobilePalette.Danger
                }
                val pillText = when (tunnel.status) {
                    TunnelStatus.STARTED -> sessionDuration ?: "ON"
                    TunnelStatus.STARTING -> "SYNC"
                    TunnelStatus.STOPPING -> "STOP"
                    TunnelStatus.KILL_SWITCH_BLOCKED -> "KS BLOK"
                    TunnelStatus.STOPPED -> "OFF"
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(15.dp))
                        .background(pillBg)
                        .border(1.dp, pillBorder, RoundedCornerShape(15.dp))
                        .clickable { launchDiagnostics() }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    SignalDot(color = pillDot, size = 7.dp)
                    Text(
                        text = pillText,
                        color = if (isConnected) MobilePalette.TextPrimary else MobilePalette.DangerSoft,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            // ── 2. Conditional Xiaomi / Background Battery Alert ─────────────
            if (!batteryUnrestricted) {
                val isXiaomi = BatteryOptimizationHelper.isXiaomiOrHyperOs()
                MobileTechCard(
                    onClick = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) },
                    cornerRadius = 14.dp,
                    backgroundColor = MobilePalette.AmberBg,
                    borderColor = MobilePalette.AmberBorder,
                    topHighlight = false,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SignalDot(color = MobilePalette.Amber, size = 7.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isXiaomi) "Ograniczenie baterii (Xiaomi)" else "Ograniczenie baterii w tle",
                                color = MobilePalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Wyłącz, by dostawać wiadomości Push przy wygaszonym ekranie",
                                color = MobilePalette.AmberSoft,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(MobilePalette.Amber)
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "Napraw",
                                color = MobilePalette.IvoryCtaText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // ── 2b. Access Expiry / Quota / Block Alert Banner ───────────────
            val blockedAccess = accessStatus?.takeIf { it.isBlockedOrExpired }
            if (blockedAccess != null) {
                MobileTechCard(
                    cornerRadius = 14.dp,
                    backgroundColor = MobilePalette.DangerBg,
                    borderColor = MobilePalette.DangerBorder,
                    topHighlight = false,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SignalDot(color = MobilePalette.Danger, size = 7.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = blockedAccess.alertTitle,
                                color = MobilePalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = blockedAccess.displayReason,
                                color = MobilePalette.DangerSoft,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }

            // ── 3. HERO CONNECTION CONSOLE (Flag + Route Trace + Tactile Button) ─
            MobileTechCard(
                cornerRadius = 22.dp,
                backgroundColor = MobilePalette.BgSurface,
                borderColor = when (tunnel.status) {
                    TunnelStatus.STARTED -> MobilePalette.EmeraldBorder
                    TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.DangerBorder
                    else -> MobilePalette.Border
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Console Header: Flag + Country + Ping
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MobilePalette.BgSurfaceSoft)
                                .border(1.dp, MobilePalette.Border, RoundedCornerShape(10.dp))
                                .clickable { onNavigate(Routes.PROFILES) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = activeProfile?.flagEmoji ?: "🌐",
                                fontSize = 21.sp,
                            )
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onNavigate(Routes.PROFILES) },
                        ) {
                            Text(
                                text = activeProfile?.displayLabelIn(settings.profiles)
                                    ?: settings.vpsConfig?.label
                                    ?: "Brak profilu",
                                color = MobilePalette.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subline = when {
                                activeProfile != null && settings.maskingMode == MaskingMode.CHAINING ->
                                    "${activeProfile.provider} • $sniLabel TLS 1.3"
                                activeProfile != null ->
                                    "${activeProfile.provider} • ${settings.maskingMode.shortLabel}"
                                settings.vpsConfig != null ->
                                    "${settings.vpsConfig!!.protocol.label} • $sniLabel"
                                else -> "Dodaj profil w zakładce Profile"
                            }
                            Text(
                                text = subline,
                                color = MobilePalette.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Live Ping readout (tap to refresh)
                        val pingMs = tunnel.pingMs
                        val pingDot = when {
                            isConnected && pingMs != null && pingMs < 80 -> MobilePalette.EmeraldSoft
                            isConnected && pingMs != null && pingMs < 150 -> MobilePalette.Amber
                            isConnected && pingMs != null -> MobilePalette.Danger
                            isConnected -> MobilePalette.Amber
                            else -> MobilePalette.Danger
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MobilePalette.BgSurfaceSoft)
                                .border(1.dp, MobilePalette.Border, RoundedCornerShape(10.dp))
                                .clickable { if (isConnected) onMeasurePing() else launchDiagnostics() }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SignalDot(color = pingDot, size = 6.dp)
                            Text(
                                text = if (isConnected) (pingMs?.let { "$it ms" } ?: "…") else "—",
                                color = if (isConnected) MobilePalette.TextPrimary else MobilePalette.TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }

                    // Live 3-Node Visual Route Trace
                    MobileRouteTraceBar(
                        nodes = routeNodes,
                        edgeLabels = routeEdges,
                        isConnected = isConnected,
                        isConnecting = isBusy,
                    )

                    // Tactile Full-Width Primary Power Button
                    val btnBg = when {
                        isConnected -> Color(0xFF161C27)
                        isBusy -> MobilePalette.BgSurfaceElevated
                        tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.DangerBg
                        else -> MobilePalette.IvoryCta
                    }
                    val btnBorder = when {
                        isConnected -> MobilePalette.EmeraldBorder
                        isBusy -> MobilePalette.AmberBorder
                        tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.DangerBorder
                        else -> MobilePalette.IvoryCta
                    }
                    val btnContentColor = when {
                        isConnected -> MobilePalette.TextPrimary
                        isBusy -> MobilePalette.Amber
                        tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.DangerSoft
                        else -> MobilePalette.IvoryCtaText
                    }
                    val btnIconTint = when {
                        isConnected -> MobilePalette.EmeraldSoft
                        isBusy -> MobilePalette.Amber
                        tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger
                        else -> MobilePalette.IvoryCtaText
                    }
                    val btnLabel = when (tunnel.status) {
                        TunnelStatus.STARTED -> "ROZŁĄCZ"
                        TunnelStatus.STARTING -> "ŁĄCZENIE…"
                        TunnelStatus.STOPPING -> "ZAMYKANIE…"
                        TunnelStatus.KILL_SWITCH_BLOCKED -> "POŁĄCZ PONOWNIE"
                        TunnelStatus.STOPPED -> if (hasProfileOrVps) "POŁĄCZ" else "DODAJ PROFIL"
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .clickable(enabled = !isBusy) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                when (tunnel.status) {
                                    TunnelStatus.STOPPED -> if (hasProfileOrVps) onConnect() else onNavigate(Routes.PROFILES)
                                    TunnelStatus.STARTED -> onDisconnect()
                                    TunnelStatus.KILL_SWITCH_BLOCKED -> onConnect()
                                    TunnelStatus.STARTING, TunnelStatus.STOPPING -> {}
                                }
                            },
                        shape = RoundedCornerShape(15.dp),
                        color = btnBg,
                        border = BorderStroke(1.dp, btnBorder),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MobilePalette.Amber,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    tint = btnIconTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = btnLabel,
                                color = btnContentColor,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                            )
                        }
                    }

                    if (tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MobilePalette.DangerBg)
                                .border(1.dp, MobilePalette.DangerBorder, RoundedCornerShape(10.dp))
                                .clickable(onClick = onReleaseKillSwitch)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SignalDot(color = MobilePalette.Danger, size = 6.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Wyłącz blokadę Kill Switch",
                                color = MobilePalette.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // ── 4. 1-TAP COUNTRY SWITCHER (LOKALIZACJA WYJŚCIOWA) ────────────
            if (settings.profiles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "LOKALIZACJA WYJŚCIOWA",
                            color = MobilePalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                        )
                        Text(
                            text = "Wszystkie (${settings.profiles.size}) ›",
                            color = MobilePalette.TextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { onNavigate(Routes.PROFILES) },
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        settings.profiles.forEach { profile ->
                            val selected = profile.id == activeProfile?.id
                            MobileTechCard(
                                onClick = {
                                    if (!selected) {
                                        SecureStorage.selectProfile(profile.id)
                                        ParanoidVpnService.reloadIfRunning(context)
                                    }
                                },
                                cornerRadius = 13.dp,
                                backgroundColor = if (selected) MobilePalette.BgSurfaceElevated else MobilePalette.BgSurface,
                                borderColor = if (selected) MobilePalette.EmeraldBorder else MobilePalette.Border,
                                topHighlight = selected,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(text = profile.flagEmoji, fontSize = 17.sp)
                                    Text(
                                        text = profile.displayLabelIn(settings.profiles),
                                        color = if (selected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 190.dp),
                                    )
                                    SignalDot(
                                        color = when {
                                            selected && isConnected -> MobilePalette.EmeraldSoft
                                            selected -> MobilePalette.TextPrimary
                                            else -> Color(0xFF2E3848)
                                        },
                                        size = 6.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── 5. 4-COLUMN LED PROTECTION MATRIX (Zielone / Czerwone kropki) ─
            MobileTechCard(cornerRadius = 16.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LedMatrixCell(
                        modifier = Modifier.weight(1f),
                        label = "Kill Switch",
                        ok = settings.killSwitchEnabled,
                        onClick = { onNavigate(Routes.SETTINGS) },
                    )
                    MatrixDivider()
                    LedMatrixCell(
                        modifier = Modifier.weight(1f),
                        label = "DoH ${settings.dohProvider.host.take(7)}",
                        ok = true,
                        onClick = { onNavigate(Routes.SETTINGS) },
                    )
                    MatrixDivider()
                    LedMatrixCell(
                        modifier = Modifier.weight(1f),
                        label = "Blok IPv6",
                        ok = settings.blockIpv6,
                        onClick = { onNavigate(Routes.SETTINGS) },
                    )
                    MatrixDivider()
                    LedMatrixCell(
                        modifier = Modifier.weight(1f),
                        label = "Push / Tło",
                        ok = batteryUnrestricted,
                        onClick = {
                            if (!batteryUnrestricted) {
                                BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context)
                            } else {
                                onNavigate(Routes.SETTINGS)
                            }
                        },
                    )
                }
            }

            // Error / Stub Core Notice
            val noticeText = tunnel.errorMessage ?: if (!BuildConfig.HAS_LIBBOX_NATIVE) {
                "Kompilacja bez natywnego libbox.aar (tryb podglądu UI)."
            } else {
                null
            }
            if (noticeText != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (tunnel.errorMessage != null) MobilePalette.DangerBg else MobilePalette.BgSurface)
                        .border(
                            1.dp,
                            if (tunnel.errorMessage != null) MobilePalette.DangerBorder else MobilePalette.Border,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = if (tunnel.errorMessage != null) MobilePalette.Danger else MobilePalette.Amber,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(text = noticeText, color = MobilePalette.TextPrimary, fontSize = 12.sp)
                }
            }

            // ── 6. TRANSFER DECK + 1-TAP BUILT-IN DIAGNOSTICS TEST ───────────
            MobileTechCard(cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "TRANSFER SESJI",
                                color = MobilePalette.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.9.sp,
                            )
                            Text(
                                text = "Σ ${MobileFormatters.formatBytes(tunnel.downlinkBytes + tunnel.uplinkBytes)}",
                                color = MobilePalette.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            accessStatus?.activeSummaryOrNull()?.let { summary ->
                                Text(
                                    text = summary,
                                    color = MobilePalette.TextMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            if (!settings.accessStatusUrl.isNullOrBlank() && !isConnected) {
                                Text(
                                    text = if (checkingAccessStatus) "Sprawdzam status pakietu…" else "Sprawdź status pakietu (poza tunelem) ›",
                                    color = MobilePalette.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.clickable(enabled = !checkingAccessStatus) {
                                        val url = settings.accessStatusUrl ?: return@clickable
                                        checkingAccessStatus = true
                                        scope.launch {
                                            val fetched = AccessStatusChecker.check(url, timeoutMs = 2_500)
                                            if (fetched != null) accessStatus = fetched
                                            checkingAccessStatus = false
                                        }
                                    },
                                )
                            }
                        }

                        // 1-klikowy wbudowany Test poprawności działania
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MobilePalette.BgSurfaceElevated)
                                .border(1.dp, MobilePalette.BorderBright, RoundedCornerShape(10.dp))
                                .clickable { launchDiagnostics() }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = MobilePalette.EmeraldSoft,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Test działania",
                                color = MobilePalette.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "↓ ${MobileFormatters.formatSpeed(tunnel.downlinkSpeedBps)}",
                            color = MobilePalette.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = "↑ ${MobileFormatters.formatSpeed(tunnel.uplinkSpeedBps)}",
                            color = MobilePalette.TextSecondary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    MobileThroughputSparkline(
                        downHistory = tunnel.downlinkHistory,
                        upHistory = tunnel.uplinkHistory,
                        isActive = isConnected,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }

    // ── Built-In 6-Point Self-Test Diagnostics Dialog ────────────────────────
    if (showDiagDialog) {
        AlertDialog(
            onDismissRequest = { if (!diagRunning) showDiagDialog = false },
            containerColor = MobilePalette.BgSurfaceElevated,
            titleContentColor = MobilePalette.TextPrimary,
            textContentColor = MobilePalette.TextSecondary,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val titleDot = when {
                        diagRunning -> MobilePalette.Amber
                        diagReport?.allPassed == true -> MobilePalette.EmeraldSoft
                        diagReport?.hasFailures == true -> MobilePalette.Danger
                        else -> MobilePalette.Amber
                    }
                    SignalDot(color = titleDot, size = 9.dp)
                    Text(
                        text = "Test poprawności VPN",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                }
            },
            text = {
                if (diagRunning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MobilePalette.EmeraldSoft,
                        )
                        Text(
                            text = "Sprawdzam IP wyjściowe, ping, maskowanie Anti-DPI, blokadę IPv6 i pracę w tle…",
                            fontSize = 13.sp,
                            color = MobilePalette.TextSecondary,
                        )
                    }
                } else {
                    val rep = diagReport
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rep?.items?.forEach { item ->
                            val dotColor = when (item.status) {
                                TunnelDiagnostics.CheckStatus.PASS -> MobilePalette.EmeraldSoft
                                TunnelDiagnostics.CheckStatus.WARN -> MobilePalette.Amber
                                TunnelDiagnostics.CheckStatus.FAIL -> MobilePalette.Danger
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MobilePalette.BgSurfaceSoft)
                                    .border(1.dp, MobilePalette.Border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                SignalDot(
                                    color = dotColor,
                                    size = 7.dp,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = MobilePalette.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = item.detail,
                                        color = MobilePalette.TextSecondary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !diagRunning,
                    onClick = { launchDiagnostics() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MobilePalette.IvoryCta,
                        contentColor = MobilePalette.IvoryCtaText,
                    ),
                ) {
                    Text("Powtórz test", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(enabled = !diagRunning, onClick = { showDiagDialog = false }) {
                    Text("Zamknij", color = MobilePalette.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun LedMatrixCell(
    label: String,
    ok: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        SignalDot(
            color = if (ok) MobilePalette.EmeraldSoft else MobilePalette.Danger,
            size = 8.dp,
        )
        Text(
            text = label,
            color = if (ok) MobilePalette.TextPrimary else MobilePalette.DangerSoft,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MatrixDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(MobilePalette.Border),
    )
}
