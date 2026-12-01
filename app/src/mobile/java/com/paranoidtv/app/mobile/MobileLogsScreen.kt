package com.paranoidtv.app.mobile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paranoidtv.app.privacy.LogLevel
import com.paranoidtv.app.privacy.LogLine
import com.paranoidtv.app.privacy.MemoryLogStore

@Composable
fun MobileLogsScreen() {
    val context = LocalContext.current
    val liveLines by MemoryLogStore.lines.collectAsState()
    var filter by remember { mutableStateOf(LogLevel.ALL) }
    var pausedSnapshot by remember { mutableStateOf<List<LogLine>?>(null) }
    var copiedHint by remember { mutableStateOf(false) }

    val displayed = remember(liveLines, pausedSnapshot, filter) {
        val src = pausedSnapshot ?: liveLines
        if (filter == LogLevel.ALL) src else src.filter { it.level.priority >= filter.priority }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(displayed.size, pausedSnapshot) {
        if (pausedSnapshot == null && displayed.isNotEmpty()) {
            listState.animateScrollToItem(displayed.lastIndex)
        }
    }

    LaunchedEffect(copiedHint) {
        if (copiedHint) {
            kotlinx.coroutines.delay(1800)
            copiedHint = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Konsola RAM", color = MobilePalette.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "${displayed.size}/${MemoryLogStore.MAX_LINES} linii • zero zapisu na dysk",
                    color = MobilePalette.TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { pausedSnapshot = if (pausedSnapshot == null) liveLines else null },
                ) {
                    Icon(
                        imageVector = if (pausedSnapshot == null) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Pauza",
                        tint = MobilePalette.Cyan,
                    )
                }
                IconButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val text = displayed.joinToString("\n") { "${it.timestamp} [${it.level.name}] ${it.message}" }
                        cm?.setPrimaryClip(ClipData.newPlainText("ParanoidVPN Logs (Redacted)", text))
                        copiedHint = true
                    },
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Kopiuj", tint = MobilePalette.TextSecondary)
                }
                IconButton(
                    onClick = {
                        pausedSnapshot = null
                        MemoryLogStore.clear()
                    },
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Wyczyść", tint = MobilePalette.Danger)
                }
            }
        }

        if (copiedHint) {
            Text(
                text = "✓ Skopiowano redagowane logi do schowka",
                color = MobilePalette.Emerald,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LogLevel.entries.forEach { lvl ->
                val active = filter == lvl
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) MobilePalette.Cyan.copy(alpha = 0.16f) else MobilePalette.BgSurface)
                        .border(1.dp, if (active) MobilePalette.Cyan else MobilePalette.Border, RoundedCornerShape(10.dp))
                        .clickable { filter = lvl }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = lvl.label,
                        color = if (active) MobilePalette.Cyan else MobilePalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        MobileTechCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            if (displayed.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Bufor RAM jest pusty.",
                        color = MobilePalette.TextMuted,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(displayed, key = { it.id }) { entry ->
                        val tint = when (entry.level) {
                            LogLevel.ERROR -> MobilePalette.Danger
                            LogLevel.WARN -> MobilePalette.Amber
                            else -> MobilePalette.TextPrimary
                        }
                        Text(
                            text = "${entry.timestamp} [${entry.level.name.first()}] ${entry.message}",
                            color = tint,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                }
            }
        }
    }
}
