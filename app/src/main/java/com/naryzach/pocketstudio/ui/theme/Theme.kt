package com.naryzach.pocketstudio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.data.settings.ThemeMode

/** Colours that aren't part of the Material scheme. */
data class StudioColors(
    /** The record button and anything live. */
    val record: Color,
    val onRecord: Color,
    val recordContainer: Color,
    /** Waveform bars: the part not yet played, and the part already played. */
    val wave: Color,
    val wavePlayed: Color,
    val good: Color,
    val warn: Color,
)

val LocalStudioColors = staticCompositionLocalOf {
    StudioColors(Color(0xFFE5483D), Color.White, Color(0xFFFFDAD5), Color(0xFFB9C3C1), Color(0xFF1F6F6B), Color(0xFF2E9E5B), Color(0xFFD97706))
}

val MaterialTheme.studio: StudioColors
    @Composable get() = LocalStudioColors.current

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1F6F6B), onPrimary = Color.White,
    primaryContainer = Color(0xFFC7EBE6), onPrimaryContainer = Color(0xFF00201E),
    secondary = Color(0xFF6A5A3C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1E2C0), onSecondaryContainer = Color(0xFF241A04),
    tertiary = Color(0xFFB4532A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBCC), onTertiaryContainer = Color(0xFF390C00),
    background = Color(0xFFF6F3EE), onBackground = Color(0xFF1C1C19),
    surface = Color(0xFFF6F3EE), onSurface = Color(0xFF1C1C19),
    surfaceVariant = Color(0xFFE6E1D6), onSurfaceVariant = Color(0xFF50524B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1EEE7), surfaceContainer = Color(0xFFEBE7DE),
    surfaceContainerHigh = Color(0xFFE5E1D7), surfaceContainerHighest = Color(0xFFDFDBD0),
    outline = Color(0xFF7F8179), outlineVariant = Color(0xFFD0CCBF),
    error = Color(0xFFBA1A1A), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7FD6C8), onPrimary = Color(0xFF00201E),
    primaryContainer = Color(0xFF004F4B), onPrimaryContainer = Color(0xFFC7EBE6),
    secondary = Color(0xFFD7C6A0), onSecondary = Color(0xFF241A04),
    secondaryContainer = Color(0xFF4B3F25), onSecondaryContainer = Color(0xFFF1E2C0),
    tertiary = Color(0xFFFFB597), onTertiary = Color(0xFF390C00),
    tertiaryContainer = Color(0xFF7F3010), onTertiaryContainer = Color(0xFFFFDBCC),
    background = Color(0xFF14161C), onBackground = Color(0xFFE5E2DA),
    surface = Color(0xFF14161C), onSurface = Color(0xFFE5E2DA),
    surfaceVariant = Color(0xFF2A2E36), onSurfaceVariant = Color(0xFFB9BCB3),
    surfaceContainerLowest = Color(0xFF0F1115), surfaceContainerLow = Color(0xFF1A1D24), surfaceContainer = Color(0xFF1E2229),
    surfaceContainerHigh = Color(0xFF282C34), surfaceContainerHighest = Color(0xFF32363F),
    outline = Color(0xFF8A8D86), outlineVariant = Color(0xFF3D414A),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
)

private val LightStudio = StudioColors(
    record = Color(0xFFE5483D), onRecord = Color.White, recordContainer = Color(0xFFFFDAD5),
    wave = Color(0xFFB4BFBC), wavePlayed = Color(0xFF1F6F6B), good = Color(0xFF2E9E5B), warn = Color(0xFFD97706),
)

private val DarkStudio = StudioColors(
    record = Color(0xFFFF6B5E), onRecord = Color(0xFF3A0905), recordContainer = Color(0xFF5E1A14),
    wave = Color(0xFF4E5A58), wavePlayed = Color(0xFF7FD6C8), good = Color(0xFF55C987), warn = Color(0xFFF2A33C),
)

@Composable
fun PocketStudioTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
    )
    CompositionLocalProvider(LocalStudioColors provides (if (dark) DarkStudio else LightStudio)) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, shapes = shapes, content = content)
    }
}
