package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemePreference { SYSTEM, LIGHT, DARK }

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = PureWhite,
    primaryContainer = MintContainer,
    onPrimaryContainer = OnMintContainer,
    secondary = TealSecondary,
    onSecondary = PureWhite,
    secondaryContainer = TealContainer,
    onSecondaryContainer = InkPrimary,
    tertiary = PayBkashColor,
    onTertiary = PureWhite,
    background = AlabasterBg,
    onBackground = InkPrimary,
    surface = PureWhite,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = MintSoft,
    surfaceContainer = Color(0xFFEEF4F1),
    surfaceContainerHigh = Color(0xFFE5EEEA),
    surfaceContainerHighest = Color(0xFFDCE7E2),
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = StatusDanger,
    onError = PureWhite,
    errorContainer = StatusDangerBg,
    onErrorContainer = Color(0xFF690005)
)

private val DarkColorScheme = darkColorScheme(
    primary = MintPrimaryDark,
    onPrimary = OnMintPrimaryDark,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = OnEmeraldContainerDark,
    secondary = TealDark,
    onSecondary = Color(0xFF00363E),
    secondaryContainer = TealContainerDark,
    onSecondaryContainer = Color(0xFFB3ECF5),
    tertiary = Color(0xFFFF6B96),
    onTertiary = Color(0xFF3E001A),
    background = PineObsidianBg,
    onBackground = InkLight,
    surface = PineSurfaceDark,
    onSurface = InkLight,
    surfaceVariant = PineElevatedDark,
    onSurfaceVariant = InkMutedDark,
    surfaceContainerLowest = Color(0xFF070E0C),
    surfaceContainerLow = PineSurfaceDark,
    surfaceContainer = PineCardDark,
    surfaceContainerHigh = PineElevatedDark,
    surfaceContainerHighest = Color(0xFF253D35),
    outline = OutlineDark,
    outlineVariant = Color(0xFF1F342D),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF4A0005),
    errorContainer = Color(0xFF5A1515),
    onErrorContainer = Color(0xFFFFDAD6)
)

val MediDeskShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MediDeskTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MediDeskTypography,
        shapes = MediDeskShapes,
        content = content
    )
}
