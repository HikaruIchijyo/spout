package com.shadow.blockshorts.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class Extras(
    val tones: Tones,
    val dock: Color,
    val dockBorder: Color,
    val isDark: Boolean,
    val glass: Boolean
)

val LocalExtras = staticCompositionLocalOf<Extras> { error("AppTheme missing") }
val LocalDockInset = compositionLocalOf { 0.dp }
val LocalReducedMotion = staticCompositionLocalOf { false }

val StreamShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private fun streamDark(a: Accent) = darkColorScheme(
    primary = a.darkPrimary,
    onPrimary = a.darkOnPrimary,
    primaryContainer = a.darkContainer,
    onPrimaryContainer = a.onDarkContainer,
    secondary = Secondary,
    onSecondary = OnSecondary,
    background = Bg,
    onBackground = OnBg,
    surface = Bg,
    onSurface = OnBg,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = OnBgMuted,
    outline = Outline,
    outlineVariant = OutlineVariant,
    surfaceContainerLowest = ContainerLowest,
    surfaceContainerLow = ContainerLow,
    surfaceContainer = Container,
    surfaceContainerHigh = ContainerHigh,
    surfaceContainerHighest = ContainerHighest,
    error = ErrorColor,
)

private fun glassify(b: ColorScheme) = b.copy(
    surfaceContainerLowest = Color.Transparent,
    surfaceContainerLow = Color.White.copy(alpha = 0.07f),
    surfaceContainerHighest = Color.White.copy(alpha = 0.12f),
    outlineVariant = Color.White.copy(alpha = 0.16f),
)

@Composable
fun AppTheme(
    accent: Accent = DefaultAccent,
    glass: Boolean = true,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val base = streamDark(accent)
    val scheme = if (glass) glassify(base) else base
    val extras = Extras(
        tones = StreamDarkTones,
        dock = if (glass) scheme.surfaceContainerLow else Color(0xFF101216),
        dockBorder = if (glass) scheme.outlineVariant else Color(0xFF262930),
        isDark = true,
        glass = glass,
    )
    CompositionLocalProvider(
        LocalExtras provides extras,
        LocalDockInset provides 0.dp,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = StreamTypography,
            shapes = StreamShapes,
            content = content
        )
    }
}
