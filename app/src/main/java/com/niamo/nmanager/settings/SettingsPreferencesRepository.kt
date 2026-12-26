package com.niamo.nmanager.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "nmanager_settings")

enum class AppThemeMode(val label: String) {
    NAVY_CYAN("Navy & Cyan"),
    DARK("Premium Dark"),
    AMOLED("AMOLED Black"),
    LIGHT("Clean Light")
}

enum class AccentPreset(val label: String, val primaryHex: Long, val secondaryHex: Long) {
    CYAN("Electric Cyan", 0xFF00E5FF, 0xFF38BDF8),
    EMERALD("Matrix Mint", 0xFF10B981, 0xFF34D399),
    AMBER("Terminal Amber", 0xFFF59E0B, 0xFFFBBF24),
    VIOLET("Indigo Pulse", 0xFF818CF8, 0xFFA78BFA),
    CORAL("Crimson Alert", 0xFFF43F5E, 0xFFFB7185)
}

enum class SortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Modified Date"),
    TYPE("Extension")
}

enum class ListDensity(val label: String) {
    COMPACT("Compact"),
    STANDARD("Standard"),
    COMFORTABLE("Comfortable")
}

enum class IconStyle(val label: String) {
    DUOTONE_FILLED("Duotone Filled"),
    OUTLINED_TECH("Outlined Tech"),
    MINIMAL_MONO("Minimal Mono")
}

enum class SplashAnimationStyle(val label: String) {
    FADE("Fade In"),
    SCALE("Zoom Scale"),
    SLIDE_UP("Slide Up"),
    PULSE("Pulse Glow"),
    SPIN_IN("Rotate Scale")
}

enum class StartupPathMode(val label: String) {
    LAST_PATH("Last path"),
    HOME("Home"),
    INTERNAL_STORAGE("Internal Storage"),
    DOWNLOADS("Downloads"),
    NMANAGER_FOLDER("N Manager Folder"),
    WORKSPACE("Workspace")
}

enum class ProgressbarAnimationStyle(val label: String) {
    WAVE_FLOW("Wave Flow"),
    RIPPLE_EXPAND("Ripple Expand"),
    PULSE_GLOW("Pulse Glow"),
    LIQUID_MOTION("Liquid Motion"),
    RGB_FLOW("RGB Flow"),
    AURORA_WAVE("Aurora Wave"),
    PARTICLE_FLOW("Particle Flow"),
    NEON_SWEEP("Neon Sweep"),
    SOFT_BOUNCE("Soft Bounce"),
    SHIMMER_FLOW("Shimmer Flow");

    companion object {
        fun fromStored(name: String?): ProgressbarAnimationStyle {
            if (name.isNullOrBlank()) return WAVE_FLOW
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it }
            return when (name.uppercase()) {
                "WAVE" -> WAVE_FLOW
                "RIPPLE" -> RIPPLE_EXPAND
                "PULSE", "BREATHING_GLOW", "ENERGY_PULSE" -> PULSE_GLOW
                "LIQUID_GLOW" -> LIQUID_MOTION
                "RAINBOW_SWEEP", "SPECTRUM" -> RGB_FLOW
                "AURORA", "GRADIENT_FLOW" -> AURORA_WAVE
                "SPIN" -> PARTICLE_FLOW
                "NEON_FLOW" -> NEON_SWEEP
                "LINEAR" -> SHIMMER_FLOW
                else -> WAVE_FLOW
            }
        }
    }
}

enum class LauncherIconBgStyle(val label: String) {
    LIGHT("Light background (adaptive)"),
    DARK("Dark background (adaptive)"),
    NONE("No background (affected by system)")
}

enum class LauncherIconColorPreset(val id: String, val label: String, val hex: Long) {
    DEFAULT("DEFAULT", "Default", 0xFF7C3AED),
    OCEAN("OCEAN", "Ocean", 0xFF0284C7),
    EMERALD("EMERALD", "Emerald", 0xFF10B981),
    CRIMSON("CRIMSON", "Crimson", 0xFFE11D48),
    VIOLET("VIOLET", "Violet", 0xFF7C3AED),
    AMBER("AMBER", "Amber", 0xFFD97706)
}

data class RegexSmaliSnippet(
    val id: String,
    val name: String,
    val pattern: String,
    val replacement: String,
    val description: String = ""
)

val DEFAULT_ACTION_MENU_ORDER: List<String> = listOf(
    "copy", "move",
    "link", "rename",
    "delete", "compress",
    "properties", "share",
    "extract_to", "sign_file",
    "open_with", "bookmark"
)

data class NManagerSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val selectedThemeId: String = ThemeCatalog.DEFAULT_THEME_ID,
    val accentPreset: AccentPreset = AccentPreset.CYAN,
    val customAccentHex: Long? = null,
    val customThemes: List<CustomColorTheme> = emptyList(),
    val recentColors: List<Long> = listOf(0xFF4BA3FF, 0xFF00E5FF, 0xFF10B981, 0xFFF59E0B, 0xFFF43F5E, 0xFFA78BFA),
    val favoriteColors: List<Long> = listOf(0xFF4BA3FF, 0xFF00E5FF, 0xFFF5C451),
    val selectedLogoId: String = LauncherIconCatalog.DEFAULT_ID,
    val splashEnabled: Boolean = true,
    val splashAnimation: SplashAnimationStyle = SplashAnimationStyle.SCALE,
    val splashUseLogoBackground: Boolean = true,
    val splashBackgroundHex: Long = 0xFF181818,
    val splashLogoSizeDp: Int = 112,
    val splashDurationMs: Int = 1100,
    val iconStyle: IconStyle = IconStyle.DUOTONE_FILLED,
    val colorfulFolderIcons: Boolean = true,
    val dualPaneEnabled: Boolean = true,
    val gridViewEnabled: Boolean = false,
    val gridColumns: Int = 4,
    val listDensity: ListDensity = ListDensity.COMPACT,
    val defaultSortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true,
    val foldersFirst: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val showFolderItemCounts: Boolean = true,
    val editorFontSizeSp: Int = 13,
    val editorWordWrap: Boolean = false,
    val editorSyntaxHighlighting: Boolean = true,
    val editorAutoSave: Boolean = false,
    val defaultEncoding: String = "UTF-8",
    val editorThemeName: String = "Midnight Cyan",
    val defaultArchiveCompressionLevel: Int = 5,
    val confirmBeforeDelete: Boolean = true,
    val moveDeletedToTrash: Boolean = true,
    val confirmBeforeOverwrite: Boolean = true,
    val rootSupportEnabled: Boolean = false,
    val defaultStorageMode: String = "Internal Storage",
    val languageCode: String = "en",
    val appLockEnabled: Boolean = false,
    val appLockPinHash: String = "",
    val fingerprintUnlockEnabled: Boolean = false,
    val fingerprintConfirmedSteps: Int = 0,
    val faceUnlockEnabled: Boolean = false,
    val faceConfirmedSteps: Int = 0,
    val pinReenterOnSensitive: Boolean = false,
    val hideInRecents: Boolean = false,
    val leftStartupPathMode: String = StartupPathMode.LAST_PATH.name,
    val rightStartupPathMode: String = StartupPathMode.LAST_PATH.name,
    val lastLeftPath: String = "",
    val lastRightPath: String = "",
    val actionMenuOrderCsv: String = "",
    val launcherIconBgStyle: String = LauncherIconBgStyle.LIGHT.name,
    val launcherIconColorId: String = LauncherIconColorPreset.VIOLET.id,
    val launcherIconFollowTheme: Boolean = true,
    val progressbarAnimationStyle: String = ProgressbarAnimationStyle.WAVE_FLOW.name,
    val regexSmaliSnippetsJson: String = "[]",
    // Profile & Personalization
    val profileName: String = "N Manager User",
    val profileLogoPath: String = "",
    // N Music System
    val nMusicEnabled: Boolean = true,
    val nMusicPlaylistJson: String = "[]",
    val nMusicLastIndex: Int = 0,
    // N Games
    val nGamesSoundEnabled: Boolean = true,
    val nGamesScoresJson: String = "{}",
    val nGamesPlayTimeSeconds: Long = 0L,
    // N Cleaner & N Threat Scanner history / local signature overrides
    val cleanerHistoryJson: String = "[]",
    val scannerHistoryJson: String = "[]",
    val customMalwareHashesJson: String = "[]",
    val trustedFileHashesJson: String = "[]",
    // N Tools -> Modding Keywords (offline display-only library)
    val customModdingKeywordsJson: String = "[]",
    val favoriteModdingKeywordsJson: String = "[]",
    val recentModdingKeywordsJson: String = "[]",
    // Performance, Tools Hub & DEX Viewer Display Mode
    val performanceMode: String = "NORMAL",
    val autoOptimizeEnabled: Boolean = true,
    val reduceAnimations: Boolean = false,
    val favoriteToolsCsv: String = "",
    val dexProtectedDisplayMode: Boolean = false,
    // Show FPS (Minecraft-inspired RGB overlay)
    val showFpsEnabled: Boolean = false,
    val fpsRgbMode: String = "RAINBOW",
    val fpsStaticColorHex: Long = 0xFF7C3AED,
    val fpsGlowIntensity: Float = 0.7f,
    val fpsTextSizeSp: Int = 10,
    val fpsBgAlpha: Float = 0.78f,
    val fpsPixelFrame: Boolean = true,
    val fpsPositionPreset: String = "TOP_RIGHT",
    val fpsHideDuringBuild: Boolean = false,
    val fpsSelectedScreensCsv: String = "",
    // Animation Bar Customization & N Font
    val animationSpeed: Float = 1.0f,
    val animationIntensity: Float = 0.85f,
    val animationColorHex: Long = 0xFF7C3AED,
    val selectedFontId: String = "system_default",
    val customFontPath: String = "",
    val favoriteFontIdsCsv: String = "",
    val recentFontIdsCsv: String = ""
)

class SettingsPreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_ID = stringPreferencesKey("selected_theme_id")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val CUSTOM_ACCENT = longPreferencesKey("custom_accent_hex")
        val CUSTOM_THEMES_JSON = stringPreferencesKey("custom_themes_json")
        val RECENT_COLORS = stringPreferencesKey("recent_colors_csv")
        val FAVORITE_COLORS = stringPreferencesKey("favorite_colors_csv")
        val LOGO_ID = stringPreferencesKey("selected_logo_id")
        val SPLASH_ENABLED = booleanPreferencesKey("splash_enabled")
        val SPLASH_ANIM = stringPreferencesKey("splash_animation")
        val SPLASH_USE_LOGO_BG = booleanPreferencesKey("splash_use_logo_bg")
        val SPLASH_BG_HEX = longPreferencesKey("splash_bg_hex")
        val SPLASH_SIZE_DP = intPreferencesKey("splash_logo_size_dp")
        val SPLASH_DURATION_MS = intPreferencesKey("splash_duration_ms")
        val ICON_STYLE = stringPreferencesKey("icon_style")
        val COLORFUL_FOLDERS = booleanPreferencesKey("colorful_folders")
        val DUAL_PANE = booleanPreferencesKey("dual_pane")
        val GRID_VIEW = booleanPreferencesKey("grid_view")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val LIST_DENSITY = stringPreferencesKey("list_density")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ASC = booleanPreferencesKey("sort_asc")
        val FOLDERS_FIRST = booleanPreferencesKey("folders_first")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val SHOW_FOLDER_COUNTS = booleanPreferencesKey("show_folder_counts")
        val EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size")
        val EDITOR_WORD_WRAP = booleanPreferencesKey("editor_word_wrap")
        val EDITOR_SYNTAX = booleanPreferencesKey("editor_syntax_highlighting")
        val EDITOR_AUTO_SAVE = booleanPreferencesKey("editor_auto_save")
        val DEFAULT_ENCODING = stringPreferencesKey("default_encoding")
        val EDITOR_THEME = stringPreferencesKey("editor_theme")
        val ARCHIVE_LEVEL = intPreferencesKey("archive_level")
        val CONFIRM_DELETE = booleanPreferencesKey("confirm_delete")
        val MOVE_TO_TRASH = booleanPreferencesKey("move_to_trash")
        val CONFIRM_OVERWRITE = booleanPreferencesKey("confirm_overwrite")
        val ROOT_ENABLED = booleanPreferencesKey("root_enabled")
        val STORAGE_MODE = stringPreferencesKey("storage_mode")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val FINGERPRINT_ENABLED = booleanPreferencesKey("fingerprint_unlock_enabled")
        val FINGERPRINT_STEPS = intPreferencesKey("fingerprint_confirmed_steps")
        val FACE_ENABLED = booleanPreferencesKey("face_unlock_enabled")
        val FACE_STEPS = intPreferencesKey("face_confirmed_steps")
        val PIN_REENTER_SENSITIVE = booleanPreferencesKey("pin_reenter_sensitive")
        val HIDE_IN_RECENTS = booleanPreferencesKey("hide_in_recents")
        val LEFT_STARTUP_MODE = stringPreferencesKey("left_startup_path_mode")
        val RIGHT_STARTUP_MODE = stringPreferencesKey("right_startup_path_mode")
        val LAST_LEFT_PATH = stringPreferencesKey("last_left_path")
        val LAST_RIGHT_PATH = stringPreferencesKey("last_right_path")
        val ACTION_MENU_ORDER = stringPreferencesKey("action_menu_order_csv")
        val ICON_BG_STYLE = stringPreferencesKey("launcher_icon_bg_style")
        val ICON_COLOR_ID = stringPreferencesKey("launcher_icon_color_id")
        val ICON_FOLLOW_THEME = booleanPreferencesKey("launcher_icon_follow_theme")
        val PROGRESS_ANIM = stringPreferencesKey("progressbar_animation_style")
        val REGEX_SNIPPETS = stringPreferencesKey("regex_smali_snippets_json")
        val PROFILE_NAME = stringPreferencesKey("profile_name")
        val PROFILE_LOGO_PATH = stringPreferencesKey("profile_logo_path")
        val NMUSIC_ENABLED = booleanPreferencesKey("nmusic_enabled")
        val NMUSIC_PLAYLIST = stringPreferencesKey("nmusic_playlist_json")
        val NMUSIC_LAST_INDEX = intPreferencesKey("nmusic_last_index")
        val NGAMES_SOUND = booleanPreferencesKey("ngames_sound_enabled")
        val NGAMES_SCORES = stringPreferencesKey("ngames_scores_json")
        val NGAMES_PLAY_TIME = longPreferencesKey("ngames_play_time_sec")
        val CLEANER_HISTORY = stringPreferencesKey("cleaner_history_json")
        val SCANNER_HISTORY = stringPreferencesKey("scanner_history_json")
        val CUSTOM_MALWARE_HASHES = stringPreferencesKey("custom_malware_hashes_json")
        val TRUSTED_FILE_HASHES = stringPreferencesKey("trusted_file_hashes_json")
        val CUSTOM_MODDING_KEYWORDS = stringPreferencesKey("custom_modding_keywords_json")
        val FAVORITE_MODDING_KEYWORDS = stringPreferencesKey("favorite_modding_keywords_json")
        val RECENT_MODDING_KEYWORDS = stringPreferencesKey("recent_modding_keywords_json")
        val PERFORMANCE_MODE = stringPreferencesKey("performance_mode")
        val AUTO_OPTIMIZE_ENABLED = booleanPreferencesKey("auto_optimize_enabled")
        val REDUCE_ANIMATIONS = booleanPreferencesKey("reduce_animations")
        val FAVORITE_TOOLS_CSV = stringPreferencesKey("favorite_tools_csv")
        val DEX_PROTECTED_DISPLAY = booleanPreferencesKey("dex_protected_display_mode")
        val SHOW_FPS_ENABLED = booleanPreferencesKey("show_fps_enabled")
        val FPS_RGB_MODE = stringPreferencesKey("fps_rgb_mode")
        val FPS_STATIC_COLOR = longPreferencesKey("fps_static_color_hex")
        val FPS_GLOW = floatPreferencesKey("fps_glow_intensity")
        val FPS_TEXT_SIZE = intPreferencesKey("fps_text_size_sp")
        val FPS_BG_ALPHA = floatPreferencesKey("fps_bg_alpha")
        val FPS_PIXEL_FRAME = booleanPreferencesKey("fps_pixel_frame")
        val FPS_POS_PRESET = stringPreferencesKey("fps_position_preset")
        val FPS_HIDE_BUILD = booleanPreferencesKey("fps_hide_during_build")
        val FPS_SCREENS_CSV = stringPreferencesKey("fps_selected_screens_csv")
        val ANIM_SPEED = floatPreferencesKey("animation_speed")
        val ANIM_INTENSITY = floatPreferencesKey("animation_intensity")
        val ANIM_COLOR_HEX = longPreferencesKey("animation_color_hex")
        val SELECTED_FONT_ID = stringPreferencesKey("selected_font_id")
        val CUSTOM_FONT_PATH = stringPreferencesKey("custom_font_path")
        val FAVORITE_FONTS_CSV = stringPreferencesKey("favorite_fonts_csv")
        val RECENT_FONTS_CSV = stringPreferencesKey("recent_fonts_csv")
    }

    private fun decodeFrom(prefs: Preferences): NManagerSettings {
        val default = NManagerSettings()
        return NManagerSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() } ?: default.themeMode,
            selectedThemeId = prefs[Keys.THEME_ID] ?: default.selectedThemeId,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { runCatching { AccentPreset.valueOf(it) }.getOrNull() } ?: default.accentPreset,
            customAccentHex = prefs[Keys.CUSTOM_ACCENT]?.takeIf { it != 0L },
            customThemes = decodeCustomThemes(prefs[Keys.CUSTOM_THEMES_JSON]),
            recentColors = decodeColorList(prefs[Keys.RECENT_COLORS], default.recentColors),
            favoriteColors = decodeColorList(prefs[Keys.FAVORITE_COLORS], default.favoriteColors),
            selectedLogoId = prefs[Keys.LOGO_ID] ?: default.selectedLogoId,
            splashEnabled = prefs[Keys.SPLASH_ENABLED] ?: default.splashEnabled,
            splashAnimation = prefs[Keys.SPLASH_ANIM]?.let { runCatching { SplashAnimationStyle.valueOf(it) }.getOrNull() } ?: default.splashAnimation,
            splashUseLogoBackground = prefs[Keys.SPLASH_USE_LOGO_BG] ?: default.splashUseLogoBackground,
            splashBackgroundHex = prefs[Keys.SPLASH_BG_HEX] ?: default.splashBackgroundHex,
            splashLogoSizeDp = (prefs[Keys.SPLASH_SIZE_DP] ?: default.splashLogoSizeDp).coerceIn(64, 220),
            splashDurationMs = (prefs[Keys.SPLASH_DURATION_MS] ?: default.splashDurationMs).coerceIn(400, 3500),
            iconStyle = prefs[Keys.ICON_STYLE]?.let { runCatching { IconStyle.valueOf(it) }.getOrNull() } ?: default.iconStyle,
            colorfulFolderIcons = prefs[Keys.COLORFUL_FOLDERS] ?: default.colorfulFolderIcons,
            dualPaneEnabled = prefs[Keys.DUAL_PANE] ?: default.dualPaneEnabled,
            gridViewEnabled = prefs[Keys.GRID_VIEW] ?: default.gridViewEnabled,
            gridColumns = (prefs[Keys.GRID_COLUMNS] ?: default.gridColumns).coerceIn(2, 6),
            listDensity = prefs[Keys.LIST_DENSITY]?.let { runCatching { ListDensity.valueOf(it) }.getOrNull() } ?: default.listDensity,
            defaultSortField = prefs[Keys.SORT_FIELD]?.let { runCatching { SortField.valueOf(it) }.getOrNull() } ?: default.defaultSortField,
            sortAscending = prefs[Keys.SORT_ASC] ?: default.sortAscending,
            foldersFirst = prefs[Keys.FOLDERS_FIRST] ?: default.foldersFirst,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: default.showHiddenFiles,
            showFolderItemCounts = prefs[Keys.SHOW_FOLDER_COUNTS] ?: default.showFolderItemCounts,
            editorFontSizeSp = (prefs[Keys.EDITOR_FONT_SIZE] ?: default.editorFontSizeSp).coerceIn(9, 24),
            editorWordWrap = prefs[Keys.EDITOR_WORD_WRAP] ?: default.editorWordWrap,
            editorSyntaxHighlighting = prefs[Keys.EDITOR_SYNTAX] ?: default.editorSyntaxHighlighting,
            editorAutoSave = prefs[Keys.EDITOR_AUTO_SAVE] ?: default.editorAutoSave,
            defaultEncoding = prefs[Keys.DEFAULT_ENCODING] ?: default.defaultEncoding,
            editorThemeName = prefs[Keys.EDITOR_THEME] ?: default.editorThemeName,
            defaultArchiveCompressionLevel = (prefs[Keys.ARCHIVE_LEVEL] ?: default.defaultArchiveCompressionLevel).coerceIn(1, 9),
            confirmBeforeDelete = prefs[Keys.CONFIRM_DELETE] ?: default.confirmBeforeDelete,
            moveDeletedToTrash = prefs[Keys.MOVE_TO_TRASH] ?: default.moveDeletedToTrash,
            confirmBeforeOverwrite = prefs[Keys.CONFIRM_OVERWRITE] ?: default.confirmBeforeOverwrite,
            rootSupportEnabled = prefs[Keys.ROOT_ENABLED] ?: default.rootSupportEnabled,
            defaultStorageMode = prefs[Keys.STORAGE_MODE] ?: default.defaultStorageMode,
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: default.languageCode,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: default.appLockEnabled,
            appLockPinHash = prefs[Keys.APP_LOCK_PIN_HASH] ?: default.appLockPinHash,
            fingerprintUnlockEnabled = prefs[Keys.FINGERPRINT_ENABLED] ?: default.fingerprintUnlockEnabled,
            fingerprintConfirmedSteps = (prefs[Keys.FINGERPRINT_STEPS] ?: default.fingerprintConfirmedSteps).coerceIn(0, 3),
            faceUnlockEnabled = prefs[Keys.FACE_ENABLED] ?: default.faceUnlockEnabled,
            faceConfirmedSteps = (prefs[Keys.FACE_STEPS] ?: default.faceConfirmedSteps).coerceIn(0, 3),
            pinReenterOnSensitive = prefs[Keys.PIN_REENTER_SENSITIVE] ?: default.pinReenterOnSensitive,
            hideInRecents = prefs[Keys.HIDE_IN_RECENTS] ?: default.hideInRecents,
            leftStartupPathMode = prefs[Keys.LEFT_STARTUP_MODE] ?: default.leftStartupPathMode,
            rightStartupPathMode = prefs[Keys.RIGHT_STARTUP_MODE] ?: default.rightStartupPathMode,
            lastLeftPath = prefs[Keys.LAST_LEFT_PATH] ?: default.lastLeftPath,
            lastRightPath = prefs[Keys.LAST_RIGHT_PATH] ?: default.lastRightPath,
            actionMenuOrderCsv = prefs[Keys.ACTION_MENU_ORDER] ?: default.actionMenuOrderCsv,
            launcherIconBgStyle = prefs[Keys.ICON_BG_STYLE] ?: default.launcherIconBgStyle,
            launcherIconColorId = prefs[Keys.ICON_COLOR_ID] ?: default.launcherIconColorId,
            launcherIconFollowTheme = prefs[Keys.ICON_FOLLOW_THEME] ?: default.launcherIconFollowTheme,
            progressbarAnimationStyle = prefs[Keys.PROGRESS_ANIM] ?: default.progressbarAnimationStyle,
            regexSmaliSnippetsJson = prefs[Keys.REGEX_SNIPPETS] ?: default.regexSmaliSnippetsJson,
            profileName = prefs[Keys.PROFILE_NAME] ?: default.profileName,
            profileLogoPath = prefs[Keys.PROFILE_LOGO_PATH] ?: default.profileLogoPath,
            nMusicEnabled = prefs[Keys.NMUSIC_ENABLED] ?: default.nMusicEnabled,
            nMusicPlaylistJson = prefs[Keys.NMUSIC_PLAYLIST] ?: default.nMusicPlaylistJson,
            nMusicLastIndex = (prefs[Keys.NMUSIC_LAST_INDEX] ?: default.nMusicLastIndex).coerceAtLeast(0),
            nGamesSoundEnabled = prefs[Keys.NGAMES_SOUND] ?: default.nGamesSoundEnabled,
            nGamesScoresJson = prefs[Keys.NGAMES_SCORES] ?: default.nGamesScoresJson,
            nGamesPlayTimeSeconds = (prefs[Keys.NGAMES_PLAY_TIME] ?: default.nGamesPlayTimeSeconds).coerceAtLeast(0L),
            cleanerHistoryJson = prefs[Keys.CLEANER_HISTORY] ?: default.cleanerHistoryJson,
            scannerHistoryJson = prefs[Keys.SCANNER_HISTORY] ?: default.scannerHistoryJson,
            customMalwareHashesJson = prefs[Keys.CUSTOM_MALWARE_HASHES] ?: default.customMalwareHashesJson,
            trustedFileHashesJson = prefs[Keys.TRUSTED_FILE_HASHES] ?: default.trustedFileHashesJson,
            customModdingKeywordsJson = prefs[Keys.CUSTOM_MODDING_KEYWORDS] ?: default.customModdingKeywordsJson,
            favoriteModdingKeywordsJson = prefs[Keys.FAVORITE_MODDING_KEYWORDS] ?: default.favoriteModdingKeywordsJson,
            recentModdingKeywordsJson = prefs[Keys.RECENT_MODDING_KEYWORDS] ?: default.recentModdingKeywordsJson,
            performanceMode = prefs[Keys.PERFORMANCE_MODE] ?: default.performanceMode,
            autoOptimizeEnabled = prefs[Keys.AUTO_OPTIMIZE_ENABLED] ?: default.autoOptimizeEnabled,
            reduceAnimations = prefs[Keys.REDUCE_ANIMATIONS] ?: default.reduceAnimations,
            favoriteToolsCsv = prefs[Keys.FAVORITE_TOOLS_CSV] ?: default.favoriteToolsCsv,
            dexProtectedDisplayMode = prefs[Keys.DEX_PROTECTED_DISPLAY] ?: default.dexProtectedDisplayMode,
            showFpsEnabled = prefs[Keys.SHOW_FPS_ENABLED] ?: default.showFpsEnabled,
            fpsRgbMode = prefs[Keys.FPS_RGB_MODE] ?: default.fpsRgbMode,
            fpsStaticColorHex = prefs[Keys.FPS_STATIC_COLOR] ?: default.fpsStaticColorHex,
            fpsGlowIntensity = (prefs[Keys.FPS_GLOW] ?: default.fpsGlowIntensity).coerceIn(0f, 1f),
            fpsTextSizeSp = (prefs[Keys.FPS_TEXT_SIZE] ?: default.fpsTextSizeSp).coerceIn(7, 16),
            fpsBgAlpha = (prefs[Keys.FPS_BG_ALPHA] ?: default.fpsBgAlpha).coerceIn(0.25f, 0.95f),
            fpsPixelFrame = prefs[Keys.FPS_PIXEL_FRAME] ?: default.fpsPixelFrame,
            fpsPositionPreset = prefs[Keys.FPS_POS_PRESET] ?: default.fpsPositionPreset,
            fpsHideDuringBuild = prefs[Keys.FPS_HIDE_BUILD] ?: default.fpsHideDuringBuild,
            fpsSelectedScreensCsv = prefs[Keys.FPS_SCREENS_CSV] ?: default.fpsSelectedScreensCsv,
            animationSpeed = (prefs[Keys.ANIM_SPEED] ?: default.animationSpeed).coerceIn(0.3f, 3.0f),
            animationIntensity = (prefs[Keys.ANIM_INTENSITY] ?: default.animationIntensity).coerceIn(0.1f, 1.0f),
            animationColorHex = prefs[Keys.ANIM_COLOR_HEX] ?: default.animationColorHex,
            selectedFontId = prefs[Keys.SELECTED_FONT_ID] ?: default.selectedFontId,
            customFontPath = prefs[Keys.CUSTOM_FONT_PATH] ?: default.customFontPath,
            favoriteFontIdsCsv = prefs[Keys.FAVORITE_FONTS_CSV] ?: default.favoriteFontIdsCsv,
            recentFontIdsCsv = prefs[Keys.RECENT_FONTS_CSV] ?: default.recentFontIdsCsv
        )
    }

    val settingsFlow: Flow<NManagerSettings> = context.settingsDataStore.data.map { decodeFrom(it) }

    suspend fun update(transform: (NManagerSettings) -> NManagerSettings) {
        context.settingsDataStore.edit { prefs ->
            val next = transform(decodeFrom(prefs))
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.THEME_ID] = next.selectedThemeId
            prefs[Keys.ACCENT_PRESET] = next.accentPreset.name
            if (next.customAccentHex != null) prefs[Keys.CUSTOM_ACCENT] = next.customAccentHex else prefs.remove(Keys.CUSTOM_ACCENT)
            prefs[Keys.CUSTOM_THEMES_JSON] = encodeCustomThemes(next.customThemes)
            prefs[Keys.RECENT_COLORS] = next.recentColors.take(16).joinToString(",") { it.toString(16) }
            prefs[Keys.FAVORITE_COLORS] = next.favoriteColors.take(24).joinToString(",") { it.toString(16) }
            prefs[Keys.LOGO_ID] = next.selectedLogoId
            prefs[Keys.SPLASH_ENABLED] = next.splashEnabled
            prefs[Keys.SPLASH_ANIM] = next.splashAnimation.name
            prefs[Keys.SPLASH_USE_LOGO_BG] = next.splashUseLogoBackground
            prefs[Keys.SPLASH_BG_HEX] = next.splashBackgroundHex
            prefs[Keys.SPLASH_SIZE_DP] = next.splashLogoSizeDp
            prefs[Keys.SPLASH_DURATION_MS] = next.splashDurationMs
            prefs[Keys.ICON_STYLE] = next.iconStyle.name
            prefs[Keys.COLORFUL_FOLDERS] = next.colorfulFolderIcons
            prefs[Keys.DUAL_PANE] = next.dualPaneEnabled
            prefs[Keys.GRID_VIEW] = next.gridViewEnabled
            prefs[Keys.GRID_COLUMNS] = next.gridColumns
            prefs[Keys.LIST_DENSITY] = next.listDensity.name
            prefs[Keys.SORT_FIELD] = next.defaultSortField.name
            prefs[Keys.SORT_ASC] = next.sortAscending
            prefs[Keys.FOLDERS_FIRST] = next.foldersFirst
            prefs[Keys.SHOW_HIDDEN] = next.showHiddenFiles
            prefs[Keys.SHOW_FOLDER_COUNTS] = next.showFolderItemCounts
            prefs[Keys.EDITOR_FONT_SIZE] = next.editorFontSizeSp
            prefs[Keys.EDITOR_WORD_WRAP] = next.editorWordWrap
            prefs[Keys.EDITOR_SYNTAX] = next.editorSyntaxHighlighting
            prefs[Keys.EDITOR_AUTO_SAVE] = next.editorAutoSave
            prefs[Keys.DEFAULT_ENCODING] = next.defaultEncoding
            prefs[Keys.EDITOR_THEME] = next.editorThemeName
            prefs[Keys.ARCHIVE_LEVEL] = next.defaultArchiveCompressionLevel
            prefs[Keys.CONFIRM_DELETE] = next.confirmBeforeDelete
            prefs[Keys.MOVE_TO_TRASH] = next.moveDeletedToTrash
            prefs[Keys.CONFIRM_OVERWRITE] = next.confirmBeforeOverwrite
            prefs[Keys.ROOT_ENABLED] = next.rootSupportEnabled
            prefs[Keys.STORAGE_MODE] = next.defaultStorageMode
            prefs[Keys.LANGUAGE_CODE] = next.languageCode
            prefs[Keys.APP_LOCK_ENABLED] = next.appLockEnabled
            prefs[Keys.APP_LOCK_PIN_HASH] = next.appLockPinHash
            prefs[Keys.FINGERPRINT_ENABLED] = next.fingerprintUnlockEnabled
            prefs[Keys.FINGERPRINT_STEPS] = next.fingerprintConfirmedSteps.coerceIn(0, 3)
            prefs[Keys.FACE_ENABLED] = next.faceUnlockEnabled
            prefs[Keys.FACE_STEPS] = next.faceConfirmedSteps.coerceIn(0, 3)
            prefs[Keys.PIN_REENTER_SENSITIVE] = next.pinReenterOnSensitive
            prefs[Keys.HIDE_IN_RECENTS] = next.hideInRecents
            prefs[Keys.LEFT_STARTUP_MODE] = next.leftStartupPathMode
            prefs[Keys.RIGHT_STARTUP_MODE] = next.rightStartupPathMode
            prefs[Keys.LAST_LEFT_PATH] = next.lastLeftPath
            prefs[Keys.LAST_RIGHT_PATH] = next.lastRightPath
            prefs[Keys.ACTION_MENU_ORDER] = next.actionMenuOrderCsv
            prefs[Keys.ICON_BG_STYLE] = next.launcherIconBgStyle
            prefs[Keys.ICON_COLOR_ID] = next.launcherIconColorId
            prefs[Keys.ICON_FOLLOW_THEME] = next.launcherIconFollowTheme
            prefs[Keys.PROGRESS_ANIM] = next.progressbarAnimationStyle
            prefs[Keys.REGEX_SNIPPETS] = next.regexSmaliSnippetsJson
            prefs[Keys.PROFILE_NAME] = next.profileName
            prefs[Keys.PROFILE_LOGO_PATH] = next.profileLogoPath
            prefs[Keys.NMUSIC_ENABLED] = next.nMusicEnabled
            prefs[Keys.NMUSIC_PLAYLIST] = next.nMusicPlaylistJson
            prefs[Keys.NMUSIC_LAST_INDEX] = next.nMusicLastIndex.coerceAtLeast(0)
            prefs[Keys.NGAMES_SOUND] = next.nGamesSoundEnabled
            prefs[Keys.NGAMES_SCORES] = next.nGamesScoresJson
            prefs[Keys.NGAMES_PLAY_TIME] = next.nGamesPlayTimeSeconds.coerceAtLeast(0L)
            prefs[Keys.CLEANER_HISTORY] = next.cleanerHistoryJson
            prefs[Keys.SCANNER_HISTORY] = next.scannerHistoryJson
            prefs[Keys.CUSTOM_MALWARE_HASHES] = next.customMalwareHashesJson
            prefs[Keys.TRUSTED_FILE_HASHES] = next.trustedFileHashesJson
            prefs[Keys.CUSTOM_MODDING_KEYWORDS] = next.customModdingKeywordsJson
            prefs[Keys.FAVORITE_MODDING_KEYWORDS] = next.favoriteModdingKeywordsJson
            prefs[Keys.RECENT_MODDING_KEYWORDS] = next.recentModdingKeywordsJson
            prefs[Keys.PERFORMANCE_MODE] = next.performanceMode
            prefs[Keys.AUTO_OPTIMIZE_ENABLED] = next.autoOptimizeEnabled
            prefs[Keys.REDUCE_ANIMATIONS] = next.reduceAnimations
            prefs[Keys.FAVORITE_TOOLS_CSV] = next.favoriteToolsCsv
            prefs[Keys.DEX_PROTECTED_DISPLAY] = next.dexProtectedDisplayMode
            prefs[Keys.SHOW_FPS_ENABLED] = next.showFpsEnabled
            prefs[Keys.FPS_RGB_MODE] = next.fpsRgbMode
            prefs[Keys.FPS_STATIC_COLOR] = next.fpsStaticColorHex
            prefs[Keys.FPS_GLOW] = next.fpsGlowIntensity
            prefs[Keys.FPS_TEXT_SIZE] = next.fpsTextSizeSp
            prefs[Keys.FPS_BG_ALPHA] = next.fpsBgAlpha
            prefs[Keys.FPS_PIXEL_FRAME] = next.fpsPixelFrame
            prefs[Keys.FPS_POS_PRESET] = next.fpsPositionPreset
            prefs[Keys.FPS_HIDE_BUILD] = next.fpsHideDuringBuild
            prefs[Keys.FPS_SCREENS_CSV] = next.fpsSelectedScreensCsv
            prefs[Keys.ANIM_SPEED] = next.animationSpeed.coerceIn(0.3f, 3.0f)
            prefs[Keys.ANIM_INTENSITY] = next.animationIntensity.coerceIn(0.1f, 1.0f)
            prefs[Keys.ANIM_COLOR_HEX] = next.animationColorHex
            prefs[Keys.SELECTED_FONT_ID] = next.selectedFontId
            prefs[Keys.CUSTOM_FONT_PATH] = next.customFontPath
            prefs[Keys.FAVORITE_FONTS_CSV] = next.favoriteFontIdsCsv
            prefs[Keys.RECENT_FONTS_CSV] = next.recentFontIdsCsv
        }
    }

    suspend fun exportSettingsJson(current: NManagerSettings): String {
        val obj = JSONObject().apply {
            put("app", "N Manager")
            put("selectedThemeId", current.selectedThemeId)
            put("selectedLogoId", current.selectedLogoId)
            put("splashEnabled", current.splashEnabled)
            put("splashAnimation", current.splashAnimation.name)
            put("splashLogoSizeDp", current.splashLogoSizeDp)
            put("splashDurationMs", current.splashDurationMs)
            put("dualPaneEnabled", current.dualPaneEnabled)
            put("showHiddenFiles", current.showHiddenFiles)
            put("editorFontSizeSp", current.editorFontSizeSp)
            put("editorWordWrap", current.editorWordWrap)
            put("editorSyntaxHighlighting", current.editorSyntaxHighlighting)
            put("editorAutoSave", current.editorAutoSave)
            put("defaultEncoding", current.defaultEncoding)
            put("confirmBeforeDelete", current.confirmBeforeDelete)
            put("moveDeletedToTrash", current.moveDeletedToTrash)
            put("confirmBeforeOverwrite", current.confirmBeforeOverwrite)
            put("customThemes", JSONArray(encodeCustomThemes(current.customThemes)))
        }
        return obj.toString(2)
    }

    private fun decodeColorList(csv: String?, fallback: List<Long>): List<Long> {
        if (csv.isNullOrBlank()) return fallback
        return csv.split(',').mapNotNull { it.trim().toULongOrNull(16)?.toLong() }.ifEmpty { fallback }
    }

    private fun encodeCustomThemes(list: List<CustomColorTheme>): String {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("isDark", t.isDark)
                put("bg", t.backgroundHex)
                put("accent", t.accentHex)
                put("text", t.textHex)
                put("toolbar", t.toolbarHex)
                put("dialog", t.dialogHex)
            })
        }
        return arr.toString()
    }

    private fun decodeCustomThemes(json: String?): List<CustomColorTheme> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                CustomColorTheme(
                    id = o.optString("id"),
                    name = o.optString("name", "Custom"),
                    isDark = o.optBoolean("isDark", true),
                    backgroundHex = o.optLong("bg", 0xFF181818),
                    accentHex = o.optLong("accent", 0xFF4BA3FF),
                    textHex = o.optLong("text", 0xFFE6E6E6),
                    toolbarHex = o.optLong("toolbar", 0xFF212121),
                    dialogHex = o.optLong("dialog", 0xFF2B2B2B)
                )
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        fun hashPin(pin: String): String {
            val salted = "nmanager_pin_v1::$pin"
            return MessageDigest.getInstance("SHA-256")
                .digest(salted.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        fun parseActionMenuOrder(csv: String): List<String> {
            val allowed = DEFAULT_ACTION_MENU_ORDER.toSet()
            val parsed = csv.split(',')
                .map { it.trim() }
                .filter { it in allowed }
                .distinct()
            val missing = DEFAULT_ACTION_MENU_ORDER.filter { it !in parsed }
            return parsed + missing
        }

        fun serializeActionMenuOrder(order: List<String>): String {
            val allowed = DEFAULT_ACTION_MENU_ORDER.toSet()
            val cleaned = order.filter { it in allowed }.distinct()
            val missing = DEFAULT_ACTION_MENU_ORDER.filter { it !in cleaned }
            return (cleaned + missing).joinToString(",")
        }

        fun encodeRegexSnippets(list: List<RegexSmaliSnippet>): String {
            val arr = buildJsonArray {
                list.forEach { s ->
                    add(buildJsonObject {
                        put("id", s.id)
                        put("name", s.name)
                        put("pattern", s.pattern)
                        put("replacement", s.replacement)
                        put("description", s.description)
                    })
                }
            }
            return arr.toString()
        }

        fun decodeRegexSnippets(json: String?): List<RegexSmaliSnippet> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
                arr.mapIndexedNotNull { i, el ->
                    val o = el as? JsonObject ?: return@mapIndexedNotNull null
                    val id = o["id"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "snip_$i"
                    val name = o["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "Pattern ${i + 1}"
                    RegexSmaliSnippet(
                        id = id,
                        name = name,
                        pattern = o["pattern"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        replacement = o["replacement"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        description = o["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}
