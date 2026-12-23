package com.niamo.nmanager.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.settings.AccentPreset
import com.niamo.nmanager.settings.AppThemeMode
import com.niamo.nmanager.settings.CustomColorTheme
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.settings.contrastingOnColor

private val NManagerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NManagerTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    accentPreset: AccentPreset = AccentPreset.CYAN,
    selectedThemeId: String = ThemeCatalog.DEFAULT_THEME_ID,
    customAccentHex: Long? = null,
    customThemes: List<CustomColorTheme> = emptyList(),
    customFontFamily: FontFamily? = null,
    content: @Composable () -> Unit
) {
    // Instant single-frame theme switching (avoids 30+ full-tree recompositions per toggle on 120Hz displays)
    val def = remember(selectedThemeId, themeMode, customThemes) {
        ThemeCatalog.resolveTheme(selectedThemeId, themeMode, customThemes)
    }

    val colorScheme = remember(def, customAccentHex) {
        val primary = Color(customAccentHex ?: def.primary)
        val secondary = Color(def.secondary)
        val background = Color(def.background)
        val surface = Color(def.surface)
        val surfaceVariant = Color(def.surfaceVariant)
        val toolbar = Color(def.toolbar)
        val dialog = Color(def.dialog)
        val textPrimary = Color(def.textPrimary)
        val textSecondary = Color(def.textSecondary)
        val outline = Color(def.outline)
        val outlineVariant = Color(def.outlineVariant)
        val onPrimary = contrastingOnColor(primary)
        val onSecondary = contrastingOnColor(secondary)

        if (def.isDark) {
            darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primary.copy(alpha = 0.20f),
                onPrimaryContainer = primary,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = surfaceVariant,
                onSecondaryContainer = textPrimary,
                tertiary = Color(0xFF34D399),
                background = background,
                onBackground = textPrimary,
                surface = surface,
                onSurface = textPrimary,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = textSecondary,
                surfaceContainer = toolbar,
                surfaceContainerHigh = dialog,
                surfaceContainerHighest = surfaceVariant,
                outline = outline,
                outlineVariant = outlineVariant,
                error = Color(0xFFFB7185),
                onError = Color(0xFF2A040C),
                errorContainer = Color(0xFF4C1120),
                onErrorContainer = Color(0xFFFFD9E1)
            )
        } else {
            lightColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primary.copy(alpha = 0.14f),
                onPrimaryContainer = primary,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = surfaceVariant,
                onSecondaryContainer = textPrimary,
                tertiary = Color(0xFF059669),
                background = background,
                onBackground = textPrimary,
                surface = surface,
                onSurface = textPrimary,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = textSecondary,
                surfaceContainer = toolbar,
                surfaceContainerHigh = dialog,
                surfaceContainerHighest = surfaceVariant,
                outline = outline,
                outlineVariant = outlineVariant,
                error = Color(0xFFE11D48),
                onError = Color.White,
                errorContainer = Color(0xFFFFE4E6),
                onErrorContainer = Color(0xFF881337)
            )
        }
    }

    val semanticColors = remember(def, customAccentHex) {
        val primary = Color(customAccentHex ?: def.primary)
        val background = Color(def.background)
        val surface = Color(def.surface)
        val surfaceVariant = Color(def.surfaceVariant)
        val toolbar = Color(def.toolbar)
        val textSecondary = Color(def.textSecondary)
        val outlineVariant = Color(def.outlineVariant)
        val codeBackground = Color(def.codeBackground)

        if (def.isDark) {
            NManagerSemanticColors(
                isDark = true,
                paneBackground = background,
                paneActiveBorder = primary,
                paneInactiveBorder = outlineVariant,
                toolbarSurface = toolbar,
                codeBackground = codeBackground,
                codeGutter = surfaceVariant.copy(alpha = 0.6f),
                syntaxKeyword = primary,
                syntaxString = Color(0xFF34D399),
                syntaxNumber = Color(0xFFFBBF24),
                syntaxComment = textSecondary.copy(alpha = 0.75f),
                syntaxType = Color(0xFFC084FC),
                diffAddedBg = Color(0x2B10B981),
                diffRemovedBg = Color(0x2BF43F5E),
                diffChangedBg = Color(0x2BF59E0B),
                success = Color(0xFF10B981),
                warning = Color(0xFFF59E0B),
                folderCyan = Color(0xFF00E5FF),
                folderAmber = Color(0xFFF59E0B),
                folderEmerald = Color(0xFF10B981),
                folderViolet = Color(0xFF8B5CF6),
                folderRose = Color(0xFFF43F5E),
                folderBlue = Color(0xFF3B82F6),
                folderTeal = Color(0xFF14B8A6),
                folderSlate = Color(0xFF94A3B8)
            )
        } else {
            NManagerSemanticColors(
                isDark = false,
                paneBackground = surface,
                paneActiveBorder = primary,
                paneInactiveBorder = outlineVariant,
                toolbarSurface = toolbar,
                codeBackground = codeBackground,
                codeGutter = surfaceVariant,
                syntaxKeyword = primary,
                syntaxString = Color(0xFF047857),
                syntaxNumber = Color(0xFFB45309),
                syntaxComment = textSecondary,
                syntaxType = Color(0xFF6D28D9),
                diffAddedBg = Color(0x2210B981),
                diffRemovedBg = Color(0x22E11D48),
                diffChangedBg = Color(0x22D97706),
                success = Color(0xFF059669),
                warning = Color(0xFFD97706),
                folderCyan = Color(0xFF0284C7),
                folderAmber = Color(0xFFD97706),
                folderEmerald = Color(0xFF059669),
                folderViolet = Color(0xFF6D28D9),
                folderRose = Color(0xFFE11D48),
                folderBlue = Color(0xFF2563EB),
                folderTeal = Color(0xFF0D9488),
                folderSlate = Color(0xFF475569)
            )
        }
    }

    val typography: Typography = remember(customFontFamily) {
        if (customFontFamily == null) NManagerTypography
        else NManagerTypography.copy(
            displayLarge = NManagerTypography.displayLarge.copy(fontFamily = customFontFamily),
            displayMedium = NManagerTypography.displayMedium.copy(fontFamily = customFontFamily),
            displaySmall = NManagerTypography.displaySmall.copy(fontFamily = customFontFamily),
            headlineLarge = NManagerTypography.headlineLarge.copy(fontFamily = customFontFamily),
            headlineMedium = NManagerTypography.headlineMedium.copy(fontFamily = customFontFamily),
            headlineSmall = NManagerTypography.headlineSmall.copy(fontFamily = customFontFamily),
            titleLarge = NManagerTypography.titleLarge.copy(fontFamily = customFontFamily),
            titleMedium = NManagerTypography.titleMedium.copy(fontFamily = customFontFamily),
            titleSmall = NManagerTypography.titleSmall.copy(fontFamily = customFontFamily),
            bodyLarge = NManagerTypography.bodyLarge.copy(fontFamily = customFontFamily),
            bodyMedium = NManagerTypography.bodyMedium.copy(fontFamily = customFontFamily),
            bodySmall = NManagerTypography.bodySmall.copy(fontFamily = customFontFamily),
            labelLarge = NManagerTypography.labelLarge.copy(fontFamily = customFontFamily),
            labelMedium = NManagerTypography.labelMedium.copy(fontFamily = customFontFamily),
            labelSmall = NManagerTypography.labelSmall.copy(fontFamily = customFontFamily)
        )
    }

    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !def.isDark
                controller.isAppearanceLightNavigationBars = !def.isDark
            }
        }
    }

    CompositionLocalProvider(LocalNManagerColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = NManagerShapes,
            content = content
        )
    }
}
