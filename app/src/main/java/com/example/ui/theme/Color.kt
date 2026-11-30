package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.data.local.AccentColorOption

// Deep Navy Dark Surface Palette (sunlight-boosted secondary contrast)
val ObsidianBg = Color(0xFF070B14)
val ObsidianSurface = Color(0xFF0F172A)
val ObsidianSurfaceVariant = Color(0xFF172236)
val ObsidianSurfaceBright = Color(0xFF1E2B42)
val TextPrimaryDark = Color(0xFFF8FAFC)
val TextSecondaryDark = Color(0xFFBAC8DC) // High sunlight readability (>8.5:1 on surface)
val OutlineDark = Color(0xFF2B3B57)

// Pure-Black AMOLED Surface Palette
val AmoledBg = Color(0xFF000000)
val AmoledSurface = Color(0xFF0B0F17)
val AmoledSurfaceVariant = Color(0xFF141B29)
val AmoledSurfaceBright = Color(0xFF1D2638)
val TextSecondaryAmoled = Color(0xFFC4D1E3)
val OutlineAmoled = Color(0xFF29364E)

// Crisp Daylight Light Surface Palette (high outdoor contrast)
val LightBg = Color(0xFFF5F8FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE7EFF8)
val LightSurfaceBright = Color(0xFFDBE7F5)
val TextPrimaryLight = Color(0xFF0B1324)
val TextSecondaryLight = Color(0xFF334155) // >9.5:1 contrast on white in direct sunlight
val OutlineLight = Color(0xFFB5C4D8)

// Default Ocean Cyan Palette (preserved for direct references)
val CyanPrimary = Color(0xFF38BDF8)
val CyanOnPrimary = Color(0xFF041D2D)
val CyanContainer = Color(0xFF0E324D)
val CyanOnContainer = Color(0xFFE0F2FE)

val IndigoSecondary = Color(0xFF60A5FA)
val IndigoOnSecondary = Color(0xFF072140)
val IndigoContainer = Color(0xFF142D4C)
val IndigoOnContainer = Color(0xFFDBEAFE)

// Semantic status tones
val EmeraldTertiary = Color(0xFF22C55E)
val EmeraldOnTertiary = Color(0xFF042612)
val EmeraldContainer = Color(0xFF0D3822)
val EmeraldOnContainer = Color(0xFFDCFCE7)
val LightTertiary = Color(0xFF15803D)

val CoralError = Color(0xFFF87171)
val CoralOnError = Color(0xFF3B090C)
val CoralErrorContainer = Color(0xFF451A22)
val LightError = Color(0xFFDC2626)
val LightErrorContainer = Color(0xFFFEE2E2)
val AmberWarning = Color(0xFFFBBF24)

data class MayaAccentPalette(
    val swatchPreview: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val darkSecondary: Color,
    val darkOnSecondary: Color,
    val darkSecondaryContainer: Color,
    val darkOnSecondaryContainer: Color,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val lightSecondary: Color,
    val lightOnSecondary: Color,
    val lightSecondaryContainer: Color,
    val lightOnSecondaryContainer: Color
)

fun accentPaletteFor(option: AccentColorOption): MayaAccentPalette = when (option) {
    AccentColorOption.CYAN -> MayaAccentPalette(
        swatchPreview = Color(0xFF38BDF8),
        darkPrimary = Color(0xFF38BDF8),
        darkOnPrimary = Color(0xFF031B2A),
        darkPrimaryContainer = Color(0xFF0D3552),
        darkOnPrimaryContainer = Color(0xFFE0F2FE),
        darkSecondary = Color(0xFF60A5FA),
        darkOnSecondary = Color(0xFF06203E),
        darkSecondaryContainer = Color(0xFF153054),
        darkOnSecondaryContainer = Color(0xFFDBEAFE),
        lightPrimary = Color(0xFF0284C7),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFD8F0FD),
        lightOnPrimaryContainer = Color(0xFF062E47),
        lightSecondary = Color(0xFF2563EB),
        lightOnSecondary = Color(0xFFFFFFFF),
        lightSecondaryContainer = Color(0xFFDBEAFE),
        lightOnSecondaryContainer = Color(0xFF132A63)
    )

    AccentColorOption.INDIGO -> MayaAccentPalette(
        swatchPreview = Color(0xFF818CF8),
        darkPrimary = Color(0xFF818CF8),
        darkOnPrimary = Color(0xFF11133B),
        darkPrimaryContainer = Color(0xFF252A63),
        darkOnPrimaryContainer = Color(0xFFE6E8FF),
        darkSecondary = Color(0xFFA78BFA),
        darkOnSecondary = Color(0xFF1F1240),
        darkSecondaryContainer = Color(0xFF33235E),
        darkOnSecondaryContainer = Color(0xFFEDE9FE),
        lightPrimary = Color(0xFF4F46E5),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFE0E4FF),
        lightOnPrimaryContainer = Color(0xFF1A1B5E),
        lightSecondary = Color(0xFF7C3AED),
        lightOnSecondary = Color(0xFFFFFFFF),
        lightSecondaryContainer = Color(0xFFEDE9FE),
        lightOnSecondaryContainer = Color(0xFF341870)
    )

    AccentColorOption.EMERALD -> MayaAccentPalette(
        swatchPreview = Color(0xFF34D399),
        darkPrimary = Color(0xFF34D399),
        darkOnPrimary = Color(0xFF03261A),
        darkPrimaryContainer = Color(0xFF0C3D2E),
        darkOnPrimaryContainer = Color(0xFFD1FAE5),
        darkSecondary = Color(0xFF2DD4BF),
        darkOnSecondary = Color(0xFF042624),
        darkSecondaryContainer = Color(0xFF0F3D3A),
        darkOnSecondaryContainer = Color(0xFFCCFBF1),
        lightPrimary = Color(0xFF059669),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFD1FAE5),
        lightOnPrimaryContainer = Color(0xFF043A28),
        lightSecondary = Color(0xFF0D9488),
        lightOnSecondary = Color(0xFFFFFFFF),
        lightSecondaryContainer = Color(0xFFCCFBF1),
        lightOnSecondaryContainer = Color(0xFF083A36)
    )

    AccentColorOption.AMBER -> MayaAccentPalette(
        swatchPreview = Color(0xFFFBBF24),
        darkPrimary = Color(0xFFFBBF24),
        darkOnPrimary = Color(0xFF291802),
        darkPrimaryContainer = Color(0xFF4A3107),
        darkOnPrimaryContainer = Color(0xFFFEF3C7),
        darkSecondary = Color(0xFFFB923C),
        darkOnSecondary = Color(0xFF2E1403),
        darkSecondaryContainer = Color(0xFF52270B),
        darkOnSecondaryContainer = Color(0xFFFFEDD5),
        lightPrimary = Color(0xFFD97706),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFFEF3C7),
        lightOnPrimaryContainer = Color(0xFF452403),
        lightSecondary = Color(0xFFEA580C),
        lightOnSecondary = Color(0xFFFFFFFF),
        lightSecondaryContainer = Color(0xFFFFEDD5),
        lightOnSecondaryContainer = Color(0xFF4D1E04)
    )

    AccentColorOption.ROSE -> MayaAccentPalette(
        swatchPreview = Color(0xFFFB7185),
        darkPrimary = Color(0xFFFB7185),
        darkOnPrimary = Color(0xFF330610),
        darkPrimaryContainer = Color(0xFF541423),
        darkOnPrimaryContainer = Color(0xFFFFE4E6),
        darkSecondary = Color(0xFFF472B6),
        darkOnSecondary = Color(0xFF330820),
        darkSecondaryContainer = Color(0xFF521536),
        darkOnSecondaryContainer = Color(0xFFFCE7F3),
        lightPrimary = Color(0xFFE11D48),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFFFE4E6),
        lightOnPrimaryContainer = Color(0xFF4C0818),
        lightSecondary = Color(0xFFDB2777),
        lightOnSecondary = Color(0xFFFFFFFF),
        lightSecondaryContainer = Color(0xFFFCE7F3),
        lightOnSecondaryContainer = Color(0xFF4D0B2A)
    )
}
