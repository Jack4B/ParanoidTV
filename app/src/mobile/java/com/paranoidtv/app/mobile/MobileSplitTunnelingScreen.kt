package com.paranoidtv.app.mobile

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.vpn.ParanoidVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class MobileInstalledApp(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

@Composable
fun MobileSplitTunnelingScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val initial by SecureStorage.state.collectAsState()

    var enabled by remember { mutableStateOf(initial.splitTunnelingEnabled) }
    var excluded by remember { mutableStateOf(initial.excludedPackages) }
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<MobileInstalledApp>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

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
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val selfPkg = context.packageName
            val list = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { it.packageName != selfPkg }
                .map { info ->
                    MobileInstalledApp(
                        packageName = info.packageName,
                        label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName),
                        isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    )
                }
                .filter { !it.isSystem || it.packageName in excluded }
                .sortedWith(
                    compareBy<MobileInstalledApp> { it.packageName !in excluded }
                        .thenBy { it.label.lowercase() },
                )
            apps = list
            loading = false
        }
    }

    val filtered = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps else apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { saveAndBack() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wstecz", tint = MobilePalette.TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Column {
                Text("Split Tunneling", color = MobilePalette.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Zaznaczone aplikacje omijają tunel VPN", color = MobilePalette.TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Spacer(Modifier.height(10.dp))

        MobileTechCard(onClick = { enabled = !enabled }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Włącz Split Tunneling", color = MobilePalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (enabled) "Wykluczone aplikacje: ${excluded.size}" else "Wszystkie aplikacje chronione przez VPN",
                        color = MobilePalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MobilePalette.BgOled,
                        checkedTrackColor = MobilePalette.Cyan,
                    ),
                )
            }
        }

        if (enabled) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MobilePalette.TextSecondary) },
                placeholder = { Text("Szukaj aplikacji (np. bank, Netflix, mObywatel)…", fontSize = 13.sp, color = MobilePalette.TextMuted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MobilePalette.Cyan,
                    unfocusedBorderColor = MobilePalette.Border,
                    focusedContainerColor = MobilePalette.BgSurface,
                    unfocusedContainerColor = MobilePalette.BgSurface,
                    focusedTextColor = MobilePalette.TextPrimary,
                    unfocusedTextColor = MobilePalette.TextPrimary,
                ),
            )
            Spacer(Modifier.height(10.dp))

            if (loading) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Wczytywanie aplikacji…", color = MobilePalette.TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val isExcluded = app.packageName in excluded
                        MobileTechCard(
                            onClick = {
                                excluded = if (isExcluded) excluded - app.packageName else excluded + app.packageName
                            },
                            borderColor = if (isExcluded) MobilePalette.Cyan.copy(alpha = 0.5f) else MobilePalette.Border,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isExcluded,
                                    onCheckedChange = {
                                        excluded = if (it) excluded + app.packageName else excluded - app.packageName
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = MobilePalette.Cyan,
                                        checkmarkColor = MobilePalette.BgOled,
                                    ),
                                )
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, color = MobilePalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, color = MobilePalette.TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    text = if (isExcluded) "POZA VPN" else "VPN",
                                    color = if (isExcluded) MobilePalette.Amber else MobilePalette.TextMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
