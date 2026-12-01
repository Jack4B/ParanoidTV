package com.paranoidtv.app.mobile

import android.content.Intent
import android.provider.Settings as AndroidSettings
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.vpn.ParanoidVpnService

private val MOBILE_MTU_PRESETS = listOf(1280, 1320, 1380, 1420)

@Composable
fun MobileSettingsScreen(
    onOpenSplitTunneling: () -> Unit,
) {
    val context = LocalContext.current
    val settings by SecureStorage.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(
                text = "Ustawienia",
                color = MobilePalette.TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Ochrona Anti-DPI, DNS over HTTPS i routing Android 15",
                color = MobilePalette.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        // ── Section 1: Anti-DPI Masking Modes (2x3 Interactive Grid) ─────────
        SectionLabel("MASKOWANIE RUCHU (ANTI-DPI)")

        MobileTechCard {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val rows = MaskingMode.entries.chunked(2)
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { mode ->
                            val selected = mode == settings.maskingMode
                            val missingVps = mode.requiresVps && settings.vpsConfig == null
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(13.dp))
                                    .clickable {
                                        SecureStorage.setMaskingMode(mode)
                                        ParanoidVpnService.reloadIfRunning(context)
                                    },
                                shape = RoundedCornerShape(13.dp),
                                color = if (selected) MobilePalette.Cyan.copy(alpha = 0.14f) else MobilePalette.BgSurfaceSoft,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MobilePalette.Cyan else MobilePalette.Border,
                                ),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = mode.shortLabel,
                                            color = if (selected) MobilePalette.Cyan else MobilePalette.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (missingVps) "VPS" else mode.phaseBadge,
                                            color = if (missingVps) MobilePalette.Amber else MobilePalette.TextMuted,
                                            fontSize = 9.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = mode.description,
                                        color = MobilePalette.TextSecondary,
                                        fontSize = 10.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 13.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── Section 2: Network Protection ────────────────────────────────────
        SectionLabel("OCHRONA SIECI I PRYWATNOŚĆ")

        MobileTechCard {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                MobileToggleItem(
                    icon = Icons.Rounded.Shield,
                    tint = MobilePalette.Emerald,
                    title = "Twardy Kill Switch",
                    subtitle = "Blokujący interfejs TUN bez wycieków przy zerwaniu VPN",
                    checked = settings.killSwitchEnabled,
                    onCheckedChange = {
                        SecureStorage.setKillSwitch(it)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )
                HorizontalHairline()
                MobileToggleItem(
                    icon = Icons.Rounded.Lock,
                    tint = MobilePalette.Violet,
                    title = "Blokada IPv6",
                    subtitle = "Odrzuca ruch IPv6 przy profilach IPv4 (zero wycieków)",
                    checked = settings.blockIpv6,
                    onCheckedChange = {
                        SecureStorage.setBlockIpv6(it)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )
                HorizontalHairline()
                MobileActionItem(
                    icon = Icons.Rounded.VpnKey,
                    tint = MobilePalette.Amber,
                    title = "Systemowe Always-on VPN",
                    subtitle = "Otwórz ustawienia Androida (blokada na poziomie systemu)",
                    valueText = "Android",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(AndroidSettings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
            }
        }

        // ── Section 3: Encrypted DNS (DoH) ───────────────────────────────────
        SectionLabel("SZYFROWANY DNS (DOH + TLS SNI)")

        MobileTechCard {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DohProvider.entries.forEach { provider ->
                        val selected = provider == settings.dohProvider
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    SecureStorage.setDohProvider(provider)
                                    ParanoidVpnService.reloadIfRunning(context)
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MobilePalette.Violet.copy(alpha = 0.16f) else MobilePalette.BgSurfaceSoft,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MobilePalette.Violet else MobilePalette.Border,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = provider.displayName,
                                    color = if (selected) MobilePalette.Violet else MobilePalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = provider.host,
                                    color = MobilePalette.TextMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "SNI: ${settings.dohProvider.tlsServerName} • ${settings.dohProvider.description}",
                    color = MobilePalette.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        // ── Section 4: MTU & Routing ─────────────────────────────────────────
        SectionLabel("ROUTING, MTU I SPLIT TUNNELING")

        MobileTechCard {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Rozmiar MTU tunelu (zalecane 1280 pod DPI i 5G)",
                    color = MobilePalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MOBILE_MTU_PRESETS.forEach { mtu ->
                        val selected = mtu == settings.mtu
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) MobilePalette.Cyan.copy(alpha = 0.16f) else MobilePalette.BgSurfaceSoft)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MobilePalette.Cyan else MobilePalette.Border,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    SecureStorage.setMtu(mtu)
                                    ParanoidVpnService.reloadIfRunning(context)
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$mtu",
                                color = if (selected) MobilePalette.Cyan else MobilePalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }

        MobileTechCard {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                MobileActionItem(
                    icon = Icons.Rounded.FilterAlt,
                    tint = MobilePalette.Cyan,
                    title = "Split Tunneling",
                    subtitle = "Wyklucz aplikacje (np. bankowość, mObywatel, Netflix)",
                    valueText = if (settings.splitTunnelingEnabled) "${settings.excludedPackages.size} wyj." else "Wył.",
                    onClick = onOpenSplitTunneling,
                )
                HorizontalHairline()
                MobileToggleItem(
                    icon = Icons.Rounded.Lan,
                    tint = MobilePalette.Teal,
                    title = "Omiń sieć lokalną (LAN)",
                    subtitle = "Dostęp do routera, NAS, drukarki i telewizora w Wi-Fi",
                    checked = settings.bypassLan,
                    onCheckedChange = {
                        SecureStorage.setBypassLan(it)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )
                HorizontalHairline()
                MobileToggleItem(
                    icon = Icons.Rounded.PowerSettingsNew,
                    tint = MobilePalette.Amber,
                    title = "Auto-połączenie przy starcie",
                    subtitle = "Wznawia tunel po ponownym uruchomieniu telefonu",
                    checked = settings.autoConnectOnBoot,
                    onCheckedChange = { SecureStorage.setAutoConnectOnBoot(it) },
                )
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = MobilePalette.TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 1.2.sp,
    )
}

@Composable
private fun HorizontalHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(1.dp)
            .background(MobilePalette.Border.copy(alpha = 0.7f)),
    )
}

@Composable
private fun MobileToggleItem(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MobilePalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MobilePalette.TextSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MobilePalette.BgOled,
                checkedTrackColor = MobilePalette.Cyan,
                uncheckedThumbColor = MobilePalette.TextSecondary,
                uncheckedTrackColor = MobilePalette.BgSurfaceSoft,
                uncheckedBorderColor = MobilePalette.BorderBright,
            ),
        )
    }
}

@Composable
private fun MobileActionItem(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    valueText: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MobilePalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MobilePalette.TextSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text(valueText, color = MobilePalette.Cyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MobilePalette.TextMuted, modifier = Modifier.size(20.dp))
    }
}
