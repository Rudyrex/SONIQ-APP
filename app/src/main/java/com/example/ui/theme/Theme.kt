package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.model.AccentPalette

private fun buildLightColorScheme(accent: AccentPalette) = lightColorScheme(
    primary = Color(accent.lightPrimaryHex),
    onPrimary = Color.White,
    primaryContainer = Color(accent.lightContainerHex),
    onPrimaryContainer = Color(accent.lightOnContainerHex),
    secondary = TealSecondary,
    onSecondary = Color.White,
    secondaryContainer = TealSoftContainer,
    onSecondaryContainer = CharcoalInk,
    background = AlabasterBg,
    onBackground = CharcoalInk,
    surface = PurePaperSurface,
    onSurface = CharcoalInk,
    surfaceVariant = WarmSandContainer,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLow = PurePaperSurface,
    surfaceContainer = WarmSandContainer,
    surfaceContainerHigh = SoftClayContainer,
    outline = HairlineLight,
    outlineVariant = HairlineLight,
    error = ErrorLight
)

private fun buildDarkColorScheme(accent: AccentPalette) = darkColorScheme(
    primary = Color(accent.darkPrimaryHex),
    onPrimary = Color(0xFF121216),
    primaryContainer = Color(accent.darkContainerHex),
    onPrimaryContainer = Color(accent.darkOnContainerHex),
    secondary = AquaSecondary,
    onSecondary = Color(0xFF06201F),
    secondaryContainer = AquaSoftContainer,
    onSecondaryContainer = WarmIvory,
    background = ObsidianBg,
    onBackground = WarmIvory,
    surface = SlateSurface,
    onSurface = WarmIvory,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = CoolAsh,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = ElevatedSlate,
    surfaceContainerHigh = HighestSlate,
    outline = HairlineDark,
    outlineVariant = HairlineDark,
    error = ErrorDark
)

private val SonaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SonaTheme(
    darkTheme: Boolean,
    accentPalette: AccentPalette = AccentPalette.CORAL,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        buildDarkColorScheme(accentPalette)
    } else {
        buildLightColorScheme(accentPalette)
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SonaTypography,
        shapes = SonaShapes
    ) {
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
            content()
        }
    }
}
