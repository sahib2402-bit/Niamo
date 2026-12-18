package com.niamo.nmanager.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class NManagerSemanticColors(
    val isDark: Boolean,
    val paneBackground: Color,
    val paneActiveBorder: Color,
    val paneInactiveBorder: Color,
    val toolbarSurface: Color,
    val codeBackground: Color,
    val codeGutter: Color,
    val syntaxKeyword: Color,
    val syntaxString: Color,
    val syntaxNumber: Color,
    val syntaxComment: Color,
    val syntaxType: Color,
    val diffAddedBg: Color,
    val diffRemovedBg: Color,
    val diffChangedBg: Color,
    val success: Color,
    val warning: Color,
    val folderCyan: Color,
    val folderAmber: Color,
    val folderEmerald: Color,
    val folderViolet: Color,
    val folderRose: Color,
    val folderBlue: Color,
    val folderTeal: Color,
    val folderSlate: Color
)

val LocalNManagerColors = staticCompositionLocalOf {
    NManagerSemanticColors(
        isDark = true,
        paneBackground = Color(0xFF0C1527),
        paneActiveBorder = Color(0xFF00E5FF),
        paneInactiveBorder = Color(0xFF1D2D4D),
        toolbarSurface = Color(0xFF101D35),
        codeBackground = Color(0xFF070E1B),
        codeGutter = Color(0xFF0D172B),
        syntaxKeyword = Color(0xFF38BDF8),
        syntaxString = Color(0xFF34D399),
        syntaxNumber = Color(0xFFFBBF24),
        syntaxComment = Color(0xFF64748B),
        syntaxType = Color(0xFFC084FC),
        diffAddedBg = Color(0x2810B981),
        diffRemovedBg = Color(0x28F43F5E),
        diffChangedBg = Color(0x28F59E0B),
        success = Color(0xFF10B981),
        warning = Color(0xFFF59E0B),
        folderCyan = Color(0xFF00E5FF),
        folderAmber = Color(0xFFF59E0B),
        folderEmerald = Color(0xFF10B981),
        folderViolet = Color(0xFF8B5CF6),
        folderRose = Color(0xFFF43F5E),
        folderBlue = Color(0xFF3B82F6),
        folderTeal = Color(0xFF14B8A6),
        folderSlate = Color(0xFF64748B)
    )
}
