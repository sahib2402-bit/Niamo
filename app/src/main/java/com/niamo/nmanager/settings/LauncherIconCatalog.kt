package com.niamo.nmanager.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.R

data class AppLogoDesign(
    val id: String,
    val title: String,
    val styleTag: String,
    val description: String,
    val drawableRes: Int,
    val aliasClassName: String,
    val accentHex: Long,
    val splashBgHex: Long
)

object LauncherIconCatalog {
    const val DEFAULT_ID = "default"

    val logos: List<AppLogoDesign> = listOf(
        AppLogoDesign(
            id = "minimal",
            title = "Minimal",
            styleTag = "Swiss Vector",
            description = "Razor-sharp pure white geometric monogram on matte charcoal slate.",
            drawableRes = R.drawable.img_logo_minimal_1797613245197,
            aliasClassName = "com.example.LauncherMinimal",
            accentHex = 0xFFE5E7EB,
            splashBgHex = 0xFF16181A
        ),
        AppLogoDesign(
            id = "glass",
            title = "Glass",
            styleTag = "Glassmorphism",
            description = "Layered translucent acrylic glass with soft twilight indigo refraction.",
            drawableRes = R.drawable.img_logo_glass_1797613247832,
            aliasClassName = "com.example.LauncherGlass",
            accentHex = 0xFF93C5FD,
            splashBgHex = 0xFF141B33
        ),
        AppLogoDesign(
            id = "crystal",
            title = "Crystal",
            styleTag = "Faceted Prism",
            description = "Precision-cut sapphire and ice-cyan quartz prism on dark obsidian.",
            drawableRes = R.drawable.img_logo_crystal_1797613247056,
            aliasClassName = "com.example.LauncherCrystal",
            accentHex = 0xFF38BDF8,
            splashBgHex = 0xFF040914
        ),
        AppLogoDesign(
            id = "neon",
            title = "Neon",
            styleTag = "Luminous Tube",
            description = "Electric cyan and aqua dual neon ribbon glowing on deep void navy.",
            drawableRes = R.drawable.img_logo_neon_1797613248867,
            aliasClassName = "com.example.LauncherNeon",
            accentHex = 0xFF00F5D4,
            splashBgHex = 0xFF030712
        ),
        AppLogoDesign(
            id = "3d",
            title = "3D",
            styleTag = "Sculpted Ribbon",
            description = "Tactile extruded cobalt-indigo ceramic ribbon with soft studio shadows.",
            drawableRes = R.drawable.img_logo_3d_1797613272968,
            aliasClassName = "com.example.Launcher3D",
            accentHex = 0xFF6366F1,
            splashBgHex = 0xFF14161A
        ),
        AppLogoDesign(
            id = "gradient",
            title = "Gradient",
            styleTag = "Sunset Fluid",
            description = "Sweeping ribbon blending coral orange, magenta, and royal violet.",
            drawableRes = R.drawable.img_logo_gradient_1797613271930,
            aliasClassName = "com.example.LauncherGradient",
            accentHex = 0xFFF472B6,
            splashBgHex = 0xFF181D27
        ),
        AppLogoDesign(
            id = "amoled",
            title = "AMOLED",
            styleTag = "True Black",
            description = "Thin luminous platinum wireframe monogram on pure pitch-black void.",
            drawableRes = R.drawable.img_logo_amoled_1797613272677,
            aliasClassName = "com.example.LauncherAmoled",
            accentHex = 0xFFCBD5E1,
            splashBgHex = 0xFF000000
        ),
        AppLogoDesign(
            id = "titanium",
            title = "Titanium",
            styleTag = "Machined Metal",
            description = "Brushed aerospace titanium bevels over dark matte carbon weave.",
            drawableRes = R.drawable.img_logo_titanium_1797613273426,
            aliasClassName = "com.example.LauncherTitanium",
            accentHex = 0xFF94A3B8,
            splashBgHex = 0xFF111315
        ),
        AppLogoDesign(
            id = "gold",
            title = "Gold",
            styleTag = "Executive Luxury",
            description = "Sculpted brushed champagne gold monogram on obsidian velvet.",
            drawableRes = R.drawable.img_logo_gold_1797613298937,
            aliasClassName = "com.example.LauncherGold",
            accentHex = 0xFFF5C451,
            splashBgHex = 0xFF0B0A08
        ),
        AppLogoDesign(
            id = "cyberpunk",
            title = "Cyberpunk",
            styleTag = "Circuit Grid",
            description = "Angular circuit-trace N glowing in magenta and electric cyan.",
            drawableRes = R.drawable.img_logo_cyberpunk_1797613302119,
            aliasClassName = "com.example.LauncherCyberpunk",
            accentHex = 0xFFFF2E97,
            splashBgHex = 0xFF070812
        ),
        AppLogoDesign(
            id = "abstract",
            title = "Abstract",
            styleTag = "Origami Fold",
            description = "Interlocking teal, turquoise, and cobalt architectural ribbon folds.",
            drawableRes = R.drawable.img_logo_abstract_1797613300670,
            aliasClassName = "com.example.LauncherAbstract",
            accentHex = 0xFF2DD4BF,
            splashBgHex = 0xFF1C2430
        ),
        AppLogoDesign(
            id = "premium",
            title = "Premium",
            styleTag = "Liquid Chrome",
            description = "Chrome and deep sapphire emblem framed in a hairline platinum ring.",
            drawableRes = R.drawable.img_logo_premium_1797613304692,
            aliasClassName = "com.example.LauncherPremium",
            accentHex = 0xFF60A5FA,
            splashBgHex = 0xFF071127
        )
    )

    const val DEFAULT_ALIAS_CLASS = "com.example.LauncherDefault"

    fun findById(id: String): AppLogoDesign =
        logos.firstOrNull { it.id == id } ?: logos.first { it.id == "minimal" }

    fun findByIdOrNull(id: String): AppLogoDesign? =
        logos.firstOrNull { it.id == id }

    /**
     * Switches the active Android launcher icon using Activity Alias components.
     * Passing "default" restores the original default launcher icon alias.
     */
    fun applyLauncherIcon(context: Context, logoId: String): Result<String> = runCatching {
        val pm = context.packageManager
        val targetAlias = if (logoId == DEFAULT_ID) {
            DEFAULT_ALIAS_CLASS
        } else {
            findByIdOrNull(logoId)?.aliasClassName
                ?: throw IllegalArgumentException("Unknown logo design: $logoId")
        }

        val allAliases = listOf(DEFAULT_ALIAS_CLASS) + logos.map { it.aliasClassName }
        // Enable target first to avoid temporarily hiding all launcher icons
        pm.setComponentEnabledSetting(
            ComponentName(context, targetAlias),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        allAliases.filter { it != targetAlias }.forEach { alias ->
            pm.setComponentEnabledSetting(
                ComponentName(context, alias),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        targetAlias
    }
}
