package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.local.AccentColorOption
import com.example.data.local.AppThemeMode

/**
 * Consistent 8dp design system spacing and 16-20dp card radius tokens for Maya.
 */
object MayaDesignTokens {
    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space16 = 16.dp
    val Space24 = 24.dp
    val Space32 = 32.dp

    val CardRadius = 16.dp
    val CardRadiusLarge = 20.dp
    val PillRadius = 24.dp
}

val LocalAppThemeMode = staticCompositionLocalOf { AppThemeMode.DARK }
val LocalIsAmoledTheme = staticCompositionLocalOf { false }
val LocalIsDarkTheme = staticCompositionLocalOf { true }

private fun buildDarkScheme(
    accent: MayaAccentPalette,
    amoled: Boolean
): ColorScheme = darkColorScheme(
    primary = accent.darkPrimary,
    onPrimary = accent.darkOnPrimary,
    primaryContainer = accent.darkPrimaryContainer,
    onPrimaryContainer = accent.darkOnPrimaryContainer,
    secondary = accent.darkSecondary,
    onSecondary = accent.darkOnSecondary,
    secondaryContainer = accent.darkSecondaryContainer,
    onSecondaryContainer = accent.darkOnSecondaryContainer,
    tertiary = EmeraldTertiary,
    onTertiary = EmeraldOnTertiary,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldOnContainer,
    background = if (amoled) AmoledBg else ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = if (amoled) AmoledSurface else ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = if (amoled) AmoledSurfaceVariant else ObsidianSurfaceVariant,
    onSurfaceVariant = if (amoled) TextSecondaryAmoled else TextSecondaryDark,
    surfaceContainerHigh = if (amoled) AmoledSurfaceBright else ObsidianSurfaceBright,
    outline = if (amoled) OutlineAmoled else OutlineDark,
    error = CoralError,
    onError = CoralOnError,
    errorContainer = CoralErrorContainer,
    onErrorContainer = TextPrimaryDark
)

private fun buildLightScheme(accent: MayaAccentPalette): ColorScheme = lightColorScheme(
    primary = accent.lightPrimary,
    onPrimary = accent.lightOnPrimary,
    primaryContainer = accent.lightPrimaryContainer,
    onPrimaryContainer = accent.lightOnPrimaryContainer,
    secondary = accent.lightSecondary,
    onSecondary = accent.lightOnSecondary,
    secondaryContainer = accent.lightSecondaryContainer,
    onSecondaryContainer = accent.lightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightSurface,
    tertiaryContainer = EmeraldOnContainer,
    onTertiaryContainer = EmeraldOnTertiary,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerHigh = LightSurfaceBright,
    outline = OutlineLight,
    error = LightError,
    onError = LightSurface,
    errorContainer = LightErrorContainer,
    onErrorContainer = Color(0xFF7F1D1D)
)

val AetherShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AetherTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    accentColor: AccentColorOption = AccentColorOption.CYAN,
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveMode = when {
        darkTheme == false -> AppThemeMode.LIGHT
        darkTheme == true && themeMode == AppThemeMode.LIGHT -> AppThemeMode.DARK
        else -> themeMode
    }
    val useDark = when (effectiveMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }
    val isAmoled = effectiveMode == AppThemeMode.AMOLED

    val context = LocalContext.current
    val palette = accentPaletteFor(accentColor)
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> buildDarkScheme(palette, amoled = isAmoled)
        else -> buildLightScheme(palette)
    }

    CompositionLocalProvider(
        LocalAppThemeMode provides effectiveMode,
        LocalIsAmoledTheme provides isAmoled,
        LocalIsDarkTheme provides useDark
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AetherShapes,
            content = content
        )
    }
}
