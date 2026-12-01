package com.paranoidtv.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.paranoidtv.app.ui.Routes
import com.paranoidtv.app.ui.theme.ParanoidPalette

/**
 * Logo ParanoidTV: cyjanowa tarcza z monogramem „P” + napis ParanoidTV.
 */
@Composable
fun ParanoidBrandLogo(
    modifier: Modifier = Modifier,
    showTagline: Boolean = false,
    iconSize: Dp = 36.dp,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ParanoidShieldIcon(modifier = Modifier.size(iconSize))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = ParanoidPalette.TextPrimary, fontWeight = FontWeight.Bold)) {
                        append("Paranoid")
                    }
                    withStyle(SpanStyle(color = ParanoidPalette.AccentCyan, fontWeight = FontWeight.SemiBold)) {
                        append("TV")
                    }
                },
                fontSize = 24.sp,
                lineHeight = 28.sp,
            )
            if (showTagline) {
                Text(
                    text = "PRIVACY. CONTROL. FREEDOM.",
                    color = ParanoidPalette.TextSecondary,
                    fontSize = 10.sp,
                    letterSpacing = 1.6.sp,
                )
            }
        }
    }
}

@Composable
fun ParanoidShieldIcon(modifier: Modifier = Modifier, tint: Color = ParanoidPalette.AccentCyan) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.06f)
            lineTo(w * 0.88f, h * 0.22f)
            lineTo(w * 0.88f, h * 0.53f)
            cubicTo(w * 0.88f, h * 0.75f, w * 0.72f, h * 0.89f, w * 0.50f, h * 0.95f)
            cubicTo(w * 0.28f, h * 0.89f, w * 0.12f, h * 0.75f, w * 0.12f, h * 0.53f)
            lineTo(w * 0.12f, h * 0.22f)
            close()
        }
        drawPath(
            path = shield,
            color = tint,
            style = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Stylized 'P' inside shield
        val pStem = Path().apply {
            moveTo(w * 0.39f, h * 0.72f)
            lineTo(w * 0.39f, h * 0.33f)
            lineTo(w * 0.56f, h * 0.33f)
            cubicTo(w * 0.68f, h * 0.33f, w * 0.68f, h * 0.55f, w * 0.56f, h * 0.55f)
            lineTo(w * 0.39f, h * 0.55f)
        }
        drawPath(
            path = pStem,
            color = tint,
            style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun AndroidTvBadge(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Tv,
            contentDescription = null,
            tint = ParanoidPalette.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "Android TV",
            color = ParanoidPalette.TextSecondary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * Uniwersalna karta fokusowalna pilotem D-Pad (zgodnie z makietami ParanoidTV).
 */
@Composable
fun ParanoidFocusableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.02f,
    containerColor: Color = ParanoidPalette.SurfaceCard,
    content: @Composable BoxScope.() -> Unit,
) {
    val idleBorder = if (selected) {
        Border(BorderStroke(1.5.dp, ParanoidPalette.AccentCyan.copy(alpha = 0.7f)), shape = shape)
    } else {
        Border(BorderStroke(1.dp, ParanoidPalette.BorderSubtle), shape = shape)
    }
    val focusedBorder = Border(BorderStroke(2.5.dp, ParanoidPalette.BorderFocused), shape = shape)

    Surface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = ParanoidPalette.TextPrimary,
            focusedContainerColor = ParanoidPalette.SurfaceCardFocused,
            focusedContentColor = ParanoidPalette.TextPrimary,
            pressedContainerColor = ParanoidPalette.SurfaceCardElevated,
            pressedContentColor = ParanoidPalette.TextPrimary,
            disabledContainerColor = containerColor.copy(alpha = 0.5f),
            disabledContentColor = ParanoidPalette.TextMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
        border = ClickableSurfaceDefaults.border(
            border = idleBorder,
            focusedBorder = focusedBorder,
            pressedBorder = focusedBorder,
        ),
        content = content,
    )
}

/**
 * Główny przycisk CTA (np. POŁĄCZ / ROZŁĄCZ na Dashboardzie).
 */
@Composable
fun ParanoidPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = ParanoidPalette.AccentTeal,
    focusedColor: Color = ParanoidPalette.AccentTealFocused,
    contentColor: Color = Color.White,
    shape: Shape = RoundedCornerShape(14.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 36.dp, vertical = 18.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = ButtonDefaults.shape(shape),
        colors = ButtonDefaults.colors(
            containerColor = containerColor,
            contentColor = contentColor,
            focusedContainerColor = focusedColor,
            focusedContentColor = contentColor,
            pressedContainerColor = focusedColor,
            pressedContentColor = contentColor,
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
        border = ButtonDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape),
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

/**
 * Przełącznik (Toggle) z makiet ekranu Ustawienia — stan wizualny sterowany przez całą fokusowalną kartę.
 */
@Composable
fun ParanoidToggleSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val trackColor = if (checked) ParanoidPalette.AccentTeal else Color(0xFF394652)
    val thumbAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart

    Box(
        modifier = modifier
            .width(54.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(3.dp),
        contentAlignment = thumbAlignment,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

private data class NavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val MAIN_DESTINATIONS = listOf(
    NavDestination(Routes.DASHBOARD, "Start", Icons.Default.Home),
    NavDestination(Routes.PROFILES, "Profile", Icons.Default.AccountBox),
    NavDestination(Routes.SETTINGS, "Ustawienia", Icons.Default.Settings),
    NavDestination(Routes.LOGS, "Logi", Icons.Default.Terminal),
)

/**
 * Dolny pasek nawigacji Dashboardu (zgodnie z makietą Dashboardu).
 */
@Composable
fun TvBottomNavBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ParanoidPalette.BorderSubtle.copy(alpha = 0.7f)),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MAIN_DESTINATIONS.forEach { dest ->
                    val isCurrent = currentRoute == dest.route
                    Surface(
                        onClick = { if (!isCurrent) onNavigate(dest.route) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isCurrent) ParanoidPalette.SurfaceCard else Color.Transparent,
                            contentColor = if (isCurrent) ParanoidPalette.AccentCyan else ParanoidPalette.TextSecondary,
                            focusedContainerColor = ParanoidPalette.SurfaceCardFocused,
                            focusedContentColor = ParanoidPalette.TextPrimary,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            focusedBorder = Border(
                                BorderStroke(2.dp, ParanoidPalette.BorderFocused),
                                shape = RoundedCornerShape(10.dp),
                            ),
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(dest.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(dest.label, fontSize = 15.sp, fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
            AndroidTvBadge()
        }
    }
}

/**
 * Lewy panel nawigacyjny dla ekranów Ustawienia oraz Logi (zgodnie z makietą Ustawień).
 */
@Composable
fun TvSidebarNav(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(235.dp)
                .fillMaxHeight()
                .background(ParanoidPalette.BgSidebar)
                .padding(horizontal = 20.dp, vertical = 28.dp),
        ) {
            ParanoidBrandLogo(iconSize = 32.dp)
            Spacer(Modifier.height(28.dp))
            Text(
                text = "ANDROID TV",
                color = ParanoidPalette.TextMuted,
                fontSize = 12.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 12.dp, bottom = 12.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MAIN_DESTINATIONS.forEach { dest ->
                    val isCurrent = currentRoute == dest.route
                    val shape = RoundedCornerShape(12.dp)
                    Surface(
                        onClick = { if (!isCurrent) onNavigate(dest.route) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = ClickableSurfaceDefaults.shape(shape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isCurrent) ParanoidPalette.SurfaceCardElevated else Color.Transparent,
                            contentColor = if (isCurrent) ParanoidPalette.TextPrimary else ParanoidPalette.TextSecondary,
                            focusedContainerColor = ParanoidPalette.SurfaceCardFocused,
                            focusedContentColor = ParanoidPalette.TextPrimary,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = if (isCurrent) {
                                Border(BorderStroke(1.dp, ParanoidPalette.AccentCyan.copy(alpha = 0.55f)), shape = shape)
                            } else {
                                Border.None
                            },
                            focusedBorder = Border(BorderStroke(2.dp, ParanoidPalette.BorderFocused), shape = shape),
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isCurrent) {
                                        Modifier.background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    ParanoidPalette.AccentCyan.copy(alpha = 0.14f),
                                                    Color.Transparent,
                                                ),
                                            ),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = dest.icon,
                                    contentDescription = null,
                                    tint = if (isCurrent) ParanoidPalette.AccentCyan else ParanoidPalette.TextSecondary,
                                    modifier = Modifier.size(21.dp),
                                )
                                Text(
                                    text = dest.label,
                                    fontSize = 16.sp,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "Zero telemetrii • Zero logów",
                color = ParanoidPalette.TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Box(
            Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(ParanoidPalette.BorderSubtle),
        )
    }
}
