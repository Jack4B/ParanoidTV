package com.paranoidtv.app.mobile

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.vpn.BatteryOptimizationHelper
import com.paranoidtv.app.vpn.ParanoidVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val MOBILE_MTU_PRESETS = listOf(1280, 1320, 1380, 1420)

@Composable
fun MobileSettingsScreen(
    onOpenSplitTunneling: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by SecureStorage.state.collectAsState()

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

    val isXiaomi = remember { BatteryOptimizationHelper.isXiaomiOrHyperOs() }
    val scope = rememberCoroutineScope()
    var updateStatus by remember { mutableStateOf("v${BuildConfig.VERSION_NAME} • sprawdź ręcznie (zero telemetrii)") }
    var updateBadge by remember { mutableStateOf("Sprawdź") }
    var updateDotColor by remember { mutableStateOf(MobilePalette.TextMuted) }
    var updateDownloadUrl by remember { mutableStateOf<String?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text(
                text = "Ustawienia",
                color = MobilePalette.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Anti-DPI • DNS DoH • praca w tle i routing",
                color = MobilePalette.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        // ── Section 1: Background & Push Reliability (Xiaomi HyperOS / Android) ─
        SectionLabel("PRACA W TLE I POWIADOMIENIA (XIAOMI / PUSH)")

        MobileTechCard {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                MobileActionItem(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Optymalizacja baterii",
                    subtitle = if (batteryUnrestricted) {
                        "Bez ograniczeń — wiadomości Push działają przy wygaszonym ekranie"
                    } else {
                        "Ograniczone — wyłącz, aby otrzymywać wiadomości i połączenia w tle"
                    },
                    valueText = if (batteryUnrestricted) "OK" else "Napraw",
                    statusDotColor = if (batteryUnrestricted) MobilePalette.Emerald else MobilePalette.Danger,
                    onClick = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) },
                )
                HorizontalHairline()
                MobileActionItem(
                    icon = Icons.Rounded.NotificationsActive,
                    title = if (isXiaomi) "Autostart Xiaomi HyperOS" else "Ochrona aplikacji w tle",
                    subtitle = if (isXiaomi) {
                        "Włącz Autostart i ustaw Oszczędzanie baterii → Bez ograniczeń"
                    } else {
                        "Ustawienia aplikacji (powiadomienia i praca w tle)"
                    },
                    valueText = if (isXiaomi) "HyperOS" else "System",
                    statusDotColor = if (batteryUnrestricted) MobilePalette.Emerald else MobilePalette.Amber,
                    onClick = { BatteryOptimizationHelper.openBackgroundProtectionSettings(context) },
                )
            }
        }

        // ── Section 2: Anti-DPI Masking Modes (2x3 Grid) ─────────────────────
        SectionLabel("MASKOWANIE RUCHU (ANTI-DPI)")

        MobileTechCard {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val rows = MaskingMode.entries.chunked(2)
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { mode ->
                            val selected = mode == settings.maskingMode
                            val missingVps = mode.requiresVps && settings.vpsConfig == null
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable {
                                        SecureStorage.setMaskingMode(mode)
                                        ParanoidVpnService.reloadIfRunning(context)
                                    },
                                shape = RoundedCornerShape(11.dp),
                                color = if (selected) MobilePalette.BgSurfaceElevated else MobilePalette.BgOled,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) MobilePalette.Emerald.copy(alpha = 0.65f) else MobilePalette.Border,
                                ),
                            ) {
                                Column(modifier = Modifier.padding(11.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            SignalDot(
                                                color = when {
                                                    selected && !missingVps -> MobilePalette.Emerald
                                                    selected && missingVps -> MobilePalette.Danger
                                                    else -> MobilePalette.BorderBright
                                                },
                                                size = 6.dp,
                                            )
                                            Text(
                                                text = mode.shortLabel,
                                                color = if (selected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (missingVps) {
                                            Text(
                                                text = "VPS",
                                                color = MobilePalette.Amber,
                                                fontSize = 9.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = mode.description,
                                        color = MobilePalette.TextMuted,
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

        // ── Section 3: Network Protection ────────────────────────────────────
        SectionLabel("OCHRONA SIECI I PRYWATNOŚĆ")

        MobileTechCard {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                MobileToggleItem(
                    icon = Icons.Rounded.Shield,
                    title = "Twardy Kill Switch",
                    subtitle = "Blokuje sieć przy zerwaniu VPN (zero wycieków IP)",
                    checked = settings.killSwitchEnabled,
                    onCheckedChange = {
                        SecureStorage.setKillSwitch(it)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )
                HorizontalHairline()
                MobileToggleItem(
                    icon = Icons.Rounded.Lock,
                    title = "Blokada IPv6",
                    subtitle = "Odrzuca ruch IPv6 przy profilach IPv4",
                    checked = settings.blockIpv6,
                    onCheckedChange = {
                        SecureStorage.setBlockIpv6(it)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )
                HorizontalHairline()
                MobileActionItem(
                    icon = Icons.Rounded.VpnKey,
                    title = "Systemowe Always-on VPN",
                    subtitle = "Ustawienia Androida (blokada na poziomie systemu)",
                    valueText = "Android",
                    statusDotColor = MobilePalette.TextMuted,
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

        // ── Section 4: Encrypted DNS (DoH) ───────────────────────────────────
        SectionLabel("SZYFROWANY DNS (DOH)")

        MobileTechCard {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    SecureStorage.setDohProvider(provider)
                                    ParanoidVpnService.reloadIfRunning(context)
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MobilePalette.BgSurfaceElevated else MobilePalette.BgOled,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) MobilePalette.Emerald.copy(alpha = 0.65f) else MobilePalette.Border,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    SignalDot(
                                        color = if (selected) MobilePalette.Emerald else MobilePalette.BorderBright,
                                        size = 5.dp,
                                    )
                                    Text(
                                        text = provider.displayName,
                                        color = if (selected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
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
                    color = MobilePalette.TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        // ── Section 5: MTU & Routing ─────────────────────────────────────────
        SectionLabel("ROUTING, MTU I SPLIT TUNNELING")

        MobileTechCard {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "MTU tunelu (zalecane 1280 pod DPI i 5G)",
                    color = MobilePalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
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
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) MobilePalette.BgSurfaceElevated else MobilePalette.BgOled)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) MobilePalette.Emerald.copy(alpha = 0.65f) else MobilePalette.Border,
                                    shape = RoundedCornerShape(9.dp),
                                )
                                .clickable {
                                    SecureStorage.setMtu(mtu)
                                    ParanoidVpnService.reloadIfRunning(context)
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$mtu",
                                color = if (selected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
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
                    title = "Split Tunneling",
                    subtitle = "Wyklucz aplikacje (np. bankowość, mObywatel, Netflix)",
                    valueText = if (settings.splitTunnelingEnabled) "${settings.excludedPackages.size} wyj." else "Wył.",
                    statusDotColor = if (settings.splitTunnelingEnabled) MobilePalette.Emerald else MobilePalette.TextMuted,
                    onClick = onOpenSplitTunneling,
                )
                HorizontalHairline()
                MobileToggleItem(
                    icon = Icons.Rounded.Lan,
                    title = "Omiń sieć lokalną (LAN)",
                    subtitle = "Dostęp do routera, NAS, drukarki i TV w Wi-Fi",
                    checked = settings.bypassLan,
                    onCheckedChange = {
                        SecureStorage.setBypassLan(it)
                        ParanoidVpnService.reloadIfRunning(context)
                    },
                )
                HorizontalHairline()
                MobileToggleItem(
                    icon = Icons.Rounded.PowerSettingsNew,
                    title = "Auto-połączenie przy starcie",
                    subtitle = "Wznawia tunel po restarcie telefonu",
                    checked = settings.autoConnectOnBoot,
                    onCheckedChange = { SecureStorage.setAutoConnectOnBoot(it) },
                )
            }
        }

        // ── Section 6: Manual Privacy-First Update Check (GitHub Releases) ───
        SectionLabel("WERSJA I AKTUALIZACJE")

        MobileTechCard {
            MobileActionItem(
                icon = Icons.Rounded.SystemUpdate,
                title = "ParanoidVPN v${BuildConfig.VERSION_NAME}",
                subtitle = updateStatus,
                valueText = if (checkingUpdate) "…" else updateBadge,
                statusDotColor = updateDotColor,
                onClick = {
                    val directUrl = updateDownloadUrl
                    if (directUrl != null) {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(directUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                        return@MobileActionItem
                    }
                    if (checkingUpdate) return@MobileActionItem
                    checkingUpdate = true
                    updateStatus = "Sprawdzam najnowsze wydanie w GitHub Releases…"
                    updateDotColor = MobilePalette.Amber
                    scope.launch {
                        val res = checkLatestGitHubRelease()
                        checkingUpdate = false
                        if (res == null) {
                            updateStatus = "Nie udało się połączyć z GitHub (spróbuj ponownie)"
                            updateBadge = "Ponów"
                            updateDotColor = MobilePalette.Danger
                        } else {
                            val (latestTag, apkUrl) = res
                            val latestClean = latestTag.removePrefix("v")
                            if (latestClean != BuildConfig.VERSION_NAME && isNewerSemver(latestClean, BuildConfig.VERSION_NAME)) {
                                updateStatus = "Dostępna nowa podpisana wersja $latestTag — dotknij, aby pobrać"
                                updateBadge = "Pobierz"
                                updateDotColor = MobilePalette.EmeraldSoft
                                updateDownloadUrl = apkUrl
                            } else {
                                updateStatus = "Masz najnowszą wersję ($latestTag)"
                                updateBadge = "Aktualna"
                                updateDotColor = MobilePalette.Emerald
                            }
                        }
                    }
                },
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}

private suspend fun checkLatestGitHubRelease(): Pair<String, String>? = withContext(Dispatchers.IO) {
    runCatching {
        val conn = (URL("https://api.github.com/repos/Jack4B/ParanoidTV/releases/latest").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "ParanoidVPN-Updater/1")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").takeIf { it.isNotBlank() } ?: return@runCatching null
            val fallbackUrl = json.optString("html_url").ifBlank { "https://github.com/Jack4B/ParanoidTV/releases/latest" }
            var mobileApkUrl = fallbackUrl
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name")
                    if (name.endsWith("-mobile.apk")) {
                        mobileApkUrl = a.optString("browser_download_url").ifBlank { fallbackUrl }
                        break
                    }
                }
            }
            tag to mobileApkUrl
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

private fun isNewerSemver(candidate: String, current: String): Boolean {
    val a = candidate.split('.').map { it.toIntOrNull() ?: 0 }
    val b = current.split('.').map { it.toIntOrNull() ?: 0 }
    val n = maxOf(a.size, b.size)
    for (i in 0 until n) {
        val av = a.getOrElse(i) { 0 }
        val bv = b.getOrElse(i) { 0 }
        if (av != bv) return av > bv
    }
    return false
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = MobilePalette.TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 1.sp,
    )
}

@Composable
private fun HorizontalHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .height(1.dp)
            .background(MobilePalette.Border.copy(alpha = 0.8f)),
    )
}

@Composable
private fun MobileToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(MobilePalette.BgSurfaceElevated)
                .border(1.dp, MobilePalette.Border, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MobilePalette.TextSecondary, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SignalDot(
                    color = if (checked) MobilePalette.Emerald else MobilePalette.Danger,
                    size = 6.dp,
                )
                Text(title, color = MobilePalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Text(subtitle, color = MobilePalette.TextSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MobilePalette.BgOled,
                checkedTrackColor = MobilePalette.Emerald,
                uncheckedThumbColor = MobilePalette.TextSecondary,
                uncheckedTrackColor = MobilePalette.BgOled,
                uncheckedBorderColor = MobilePalette.BorderBright,
            ),
        )
    }
}

@Composable
private fun MobileActionItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    valueText: String,
    statusDotColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(MobilePalette.BgSurfaceElevated)
                .border(1.dp, MobilePalette.Border, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MobilePalette.TextSecondary, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SignalDot(color = statusDotColor, size = 6.dp)
                Text(title, color = MobilePalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Text(subtitle, color = MobilePalette.TextSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = valueText,
            color = MobilePalette.TextPrimary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MobilePalette.TextMuted, modifier = Modifier.size(18.dp))
    }
}
