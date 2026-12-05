package com.jarvis.remote.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RioDarkColorScheme = darkColorScheme(
    primary = RioViolet,
    onPrimary = RioVoid,
    primaryContainer = RioVioletContainer,
    onPrimaryContainer = RioTextPrimary,
    secondary = RioIndigo,
    onSecondary = RioTextPrimary,
    secondaryContainer = RioIndigoContainer,
    onSecondaryContainer = RioTextPrimary,
    tertiary = RioCyan,
    onTertiary = RioVoid,
    tertiaryContainer = RioCyanContainer,
    onTertiaryContainer = RioTextPrimary,
    background = RioVoid,
    onBackground = RioTextPrimary,
    surface = RioNavy,
    onSurface = RioTextPrimary,
    surfaceVariant = RioPanelElevated,
    onSurfaceVariant = RioTextSecondary,
    surfaceContainerLowest = RioVoid,
    surfaceContainerLow = RioNavy,
    surfaceContainer = RioPanel,
    surfaceContainerHigh = RioPanelElevated,
    surfaceContainerHighest = RioPanelHighest,
    outline = RioBorderAccent,
    outlineVariant = RioBorder,
    error = RioRose,
    onError = RioVoid,
    errorContainer = RioRoseContainer,
    onErrorContainer = RioTextPrimary
)

val RioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun JarvisRioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RioDarkColorScheme,
        typography = RioTypography,
        shapes = RioShapes,
        content = content
    )
}
