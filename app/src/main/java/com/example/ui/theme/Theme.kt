package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Immutable
data class OvertakeSemanticColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val accentCyan: Color,
)

val LocalSemanticColors = staticCompositionLocalOf {
    OvertakeSemanticColors(
        success = SignalMintDark,
        successContainer = SignalMintContainerDark,
        warning = SafetyAmberDark,
        warningContainer = SafetyAmberContainerDark,
        danger = CriticalCoralDark,
        dangerContainer = CriticalCoralContainerDark,
        accentCyan = Cyan70,
    )
}

private val OvertakeDarkColorScheme = darkColorScheme(
    primary = Indigo80,
    onPrimary = Indigo10,
    primaryContainer = Indigo20,
    onPrimaryContainer = Indigo90,
    secondary = Cyan70,
    onSecondary = Cyan10,
    secondaryContainer = Cyan20,
    onSecondaryContainer = Cyan90,
    tertiary = Violet80,
    onTertiary = Violet10,
    tertiaryContainer = Violet20,
    onTertiaryContainer = Violet90,
    error = CriticalCoralDark,
    onError = Color(0xFF450A0A),
    errorContainer = CriticalCoralContainerDark,
    onErrorContainer = Color(0xFFFECACA),
    background = ObsidianBg,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianSurfaceContainer,
    onSurfaceVariant = ObsidianOnSurfaceVariant,
    surfaceContainerLowest = ObsidianSurfaceLowest,
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
)

private val OvertakeLightColorScheme = lightColorScheme(
    primary = Indigo50,
    onPrimary = Color.White,
    primaryContainer = Indigo90,
    onPrimaryContainer = Indigo10,
    secondary = Cyan40,
    onSecondary = Color.White,
    secondaryContainer = Cyan90,
    onSecondaryContainer = Cyan10,
    tertiary = Violet40,
    onTertiary = Color.White,
    tertiaryContainer = Violet90,
    onTertiaryContainer = Violet10,
    error = CriticalCoralLight,
    onError = Color.White,
    errorContainer = CriticalCoralContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
    background = PorcelainBg,
    onBackground = PorcelainOnSurface,
    surface = PorcelainSurface,
    onSurface = PorcelainOnSurface,
    surfaceVariant = PorcelainSurfaceContainer,
    onSurfaceVariant = PorcelainOnSurfaceVariant,
    surfaceContainerLowest = PorcelainSurfaceLowest,
    surfaceContainerLow = PorcelainSurfaceLow,
    surfaceContainer = PorcelainSurfaceContainer,
    surfaceContainerHigh = PorcelainSurfaceHigh,
    surfaceContainerHighest = PorcelainSurfaceHighest,
    outline = PorcelainOutline,
    outlineVariant = PorcelainOutlineVariant,
)

val OvertakeShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OvertakeExpressiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> OvertakeDarkColorScheme
        else -> OvertakeLightColorScheme
    }

    val semanticColors = if (darkTheme) {
        OvertakeSemanticColors(
            success = SignalMintDark,
            successContainer = SignalMintContainerDark,
            warning = SafetyAmberDark,
            warningContainer = SafetyAmberContainerDark,
            danger = CriticalCoralDark,
            dangerContainer = CriticalCoralContainerDark,
            accentCyan = Cyan70,
        )
    } else {
        OvertakeSemanticColors(
            success = SignalMintLight,
            successContainer = SignalMintContainerLight,
            warning = SafetyAmberLight,
            warningContainer = SafetyAmberContainerLight,
            danger = CriticalCoralLight,
            dangerContainer = CriticalCoralContainerLight,
            accentCyan = Cyan40,
        )
    }

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = OvertakeTypography,
            shapes = OvertakeShapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
