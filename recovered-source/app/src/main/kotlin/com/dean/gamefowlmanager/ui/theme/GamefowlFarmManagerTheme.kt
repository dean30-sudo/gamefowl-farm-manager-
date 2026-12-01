package com.dean.gamefowlmanager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class GfmSemanticPalette(
    val nominal: Color,
    val nominalContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val critical: Color,
    val criticalContainer: Color,
    val restricted: Color,
    val restrictedContainer: Color
)

private val LightSemanticPalette = GfmSemanticPalette(
    nominal = GfmPalette.NominalGreen,
    nominalContainer = GfmPalette.NominalContainerLight,
    warning = GfmPalette.WarningAmber,
    warningContainer = GfmPalette.WarningContainerLight,
    critical = GfmPalette.CriticalCrimson,
    criticalContainer = GfmPalette.CriticalContainerLight,
    restricted = GfmPalette.RestrictedSlate,
    restrictedContainer = GfmPalette.RestrictedContainerLight
)

private val DarkSemanticPalette = GfmSemanticPalette(
    nominal = GfmPalette.NominalGreenDark,
    nominalContainer = GfmPalette.NominalContainerDark,
    warning = GfmPalette.WarningAmberDark,
    warningContainer = GfmPalette.WarningContainerDark,
    critical = GfmPalette.CriticalCrimsonDark,
    criticalContainer = GfmPalette.CriticalContainerDark,
    restricted = GfmPalette.RestrictedSlateDark,
    restrictedContainer = GfmPalette.RestrictedContainerDark
)

val LocalGfmSemanticPalette = staticCompositionLocalOf { LightSemanticPalette }

private val GfmLightColors = lightColorScheme(
    primary = GfmPalette.Forest800,
    onPrimary = GfmPalette.Ivory50,
    primaryContainer = GfmPalette.Ivory200,
    onPrimaryContainer = GfmPalette.Forest900,
    secondary = GfmPalette.Brass600,
    onSecondary = GfmPalette.Ivory50,
    secondaryContainer = GfmPalette.Ivory200,
    onSecondaryContainer = GfmPalette.Brass700,
    background = GfmPalette.Ivory100,
    onBackground = GfmPalette.InkPrimary,
    surface = GfmPalette.Ivory50,
    onSurface = GfmPalette.InkPrimary,
    surfaceVariant = GfmPalette.Ivory200,
    onSurfaceVariant = GfmPalette.InkSecondary,
    outline = GfmPalette.Ivory300,
    error = GfmPalette.CriticalCrimson,
    onError = GfmPalette.Ivory50
)

private val GfmDarkColors = darkColorScheme(
    primary = GfmPalette.Forest300,
    onPrimary = GfmPalette.Moss950,
    primaryContainer = GfmPalette.Moss800,
    onPrimaryContainer = GfmPalette.Ivory100,
    secondary = GfmPalette.Brass400,
    onSecondary = GfmPalette.Moss950,
    secondaryContainer = GfmPalette.Moss850,
    onSecondaryContainer = GfmPalette.Brass400,
    background = GfmPalette.Moss950,
    onBackground = GfmPalette.InkLightPrimary,
    surface = GfmPalette.Moss900,
    onSurface = GfmPalette.InkLightPrimary,
    surfaceVariant = GfmPalette.Moss850,
    onSurfaceVariant = GfmPalette.InkLightSecondary,
    outline = GfmPalette.Moss800,
    error = GfmPalette.CriticalCrimsonDark,
    onError = GfmPalette.Moss950
)

private val GfmTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

private val GfmShapes = Shapes(
    small = RoundedCornerShape(GfmRadius.sm),
    medium = RoundedCornerShape(GfmRadius.md),
    large = RoundedCornerShape(GfmRadius.lg)
)

@Composable
fun GamefowlFarmManagerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val semanticPalette = if (darkTheme) DarkSemanticPalette else LightSemanticPalette

    CompositionLocalProvider(LocalGfmSemanticPalette provides semanticPalette) {
        MaterialTheme(
            colorScheme = if (darkTheme) GfmDarkColors else GfmLightColors,
            typography = GfmTypography,
            shapes = GfmShapes,
            content = content
        )
    }
}

