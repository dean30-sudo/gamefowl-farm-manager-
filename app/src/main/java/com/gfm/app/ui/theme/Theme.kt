package com.gfm.app.ui.theme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val GfmLightColors = lightColorScheme(
    primary = ForestGreen, onPrimary = SurfaceWhite,
    secondary = Sage, onSecondary = DeepGreen,
    tertiary = Brass, background = Ivory, onBackground = DeepGreen,
    surface = SurfaceWhite, onSurface = DeepGreen, error = MutedRed
)

@Composable
fun GfmTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GfmLightColors, content = content)
}
