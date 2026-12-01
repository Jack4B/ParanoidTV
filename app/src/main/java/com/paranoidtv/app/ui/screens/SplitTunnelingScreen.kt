package com.paranoidtv.app.ui.screens

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.ui.components.ParanoidFocusableCard
import com.paranoidtv.app.ui.components.ParanoidToggleSwitch
import com.paranoidtv.app.ui.theme.ParanoidPalette
import com.paranoidtv.app.vpn.ParanoidVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class InstalledApp(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

private val PRIORITY_STREAMING_PACKAGES = setOf(
    "com.netflix.ninja",
    "com.netflix.mediaclient",
    "com.google.android.youtube.tv",
    "com.google.android.youtube",
    "com.amazon.amazonvideo.livingroom",
    "org.xbmc.kodi",
    "com.disney.disneyplus",
    "com.hbo.hbonow",
    "com.plexapp.android",
)

/**
 * Split Tunneling (D-Pad): domyślnie cały ruch idzie przez VPN,
 * a zaznaczone aplikacje (np. Netflix / YouTube) omijają tunel.
 */
@Composable
fun SplitTunnelingScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val initial by SecureStorage.state.collectAsState()

    var enabled by remember { mutableStateOf(initial.splitTunnelingEnabled) }
    var excluded by remember { mutableStateOf(initial.excludedPackages) }
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    val toggleFocus = remember { FocusRequester() }

    fun saveAndBack() {
        val changed = enabled != SecureStorage.current.splitTunnelingEnabled ||
            excluded != SecureStorage.current.excludedPackages
        if (changed) {
            SecureStorage.setSplitTunneling(enabled, excluded)
            ParanoidVpnService.reloadIfRunning(context)
        }
        onBack()
    }

    BackHandler { saveAndBack() }

    LaunchedEffect(Unit) {
        delay(100)
        runCatching { toggleFocus.requestFocus() }
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val selfPkg = context.packageName
            val list = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { it.packageName != selfPkg }
                .map { info ->
                    InstalledApp(
                        packageName = info.packageName,
                        label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName),
                        isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    )
                }
                .filter { !it.isSystem || it.packageName in PRIORITY_STREAMING_PACKAGES || it.packageName in excluded }
                .sortedWith(
                    compareBy<InstalledApp> { it.packageName !in excluded }
                        .thenBy { it.packageName !in PRIORITY_STREAMING_PACKAGES }
                        .thenBy { it.label.lowercase() },
                )
            apps = list
            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ParanoidPalette.BgCanvas)
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Split Tunneling", color = ParanoidPalette.TextPrimary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Domyślnie cały ruch idzie przez VPN. Zaznacz aplikacje, które mają omijać tunel.",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 15.sp,
                )
            }
            ParanoidFocusableCard(
                onClick = { saveAndBack() },
                shape = RoundedCornerShape(10.dp),
                containerColor = ParanoidPalette.SurfaceCard,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = ParanoidPalette.AccentCyan, modifier = Modifier.size(18.dp))
                    Text("Zapisz i wróć", color = ParanoidPalette.TextPrimary, fontSize = 15.sp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        ParanoidFocusableCard(
            onClick = { enabled = !enabled },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(toggleFocus),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.FilterAlt, contentDescription = null, tint = ParanoidPalette.AccentCyan, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Włącz Split Tunneling", color = ParanoidPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (enabled) "Wykluczone aplikacje (${excluded.size}) łączą się bezpośrednio" else "Wszystkie aplikacje przechodzą przez tunel VPN",
                        color = ParanoidPalette.TextSecondary,
                        fontSize = 14.sp,
                    )
                }
                ParanoidToggleSwitch(checked = enabled)
            }
        }

        Spacer(Modifier.height(16.dp))

        if (!enabled) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Włącz Split Tunneling powyżej, aby wybrać wyjątki (np. Netflix, YouTube).",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 16.sp,
                )
            }
        } else if (loading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Wczytywanie zainstalowanych aplikacji…", color = ParanoidPalette.TextSecondary, fontSize = 16.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(apps, key = { it.packageName }) { app ->
                    val isExcluded = app.packageName in excluded
                    ParanoidFocusableCard(
                        onClick = {
                            excluded = if (isExcluded) excluded - app.packageName else excluded + app.packageName
                        },
                        selected = isExcluded,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isExcluded) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (isExcluded) ParanoidPalette.AccentCyan else ParanoidPalette.TextSecondary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, color = ParanoidPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, color = ParanoidPalette.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = if (isExcluded) "Poza VPN" else "Przez VPN",
                                color = if (isExcluded) ParanoidPalette.StatusWarn else ParanoidPalette.TextSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
