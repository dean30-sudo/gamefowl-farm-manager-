package com.dean.gamefowlmanager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Forest = Color(0xFF173B32)
private val ForestDeep = Color(0xFF10231F)
private val Ivory = Color(0xFFF6F4EE)
private val Paper = Color(0xFFFBF9F4)
private val Sage = Color(0xFFDCE5DD)
private val Brass = Color(0xFFC6A66B)
private val Ink = Color(0xFF17241D)
private val Muted = Color(0xFF64736A)

private val LightColors = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    secondary = Brass,
    onSecondary = ForestDeep,
    background = Ivory,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Sage,
    onSurfaceVariant = Muted,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CC6AE),
    onPrimary = ForestDeep,
    secondary = Brass,
    onSecondary = ForestDeep,
    background = ForestDeep,
    onBackground = Ivory,
    surface = Color(0xFF1B2B23),
    onSurface = Ivory,
    surfaceVariant = Color(0xFF26382F),
    onSurfaceVariant = Color(0xFFB4C0B8),
)

@Composable
fun GfmTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
