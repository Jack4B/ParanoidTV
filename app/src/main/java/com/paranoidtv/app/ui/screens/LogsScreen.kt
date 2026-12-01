package com.paranoidtv.app.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.paranoidtv.app.privacy.LogLevel
import com.paranoidtv.app.privacy.LogLine
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.components.ParanoidFocusableCard
import com.paranoidtv.app.ui.components.TvSidebarNav
import com.paranoidtv.app.ui.theme.ParanoidPalette

/**
 * Ekran Logi (opcjonalny, wyłącznie w pamięci RAM — zero zapisu na dysk).
 */
@Composable
fun LogsScreen(
    onNavigate: (String) -> Unit,
) {
    val liveLines by MemoryLogStore.lines.collectAsState()
    var filter by remember { mutableStateOf(LogLevel.ALL) }
    var pausedSnapshot by remember { mutableStateOf<List<LogLine>?>(null) }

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

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(ParanoidPalette.BgCanvas),
    ) {
        TvSidebarNav(
            currentRoute = Routes.LOGS,
            onNavigate = onNavigate,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 32.dp, vertical = 22.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Logi sesji",
                        color = ParanoidPalette.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = ParanoidPalette.AccentCyan, modifier = Modifier.size(15.dp))
                        Text(
                            text = "Tylko RAM (max ${MemoryLogStore.MAX_LINES}) • Zero dysku • Redakcja kluczy",
                            color = ParanoidPalette.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ParanoidFocusableCard(
                        onClick = {
                            pausedSnapshot = if (pausedSnapshot == null) liveLines else null
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (pausedSnapshot == null) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = ParanoidPalette.AccentCyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (pausedSnapshot == null) "Wstrzymaj" else "Wznów",
                                fontSize = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    ParanoidFocusableCard(
                        onClick = {
                            pausedSnapshot = null
                            MemoryLogStore.clear()
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = ParanoidPalette.StatusDanger, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Wyczyść",
                                fontSize = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Filter row
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LogLevel.entries.forEach { lvl ->
                    ParanoidFocusableCard(
                        onClick = { filter = lvl },
                        selected = filter == lvl,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = lvl.label,
                            color = if (filter == lvl) ParanoidPalette.AccentCyan else ParanoidPalette.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = if (filter == lvl) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ParanoidPalette.SurfaceCard)
                    .border(1.dp, ParanoidPalette.BorderSubtle, RoundedCornerShape(14.dp))
                    .padding(16.dp),
            ) {
                if (displayed.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Brak wpisów w pamięci RAM.", color = ParanoidPalette.TextMuted, fontSize = 15.sp)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(displayed, key = { it.id }) { entry ->
                            val tint = when (entry.level) {
                                LogLevel.ERROR -> ParanoidPalette.StatusDanger
                                LogLevel.WARN -> ParanoidPalette.StatusWarn
                                else -> ParanoidPalette.TextPrimary
                            }
                            Text(
                                text = "${entry.timestamp} [${entry.level.name}] ${entry.message}",
                                color = tint,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
