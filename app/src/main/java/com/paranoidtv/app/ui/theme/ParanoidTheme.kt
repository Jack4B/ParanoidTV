package com.paranoidtv.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor as TvLocalContentColor
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.Typography as TvTypography
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme

/**
 * Paleta ParanoidTV odwzorowująca makiety Android TV:
 * głęboki ciemny grafit/granat, stonowane karty z subtelnym obramowaniem oraz akcenty cyjan/teal.
 */
object ParanoidPalette {
    val BgCanvas = Color(0xFF0B0F14)
    val BgSidebar = Color(0xFF0E1319)
    val SurfaceCard = Color(0xFF141B22)
    val SurfaceCardElevated = Color(0xFF1A232D)
    val SurfaceCardFocused = Color(0xFF1C2733)
    val BorderSubtle = Color(0xFF23303C)
    val BorderFocused = Color(0xFF4CC6D8)

    val AccentCyan = Color(0xFF4CC6D8)
    val AccentTeal = Color(0xFF59A8AD)
    val AccentTealFocused = Color(0xFF6BC2C7)
    val OnAccentDark = Color(0xFF081418)

    val TextPrimary = Color(0xFFF2F6FA)
    val TextSecondary = Color(0xFF8B9AA8)
    val TextMuted = Color(0xFF60707E)

    val StatusConnected = Color(0xFF4ADE80)
    val StatusGood = Color(0xFF4CC6B8)
    val StatusWarn = Color(0xFFFBBF24)
    val StatusDanger = Color(0xFFE05A5A)
    val StatusDangerContainer = Color(0xFF33181C)
}

private val M3DarkColors = darkColorScheme(
    primary = ParanoidPalette.AccentCyan,
    onPrimary = ParanoidPalette.OnAccentDark,
    primaryContainer = ParanoidPalette.AccentTeal,
    onPrimaryContainer = Color.White,
    secondary = ParanoidPalette.AccentTeal,
    onSecondary = ParanoidPalette.OnAccentDark,
    background = ParanoidPalette.BgCanvas,
    onBackground = ParanoidPalette.TextPrimary,
    surface = ParanoidPalette.SurfaceCard,
    onSurface = ParanoidPalette.TextPrimary,
    surfaceVariant = ParanoidPalette.SurfaceCardElevated,
    onSurfaceVariant = ParanoidPalette.TextSecondary,
    error = ParanoidPalette.StatusDanger,
    onError = Color.White,
    outline = ParanoidPalette.BorderFocused,
    outlineVariant = ParanoidPalette.BorderSubtle,
)

private val TvDarkColors = tvDarkColorScheme(
    primary = ParanoidPalette.AccentCyan,
    onPrimary = ParanoidPalette.OnAccentDark,
    primaryContainer = ParanoidPalette.AccentTeal,
    onPrimaryContainer = Color.White,
    secondary = ParanoidPalette.AccentTeal,
    onSecondary = ParanoidPalette.OnAccentDark,
    background = ParanoidPalette.BgCanvas,
    onBackground = ParanoidPalette.TextPrimary,
    surface = ParanoidPalette.SurfaceCard,
    onSurface = ParanoidPalette.TextPrimary,
    surfaceVariant = ParanoidPalette.SurfaceCardFocused,
    onSurfaceVariant = ParanoidPalette.TextSecondary,
    error = ParanoidPalette.StatusDanger,
    onError = Color.White,
    border = ParanoidPalette.BorderFocused,
    borderVariant = ParanoidPalette.BorderSubtle,
)

private val ParanoidTvTypography = TvTypography().let { t ->
    t.copy(
        displayMedium = t.displayMedium.copy(fontSize = 44.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold),
        displaySmall = t.displaySmall.copy(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold),
        headlineLarge = t.headlineLarge.copy(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.copy(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
        bodyLarge = t.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
        bodySmall = t.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = t.labelLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = t.labelMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
        labelSmall = t.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
    )
}

@Composable
fun ParanoidTVTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = M3DarkColors) {
        Surface(color = ParanoidPalette.BgCanvas) {
            TvMaterialTheme(colorScheme = TvDarkColors, typography = ParanoidTvTypography) {
                CompositionLocalProvider(
                    TvLocalContentColor provides ParanoidPalette.TextPrimary,
                    content = content,
                )
            }
        }
    }
}
