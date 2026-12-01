package com.paranoidtv.app.mobile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.vpn.TunnelStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object MobilePalette {
    val BgOled = Color(0xFF06090D)
    val BgSurface = Color(0xFF0D131B)
    val BgSurfaceElevated = Color(0xFF131D28)
    val BgSurfaceSoft = Color(0xFF101822)
    val Border = Color(0xFF1D2B3A)
    val BorderBright = Color(0xFF2B3F54)

    val Cyan = Color(0xFF38E1F5)
    val Teal = Color(0xFF22B8CF)
    val Emerald = Color(0xFF34D399)
    val Violet = Color(0xFFA78BFA)
    val Amber = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val DangerBg = Color(0xFF2B1216)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF8B9EB0)
    val TextMuted = Color(0xFF56687A)
}

@Composable
fun MobileTechCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MobilePalette.Border,
    backgroundColor: Color = MobilePalette.BgSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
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
 * Centralny Hero Connection Reactor — wielowarstwowy pierścień telemetryczny z animacją skanowania
 * i pulsującą poświatą AMOLED, reagujący dotykowo z haptyką.
 */
@Composable
fun MobileHeroConnectionOrb(
    status: TunnelStatus,
    hasProfileOrVps: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val transition = rememberInfiniteTransition(label = "heroOrb")

    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "scanRotation",
    )

    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    val accentColor by animateColorAsState(
        targetValue = when (status) {
            TunnelStatus.STARTED -> MobilePalette.Emerald
            TunnelStatus.STARTING, TunnelStatus.STOPPING -> MobilePalette.Cyan
            TunnelStatus.KILL_SWITCH_BLOCKED -> MobilePalette.Danger
            TunnelStatus.STOPPED -> if (hasProfileOrVps) MobilePalette.Cyan else MobilePalette.Amber
        },
        animationSpec = tween(350),
        label = "orbAccent",
    )

    val centerIcon: ImageVector = when (status) {
        TunnelStatus.STARTED -> Icons.Rounded.VerifiedUser
        TunnelStatus.KILL_SWITCH_BLOCKED -> Icons.Rounded.WarningAmber
        else -> Icons.Rounded.PowerSettingsNew
    }

    val centerLabel = when (status) {
        TunnelStatus.STARTED -> "CHRONIONY"
        TunnelStatus.STARTING -> "ŁĄCZENIE"
        TunnelStatus.STOPPING -> "ZAMYKANIE"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "BLOKADA KS"
        TunnelStatus.STOPPED -> if (hasProfileOrVps) "POŁĄCZ" else "DODAJ PROFIL"
    }

    val centerSub = when (status) {
        TunnelStatus.STARTED -> "Dotknij, aby rozłączyć"
        TunnelStatus.STARTING -> "Zestawianie tunelu…"
        TunnelStatus.STOPPING -> "Rozłączanie…"
        TunnelStatus.KILL_SWITCH_BLOCKED -> "Dotknij, aby połączyć"
        TunnelStatus.STOPPED -> if (hasProfileOrVps) "Dotknij, aby uruchomić" else "Import .conf / VPS"
    }

    Box(
        modifier = modifier
            .size(228.dp)
            .clip(CircleShape)
            .clickable(enabled = status != TunnelStatus.STARTING && status != TunnelStatus.STOPPING) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(228.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f

            // Ambient radial OLED glow
            val glowScale = if (status == TunnelStatus.STARTED || status == TunnelStatus.STARTING) pulse else 0.92f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (status == TunnelStatus.STARTED) 0.24f else 0.14f),
                        accentColor.copy(alpha = 0.04f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = maxR * glowScale,
                ),
                radius = maxR,
                center = center,
            )

            // Outer telemetry tick ring (36 technical ticks)
            val tickOuter = maxR - 4.dp.toPx()
            val tickInnerMajor = maxR - 13.dp.toPx()
            val tickInnerMinor = maxR - 9.dp.toPx()
            for (i in 0 until 36) {
                val deg = i * 10.0
                val rad = deg * PI / 180.0
                val isMajor = i % 3 == 0
                val innerR = if (isMajor) tickInnerMajor else tickInnerMinor
                val tickAlpha = when {
                    status == TunnelStatus.STARTED && isMajor -> 0.85f
                    status == TunnelStatus.STARTED -> 0.35f
                    isMajor -> 0.45f
                    else -> 0.18f
                }
                drawLine(
                    color = accentColor.copy(alpha = tickAlpha),
                    start = Offset(
                        center.x + (cos(rad) * innerR).toFloat(),
                        center.y + (sin(rad) * innerR).toFloat(),
                    ),
                    end = Offset(
                        center.x + (cos(rad) * tickOuter).toFloat(),
                        center.y + (sin(rad) * tickOuter).toFloat(),
                    ),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Inner ring track
            val ringRadius = maxR - 24.dp.toPx()
            drawCircle(
                color = MobilePalette.Border,
                radius = ringRadius,
                center = center,
                style = Stroke(width = 3.dp.toPx()),
            )

            // Active status arc / scanner
            val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
            val arcTopLeft = Offset(center.x - ringRadius, center.y - ringRadius)
            when (status) {
                TunnelStatus.STARTED -> {
                    drawArc(
                        color = accentColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                TunnelStatus.STARTING, TunnelStatus.STOPPING -> {
                    drawArc(
                        color = accentColor,
                        startAngle = sweepAngle,
                        sweepAngle = 110f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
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
                        style = Stroke(width = 3.5.dp.toPx()),
                    )
                }

                TunnelStatus.STOPPED -> {
                    drawArc(
                        color = accentColor.copy(alpha = 0.55f),
                        startAngle = -140f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }

            // Inner metallic core disc
            val coreRadius = ringRadius - 10.dp.toPx()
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
                color = accentColor.copy(alpha = 0.25f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = centerIcon,
                contentDescription = centerLabel,
                tint = accentColor,
                modifier = Modifier.size(42.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = centerLabel,
                color = MobilePalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.4.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = centerSub,
                color = MobilePalette.TextSecondary,
                fontSize = 11.sp,
            )
        }
    }
}

/**
 * Dwukanałowy techniczny wykres przepustowości (pobieranie + wysyłanie) na Canvas.
 */
@Composable
fun MobileThroughputSparkline(
    downHistory: List<Long>,
    upHistory: List<Long>,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxWidth().height(72.dp)) {
        val w = size.width
        val h = size.height

        // Subtle horizontal technical grid lines
        for (i in 1..3) {
            val y = h * (i / 4f)
            drawLine(
                color = MobilePalette.Border.copy(alpha = 0.6f),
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
            64L * 1024L, // baseline 64 KB/s so idle noise stays low
        ).toFloat()

        val stepX = w / (sampleCount - 1).coerceAtLeast(1)
        val downLineColor = if (isActive) MobilePalette.Cyan else MobilePalette.TextMuted.copy(alpha = 0.45f)
        val upLineColor = if (isActive) MobilePalette.Violet else MobilePalette.TextMuted.copy(alpha = 0.3f)

        // Downlink gradient area + stroke
        val downPath = Path()
        val fillPath = Path()
        downSeries.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = h - 6.dp.toPx() - normalized * (h - 14.dp.toPx())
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
                colors = listOf(downLineColor.copy(alpha = 0.28f), Color.Transparent),
                startY = 0f,
                endY = h,
            ),
        )
        drawPath(
            path = downPath,
            color = downLineColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
        )

        // Uplink stroke
        val upPath = Path()
        upSeries.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = h - 6.dp.toPx() - normalized * (h - 14.dp.toPx())
            if (idx == 0) upPath.moveTo(x, y) else upPath.lineTo(x, y)
        }
        drawPath(
            path = upPath,
            color = upLineColor,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
fun MobileHeroStatTile(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    badgeDotColor: Color? = null,
    onClick: () -> Unit,
) {
    MobileTechCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(iconTint.copy(alpha = 0.14f))
                        .border(1.dp, iconTint.copy(alpha = 0.3f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (badgeDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(badgeDotColor),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = label,
                color = MobilePalette.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                color = MobilePalette.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MOBILE_TABS.forEach { tab ->
                val active = currentRoute == tab.route
                val tint = if (active) MobilePalette.Cyan else MobilePalette.TextSecondary
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) MobilePalette.Cyan.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { if (!active) onNavigate(tab.route) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
