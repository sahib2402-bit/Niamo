package com.niamo.nmanager.settings

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min

data class NManagerThemeDefinition(
    val id: String,
    val name: String,
    val category: String,
    val isDark: Boolean,
    val primary: Long,
    val secondary: Long,
    val background: Long,
    val surface: Long,
    val surfaceVariant: Long,
    val toolbar: Long,
    val dialog: Long,
    val textPrimary: Long,
    val textSecondary: Long,
    val outline: Long,
    val outlineVariant: Long,
    val codeBackground: Long
)

data class CustomColorTheme(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val backgroundHex: Long,
    val accentHex: Long,
    val textHex: Long,
    val toolbarHex: Long,
    val dialogHex: Long
) {
    fun toThemeDefinition(): NManagerThemeDefinition {
        val bgColor = Color(backgroundHex)
        val txtColor = Color(textHex)
        val secondaryText = if (isDark) {
            blendColor(bgColor, txtColor, 0.65f)
        } else {
            blendColor(bgColor, txtColor, 0.68f)
        }
        val surface = if (isDark) blendColor(bgColor, Color.White, 0.05f) else blendColor(bgColor, Color.Black, 0.03f)
        val surfaceVar = if (isDark) blendColor(bgColor, Color.White, 0.10f) else blendColor(bgColor, Color.Black, 0.07f)
        val outline = if (isDark) blendColor(bgColor, Color.White, 0.22f) else blendColor(bgColor, Color.Black, 0.18f)
        val outlineVar = if (isDark) blendColor(bgColor, Color.White, 0.12f) else blendColor(bgColor, Color.Black, 0.10f)
        val codeBg = if (isDark) blendColor(bgColor, Color.Black, 0.25f) else blendColor(bgColor, Color.Black, 0.04f)
        return NManagerThemeDefinition(
            id = "custom:$id",
            name = name,
            category = "Custom",
            isDark = isDark,
            primary = accentHex,
            secondary = colorToHexLong(blendColor(Color(accentHex), txtColor, 0.25f)),
            background = backgroundHex,
            surface = colorToHexLong(surface),
            surfaceVariant = colorToHexLong(surfaceVar),
            toolbar = toolbarHex,
            dialog = dialogHex,
            textPrimary = textHex,
            textSecondary = colorToHexLong(secondaryText),
            outline = colorToHexLong(outline),
            outlineVariant = colorToHexLong(outlineVar),
            codeBackground = colorToHexLong(codeBg)
        )
    }
}

object ThemeCatalog {
    const val DEFAULT_THEME_ID = "dark_carbon"

    val allThemes: List<NManagerThemeDefinition> = listOf(
        // 1. AMOLED Black
        NManagerThemeDefinition("amoled_black", "AMOLED Black", "Dark", true, 0xFF00E5FF, 0xFF38BDF8, 0xFF000000, 0xFF0A0A0C, 0xFF14161A, 0xFF050507, 0xFF16181D, 0xFFF8FAFC, 0xFF94A3B8, 0xFF262A33, 0xFF161A22, 0xFF030304),
        // 2. Midnight Blue
        NManagerThemeDefinition("midnight_blue", "Midnight Blue", "Dark", true, 0xFF38BDF8, 0xFF818CF8, 0xFF081020, 0xFF0D182D, 0xFF152544, 0xFF0A1426, 0xFF172747, 0xFFEAF2FF, 0xFF9BB0D3, 0xFF263F6B, 0xFF1A2C4E, 0xFF060D1A),
        // 3. Ocean Blue
        NManagerThemeDefinition("ocean_blue", "Ocean Blue", "Dark", true, 0xFF06B6D4, 0xFF22D3EE, 0xFF041C2C, 0xFF07283D, 0xFF0C3550, 0xFF052235, 0xFF0F3B58, 0xFFE0F7FA, 0xFF8CC2D6, 0xFF1C577A, 0xFF113F5C, 0xFF031420),
        // 4. Royal Purple
        NManagerThemeDefinition("royal_purple", "Royal Purple", "Vibrant", true, 0xFFC084FC, 0xFFE879F9, 0xFF120822, 0xFF1B0E32, 0xFF271645, 0xFF170B2B, 0xFF2B194C, 0xFFF3E8FF, 0xFFC4B5FD, 0xFF4C2B7E, 0xFF341B5B, 0xFF0C0518),
        // 5. Crimson Red
        NManagerThemeDefinition("crimson_red", "Crimson Red", "Vibrant", true, 0xFFF43F5E, 0xFFFB7185, 0xFF1A070B, 0xFF260C12, 0xFF35131B, 0xFF200A0F, 0xFF3A161F, 0xFFFFECEF, 0xFFE2A2AE, 0xFF632331, 0xFF451621, 0xFF120407),
        // 6. Emerald Green
        NManagerThemeDefinition("emerald_green", "Emerald Green", "Nature", true, 0xFF10B981, 0xFF34D399, 0xFF061A14, 0xFF0B261E, 0xFF11352A, 0xFF09211A, 0xFF143D31, 0xFFE6FFF6, 0xFF8AD1B8, 0xFF205E4B, 0xFF154235, 0xFF04120E),
        // 7. Cyberpunk Neon
        NManagerThemeDefinition("cyberpunk_neon", "Cyberpunk Neon", "Vibrant", true, 0xFFFF2E97, 0xFF00F5D4, 0xFF090616, 0xFF120C28, 0xFF1E143D, 0xFF0E0920, 0xFF221747, 0xFFFDF2F8, 0xFF9FB8FF, 0xFF492B80, 0xFF2D1B54, 0xFF06040E),
        // 8. Sunset Orange
        NManagerThemeDefinition("sunset_orange", "Sunset Orange", "Vibrant", true, 0xFFFB923C, 0xFFFACC15, 0xFF1A0F07, 0xFF26170C, 0xFF352112, 0xFF20130A, 0xFF3C2514, 0xFFFFF3E6, 0xFFE0B490, 0xFF6A4020, 0xFF4A2B14, 0xFF120A04),
        // 9. Rose Pink
        NManagerThemeDefinition("rose_pink", "Rose Pink", "Vibrant", true, 0xFFF472B6, 0xFFFB7185, 0xFF1B0A14, 0xFF27101E, 0xFF36182A, 0xFF210D19, 0xFF3D1B30, 0xFFFDF2F8, 0xFFE0A3C3, 0xFF6B2D50, 0xFF4A1D37, 0xFF13060D),
        // 9b. White & Violet
        NManagerThemeDefinition("white_violet", "White & Violet", "Light", false, 0xFF7C3AED, 0xFF9333EA, 0xFFF8F6FF, 0xFFFFFFFF, 0xFFF1ECFE, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF1E1B2E, 0xFF5B5470, 0xFFD6CCF0, 0xFFE9E2FA, 0xFFFAF8FF),
        // 10. Arctic White
        NManagerThemeDefinition("arctic_white", "Arctic White", "Light", false, 0xFF0284C7, 0xFF0EA5E9, 0xFFF8FAFC, 0xFFFFFFFF, 0xFFEEF2F6, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0F172A, 0xFF475569, 0xFFCBD5E1, 0xFFE2E8F0, 0xFFF1F5F9),
        // 11. Silver Glass
        NManagerThemeDefinition("silver_glass", "Silver Glass", "Glass", true, 0xFFE2E8F0, 0xFF93C5FD, 0xFF14181F, 0xFF1D232D, 0xFF28303D, 0xFF1A2029, 0xFF2C3544, 0xFFF1F5F9, 0xFFA7B4C7, 0xFF455266, 0xFF313B4B, 0xFF0F1218),
        // 12. Frosted Glass
        NManagerThemeDefinition("frosted_glass", "Frosted Glass", "Glass", true, 0xFF7DD3FC, 0xFFA5B4FC, 0xFF111827, 0xFF19243A, 0xFF22314D, 0xFF162033, 0xFF263757, 0xFFF0F9FF, 0xFF9DB6D9, 0xFF3B527A, 0xFF2A3B59, 0xFF0C1220),
        // 13. Material You
        NManagerThemeDefinition("material_you", "Material You", "Modern", true, 0xFFD0BCFF, 0xFFCCC2DC, 0xFF141218, 0xFF1D1B20, 0xFF2B2930, 0xFF1A181E, 0xFF2E2C34, 0xFFE6E0E9, 0xFFCAC4D0, 0xFF49454F, 0xFF36343B, 0xFF100E13),
        // 14. Minimal Light
        NManagerThemeDefinition("minimal_light", "Minimal Light", "Light", false, 0xFF18181B, 0xFF3F3F46, 0xFFF4F4F5, 0xFFFFFFFF, 0xFFE4E4E7, 0xFFFAFAFA, 0xFFFFFFFF, 0xFF09090B, 0xFF52525B, 0xFFD4D4D8, 0xFFE4E4E7, 0xFFF4F4F5),
        // 15. Dark Carbon
        NManagerThemeDefinition("dark_carbon", "Dark Carbon", "Dark", true, 0xFF4BA3FF, 0xFF38BDF8, 0xFF181818, 0xFF212121, 0xFF2B2B2B, 0xFF1E1E1E, 0xFF2B2B2B, 0xFFE6E6E6, 0xFF9A9A9A, 0xFF3D3D3D, 0xFF2A2A2A, 0xFF141414),
        // 16. Gold Premium
        NManagerThemeDefinition("gold_premium", "Gold Premium", "Luxury", true, 0xFFF5C451, 0xFFD4AF37, 0xFF0E0C08, 0xFF17130C, 0xFF221C12, 0xFF14100A, 0xFF262014, 0xFFFAF3E0, 0xFFC8B48A, 0xFF524326, 0xFF382D18, 0xFF0A0805),
        // 17. Titanium
        NManagerThemeDefinition("titanium", "Titanium", "Luxury", true, 0xFF94A3B8, 0xFFCBD5E1, 0xFF111316, 0xFF1A1D22, 0xFF252930, 0xFF16191D, 0xFF282D35, 0xFFECF0F5, 0xFF9AA5B4, 0xFF3E4652, 0xFF2D333C, 0xFF0C0E11),
        // 18. Matrix Green
        NManagerThemeDefinition("matrix_green", "Matrix Green", "Retro", true, 0xFF00FF66, 0xFF10B981, 0xFF020B04, 0xFF06160A, 0xFF0C2412, 0xFF041208, 0xFF0E2915, 0xFFD9FFE6, 0xFF66C285, 0xFF1B572D, 0xFF113B1E, 0xFF010803),
        // 19. Galaxy
        NManagerThemeDefinition("galaxy", "Galaxy", "Vibrant", true, 0xFFA78BFA, 0xFF38BDF8, 0xFF07051A, 0xFF100C2B, 0xFF1A1440, 0xFF0C0922, 0xFF1E184A, 0xFFF0ECFF, 0xFFAFA2DF, 0xFF3A2F7A, 0xFF271F57, 0xFF050312),
        // 20. Lavender
        NManagerThemeDefinition("lavender", "Lavender", "Light", false, 0xFF7C3AED, 0xFF8B5CF6, 0xFFF5F3FF, 0xFFFFFFFF, 0xFFEDE9FE, 0xFFFAF8FF, 0xFFFFFFFF, 0xFF2E1065, 0xFF6D28D9, 0xFFC4B5FD, 0xFFDDD6FE, 0xFFEDE9FE),
        // 21. Deep Teal
        NManagerThemeDefinition("deep_teal", "Deep Teal", "Nature", true, 0xFF14B8A6, 0xFF2DD4BF, 0xFF041819, 0xFF082426, 0xFF0E3235, 0xFF061F21, 0xFF113A3D, 0xFFE6FFFC, 0xFF81C7C2, 0xFF1D5C61, 0xFF134044, 0xFF031112),
        // 22. Solarized
        NManagerThemeDefinition("solarized", "Solarized", "Retro", true, 0xFF2AA198, 0xFFB58900, 0xFF002B36, 0xFF073642, 0xFF0D4352, 0xFF04303B, 0xFF0F4A59, 0xFFEEE8D5, 0xFF93A1A1, 0xFF2C5C69, 0xFF174552, 0xFF00212B),
        // 23. Monochrome
        NManagerThemeDefinition("monochrome", "Monochrome", "Minimal", true, 0xFFFFFFFF, 0xFFBDBDBD, 0xFF0D0D0D, 0xFF181818, 0xFF242424, 0xFF121212, 0xFF262626, 0xFFF5F5F5, 0xFFA3A3A3, 0xFF404040, 0xFF2B2B2B, 0xFF080808),
        // 24. Retro Terminal
        NManagerThemeDefinition("retro_terminal", "Retro Terminal", "Retro", true, 0xFFFFB000, 0xFFFFD54F, 0xFF0D0902, 0xFF171004, 0xFF241907, 0xFF120D03, 0xFF291D09, 0xFFFFEAB3, 0xFFC8A04A, 0xFF5C4314, 0xFF3D2C0D, 0xFF080601),
        // 25. Cherry Blossom
        NManagerThemeDefinition("cherry_blossom", "Cherry Blossom", "Light", false, 0xFFDB2777, 0xFFEC4899, 0xFFFFF1F5, 0xFFFFFFFF, 0xFFFCE7F3, 0xFFFFF7FA, 0xFFFFFFFF, 0xFF4C0519, 0xFF9D174D, 0xFFFBCFE8, 0xFFFCE7F3, 0xFFFFE4EC),
        // 26. Sky Blue
        NManagerThemeDefinition("sky_blue", "Sky Blue", "Light", false, 0xFF0369A1, 0xFF0284C7, 0xFFF0F9FF, 0xFFFFFFFF, 0xFFE0F2FE, 0xFFF5FBFF, 0xFFFFFFFF, 0xFF0C4A6E, 0xFF0369A1, 0xFFBAE6FD, 0xFFE0F2FE, 0xFFE8F5FE),
        // 27. Obsidian
        NManagerThemeDefinition("obsidian", "Obsidian", "Dark", true, 0xFF818CF8, 0xFFA78BFA, 0xFF0B0B10, 0xFF14141C, 0xFF1E1E2A, 0xFF101017, 0xFF222230, 0xFFECEEF8, 0xFF989BB8, 0xFF34344D, 0xFF242436, 0xFF07070B),
        // 28. Aurora
        NManagerThemeDefinition("aurora", "Aurora", "Nature", true, 0xFF2DD4BF, 0xFFA78BFA, 0xFF071318, 0xFF0D2028, 0xFF142E3A, 0xFF0A1A21, 0xFF183645, 0xFFE6FFF9, 0xFF88C2C8, 0xFF245463, 0xFF183B47, 0xFF040D11),
        // 29. Midnight Violet
        NManagerThemeDefinition("midnight_violet", "Midnight Violet", "Dark", true, 0xFFA855F7, 0xFFC084FC, 0xFF0F091C, 0xFF18102B, 0xFF23183D, 0xFF140C24, 0xFF271B45, 0xFFF3ECFF, 0xFFB09CD9, 0xFF422E73, 0xFF2D1F52, 0xFF0A0614),
        // 30. Crystal Glass
        NManagerThemeDefinition("crystal_glass", "Crystal Glass", "Glass", true, 0xFF38BDF8, 0xFF67E8F9, 0xFF061321, 0xFF0C2036, 0xFF142F4D, 0xFF091A2B, 0xFF18385C, 0xFFEBF8FF, 0xFF94C5E0, 0xFF295680, 0xFF1A3C5C, 0xFF040D17),
        // 31. Nordic Slate (Bonus)
        NManagerThemeDefinition("nordic_slate", "Nordic Slate", "Minimal", true, 0xFF88C0D0, 0xFF81A1C1, 0xFF2E3440, 0xFF3B4252, 0xFF434C5E, 0xFF343A46, 0xFF434C5E, 0xFFECEFF4, 0xFFD8DEE9, 0xFF5E6B82, 0xFF4C566A, 0xFF272C36),
        // 32. Forest Pine (Bonus)
        NManagerThemeDefinition("forest_pine", "Forest Pine", "Nature", true, 0xFF4ADE80, 0xFF86EFAC, 0xFF0A160E, 0xFF112116, 0xFF193020, 0xFF0E1B12, 0xFF1D3825, 0xFFECFDF3, 0xFF95C4A5, 0xFF2A5437, 0xFF1D3B26, 0xFF070F0A),
        // 33. Pearl Violet (New)
        NManagerThemeDefinition("pearl_violet", "Pearl Violet", "Light", false, 0xFF6D28D9, 0xFF8B5CF6, 0xFFFAF9FF, 0xFFFFFFFF, 0xFFF3EEFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF1A1429, 0xFF5D5278, 0xFFD9CCF5, 0xFFECE6FC, 0xFFF6F3FF),
        // 34. Electric Indigo (New)
        NManagerThemeDefinition("electric_indigo", "Electric Indigo", "Vibrant", true, 0xFF6366F1, 0xFF818CF8, 0xFF090B1A, 0xFF11142B, 0xFF1B1F40, 0xFF0D1023, 0xFF1E2347, 0xFFEEF0FF, 0xFFA2AAF0, 0xFF363E7A, 0xFF232954, 0xFF060814),
        // 35. Quartz Rose (New)
        NManagerThemeDefinition("quartz_rose", "Quartz Rose", "Light", false, 0xFFBE185D, 0xFF7C3AED, 0xFFFFF8FA, 0xFFFFFFFF, 0xFFFDF0F5, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF2D1220, 0xFF7A4B63, 0xFFF2D0E0, 0xFFF8E3EC, 0xFFFFF5F8),
        // 36. Velvet Plum (New)
        NManagerThemeDefinition("velvet_plum", "Velvet Plum", "Luxury", true, 0xFFD946EF, 0xFFA855F7, 0xFF130916, 0xFF1E0F23, 0xFF2B1733, 0xFF190C1E, 0xFF2F1938, 0xFFFAE8FF, 0xFFD3A4E0, 0xFF5B2D6E, 0xFF3E1E4D, 0xFF0D0610),
        // 37. Glacier Mint (New)
        NManagerThemeDefinition("glacier_mint", "Glacier Mint", "Light", false, 0xFF0D9488, 0xFF14B8A6, 0xFFF2FBF9, 0xFFFFFFFF, 0xFFE3F5F2, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0E2926, 0xFF426E69, 0xFFB8DED8, 0xFFD4ECE8, 0xFFEEF8F6),
        // 38. Solar Flare (New)
        NManagerThemeDefinition("solar_flare", "Solar Flare", "Vibrant", true, 0xFFF97316, 0xFFFBBF24, 0xFF140C06, 0xFF1F130A, 0xFF2D1C0F, 0xFF1A1008, 0xFF332012, 0xFFFFF4EA, 0xFFD9B290, 0xFF663D1C, 0xFF452912, 0xFF0E0804),
        // 39. Frost Graphite (New)
        NManagerThemeDefinition("frost_graphite", "Frost Graphite", "Modern", true, 0xFFA5B4FC, 0xFF67E8F9, 0xFF101318, 0xFF181C24, 0xFF232833, 0xFF14171F, 0xFF262C38, 0xFFEFF3FA, 0xFF9EA9BC, 0xFF3E4759, 0xFF2B3240, 0xFF0B0D12),
        // 40. Paper Ivory (New)
        NManagerThemeDefinition("paper_ivory", "Paper Ivory", "Light", false, 0xFF5B21B6, 0xFF7C3AED, 0xFFFBF9F5, 0xFFFFFFFF, 0xFFF2EFE9, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF1F1B18, 0xFF665E57, 0xFFDED6CC, 0xFFECE6DF, 0xFFF7F4EF),
        // 41. Cyber Aqua (New)
        NManagerThemeDefinition("cyber_aqua", "Cyber Aqua", "Dark", true, 0xFF22D3EE, 0xFFA855F7, 0xFF041016, 0xFF081B24, 0xFF0E2936, 0xFF06151C, 0xFF113140, 0xFFE4FAFF, 0xFF83C0CE, 0xFF1E576B, 0xFF133B4A, 0xFF020B0F),
        // 42. Ultraviolet Core (New)
        NManagerThemeDefinition("ultraviolet_core", "Ultraviolet Core", "Vibrant", true, 0xFF9333EA, 0xFF38BDF8, 0xFF0A0618, 0xFF130B29, 0xFF1E123D, 0xFF0F0921, 0xFF221445, 0xFFF5EEFF, 0xFFB8A2DB, 0xFF472B80, 0xFF301C59, 0xFF060410),
        // 14 Brand-New Premium Edition Themes
        NManagerThemeDefinition("minimal_white_pro", "Minimal White", "Premium", false, 0xFF111827, 0xFF4B5563, 0xFFFFFFFF, 0xFFFAFAFA, 0xFFF1F5F9, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0F172A, 0xFF64748B, 0xFFE2E8F0, 0xFFF1F5F9, 0xFFF8FAFC),
        NManagerThemeDefinition("midnight_black_pro", "Midnight Black", "Premium", true, 0xFF60A5FA, 0xFF38BDF8, 0xFF030407, 0xFF0B0D14, 0xFF121622, 0xFF07090E, 0xFF161A28, 0xFFF1F5F9, 0xFF94A3B8, 0xFF232A3E, 0xFF161B29, 0xFF020305),
        NManagerThemeDefinition("royal_obsidian", "Royal Obsidian", "Luxury", true, 0xFF8B5CF6, 0xFFD4AF37, 0xFF09070F, 0xFF120E1D, 0xFF1D172E, 0xFF0D0A16, 0xFF221B36, 0xFFF5F3FF, 0xFFB6ABC9, 0xFF3D315C, 0xFF28203F, 0xFF06050B),
        NManagerThemeDefinition("frosted_glass_pro", "Frosted Glass Pro", "Glass", false, 0xFF0284C7, 0xFF6366F1, 0xFFEEF2F9, 0xFFF8FAFE, 0xFFE2E8F4, 0xFFF5F8FD, 0xFFFFFFFF, 0xFF0F172A, 0xFF475569, 0xFFCBD5E1, 0xFFE2E8F0, 0xFFEBF0F7),
        NManagerThemeDefinition("champagne_gold_pro", "Champagne Gold", "Luxury", true, 0xFFEAB308, 0xFFFDE68A, 0xFF12100B, 0xFF1C1810, 0xFF272116, 0xFF16130D, 0xFF2E271A, 0xFFFEF9E7, 0xFFCBBBA0, 0xFF544730, 0xFF382F1F, 0xFF0B0A07),
        NManagerThemeDefinition("arctic_silver", "Arctic Silver", "Minimal", false, 0xFF334155, 0xFF64748B, 0xFFF1F5F9, 0xFFF8FAFC, 0xFFE2E8F0, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0F172A, 0xFF475569, 0xFFCBD5E1, 0xFFDEE5EE, 0xFFEAF0F6),
        NManagerThemeDefinition("deep_ocean_pro", "Deep Ocean", "Nature", true, 0xFF0EA5E9, 0xFF2DD4BF, 0xFF03111B, 0xFF071D2C, 0xFF0D2B40, 0xFF051724, 0xFF10324A, 0xFFE0F2FE, 0xFF7FB3CE, 0xFF1E4C6B, 0xFF12344B, 0xFF020B12),
        NManagerThemeDefinition("emerald_classic", "Emerald Classic", "Nature", true, 0xFF059669, 0xFF34D399, 0xFF071410, 0xFF0D211A, 0xFF153026, 0xFF0A1B15, 0xFF18382D, 0xFFECFDF5, 0xFF8CC4AD, 0xFF215241, 0xFF163A2E, 0xFF040E0B),
        NManagerThemeDefinition("burgundy_luxury", "Burgundy Luxury", "Luxury", true, 0xFFE11D48, 0xFFFDA4AF, 0xFF18070D, 0xFF240D15, 0xFF33141F, 0xFF1D0911, 0xFF3A1824, 0xFFFFF1F2, 0xFFD99BA6, 0xFF662436, 0xFF471825, 0xFF100509),
        NManagerThemeDefinition("carbon_graphite", "Carbon Graphite", "Minimal", true, 0xFF38BDF8, 0xFF94A3B8, 0xFF121316, 0xFF1A1C20, 0xFF25282E, 0xFF16181C, 0xFF292D34, 0xFFF1F5F9, 0xFF94A3B8, 0xFF3A3F4A, 0xFF262A32, 0xFF0D0E10),
        NManagerThemeDefinition("soft_lavender_pro", "Soft Lavender", "Light", false, 0xFF7C3AED, 0xFFA78BFA, 0xFFF8F5FF, 0xFFFFFFFF, 0xFFEEE8FD, 0xFFFCFaff, 0xFFFFFFFF, 0xFF241642, 0xFF6B5B8E, 0xFFD8CDF2, 0xFFEBE4FA, 0xFFF4F0FC),
        NManagerThemeDefinition("modern_classic", "Modern Classic", "Modern", false, 0xFF1D4ED8, 0xFF3B82F6, 0xFFF7F8FA, 0xFFFFFFFF, 0xFFECeff4, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF111827, 0xFF4B5563, 0xFFD1D5DB, 0xFFE5E7EB, 0xFFF3F4F6),
        NManagerThemeDefinition("minimal_monochrome", "Minimal Monochrome", "Minimal", false, 0xFF000000, 0xFF525252, 0xFFFAFAFA, 0xFFFFFFFF, 0xFFEEEEEE, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0A0A0A, 0xFF525252, 0xFFD4D4D4, 0xFFE5E5E5, 0xFFF5F5F5),
        NManagerThemeDefinition("premium_dark_glass", "Premium Dark Glass", "Glass", true, 0xFFA78BFA, 0xFF38BDF8, 0xFF0D1017, 0xFF151A25, 0xFF1F2636, 0xFF11151E, 0xFF242C3E, 0xFFF8FAFC, 0xFF9AA7BC, 0xFF3A4661, 0xFF273044, 0xFF090C11)
    )

    fun resolveTheme(
        themeId: String,
        fallbackMode: AppThemeMode,
        customThemes: List<CustomColorTheme>
    ): NManagerThemeDefinition {
        if (themeId.startsWith("custom:")) {
            val cid = themeId.removePrefix("custom:")
            customThemes.firstOrNull { it.id == cid }?.let { return it.toThemeDefinition() }
        }
        allThemes.firstOrNull { it.id == themeId }?.let { return it }
        return when (fallbackMode) {
            AppThemeMode.NAVY_CYAN -> allThemes.first { it.id == "midnight_blue" }
            AppThemeMode.AMOLED -> allThemes.first { it.id == "amoled_black" }
            AppThemeMode.LIGHT -> allThemes.first { it.id == "arctic_white" }
            AppThemeMode.DARK -> allThemes.first { it.id == "dark_carbon" }
        }
    }
}

fun colorToHexString(color: Color): String {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

fun colorToHexLong(color: Color): Long {
    val a = (color.alpha * 255f).toInt().coerceIn(0, 255)
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return ((a.toLong() and 0xFFL) shl 24) or
        ((r.toLong() and 0xFFL) shl 16) or
        ((g.toLong() and 0xFFL) shl 8) or
        (b.toLong() and 0xFFL)
}

fun parseHexColor(hex: String): Color? {
    val clean = hex.trim().removePrefix("#")
    return when (clean.length) {
        6 -> clean.toLongOrNull(16)?.let { Color(0xFF000000L or it) }
        8 -> clean.toLongOrNull(16)?.let { Color(it) }
        else -> null
    }
}

fun colorToHsl(color: Color): Triple<Float, Float, Float> {
    val r = color.red
    val g = color.green
    val b = color.blue
    val maxVal = max(r, max(g, b))
    val minVal = min(r, min(g, b))
    val delta = maxVal - minVal
    val l = (maxVal + minVal) / 2f
    val s = if (delta == 0f) 0f else delta / (1f - kotlin.math.abs(2f * l - 1f))
    val h = when {
        delta == 0f -> 0f
        maxVal == r -> 60f * (((g - b) / delta) % 6f)
        maxVal == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return Triple(h, s, l)
}

fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val lig = l.coerceIn(0f, 1f)
    val c = (1f - kotlin.math.abs(2f * lig - 1f)) * sat
    val x = c * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
    val m = lig - c / 2f
    val (r1, g1, b1) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r1 + m, g1 + m, b1 + m, 1f)
}

fun blendColor(a: Color, b: Color, ratio: Float): Color {
    val t = ratio.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * t,
        green = a.green + (b.green - a.green) * t,
        blue = a.blue + (b.blue - a.blue) * t,
        alpha = 1f
    )
}

fun contrastingOnColor(bg: Color): Color {
    val lum = 0.2126f * bg.red + 0.7152f * bg.green + 0.0722f * bg.blue
    return if (lum > 0.55f) Color(0xFF0A0F18) else Color(0xFFFFFFFF)
}
