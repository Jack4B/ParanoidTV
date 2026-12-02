package com.paranoidtv.app.mobile

import android.os.SystemClock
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.components.ParanoidShieldIcon
import com.paranoidtv.app.vpn.BatteryOptimizationHelper
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.TunnelStateHolder
import com.paranoidtv.app.vpn.TunnelStatus
import kotlinx.coroutines.delay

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

    val activeProfile = settings.activeProfile
    val hasProfileOrVps = activeProfile != null || (settings.maskingMode.requiresVps && settings.vpsConfig != null)
    val isConnected = tunnel.status == TunnelStatus.STARTED
    val sessionDuration = if (isConnected && tunnel.connectedAtElapsedMs != null) {
        MobileFormatters.formatDuration(nowElapsed - tunnel.connectedAtElapsedMs!!)
    } else {
        null
    }

    val topDotColor = when (tunnel.status) {
        TunnelStatus.STARTED -> MobilePalette.Emerald
        TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.Amber
        TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger
        TunnelStatus.STOPPED -> MobilePalette.Danger
    }
    val topStatusShort = when (tunnel.status) {
        TunnelStatus.STARTED -> sessionDuration ?: "ON"
        TunnelStatus.STARTING -> "SYNC"
        TunnelStatus.STOPPING -> "STOP"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "KS BLOK"
        TunnelStatus.STOPPED -> "OFF"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── Minimal Technical Header ─────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ParanoidShieldIcon(modifier = Modifier.size(22.dp), tint = MobilePalette.TextPrimary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "ParanoidVPN",
                    color = MobilePalette.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp,
                )
            }

            // Kompaktowy wskaźnik LED + czas sesji (zamiast wielkiego napisu)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MobilePalette.BgSurface)
                    .border(1.dp, MobilePalette.Border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                SignalDot(color = topDotColor, size = 7.dp)
                Text(
                    text = topStatusShort,
                    color = if (isConnected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        // ── Xiaomi / Background Push Optimization Alert (only when restricted) ─
        if (!batteryUnrestricted) {
            val isXiaomi = BatteryOptimizationHelper.isXiaomiOrHyperOs()
            MobileTechCard(
                onClick = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) },
                borderColor = MobilePalette.Amber.copy(alpha = 0.45f),
                backgroundColor = MobilePalette.BgSurface,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SignalDot(color = MobilePalette.Amber, size = 7.dp)
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        imageVector = Icons.Rounded.BatteryAlert,
                        contentDescription = null,
                        tint = MobilePalette.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isXiaomi) "Ograniczenie w tle (Xiaomi HyperOS)" else "Ograniczenie baterii w tle",
                            color = MobilePalette.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Może blokować wiadomości Push przy wygaszonym ekranie",
                            color = MobilePalette.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Napraw",
                        color = MobilePalette.Amber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        // ── Active Country Card + 1-Tap Quick Country Switcher ───────────────
        MobileTechCard(
            onClick = { onNavigate(Routes.PROFILES) },
            borderColor = if (hasProfileOrVps) MobilePalette.Border else MobilePalette.Danger.copy(alpha = 0.45f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MobilePalette.BgSurfaceElevated)
                            .border(1.dp, MobilePalette.Border, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (activeProfile != null) {
                            Text(text = activeProfile.flagEmoji, fontSize = 20.sp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = null,
                                tint = MobilePalette.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeProfile?.displayLabelIn(settings.profiles)
                                ?: settings.vpsConfig?.label
                                ?: "Brak profilu",
                            color = MobilePalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = activeProfile?.let { "${it.provider} • ${settings.maskingMode.shortLabel}" }
                            ?: settings.vpsConfig?.let { "${it.protocol.label} • ${it.endpointDisplay}" }
                            ?: "Dotknij, aby wpisać kod dostępu"
                        Text(
                            text = meta,
                            color = MobilePalette.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MobilePalette.TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }

                // 1-tap szybki przełącznik krajów bezpośrednio z pulpitu (gdy jest ≥ 2 profile)
                if (settings.profiles.size >= 2) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        settings.profiles.forEach { profile ->
                            val selected = profile.id == activeProfile?.id
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) MobilePalette.BgSurfaceElevated else MobilePalette.BgOled)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) MobilePalette.BorderBright else MobilePalette.Border,
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .clickable {
                                        if (!selected) {
                                            SecureStorage.selectProfile(profile.id)
                                            ParanoidVpnService.reloadIfRunning(context)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SignalDot(
                                    color = if (selected && isConnected) {
                                        MobilePalette.Emerald
                                    } else if (selected) {
                                        MobilePalette.TextPrimary
                                    } else {
                                        MobilePalette.BorderBright
                                    },
                                    size = 5.dp,
                                )
                                Text(text = profile.flagEmoji, fontSize = 13.sp)
                                Text(
                                    text = profile.displayLabelIn(settings.profiles),
                                    color = if (selected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Precision Power Control + LED Status Matrix ──────────────────────
        MobileTechCard(
            borderColor = when (tunnel.status) {
                TunnelStatus.STARTED -> MobilePalette.Emerald.copy(alpha = 0.35f)
                TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger.copy(alpha = 0.5f)
                else -> MobilePalette.Border
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MobileHeroConnectionOrb(
                    status = tunnel.status,
                    hasProfileOrVps = hasProfileOrVps,
                    onClick = {
                        when (tunnel.status) {
                            TunnelStatus.STOPPED -> if (hasProfileOrVps) onConnect() else onNavigate(Routes.PROFILES)
                            TunnelStatus.STARTED -> onDisconnect()
                            TunnelStatus.KILL_SWITCH_BLOCKED -> onConnect()
                            TunnelStatus.STARTING, TunnelStatus.STOPPING -> {}
                        }
                    },
                )

                Spacer(Modifier.height(14.dp))

                // Czytelny pasek kontrolek LED (zielona = aktywne / OK, czerwona = wyłączone / uwaga)
                val antiDpiOn = settings.maskingMode != MaskingMode.OFF
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    StatusLedChip(
                        label = settings.maskingMode.shortLabel,
                        ok = antiDpiOn,
                        onClick = { onNavigate(Routes.SETTINGS) },
                    )
                    StatusLedChip(
                        label = "KS",
                        ok = settings.killSwitchEnabled,
                        onClick = { onNavigate(Routes.SETTINGS) },
                    )
                    StatusLedChip(
                        label = "DoH",
                        ok = true,
                        onClick = { onNavigate(Routes.SETTINGS) },
                    )
                    StatusLedChip(
                        label = "IPv6",
                        ok = settings.blockIpv6,
                        onClick = { onNavigate(Routes.SETTINGS) },
                    )
                    StatusLedChip(
                        label = "Push",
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

                if (tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MobilePalette.DangerBg)
                            .border(1.dp, MobilePalette.Danger.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .clickable(onClick = onReleaseKillSwitch)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SignalDot(color = MobilePalette.Danger, size = 7.dp)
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

        // Error or stub core notice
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
                        if (tunnel.errorMessage != null) MobilePalette.Danger.copy(alpha = 0.5f) else MobilePalette.Border,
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
                Text(
                    text = noticeText,
                    color = MobilePalette.TextPrimary,
                    fontSize = 12.sp,
                )
            }
        }

        // ── Compact Monochrome Traffic Telemetry ─────────────────────────────
        MobileTechCard {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SignalDot(
                            color = if (isConnected) MobilePalette.Emerald else MobilePalette.TextMuted,
                            size = 6.dp,
                        )
                        Text(
                            text = "RUCH SIECIOWY",
                            color = MobilePalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.9.sp,
                        )
                    }
                    Text(
                        text = "Σ ${MobileFormatters.formatBytes(tunnel.downlinkBytes + tunnel.uplinkBytes)}",
                        color = MobilePalette.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MobilePalette.BgSurfaceSoft)
                            .border(1.dp, MobilePalette.Border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = MobilePalette.TextPrimary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = MobileFormatters.formatSpeed(tunnel.downlinkSpeedBps),
                                color = MobilePalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = MobileFormatters.formatBytes(tunnel.downlinkBytes),
                                color = MobilePalette.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MobilePalette.BgSurfaceSoft)
                            .border(1.dp, MobilePalette.Border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = MobilePalette.TextSecondary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = MobileFormatters.formatSpeed(tunnel.uplinkSpeedBps),
                                color = MobilePalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = MobileFormatters.formatBytes(tunnel.uplinkBytes),
                                color = MobilePalette.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                MobileThroughputSparkline(
                    downHistory = tunnel.downlinkHistory,
                    upHistory = tunnel.uplinkHistory,
                    isActive = isConnected,
                )
            }
        }

        // ── 2x2 Technical Telemetry Grid (Monochrome + LED Dots) ─────────────
        val pingMs = tunnel.pingMs
        val (pingValue, pingCaption, pingDot) = when {
            isConnected && pingMs != null -> when {
                pingMs < 60 -> Triple("$pingMs ms", "Dotknij, aby odświeżyć", MobilePalette.Emerald)
                pingMs < 140 -> Triple("$pingMs ms", "Średni • dotknij", MobilePalette.Amber)
                else -> Triple("$pingMs ms", "Wysoki • dotknij", MobilePalette.Danger)
            }

            isConnected -> Triple("…", "Pomiar opóźnienia", MobilePalette.Amber)
            tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED -> Triple("BLOK", "Kill Switch", MobilePalette.Danger)
            else -> Triple("—", "Rozłączono", MobilePalette.Danger)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Speed,
                label = "PING",
                value = pingValue,
                caption = pingCaption,
                badgeDotColor = pingDot,
                onClick = { if (isConnected) onMeasurePing() else onNavigate(Routes.LOGS) },
            )
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.VisibilityOff,
                label = "ANTI-DPI",
                value = settings.maskingMode.shortLabel,
                caption = "MTU ${settings.mtu}",
                badgeDotColor = if (settings.maskingMode != MaskingMode.OFF) MobilePalette.Emerald else MobilePalette.Danger,
                onClick = { onNavigate(Routes.SETTINGS) },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Lock,
                label = "DNS DOH",
                value = settings.dohProvider.displayName,
                caption = settings.dohProvider.host,
                badgeDotColor = MobilePalette.Emerald,
                onClick = { onNavigate(Routes.SETTINGS) },
            )
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Shield,
                label = "INTERFEJS",
                value = tunnel.tunIp ?: activeProfile?.ipv4Address() ?: "—",
                caption = if (settings.splitTunnelingEnabled) "Split: ${settings.excludedPackages.size}" else "Pełny tunel",
                badgeDotColor = if (isConnected) MobilePalette.Emerald else MobilePalette.Danger,
                onClick = { onNavigate(Routes.PROFILES) },
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun StatusLedChip(
    label: String,
    ok: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(MobilePalette.BgOled)
            .border(1.dp, MobilePalette.Border, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        SignalDot(
            color = if (ok) MobilePalette.Emerald else MobilePalette.Danger,
            size = 6.dp,
        )
        Text(
            text = label,
            color = if (ok) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
        )
    }
}
