package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = OnCobaltContainer,
    secondary = CyanScanner,
    onSecondary = Color.White,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = OnCyanContainer,
    tertiary = EmeraldVerified,
    onTertiary = Color.White,
    background = PaperBackground,
    onBackground = InkOnPaper,
    surface = PaperSurface,
    onSurface = InkOnPaper,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    outline = OutlineSoft,
    error = CrimsonDanger,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = CobaltPrimaryBright,
    onPrimary = Color(0xFF0A193A),
    primaryContainer = CobaltDeepContainer,
    onPrimaryContainer = CobaltContainer,
    secondary = CyanViewfinder,
    onSecondary = Color(0xFF052B36),
    secondaryContainer = Color(0xFF0E4A5C),
    onSecondaryContainer = CyanContainer,
    tertiary = EmeraldVerified,
    onTertiary = Color.White,
    background = ObsidianBg,
    onBackground = PaperOnObsidian,
    surface = ObsidianSurface,
    onSurface = PaperOnObsidian,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = SlateMutedDark,
    outline = OutlineDark,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

val ScanForgeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ScanForgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ScanForgeTypography,
        shapes = ScanForgeShapes,
        content = content
    )
}
