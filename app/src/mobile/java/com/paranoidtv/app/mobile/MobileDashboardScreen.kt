package com.paranoidtv.app.mobile

import android.os.SystemClock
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.components.ParanoidShieldIcon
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
    val settings by SecureStorage.state.collectAsState()
    val tunnel by TunnelStateHolder.state.collectAsState()

    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(tunnel.status, tunnel.connectedAtElapsedMs) {
        while (tunnel.status == TunnelStatus.STARTED && tunnel.connectedAtElapsedMs != null) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }

    val activeProfile = settings.activeProfile
    val hasProfileOrVps = activeProfile != null || (settings.maskingMode.requiresVps && settings.vpsConfig != null)
    val sessionDuration = if (tunnel.status == TunnelStatus.STARTED && tunnel.connectedAtElapsedMs != null) {
        MobileFormatters.formatDuration(nowElapsed - tunnel.connectedAtElapsedMs!!)
    } else {
        "00:00:00"
    }

    val statusPillColor = when (tunnel.status) {
        TunnelStatus.STARTED -> MobilePalette.Emerald
        TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.Cyan
        TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger
        TunnelStatus.STOPPED -> MobilePalette.TextSecondary
    }
    val statusPillText = when (tunnel.status) {
        TunnelStatus.STARTED -> "TUNEL AKTYWNY"
        TunnelStatus.STARTING -> "SYNCHRONIZACJA"
        TunnelStatus.STOPPING -> "ROZŁĄCZANIE"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "KILL SWITCH"
        TunnelStatus.STOPPED -> "GOTOWY"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ── Top Technical Brand Bar ──────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ParanoidShieldIcon(modifier = Modifier.size(30.dp), tint = MobilePalette.Cyan)
                Spacer(Modifier.width(10.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Paranoid",
                            color = MobilePalette.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "VPN",
                            color = MobilePalette.Cyan,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "PRIVACY • ANTI-DPI • RAM ONLY",
                        color = MobilePalette.TextMuted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.2.sp,
                    )
                }
            }

            // Live Status Chip
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(statusPillColor.copy(alpha = 0.12f))
                    .border(1.dp, statusPillColor.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusPillColor),
                )
                Text(
                    text = statusPillText,
                    color = statusPillColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                )
            }
        }

        // ── Active Profile Tactical Selector Bar ─────────────────────────────
        MobileTechCard(
            onClick = { onNavigate(Routes.PROFILES) },
            borderColor = if (hasProfileOrVps) MobilePalette.Border else MobilePalette.Amber.copy(alpha = 0.45f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MobilePalette.Cyan.copy(alpha = 0.12f))
                        .border(1.dp, MobilePalette.Cyan.copy(alpha = 0.3f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (activeProfile != null) {
                        Text(
                            text = activeProfile.flagEmoji,
                            fontSize = 22.sp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MobilePalette.Cyan,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeProfile?.displayLabelIn(settings.profiles)
                            ?: settings.vpsConfig?.label
                            ?: "Brak wybranego profilu",
                        color = MobilePalette.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = activeProfile?.let { "${it.provider} • ${it.endpointDisplay}" }
                        ?: settings.vpsConfig?.let { "${it.protocol.label} • ${it.endpointDisplay}" }
                        ?: "Dotknij, aby wpisać kod dostępu lub zaimportować .conf"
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
                    tint = MobilePalette.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // ── Hero Connection Orb + Session Timer + Protection Chips ───────────
        MobileTechCard(
            backgroundColor = MobilePalette.BgSurface,
            borderColor = when (tunnel.status) {
                TunnelStatus.STARTED -> MobilePalette.Emerald.copy(alpha = 0.35f)
                TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger.copy(alpha = 0.5f)
                else -> MobilePalette.Border
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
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

                Spacer(Modifier.height(10.dp))

                Text(
                    text = sessionDuration,
                    color = if (tunnel.status == TunnelStatus.STARTED) MobilePalette.TextPrimary else MobilePalette.TextMuted,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp,
                )

                Spacer(Modifier.height(10.dp))

                // Compact tactical protection badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    ProtectionPill(
                        label = settings.maskingMode.shortLabel.uppercase(),
                        active = true,
                        tint = MobilePalette.Cyan,
                    )
                    ProtectionPill(
                        label = "KS ${if (settings.killSwitchEnabled) "ON" else "OFF"}",
                        active = settings.killSwitchEnabled,
                        tint = MobilePalette.Emerald,
                    )
                    ProtectionPill(
                        label = if (settings.blockIpv6) "IPv6 BLOK" else "IPv6",
                        active = settings.blockIpv6,
                        tint = MobilePalette.Violet,
                    )
                    ProtectionPill(
                        label = "MTU ${settings.mtu}",
                        active = true,
                        tint = MobilePalette.TextSecondary,
                    )
                }

                if (tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MobilePalette.DangerBg)
                            .border(1.dp, MobilePalette.Danger.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onReleaseKillSwitch)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = MobilePalette.Danger, modifier = Modifier.size(18.dp))
                        Text("Wyłącz blokadę Kill Switch", color = MobilePalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (tunnel.errorMessage != null) MobilePalette.DangerBg else MobilePalette.BgSurfaceElevated)
                    .border(
                        1.dp,
                        if (tunnel.errorMessage != null) MobilePalette.Danger.copy(alpha = 0.5f) else MobilePalette.Amber.copy(alpha = 0.4f),
                        RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (tunnel.errorMessage != null) MobilePalette.Danger else MobilePalette.Amber,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = noticeText,
                    color = MobilePalette.TextPrimary,
                    fontSize = 12.sp,
                )
            }
        }

        // ── Live Telemetry & Throughput Sparkline ────────────────────────────
        MobileTechCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "TELEMETRIA RUCHU (NA ŻYWO)",
                        color = MobilePalette.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.1.sp,
                    )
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Downlink metric
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MobilePalette.BgSurfaceSoft)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = MobilePalette.Cyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = MobileFormatters.formatSpeed(tunnel.downlinkSpeedBps),
                                color = MobilePalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "Pobrano ${MobileFormatters.formatBytes(tunnel.downlinkBytes)}",
                                color = MobilePalette.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }

                    // Uplink metric
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MobilePalette.BgSurfaceSoft)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = MobilePalette.Violet, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = MobileFormatters.formatSpeed(tunnel.uplinkSpeedBps),
                                color = MobilePalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "Wysłano ${MobileFormatters.formatBytes(tunnel.uplinkBytes)}",
                                color = MobilePalette.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                MobileThroughputSparkline(
                    downHistory = tunnel.downlinkHistory,
                    upHistory = tunnel.uplinkHistory,
                    isActive = tunnel.status == TunnelStatus.STARTED,
                )
            }
        }

        // ── 2x2 Technical Hero Stats Grid ────────────────────────────────────
        val pingMs = tunnel.pingMs
        val (pingValue, pingCaption, pingDot) = when {
            tunnel.status == TunnelStatus.STARTED && pingMs != null -> when {
                pingMs < 60 -> Triple("$pingMs ms", "Bardzo dobry • dotknij", MobilePalette.Emerald)
                pingMs < 140 -> Triple("$pingMs ms", "Dobry • dotknij", MobilePalette.Amber)
                else -> Triple("$pingMs ms", "Wysoki • dotknij", MobilePalette.Danger)
            }

            tunnel.status == TunnelStatus.STARTED -> Triple("…", "Dotknij, aby zmierzyć", MobilePalette.Cyan)
            tunnel.status == TunnelStatus.KILL_SWITCH_BLOCKED -> Triple("BLOK", "Kill Switch aktywny", MobilePalette.Danger)
            else -> Triple("—", "Rozłączono", MobilePalette.TextMuted)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Speed,
                iconTint = MobilePalette.Emerald,
                label = "PING / LATENCJA",
                value = pingValue,
                caption = pingCaption,
                badgeDotColor = pingDot,
                onClick = { if (tunnel.status == TunnelStatus.STARTED) onMeasurePing() else onNavigate(Routes.LOGS) },
            )
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.VisibilityOff,
                iconTint = MobilePalette.Cyan,
                label = "ANTI-DPI",
                value = settings.maskingMode.shortLabel,
                caption = "MTU ${settings.mtu} • ${settings.maskingMode.phaseBadge}",
                badgeDotColor = MobilePalette.Cyan,
                onClick = { onNavigate(Routes.SETTINGS) },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Lock,
                iconTint = MobilePalette.Violet,
                label = "SZYFROWANY DOH",
                value = settings.dohProvider.displayName,
                caption = "${settings.dohProvider.host} • TLS SNI",
                badgeDotColor = MobilePalette.Emerald,
                onClick = { onNavigate(Routes.SETTINGS) },
            )
            MobileHeroStatTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Shield,
                iconTint = MobilePalette.Amber,
                label = "IP TUNELU",
                value = tunnel.tunIp ?: activeProfile?.ipv4Address() ?: "—",
                caption = if (settings.splitTunnelingEnabled) "Split: ${settings.excludedPackages.size} wyj." else "Pełny tunel",
                badgeDotColor = if (settings.killSwitchEnabled) MobilePalette.Emerald else MobilePalette.TextMuted,
                onClick = { onNavigate(Routes.PROFILES) },
            )
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ProtectionPill(
    label: String,
    active: Boolean,
    tint: Color,
) {
    val color = if (active) tint else MobilePalette.TextMuted
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.11f))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
        )
    }
}
