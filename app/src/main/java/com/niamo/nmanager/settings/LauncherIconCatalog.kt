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
        ),
        // 10 additional White & Violet / Studio brand logos for splash & in-app branding
        AppLogoDesign("violet_core", "Violet Core", "Studio Light", "Clean white canvas with electric violet monogram core.", R.drawable.img_logo_minimal_1797613245197, "com.example.LauncherDefault", 0xFF7C3AED, 0xFFF8F6FF),
        AppLogoDesign("aurora_prism", "Aurora Prism", "Luminous", "Teal-to-violet aurora refraction crest.", R.drawable.img_logo_crystal_1797613247056, "com.example.LauncherCrystal", 0xFF2DD4BF, 0xFF06161C),
        AppLogoDesign("plasma_pulse", "Plasma Pulse", "Energy", "High-contrast magenta plasma wave monogram.", R.drawable.img_logo_neon_1797613248867, "com.example.LauncherNeon", 0xFFD946EF, 0xFF14071F),
        AppLogoDesign("obsidian_violet", "Obsidian Violet", "Pro Dark", "Matte obsidian badge accented with ultraviolet glow.", R.drawable.img_logo_amoled_1797613272677, "com.example.LauncherAmoled", 0xFFA855F7, 0xFF090612),
        AppLogoDesign("royal_crest", "Royal Crest", "Sculpted", "Deep royal indigo layered N emblem.", R.drawable.img_logo_3d_1797613272968, "com.example.Launcher3D", 0xFF6366F1, 0xFF0C0F24),
        AppLogoDesign("pearl_glass", "Pearl Glass", "Frosted Light", "Soft frosted glass monogram on crisp pearl white.", R.drawable.img_logo_glass_1797613247832, "com.example.LauncherGlass", 0xFF8B5CF6, 0xFFFAF9FF),
        AppLogoDesign("sunset_ember", "Sunset Ember", "Warm Fluid", "Amber and coral gradient emblem with soft bevel.", R.drawable.img_logo_gradient_1797613271930, "com.example.LauncherGradient", 0xFFFB923C, 0xFF1C0E07),
        AppLogoDesign("cyber_matrix", "Cyber Matrix", "Circuit", "Emerald matrix traces on pitch carbon.", R.drawable.img_logo_cyberpunk_1797613302119, "com.example.LauncherCyberpunk", 0xFF10B981, 0xFF04140D),
        AppLogoDesign("brushed_silver", "Brushed Silver", "Precision", "Anodized silver metallic N emblem.", R.drawable.img_logo_titanium_1797613273426, "com.example.LauncherTitanium", 0xFFE2E8F0, 0xFF151921),
        AppLogoDesign("champagne_gold", "Champagne Gold", "Executive", "Warm champagne gold geometric crest.", R.drawable.img_logo_gold_1797613298937, "com.example.LauncherGold", 0xFFFACC15, 0xFF120F07),
        // 14 brand-new transparent vector logos (zero white box, edge-to-edge scaling)
        AppLogoDesign("v2_minimal_premium", "Minimal Premium", "Transparent Vector", "Sharp angled violet monogram with floating diamond accent.", R.drawable.ic_logo_v2_minimal_premium, "com.example.LauncherMinimal", 0xFF7C3AED, 0xFF120F1C),
        AppLogoDesign("v2_luxury_monogram", "Luxury Monogram", "Gold Crest", "Double-diamond hairline gold frame enclosing sculpted N.", R.drawable.ic_logo_v2_luxury_monogram, "com.example.LauncherGold", 0xFFD4AF37, 0xFF0E0C07),
        AppLogoDesign("v2_elegant_lettermark", "Elegant Lettermark", "Calligraphy", "Flowing indigo ribbon lettermark with azure accent crown.", R.drawable.ic_logo_v2_elegant_lettermark, "com.example.Launcher3D", 0xFF6366F1, 0xFF0A0D1D),
        AppLogoDesign("v2_classic_emblem", "Classic Emblem", "Heraldic", "Slate architectural shield framed in crisp platinum.", R.drawable.ic_logo_v2_classic_emblem, "com.example.LauncherTitanium", 0xFFCBD5E1, 0xFF0F172A),
        AppLogoDesign("v2_modern_geometric", "Modern Geometric", "Isometric", "Interlocking sky, indigo, and violet geometric prisms.", R.drawable.ic_logo_v2_modern_geometric, "com.example.LauncherCrystal", 0xFF38BDF8, 0xFF071324),
        AppLogoDesign("v2_abstract_symbol", "Abstract Symbol", "Fluid Wave", "Continuous teal ribbon wave echoing an abstract N.", R.drawable.ic_logo_v2_abstract_symbol, "com.example.LauncherAbstract", 0xFF14B8A6, 0xFF05181A),
        AppLogoDesign("v2_royal_crest", "Royal Crest", "Imperial", "Crown-topped deep royal violet shield with gold trim.", R.drawable.ic_logo_v2_royal_crest, "com.example.Launcher3D", 0xFFF5C451, 0xFF120822),
        AppLogoDesign("v2_chrome_metallic", "Chrome Metallic", "Brushed Steel", "Multi-faceted polished chrome and gunmetal N emblem.", R.drawable.ic_logo_v2_chrome_metallic, "com.example.LauncherTitanium", 0xFFE2E8F0, 0xFF111318),
        AppLogoDesign("v2_soft_gradient", "Soft Gradient", "Modern Pill", "Rounded pill strokes blending lavender, indigo, and sky.", R.drawable.ic_logo_v2_soft_gradient, "com.example.LauncherGradient", 0xFFA855F7, 0xFF110D22),
        AppLogoDesign("v2_glass_crystal", "Glass Crystal", "Translucent", "Faceted translucent cyan crystal hexagon with crisp core.", R.drawable.ic_logo_v2_glass_crystal, "com.example.LauncherGlass", 0xFF7DD3FC, 0xFF081426),
        AppLogoDesign("v2_minimal_line_art", "Minimal Line Art", "Hairline", "Architectural thin-stroke N between twin horizon rules.", R.drawable.ic_logo_v2_minimal_line_art, "com.example.LauncherMinimal", 0xFF94A3B8, 0xFF121418),
        AppLogoDesign("v2_tech_identity", "Tech Identity", "Circuit Hex", "Hexagonal emerald node matrix with luminous terminals.", R.drawable.ic_logo_v2_tech_identity, "com.example.LauncherCyberpunk", 0xFF10B981, 0xFF04140D),
        AppLogoDesign("v2_refined_signature", "Refined Signature", "Expressive", "Sweeping crimson brush monogram with underline flourish.", R.drawable.ic_logo_v2_refined_signature, "com.example.LauncherGradient", 0xFFF43F5E, 0xFF1A070C),
        AppLogoDesign("v2_premium_dark", "Premium Dark Edition", "Obsidian", "Matte obsidian hexagon lit by sharp ultraviolet edges.", R.drawable.ic_logo_v2_premium_dark, "com.example.LauncherAmoled", 0xFF8B5CF6, 0xFF090810)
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

        val allAliases = (listOf(DEFAULT_ALIAS_CLASS) + logos.map { it.aliasClassName }).distinct()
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
