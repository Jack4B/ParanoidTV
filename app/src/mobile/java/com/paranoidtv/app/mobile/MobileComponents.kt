package com.paranoidtv.app.mobile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.vpn.TunnelStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Stonowana, techniczna paleta grafitowo-monochromatyczna.
 * Kolor zarezerwowany jest wyłącznie dla punktów sygnalizacyjnych (zielony / czerwony / bursztynowy).
 */
object MobilePalette {
    val BgOled = Color(0xFF080A0D)
    val BgSurface = Color(0xFF101318)
    val BgSurfaceElevated = Color(0xFF161B22)
    val BgSurfaceSoft = Color(0xFF12161C)
    val Border = Color(0xFF202630)
    val BorderBright = Color(0xFF323B49)

    // Stonowane akcenty techniczne (monochromatyczna stal)
    val Accent = Color(0xFFE2E8F0)
    val Cyan = Color(0xFFCBD5E1)
    val Teal = Color(0xFF94A3B8)
    val Violet = Color(0xFF94A3B8)

    // Semantyczne diody statusu (jedyne żywe kolory na ekranie)
    val Emerald = Color(0xFF22C55E)
    val Amber = Color(0xFFEAB308)
    val Danger = Color(0xFFEF4444)
    val DangerBg = Color(0xFF231114)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF8C96A6)
    val TextMuted = Color(0xFF5A6475)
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

@Composable
fun MobileTechCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MobilePalette.Border,
    backgroundColor: Color = MobilePalette.BgSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = modifier
            .then(
                if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier,
            ),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(content = content)
    }
}

/**
 * Kompaktowy, precyzyjny przycisk zasilania tunelu (168 dp) w stylu sprzętu sieciowego.
 * Bez krzykliwych poświat i wielkich banerów — stan sygnalizuje cienki pierścień + dioda LED.
 */
@Composable
fun MobileHeroConnectionOrb(
    status: TunnelStatus,
    hasProfileOrVps: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val transition = rememberInfiniteTransition(label = "powerRing")

    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ringScan",
    )

    val signalColor by animateColorAsState(
        targetValue = when (status) {
            TunnelStatus.STARTED -> MobilePalette.Emerald
            TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.Amber
            TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger
            TunnelStatus.STOPPED -> if (hasProfileOrVps) MobilePalette.TextMuted else MobilePalette.Danger
        },
        animationSpec = tween(250),
        label = "powerSignal",
    )

    val centerIcon: ImageVector = when (status) {
        TunnelStatus.KILL_SWITCH_BLOCKED -> Icons.Rounded.WarningAmber
        else -> Icons.Rounded.PowerSettingsNew
    }

    val actionLabel = when (status) {
        TunnelStatus.STARTED -> "ROZŁĄCZ"
        TunnelStatus.STARTING -> "ŁĄCZENIE…"
        TunnelStatus.STOPPING -> "ZAMYKANIE…"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "WZNÓW"
        TunnelStatus.STOPPED -> if (hasProfileOrVps) "POŁĄCZ" else "DODAJ PROFIL"
    }

    Box(
        modifier = modifier
            .size(168.dp)
            .clip(CircleShape)
            .clickable(enabled = status != TunnelStatus.STARTING && status != TunnelStatus.STOPPING) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(168.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f

            // Dyskretna podziałka techniczna na obwodzie (24 znaczniki)
            val tickOuter = maxR - 2.dp.toPx()
            val tickInnerMajor = maxR - 8.dp.toPx()
            val tickInnerMinor = maxR - 5.dp.toPx()
            for (i in 0 until 24) {
                val rad = (i * 15.0) * PI / 180.0
                val isMajor = i % 3 == 0
                val innerR = if (isMajor) tickInnerMajor else tickInnerMinor
                val tickColor = if (status == TunnelStatus.STARTED && isMajor) {
                    MobilePalette.Emerald.copy(alpha = 0.55f)
                } else {
                    MobilePalette.BorderBright.copy(alpha = if (isMajor) 0.7f else 0.35f)
                }
                drawLine(
                    color = tickColor,
                    start = Offset(
                        center.x + (cos(rad) * innerR).toFloat(),
                        center.y + (sin(rad) * innerR).toFloat(),
                    ),
                    end = Offset(
                        center.x + (cos(rad) * tickOuter).toFloat(),
                        center.y + (sin(rad) * tickOuter).toFloat(),
                    ),
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Główny pierścień statusu
            val ringRadius = maxR - 16.dp.toPx()
            drawCircle(
                color = MobilePalette.Border,
                radius = ringRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )

            val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
            val arcTopLeft = Offset(center.x - ringRadius, center.y - ringRadius)
            when (status) {
                TunnelStatus.STARTED -> {
                    drawArc(
                        color = MobilePalette.Emerald,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                TunnelStatus.STARTING, TunnelStatus.STOPPING -> {
                    drawArc(
                        color = MobilePalette.Amber,
                        startAngle = sweepAngle,
                        sweepAngle = 95f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                TunnelStatus.KILL_SWITCH_BLOCKED -> {
                    drawArc(
                        color = MobilePalette.Danger,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 2.5.dp.toPx()),
                    )
                }

                TunnelStatus.STOPPED -> Unit
            }

            // Matowy przycisk centralny
            val coreRadius = ringRadius - 7.dp.toPx()
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(MobilePalette.BgSurfaceElevated, MobilePalette.BgSurface),
                    startY = center.y - coreRadius,
                    endY = center.y + coreRadius,
                ),
                radius = coreRadius,
                center = center,
            )
            drawCircle(
                color = if (status == TunnelStatus.STARTED) {
                    MobilePalette.Emerald.copy(alpha = 0.28f)
                } else {
                    MobilePalette.BorderBright.copy(alpha = 0.7f)
                },
                radius = coreRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = centerIcon,
                contentDescription = actionLabel,
                tint = when (status) {
                    TunnelStatus.STARTED -> MobilePalette.Emerald
                    TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger
                    TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.Amber
                    TunnelStatus.STOPPED -> MobilePalette.TextPrimary
                },
                modifier = Modifier.size(30.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                SignalDot(color = signalColor, size = 6.dp)
                Text(
                    text = actionLabel,
                    color = MobilePalette.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}

/**
 * Stonowany, dwukanałowy wykres przepustowości (pobieranie = jasna stal, wysyłanie = przygaszony grafit).
 */
@Composable
fun MobileThroughputSparkline(
    downHistory: List<Long>,
    upHistory: List<Long>,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxWidth().height(54.dp)) {
        val w = size.width
        val h = size.height

        for (i in 1..2) {
            val y = h * (i / 3f)
            drawLine(
                color = MobilePalette.Border.copy(alpha = 0.55f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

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
        val downLineColor = if (isActive) Color(0xFFCBD5E1) else MobilePalette.TextMuted.copy(alpha = 0.4f)
        val upLineColor = if (isActive) Color(0xFF64748B) else MobilePalette.TextMuted.copy(alpha = 0.25f)

        val downPath = Path()
        val fillPath = Path()
        downSeries.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = h - 4.dp.toPx() - normalized * (h - 10.dp.toPx())
            if (idx == 0) {
                downPath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                downPath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(downLineColor.copy(alpha = 0.16f), Color.Transparent),
                startY = 0f,
                endY = h,
            ),
        )
        drawPath(
            path = downPath,
            color = downLineColor,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
        )

        val upPath = Path()
        upSeries.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = h - 4.dp.toPx() - normalized * (h - 10.dp.toPx())
            if (idx == 0) upPath.moveTo(x, y) else upPath.lineTo(x, y)
        }
        drawPath(
            path = upPath,
            color = upLineColor,
            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
fun MobileHeroStatTile(
    icon: ImageVector,
    label: String,
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    badgeDotColor: Color = MobilePalette.TextMuted,
    onClick: () -> Unit,
) {
    MobileTechCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MobilePalette.TextSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = label,
                        color = MobilePalette.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                }
                SignalDot(color = badgeDotColor, size = 7.dp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = value,
                color = MobilePalette.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = caption,
                color = MobilePalette.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class MobileTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val MOBILE_TABS = listOf(
    MobileTab(Routes.DASHBOARD, "Start", Icons.Rounded.Shield),
    MobileTab(Routes.PROFILES, "Profile", Icons.Rounded.AccountTree),
    MobileTab(Routes.SETTINGS, "Opcje", Icons.Rounded.Tune),
    MobileTab(Routes.LOGS, "Logi", Icons.Rounded.Terminal),
)

@Composable
fun MobileBottomNavBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MobilePalette.BgSurface,
        border = BorderStroke(1.dp, MobilePalette.Border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MOBILE_TABS.forEach { tab ->
                val active = currentRoute == tab.route
                val tint = if (active) MobilePalette.TextPrimary else MobilePalette.TextMuted
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { if (!active) onNavigate(tab.route) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (active) MobilePalette.TextPrimary else Color.Transparent),
                    )
                }
            }
        }
    }
}
