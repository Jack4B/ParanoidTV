package com.paranoidtv.app.mobile

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paranoidtv.app.ui.Routes

/**
 * Paleta Precision Obsidian (v0.5.0) — głęboki obsidian + rzeźbiony grafit + diody LED.
 */
object MobilePalette {
    val BgOled = Color(0xFF0A0D13)
    val BgSurface = Color(0xFF11151E)
    val BgSurfaceElevated = Color(0xFF171D29)
    val BgSurfaceSoft = Color(0xFF0D1118)
    val Border = Color(0xFF222A38)
    val BorderBright = Color(0xFF364256)
    val TopHighlight = Color(0x22FFFFFF)

    // Kontrastowy kolor głównego przycisku CTA (kość słoniowa)
    val IvoryCta = Color(0xFFE2E8F0)
    val IvoryCtaText = Color(0xFF0A0D13)

    // Akcenty techniczne (spójne w pozostałych ekranach)
    val Accent = Color(0xFFE2E8F0)
    val Cyan = Color(0xFFCBD5E1)
    val Teal = Color(0xFF94A3B8)
    val Violet = Color(0xFF94A3B8)

    // Semantyczne diody LED
    val Emerald = Color(0xFF22C55E)
    val EmeraldSoft = Color(0xFF4ADE80)
    val EmeraldBg = Color(0xFF0E2A1E)
    val EmeraldBorder = Color(0xFF246A46)

    val Amber = Color(0xFFF59E0B)
    val AmberSoft = Color(0xFFFDE096)
    val AmberBg = Color(0xFF2E210E)
    val AmberBorder = Color(0xFF825818)

    val Danger = Color(0xFFEF4444)
    val DangerSoft = Color(0xFFFCA5A5)
    val DangerBg = Color(0xFF2E1116)
    val DangerBorder = Color(0xFF6E262C)

    val TextPrimary = Color(0xFFF4F7FC)
    val TextSecondary = Color(0xFF929EB2)
    val TextMuted = Color(0xFF5C687C)
}

@Composable
fun SignalDot(
    color: Color,
    size: Dp = 7.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * Tło ekranu z subtelną górną aurą stanu (dyskretna zieleń przy aktywnym tunelu, chłodny grafit w spoczynku).
 */
@Composable
fun MobileObsidianBackdrop(
    isConnected: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val auraColor = if (isConnected) MobilePalette.Emerald else Color(0xFF465A82)
    val auraAlpha = if (isConnected) 0.13f else 0.08f
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MobilePalette.BgOled)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(auraColor.copy(alpha = auraAlpha), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.08f),
                        radius = size.width * 0.78f,
                    ),
                    radius = size.width * 0.8f,
                    center = Offset(size.width / 2f, size.height * 0.08f),
                )
            },
        content = content,
    )
}

/**
 * Rzeźbiona karta Precision Obsidian z subtelnym refleksem górnej krawędzi.
 */
@Composable
fun MobileTechCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MobilePalette.Border,
    backgroundColor: Color = MobilePalette.BgSurface,
    cornerRadius: Dp = 18.dp,
    topHighlight: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .then(
                if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier,
            ),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.drawBehind {
                if (topHighlight) {
                    val inset = cornerRadius.toPx().coerceAtMost(size.width * 0.25f)
                    drawLine(
                        color = MobilePalette.TopHighlight,
                        start = Offset(inset, 1f),
                        end = Offset(size.width - inset, 1f),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            },
            content = content,
        )
    }
}

data class RouteHopNode(
    val title: String,
    val subtitle: String,
    val active: Boolean,
)

/**
 * Wizualna, żywa ścieżka trasy pakietów (np. Telefon -> Oracle VPS (YouTube) -> Polska (Proton)).
 */
@Composable
fun MobileRouteTraceBar(
    nodes: List<RouteHopNode>,
    edgeLabels: List<String>,
    isConnected: Boolean,
    isConnecting: Boolean,
    modifier: Modifier = Modifier,
) {
    val lineColor = when {
        isConnected -> MobilePalette.Emerald
        isConnecting -> MobilePalette.Amber
        else -> Color(0xFF2D3748)
    }
    val labelColor = when {
        isConnected -> MobilePalette.EmeraldSoft
        isConnecting -> MobilePalette.Amber
        else -> MobilePalette.TextMuted
    }

    val pulseProgress: Float = if (isConnected || isConnecting) {
        val transition = rememberInfiniteTransition(label = "routePulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isConnected) 2200 else 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pulsePos",
        )
        value
    } else {
        -1f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MobilePalette.BgSurfaceSoft)
            .border(1.dp, MobilePalette.Border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val totalEdges = (nodes.size - 1).coerceAtLeast(1)
            nodes.forEachIndexed { idx, node ->
                val nodeColor = when {
                    isConnected && node.active -> MobilePalette.EmeraldSoft
                    isConnected -> MobilePalette.TextPrimary
                    isConnecting -> MobilePalette.Amber
                    else -> MobilePalette.TextMuted
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(74.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MobilePalette.BgSurfaceElevated)
                            .border(1.5.dp, nodeColor, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        SignalDot(color = nodeColor, size = 7.dp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = node.title,
                        color = if (isConnected) MobilePalette.TextPrimary else MobilePalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = node.subtitle,
                        color = MobilePalette.TextMuted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (idx < nodes.lastIndex) {
                    val edgeText = edgeLabels.getOrNull(idx).orEmpty()
                    val segStart = idx.toFloat() / totalEdges
                    val segEnd = (idx + 1).toFloat() / totalEdges
                    val localProgress = if (pulseProgress in segStart..segEnd) {
                        (pulseProgress - segStart) / (segEnd - segStart)
                    } else {
                        -1f
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (edgeText.isNotBlank()) {
                            Text(
                                text = edgeText,
                                color = labelColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(3.dp))
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                        ) {
                            val cy = size.height / 2f
                            drawLine(
                                color = lineColor.copy(alpha = if (isConnected) 0.55f else 1f),
                                start = Offset(0f, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            if (localProgress in 0f..1f) {
                                val px = size.width * localProgress
                                drawCircle(
                                    color = labelColor.copy(alpha = 0.28f),
                                    radius = 5.dp.toPx(),
                                    center = Offset(px, cy),
                                )
                                drawCircle(
                                    color = labelColor,
                                    radius = 2.6.dp.toPx(),
                                    center = Offset(px, cy),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Gładki wykres transferu na żywo z punktem końcowym LED.
 */
@Composable
fun MobileThroughputSparkline(
    downHistory: List<Long>,
    upHistory: List<Long>,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxWidth().height(64.dp)) {
        val w = size.width
        val h = size.height

        // Subtelne linie odniesienia
        drawLine(
            color = MobilePalette.Border.copy(alpha = 0.65f),
            start = Offset(0f, h - 4.dp.toPx()),
            end = Offset(w, h - 4.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )
        drawLine(
            color = MobilePalette.Border.copy(alpha = 0.35f),
            start = Offset(0f, h * 0.45f),
            end = Offset(w, h * 0.45f),
            strokeWidth = 1.dp.toPx(),
        )

        val sampleCount = 24
        val downSeries = if (downHistory.isEmpty()) List(sampleCount) { 0L } else {
            List((sampleCount - downHistory.size).coerceAtLeast(0)) { 0L } + downHistory.takeLast(sampleCount)
        }
        val upSeries = if (upHistory.isEmpty()) List(sampleCount) { 0L } else {
            List((sampleCount - upHistory.size).coerceAtLeast(0)) { 0L } + upHistory.takeLast(sampleCount)
        }

        val maxVal = maxOf(
            downSeries.maxOrNull() ?: 0L,
            upSeries.maxOrNull() ?: 0L,
            64L * 1024L,
        ).toFloat()

        val stepX = w / (sampleCount - 1).coerceAtLeast(1)
        val downColor = if (isActive) MobilePalette.EmeraldSoft else MobilePalette.TextMuted.copy(alpha = 0.45f)
        val upColor = if (isActive) Color(0xFF64748B) else MobilePalette.TextMuted.copy(alpha = 0.25f)

        val downPath = Path()
        val fillPath = Path()
        var lastX = 0f
        var lastY = h - 6.dp.toPx()

        downSeries.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = h - 6.dp.toPx() - normalized * (h - 14.dp.toPx())
            if (idx == 0) {
                downPath.moveTo(x, y)
                fillPath.moveTo(x, h - 4.dp.toPx())
                fillPath.lineTo(x, y)
            } else {
                val midX = (lastX + x) / 2f
                downPath.cubicTo(midX, lastY, midX, y, x, y)
                fillPath.cubicTo(midX, lastY, midX, y, x, y)
            }
            lastX = x
            lastY = y
        }
        fillPath.lineTo(w, h - 4.dp.toPx())
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(downColor.copy(alpha = 0.18f), Color.Transparent),
                startY = 0f,
                endY = h,
            ),
        )
        drawPath(
            path = downPath,
            color = downColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val upPath = Path()
        var uLastX = 0f
        var uLastY = h - 6.dp.toPx()
        upSeries.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = h - 6.dp.toPx() - normalized * (h - 14.dp.toPx())
            if (idx == 0) {
                upPath.moveTo(x, y)
            } else {
                val midX = (uLastX + x) / 2f
                upPath.cubicTo(midX, uLastY, midX, y, x, y)
            }
            uLastX = x
            uLastY = y
        }
        drawPath(
            path = upPath,
            color = upColor,
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        if (isActive) {
            drawCircle(color = downColor, radius = 3.5.dp.toPx(), center = Offset(lastX, lastY))
        }
    }
}

private data class MobileTab(
    val route: String,
    val label: String,
)

private val MOBILE_TABS = listOf(
    MobileTab(Routes.DASHBOARD, "Start"),
    MobileTab(Routes.PROFILES, "Profile"),
    MobileTab(Routes.SETTINGS, "Opcje"),
    MobileTab(Routes.LOGS, "Logi"),
)

/**
 * Pływający dolny dock (Floating Pill Dock) zgodny z makietami v0.5.0.
 */
@Composable
fun MobileBottomNavBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MobilePalette.BgOled)
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF0F131C),
            border = BorderStroke(1.dp, Color(0xFF2A3444)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MOBILE_TABS.forEach { tab ->
                    val active = currentRoute == tab.route
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (active) Color(0xFF202838) else Color.Transparent)
                            .then(
                                if (active) {
                                    Modifier.border(1.dp, Color(0xFF3A465C), RoundedCornerShape(22.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { if (!active) onNavigate(tab.route) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            color = if (active) MobilePalette.TextPrimary else MobilePalette.TextMuted,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}
