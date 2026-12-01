package com.dean.gamefowlmanager.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object GfmPalette {
    // Deep Forest Green
    val Forest900 = Color(0xFF0E271D)
    val Forest800 = Color(0xFF153A2B)
    val Forest700 = Color(0xFF1D4D3A)
    val Forest500 = Color(0xFF2D6E54)
    val Forest300 = Color(0xFF5EAA88)

    // Warm Ivory & Parchment Surfaces
    val Ivory50 = Color(0xFFFBF9F4)
    val Ivory100 = Color(0xFFF7F4EC)
    val Ivory200 = Color(0xFFEFEAE0)
    val Ivory300 = Color(0xFFE2DBD0)

    // Dark Moss Surfaces
    val Moss950 = Color(0xFF0E1612)
    val Moss900 = Color(0xFF14201A)
    val Moss850 = Color(0xFF1B2B23)
    val Moss800 = Color(0xFF24372E)

    // Restrained Brass / Gold Accents
    val Brass700 = Color(0xFF836120)
    val Brass600 = Color(0xFF9E7831)
    val Brass400 = Color(0xFFD4AF6A)

    // Light-Mode Semantic Status Tokens (>= 4.5:1 on Ivory50/100/200)
    val NominalGreen = Color(0xFF16613F)
    val WarningAmber = Color(0xFF9A5506)
    val CriticalCrimson = Color(0xFFAD2019)
    val RestrictedSlate = Color(0xFF4B5952)

    // Dark-Mode Semantic Status Tokens (>= 4.5:1 on Moss900/850)
    val NominalGreenDark = Color(0xFF74D3A2)
    val WarningAmberDark = Color(0xFFF2B85E)
    val CriticalCrimsonDark = Color(0xFFF28B82)
    val RestrictedSlateDark = Color(0xFFA9B7AF)

    // Tonal Container Surfaces for Status Badges
    val NominalContainerLight = Color(0xFFE5F2EC)
    val WarningContainerLight = Color(0xFFFAF0DF)
    val CriticalContainerLight = Color(0xFFFBE9E7)
    val RestrictedContainerLight = Color(0xFFEAECEB)

    val NominalContainerDark = Color(0xFF163326)
    val WarningContainerDark = Color(0xFF332613)
    val CriticalContainerDark = Color(0xFF391D1B)
    val RestrictedContainerDark = Color(0xFF212B26)

    // Text
    val InkPrimary = Color(0xFF142019)
    val InkSecondary = Color(0xFF47574E)
    val InkLightPrimary = Color(0xFFF2EDE2)
    val InkLightSecondary = Color(0xFFB4C0B8)
}

object GfmSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object GfmRadius {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

