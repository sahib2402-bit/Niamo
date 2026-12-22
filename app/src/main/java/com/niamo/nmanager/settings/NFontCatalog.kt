package com.niamo.nmanager.settings

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import java.io.File

enum class NFontCategory(val label: String) {
    ALL("All"),
    MODERN("Modern"),
    STYLISH("Stylish"),
    HANDWRITING("Handwriting"),
    GAMING("Gaming"),
    MONSTER("Monster"),
    FUTURISTIC("Futuristic"),
    CLEAN("Clean"),
    DECORATIVE("Decorative")
}

data class NFontProfile(
    val id: String,
    val name: String,
    val category: NFontCategory,
    val baseFamily: String,
    val styleHint: String,
    val weightHint: FontWeight = FontWeight.Normal,
    val italic: Boolean = false
)

/**
 * N Font catalog with 105 distinct font profiles across 8 categories plus custom TTF/OTF import.
 *
 * Note: Android apps can safely customize typography inside N Manager without root.
 * Changing fonts inside unrelated OS/third-party apps is not possible without system privileges.
 */
object NFontCatalog {
    const val SYSTEM_DEFAULT_ID = "system_default"
    const val CUSTOM_IMPORTED_ID = "custom_imported"

    private fun makeGroup(
        category: NFontCategory,
        baseFamily: String,
        names: List<String>,
        styleHint: String,
        weight: FontWeight = FontWeight.Normal,
        italic: Boolean = false
    ): List<NFontProfile> = names.mapIndexed { idx, name ->
        val slug = "${category.name.lowercase()}_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}_$idx"
        NFontProfile(slug, name, category, baseFamily, styleHint, weight, italic)
    }

    val allFonts: List<NFontProfile> = buildList {
        add(NFontProfile(SYSTEM_DEFAULT_ID, "System Default", NFontCategory.CLEAN, "sans-serif", "Native Android UI"))
        addAll(
            makeGroup(
                NFontCategory.MODERN, "sans-serif",
                listOf("Neo Sans", "Metro Flow", "Apex Grotesque", "Urban Grid", "Vector UI", "Nova Crisp", "Slate Sans", "Pulse Neo", "Vertex Light", "Aero Sans", "Kinetik", "Flux Sans", "Axis Pro", "Cloud Sans"),
                "Modern Sans"
            )
        )
        addAll(
            makeGroup(
                NFontCategory.STYLISH, "serif",
                listOf("Velvet Serif", "Luxe Editorial", "Mode Classic", "Aurum Display", "Vogue Line", "Noble Serif", "Atelier", "Prism Italic", "Sovereign", "Silk Type", "Opus Serif", "Regency", "Marquee"),
                "Stylish Serif", italic = false
            )
        )
        addAll(
            makeGroup(
                NFontCategory.HANDWRITING, "cursive",
                listOf("Ink Flow", "Brush Note", "Marker Script", "Pocket Pen", "Soft Cursive", "Ribbon Hand", "Diary Script", "Feather Ink", "Quick Sketch", "Studio Script", "Calligra Lite", "Warm Note", "Sunny Hand"),
                "Cursive Script"
            )
        )
        addAll(
            makeGroup(
                NFontCategory.GAMING, "monospace",
                listOf("Pixel Quest", "Arcade 8-Bit", "Respawn", "Boss Battle", "Crit Strike", "Arena HUD", "Turbo Console", "Raid Clan", "FPS Counter", "Dungeon Key", "Cyber Blade", "Loot Drop", "XP Core"),
                "Gaming Mono", weight = FontWeight.Medium
            )
        )
        addAll(
            makeGroup(
                NFontCategory.MONSTER, "serif",
                listOf("Abyss Claw", "Crypt Fang", "Gargoyle", "Venom Bite", "Hollow Bone", "Night Stalker", "Shadow Beast", "Grim Rune", "Dread Spire", "Blood Moon", "Cinder Horn", "Void Jaw", "Titan Roar"),
                "Bold Display", weight = FontWeight.Bold
            )
        )
        addAll(
            makeGroup(
                NFontCategory.FUTURISTIC, "monospace",
                listOf("Quantum Grid", "Chronos Tech", "Orbit UI", "Mech Core", "Laser HUD", "Starship", "Neural Net", "Synapse Mono", "Holo Display", "Ion Drive", "Vector X", "Warp Gate", "Pulse Matrix"),
                "Tech Mono"
            )
        )
        addAll(
            makeGroup(
                NFontCategory.CLEAN, "sans-serif-light",
                listOf("Airy Sans", "Paper Clean", "Minimal UI", "Clear Read", "Nordic Light", "Pure Slate", "Frost Type", "Calm Sans", "Crisp Note", "Whisper", "Open Air", "Zen Line", "Soft Read"),
                "Clean Light"
            )
        )
        addAll(
            makeGroup(
                NFontCategory.DECORATIVE, "sans-serif-condensed",
                listOf("Festival Pop", "Neon Ribbon", "Poster Bold", "Comic Spark", "Bubble Edge", "Stamp Ink", "Retro Sign", "Marquee Pop", "Carnival", "Headline X", "Sticker Box", "Banner Pro", "Chalk Art"),
                "Decorative Display", weight = FontWeight.SemiBold
            )
        )
    }

    fun resolveFontFamily(selectedFontId: String, customFontPath: String): FontFamily? {
        if (selectedFontId == CUSTOM_IMPORTED_ID && customFontPath.isNotBlank()) {
            val file = File(customFontPath)
            if (file.exists() && file.canRead()) {
                val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
                if (tf != null) return FontFamily(tf)
            }
        }
        if (selectedFontId == SYSTEM_DEFAULT_ID) return null
        val profile = allFonts.firstOrNull { it.id == selectedFontId } ?: return null
        return when (profile.baseFamily) {
            "monospace" -> FontFamily.Monospace
            "serif" -> FontFamily.Serif
            "cursive" -> FontFamily.Cursive
            "sans-serif-light" -> FontFamily.SansSerif
            "sans-serif-condensed" -> FontFamily.SansSerif
            else -> FontFamily.Default
        }
    }
}
