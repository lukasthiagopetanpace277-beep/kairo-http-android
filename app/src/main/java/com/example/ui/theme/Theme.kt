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
import com.example.data.preferences.ThemeMode

private val KairoDarkColorScheme = darkColorScheme(
    primary = KairoCrimson,
    onPrimary = Color.White,
    primaryContainer = KairoCrimsonContainer,
    onPrimaryContainer = KairoCrimsonLight,
    secondary = MethodGet,
    onSecondary = ObsidianBg,
    secondaryContainer = Color(0xFF172C2B),
    onSecondaryContainer = MethodGet,
    tertiary = MethodPut,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2E333E),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF22262F),
    error = Status5xx,
    onError = Color.White,
    errorContainer = Color(0xFF3E181B),
    onErrorContainer = StatusErr
)

private val KairoLightColorScheme = lightColorScheme(
    primary = KairoCrimsonDark,
    onPrimary = Color.White,
    primaryContainer = LightCrimsonContainer,
    onPrimaryContainer = KairoCrimsonDark,
    secondary = Color(0xFF0E7C76),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8F3F1),
    onSecondaryContainer = Color(0xFF0A5752),
    tertiary = Color(0xFF2563EB),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceHigh,
    surfaceContainerHigh = LightSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD9DEE7),
    outline = LightBorder,
    outlineVariant = Color(0xFFE4E8EF),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E5),
    onErrorContainer = Color(0xFF8E1B1B)
)

val KairoShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun KairoTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (isDark) KairoDarkColorScheme else KairoLightColorScheme,
        typography = KairoTypography,
        shapes = KairoShapes,
        content = content
    )
}
