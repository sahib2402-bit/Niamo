package com.niamo.nmanager.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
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
    content: @Composable () -> Unit
) {
    val def = ThemeCatalog.resolveTheme(selectedThemeId, themeMode, customThemes)
    val resolvedPrimary = Color(customAccentHex ?: def.primary)
    val resolvedSecondary = Color(def.secondary)
    val animSpec = tween<Color>(durationMillis = 260)

    val primary = animateColorAsState(resolvedPrimary, animSpec, label = "primary").value
    val secondary = animateColorAsState(resolvedSecondary, animSpec, label = "secondary").value
    val background = animateColorAsState(Color(def.background), animSpec, label = "bg").value
    val surface = animateColorAsState(Color(def.surface), animSpec, label = "surface").value
    val surfaceVariant = animateColorAsState(Color(def.surfaceVariant), animSpec, label = "surfaceVar").value
    val toolbar = animateColorAsState(Color(def.toolbar), animSpec, label = "toolbar").value
    val dialog = animateColorAsState(Color(def.dialog), animSpec, label = "dialog").value
    val textPrimary = animateColorAsState(Color(def.textPrimary), animSpec, label = "textPrimary").value
    val textSecondary = animateColorAsState(Color(def.textSecondary), animSpec, label = "textSecondary").value
    val outline = animateColorAsState(Color(def.outline), animSpec, label = "outline").value
    val outlineVariant = animateColorAsState(Color(def.outlineVariant), animSpec, label = "outlineVar").value
    val codeBackground = animateColorAsState(Color(def.codeBackground), animSpec, label = "codeBg").value

    val onPrimary = contrastingOnColor(primary)
    val onSecondary = contrastingOnColor(secondary)

    val colorScheme = if (def.isDark) {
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

    val semanticColors = if (def.isDark) {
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

    CompositionLocalProvider(LocalNManagerColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NManagerTypography,
            shapes = NManagerShapes,
            content = content
        )
    }
}
