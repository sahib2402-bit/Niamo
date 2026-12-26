package com.niamo.nmanager.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Surface
import com.niamo.nmanager.stability.CrashLogEntry
import com.niamo.nmanager.stability.CrashLogManager
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.ProtectionMode
import com.niamo.nmanager.permissions.StoragePermissionManager
import com.niamo.nmanager.security.AppProtectionEngine
import com.niamo.nmanager.security.BiometricAuthHelper
import com.niamo.nmanager.security.BiometricModality
import com.niamo.nmanager.security.PrivilegedAccessManager
import com.niamo.nmanager.settings.IconStyle
import com.niamo.nmanager.settings.LauncherIconBgStyle
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.settings.LauncherIconColorPreset
import com.niamo.nmanager.settings.ListDensity
import com.niamo.nmanager.settings.LocalNStrings
import com.niamo.nmanager.settings.ProgressbarAnimationStyle
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.settings.SortField
import com.niamo.nmanager.settings.StartupPathMode
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.NManagerLogoImage
import com.niamo.nmanager.ui.components.ProfileAvatarImage
import com.niamo.nmanager.ui.components.ProfileImageStorage
import com.niamo.nmanager.ui.components.VipBadgeChip
import com.niamo.nmanager.vip.VipFeature
import com.niamo.nmanager.vip.VipManager
import com.niamo.nmanager.vip.VipMembershipState
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalNStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val safMounts by viewModel.safMounts.collectAsStateWithLifecycle()
    val perms by viewModel.permissionSnapshot.collectAsStateWithLifecycle()
    val privStatus by viewModel.privilegedStatus.collectAsStateWithLifecycle()
    val vipStatus by VipManager.status.collectAsStateWithLifecycle()
    val vipIsActive = remember(vipStatus) { VipManager.isVipActiveNow(vipStatus) }
    androidx.compose.runtime.LaunchedEffect(context) { VipManager.loadStatus(context) }

    var showRootWarningDialog by remember { mutableStateOf(false) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var activeBiometricSetup by remember { mutableStateOf<BiometricModality?>(null) }
    var showKeyRegistryDialog by remember { mutableStateOf(false) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showLauncherIconDialog by remember { mutableStateOf(false) }
    var showActionMenuLayoutDialog by remember { mutableStateOf(false) }
    var showStartupPathsDialog by remember { mutableStateOf(false) }
    var showRegexMakerDialog by remember { mutableStateOf(false) }
    var showCurrentActivityDialog by remember { mutableStateOf(false) }
    var showProgressAnimDialog by remember { mutableStateOf(false) }
    var showProfileNameDialog by remember { mutableStateOf(false) }
    var showProfileLogoChooser by remember { mutableStateOf(false) }
    var showCrashLogsDialog by remember { mutableStateOf(false) }
    var crashLogs by remember { mutableStateOf<List<CrashLogEntry>>(emptyList()) }
    var selectedCrashBody by remember { mutableStateOf<Pair<String, String>?>(null) }
    var infoDialogTitleAndBody by remember { mutableStateOf<Pair<String, String>?>(null) }

    val profileGalleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { ProfileImageStorage.saveFromUri(context, uri) }
            res.onSuccess { path ->
                viewModel.settingsRepo.update { it.copy(profileLogoPath = path) }
                viewModel.showToast("Profile logo updated")
            }.onFailure { viewModel.showToast("Logo error: ${it.message}") }
        }
    }
    val profileDocPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { ProfileImageStorage.saveFromUri(context, uri) }
            res.onSuccess { path ->
                viewModel.settingsRepo.update { it.copy(profileLogoPath = path) }
                viewModel.showToast("Profile logo updated")
            }.onFailure { viewModel.showToast("Logo error: ${it.message}") }
        }
    }

    val activeThemeDef = remember(settings.selectedThemeId, settings.themeMode, settings.customThemes) {
        ThemeCatalog.resolveTheme(settings.selectedThemeId, settings.themeMode, settings.customThemes)
    }
    val activeLogoLabel = remember(settings.selectedLogoId) {
        LauncherIconCatalog.findByIdOrNull(settings.selectedLogoId)?.title ?: "Default"
    }

    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addSafMount(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProfileAvatarImage(
                    profileLogoPath = settings.profileLogoPath,
                    fallbackLogoId = settings.selectedLogoId,
                    contentDescription = "Active profile avatar",
                    modifier = Modifier.size(44.dp)
                )
                val strings = com.niamo.nmanager.settings.LocalNStrings.current
                Column {
                    Text(settings.profileName.ifBlank { strings.settings }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "${activeThemeDef.name} • ${strings.languageLabel}: ${com.niamo.nmanager.settings.NLocalization.optionFor(settings.languageCode).nativeName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 0. PROFILE & PERSONALIZATION
        item {
            SettingsCard(title = "Profile", icon = Icons.Default.Person) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ProfileAvatarImage(
                        profileLogoPath = settings.profileLogoPath,
                        fallbackLogoId = settings.selectedLogoId,
                        contentDescription = "Profile logo preview",
                        modifier = Modifier.size(56.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            settings.profileName.ifBlank { "N Manager User" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (settings.profileLogoPath.isNotBlank()) "Custom logo saved locally" else "Using app default logo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showProfileNameDialog = true },
                        modifier = Modifier.weight(1f).testTag("settings_edit_profile_name_btn")
                    ) { Text("Edit Name") }
                    Button(
                        onClick = { showProfileLogoChooser = true },
                        modifier = Modifier.weight(1f).testTag("settings_select_profile_logo_btn")
                    ) { Text("Select Logo") }
                }
                if (settings.profileLogoPath.isNotBlank()) {
                    TextButton(onClick = {
                        ProfileImageStorage.clearSavedLogo(context)
                        scope.launch {
                            viewModel.settingsRepo.update { it.copy(profileLogoPath = "") }
                            viewModel.showToast("Profile logo reset to default")
                        }
                    }) { Text("Reset Logo") }
                }
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.MusicNote,
                    title = "N Music & Dynamic Island",
                    subtitle = if (settings.nMusicEnabled) "Enabled • Manage songs & playlist" else "Disabled",
                    testTag = "settings_nmusic_row",
                    showVipBadge = !vipIsActive,
                    onClick = { viewModel.openViewer(ActiveViewer.NMusicSettings) }
                )
            }
        }

        // 1. APPEARANCE
        item {
            SettingsCard(title = "Appearance", icon = Icons.Default.Palette) {
                SettingsNavRow(
                    icon = Icons.Default.Palette,
                    title = "Theme Studio",
                    subtitle = "${ThemeCatalog.allThemes.size}+ themes • Active: ${activeThemeDef.name}",
                    testTag = "settings_theme_studio",
                    onClick = { viewModel.openViewer(ActiveViewer.ThemeStudio) }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Apps,
                    title = "App Icon Studio",
                    subtitle = "Default / Current + 12 generated designs • Active: $activeLogoLabel",
                    testTag = "settings_icon_studio",
                    onClick = { viewModel.openViewer(ActiveViewer.AppIconStudio) }
                )
                HorizontalDivider()
                val bgStyleLabel = remember(settings.launcherIconBgStyle) {
                    runCatching { LauncherIconBgStyle.valueOf(settings.launcherIconBgStyle).label }
                        .getOrDefault(LauncherIconBgStyle.LIGHT.label)
                }
                val colorLabel = remember(settings.launcherIconColorId, settings.launcherIconFollowTheme) {
                    if (settings.launcherIconFollowTheme) "Follow app theme"
                    else LauncherIconColorPreset.entries.firstOrNull { it.id == settings.launcherIconColorId }?.label ?: "Violet"
                }
                SettingsNavRow(
                    icon = Icons.Default.AutoAwesome,
                    title = "Launcher icon",
                    subtitle = "$bgStyleLabel • $colorLabel",
                    testTag = "settings_launcher_icon",
                    onClick = { showLauncherIconDialog = true }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.ViewList,
                    title = "Action menu layout",
                    subtitle = "Customize order of the 12-option 2-column long-press menu",
                    testTag = "settings_action_menu_layout",
                    onClick = { showActionMenuLayoutDialog = true }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.ColorLens,
                    title = "Custom Color Studio",
                    subtitle = "HEX / RGB / HSL picker & saved custom themes",
                    testTag = "settings_color_studio",
                    onClick = { viewModel.openViewer(ActiveViewer.CustomColorStudio) }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.PlayCircleOutline,
                    title = "Splash Screen Settings",
                    subtitle = if (settings.splashEnabled) "${settings.splashAnimation.label} • ${settings.splashDurationMs} ms" else "Hidden",
                    testTag = "settings_splash_studio",
                    onClick = { viewModel.openViewer(ActiveViewer.SplashSettings) }
                )
                HorizontalDivider()
                Text("Icon Style", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconStyle.entries.forEach { style ->
                        FilterChip(
                            selected = settings.iconStyle == style,
                            onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(iconStyle = style) } } },
                            label = { Text(style.label) }
                        )
                    }
                }
                SettingSwitchRow("Colorful Category Folder Icons", settings.colorfulFolderIcons) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(colorfulFolderIcons = checked) } }
                }
            }
        }

        // 1b. STARTUP
        item {
            val leftLabel = remember(settings.leftStartupPathMode) {
                runCatching { StartupPathMode.valueOf(settings.leftStartupPathMode).label }.getOrDefault(StartupPathMode.LAST_PATH.label)
            }
            val rightLabel = remember(settings.rightStartupPathMode) {
                runCatching { StartupPathMode.valueOf(settings.rightStartupPathMode).label }.getOrDefault(StartupPathMode.LAST_PATH.label)
            }
            SettingsCard(title = "Startup", icon = Icons.Default.FolderOpen) {
                SettingsNavRow(
                    icon = Icons.Default.FolderOpen,
                    title = "Startup paths window",
                    subtitle = "Left: $leftLabel • Right: $rightLabel",
                    testTag = "settings_startup_paths",
                    onClick = { showStartupPathsDialog = true }
                )
            }
        }

        // 2. APP PROTECTION STUDIO
        item {
            SettingsCard(title = "App Protection Studio", icon = Icons.Default.Shield) {
                SettingsNavRow(
                    icon = Icons.Default.Lock,
                    title = "DEX Encryption",
                    subtitle = "AES-256-GCM encrypted DEX vault (.ndexenc) with SHA-256 checks",
                    testTag = "settings_dex_encryption",
                    onClick = { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.DEX_ENCRYPTION)) }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.EnhancedEncryption,
                    title = "Assets Encryption",
                    subtitle = "Encrypt assets/ inside a rebuilt signed APK + Kotlin helper",
                    testTag = "settings_assets_encryption",
                    onClick = { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.ASSETS_ENCRYPTION)) }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Shield,
                    title = "N Encryption",
                    subtitle = "Combined asset encryption, DEX vault, optimize & sign",
                    testTag = "settings_n_encryption",
                    onClick = { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.N_ENCRYPTION)) }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Key,
                    title = "Secure Key Registry",
                    subtitle = "View non-secret salts & SHA-256 key fingerprints",
                    testTag = "settings_key_registry",
                    onClick = { showKeyRegistryDialog = true }
                )
            }
        }

        // 2b. ADVANCED TOOLS
        item {
            val progAnimLabel = remember(settings.progressbarAnimationStyle) {
                ProgressbarAnimationStyle.fromStored(settings.progressbarAnimationStyle).label
            }
            SettingsCard(title = "Advanced Tools", icon = Icons.Default.Layers) {
                SettingsNavRow(
                    icon = Icons.Default.Lock,
                    title = "APK Protection",
                    subtitle = "Advanced protection for APK DEX classes",
                    testTag = "settings_adv_apk_protection",
                    onClick = { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.DEX_ENCRYPTION)) }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Code,
                    title = "Regex Smali Maker",
                    subtitle = "Create and manage custom Regex Smali methods",
                    testTag = "settings_adv_regex_maker",
                    onClick = { showRegexMakerDialog = true }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Visibility,
                    title = "Current Activity View",
                    subtitle = "View the running Activity and available Activity classes",
                    testTag = "settings_adv_current_activity",
                    onClick = { showCurrentActivityDialog = true }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.EnhancedEncryption,
                    title = "Resource Confusion",
                    subtitle = "Advanced protection for APK resource files",
                    testTag = "settings_adv_resource_confusion",
                    onClick = { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.ASSETS_ENCRYPTION)) }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Tune,
                    title = "Global Animation Bar (10 Effects)",
                    subtitle = "$progAnimLabel • Speed ${"%.1f".format(settings.animationSpeed)}x",
                    testTag = "settings_adv_progressbar_anim",
                    onClick = { showProgressAnimDialog = true }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Description,
                    title = "N Font (${com.niamo.nmanager.settings.NFontCatalog.allFonts.size} Styles)",
                    subtitle = com.niamo.nmanager.settings.NFontCatalog.allFonts.firstOrNull { it.id == settings.selectedFontId }?.name
                        ?: if (settings.selectedFontId == com.niamo.nmanager.settings.NFontCatalog.CUSTOM_IMPORTED_ID) "Custom Imported Font"
                        else "System Default",
                    testTag = "settings_n_font",
                    showVipBadge = !vipIsActive,
                    onClick = { viewModel.openViewer(ActiveViewer.NFontManager) }
                )
            }
        }

        // 2b. VIP MEMBERSHIP & TELEGRAM COMMUNITY
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsCard(title = strings.sectionMembership, icon = Icons.Default.Security) {
                    Text(
                        when (vipStatus.state) {
                            VipMembershipState.VIP_ACTIVE ->
                                "VIP Active: ${vipStatus.tierName} • Thanks For Purchase VIP!"
                            VipMembershipState.VIP_EXPIRED ->
                                "VIP Expired • Renew with the owner to unlock VIP features again."
                            VipMembershipState.ACTIVATION_REQUIRED ->
                                "Activation Required • Stored VIP record could not be verified."
                            VipMembershipState.FREE ->
                                "Status: Free User • Unlock N APK Editor, Java Builder, Premium Themes, Logos, N Font, Animations, N Music & N Games."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("settings_vip_status_text")
                    )
                    Button(
                        onClick = { viewModel.openViewer(ActiveViewer.PurchaseVip) },
                        modifier = Modifier.fillMaxWidth().testTag("settings_open_vip_btn")
                    ) {
                        Text(if (vipIsActive) strings.manageVip else strings.vipTitle)
                    }
                }
                SettingsCard(title = strings.telegramCommunity, icon = Icons.Default.Info) {
                    Text(
                        "Join updates, guides, and direct owner support on Telegram.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val ok = com.niamo.nmanager.vip.VipManager.openExternalUrl(
                                    context,
                                    com.niamo.nmanager.vip.VipManager.TELEGRAM_CHANNEL_URL
                                )
                                if (!ok) viewModel.showToast("Open ${com.niamo.nmanager.vip.VipManager.TELEGRAM_CHANNEL_URL}")
                            },
                            modifier = Modifier.weight(1f).testTag("settings_telegram_channel_btn")
                        ) { Text("Channel") }
                        OutlinedButton(
                            onClick = {
                                val ok = com.niamo.nmanager.vip.VipManager.openExternalUrl(
                                    context,
                                    com.niamo.nmanager.vip.VipManager.OWNER_TELEGRAM_URL
                                )
                                if (!ok) viewModel.showToast("Open ${com.niamo.nmanager.vip.VipManager.OWNER_TELEGRAM_URL}")
                            },
                            modifier = Modifier.weight(1f).testTag("settings_telegram_owner_btn")
                        ) { Text("Owner @Niamo19") }
                    }
                }
            }
        }

        // 2c. LANGUAGE
        item {
            var showAllLangs by remember { mutableStateOf(false) }
            val currentLangOpt = remember(settings.languageCode) {
                com.niamo.nmanager.settings.NLocalization.optionFor(settings.languageCode)
            }
            SettingsCard(title = "${strings.languageLabel} (${com.niamo.nmanager.settings.NLocalization.supportedLanguages.size})", icon = Icons.Default.Info) {
                Text(
                    "${strings.activeLanguagePrefix}: ${currentLangOpt.nativeName} (${currentLangOpt.code.uppercase()}) • ${currentLangOpt.coverage.badge}. Complete: EN, BN, HI, UR (RTL), TR, AR (RTL), ZH, JA, KO, ID.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.niamo.nmanager.settings.NLocalization.supportedLanguages.take(9).forEach { lang ->
                        FilterChip(
                            selected = settings.languageCode == lang.code,
                            onClick = {
                                scope.launch {
                                    viewModel.settingsRepo.update { it.copy(languageCode = lang.code) }
                                    viewModel.showToast("${strings.languageLabel}: ${lang.nativeName}")
                                }
                            },
                            label = { Text("${lang.nativeName} (${lang.code.uppercase()})") },
                            modifier = Modifier.testTag("settings_lang_${lang.code}")
                        )
                    }
                }
                OutlinedButton(
                    onClick = { showAllLangs = true },
                    modifier = Modifier.fillMaxWidth().testTag("settings_open_lang_manager_btn")
                ) {
                    Text("${strings.browseAllLanguages} (${com.niamo.nmanager.settings.NLocalization.supportedLanguages.size})")
                }
            }
            if (showAllLangs) {
                LanguageManagerDialog(
                    currentLanguageCode = settings.languageCode,
                    onDismiss = { showAllLangs = false },
                    onSelect = { lang ->
                        scope.launch {
                            viewModel.settingsRepo.update { it.copy(languageCode = lang.code) }
                            viewModel.showToast("${strings.languageLabel}: ${lang.nativeName} (${lang.coverage.badge})")
                        }
                    }
                )
            }
        }

        // 3. EDITOR
        item {
            SettingsCard(title = strings.sectionEditor, icon = Icons.Default.Code) {
                Text(strings.defaultEncoding, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("UTF-8", "UTF-16LE", "ISO-8859-1", "US-ASCII").forEach { enc ->
                        FilterChip(
                            selected = settings.defaultEncoding == enc,
                            onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(defaultEncoding = enc) } } },
                            label = { Text(enc) }
                        )
                    }
                }
                SettingSwitchRow(strings.syntaxHighlighting, settings.editorSyntaxHighlighting) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(editorSyntaxHighlighting = checked) } }
                }
                Text("Font Size: ${settings.editorFontSizeSp} sp", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = settings.editorFontSizeSp.toFloat(),
                    onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(editorFontSizeSp = v.toInt()) } } },
                    valueRange = 9f..24f
                )
                SettingSwitchRow(strings.autoSave, settings.editorAutoSave) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(editorAutoSave = checked) } }
                }
                SettingSwitchRow(strings.wordWrap, settings.editorWordWrap) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(editorWordWrap = checked) } }
                }
            }
        }

        // 4. FILE MANAGER
        item {
            SettingsCard(title = strings.sectionFileManager, icon = Icons.Default.FolderOpen) {
                Text(strings.defaultStorage, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Internal Storage", "Workspace", "Downloads", "Root Directory").forEach { mode ->
                        FilterChip(
                            selected = settings.defaultStorageMode == mode,
                            onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(defaultStorageMode = mode) } } },
                            label = { Text(mode) }
                        )
                    }
                }
                SettingSwitchRow("Dual-Pane Mode", settings.dualPaneEnabled) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(dualPaneEnabled = checked) } }
                }
                SettingSwitchRow("Show Hidden Files (.*)", settings.showHiddenFiles) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(showHiddenFiles = checked) } }
                }
                SettingSwitchRow("Folders First", settings.foldersFirst) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(foldersFirst = checked) } }
                }
                SettingSwitchRow("Show Folder Item Counts", settings.showFolderItemCounts) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(showFolderItemCounts = checked) } }
                }
                Text("Grid Columns: ${settings.gridColumns}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = settings.gridColumns.toFloat(),
                    onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(gridColumns = v.toInt()) } } },
                    valueRange = 2f..6f,
                    steps = 3
                )
                Text("Folder Display Density", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ListDensity.entries.forEach { d ->
                        FilterChip(
                            selected = settings.listDensity == d,
                            onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(listDensity = d) } } },
                            label = { Text(d.label) }
                        )
                    }
                }
                Text("File Sorting", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SortField.entries.forEach { s ->
                        FilterChip(
                            selected = settings.defaultSortField == s,
                            onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(defaultSortField = s) } } },
                            label = { Text(s.label) }
                        )
                    }
                }
                Text("Archive Compression Level: ${settings.defaultArchiveCompressionLevel}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = settings.defaultArchiveCompressionLevel.toFloat(),
                    onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(defaultArchiveCompressionLevel = v.toInt()) } } },
                    valueRange = 1f..9f,
                    steps = 7
                )
                HorizontalDivider()
                SettingSwitchRow("Confirm Before Delete", settings.confirmBeforeDelete) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(confirmBeforeDelete = checked) } }
                }
                SettingSwitchRow("Move Deleted Files to Trash", settings.moveDeletedToTrash) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(moveDeletedToTrash = checked) } }
                }
                SettingSwitchRow("Confirm Before Overwrite", settings.confirmBeforeOverwrite) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(confirmBeforeOverwrite = checked) } }
                }
            }
        }

        // 5. SECURITY
        item {
            val fpCapability = remember(context) {
                BiometricAuthHelper.checkCapability(context, BiometricModality.FINGERPRINT)
            }
            val faceCapability = remember(context) {
                BiometricAuthHelper.checkCapability(context, BiometricModality.FACE)
            }
            SettingsCard(title = "Security", icon = Icons.Default.Security) {
                SettingSwitchRow("App Lock (Local PIN)", settings.appLockEnabled) { checked ->
                    if (checked) {
                        if (settings.appLockPinHash.isBlank()) {
                            showPinSetupDialog = true
                        } else {
                            scope.launch { viewModel.settingsRepo.update { it.copy(appLockEnabled = true) } }
                        }
                    } else {
                        scope.launch { viewModel.settingsRepo.update { it.copy(appLockEnabled = false) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showPinSetupDialog = true },
                        modifier = Modifier.testTag("settings_pin_setup_btn")
                    ) {
                        Text(if (settings.appLockPinHash.isBlank()) "Set PIN (3-Step)" else "Change PIN (3-Step)")
                    }
                    if (settings.appLockPinHash.isNotBlank()) {
                        TextButton(onClick = {
                            scope.launch {
                                viewModel.settingsRepo.update {
                                    it.copy(
                                        appLockEnabled = false,
                                        appLockPinHash = "",
                                        fingerprintUnlockEnabled = false,
                                        fingerprintConfirmedSteps = 0,
                                        faceUnlockEnabled = false,
                                        faceConfirmedSteps = 0
                                    )
                                }
                                viewModel.showToast("App Lock PIN and biometrics disabled")
                            }
                        }) { Text("Remove PIN") }
                    }
                }
                HorizontalDivider()
                SettingSwitchRow("Fingerprint Unlock", settings.fingerprintUnlockEnabled) { checked ->
                    if (checked) {
                        if (settings.appLockPinHash.isBlank()) {
                            viewModel.showToast("Set a 3-step PIN first before enabling Fingerprint Unlock.")
                            showPinSetupDialog = true
                        } else {
                            activeBiometricSetup = BiometricModality.FINGERPRINT
                        }
                    } else {
                        scope.launch {
                            viewModel.settingsRepo.update {
                                it.copy(fingerprintUnlockEnabled = false, fingerprintConfirmedSteps = 0)
                            }
                        }
                    }
                }
                Text(
                    if (settings.fingerprintUnlockEnabled) {
                        "Verified (${settings.fingerprintConfirmedSteps}/3 confirmation scans) • ${fpCapability.statusMessage}"
                    } else {
                        fpCapability.statusMessage
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                SettingSwitchRow("Face Unlock", settings.faceUnlockEnabled) { checked ->
                    if (checked) {
                        if (settings.appLockPinHash.isBlank()) {
                            viewModel.showToast("Set a 3-step PIN first before enabling Face Unlock.")
                            showPinSetupDialog = true
                        } else {
                            activeBiometricSetup = BiometricModality.FACE
                        }
                    } else {
                        scope.launch {
                            viewModel.settingsRepo.update {
                                it.copy(faceUnlockEnabled = false, faceConfirmedSteps = 0)
                            }
                        }
                    }
                }
                Text(
                    if (settings.faceUnlockEnabled) {
                        "Verified (${settings.faceConfirmedSteps}/3 confirmation scans) • ${faceCapability.statusMessage}"
                    } else {
                        faceCapability.statusMessage
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { activeBiometricSetup = BiometricModality.FINGERPRINT },
                        modifier = Modifier.testTag("settings_fp_enroll_btn")
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Fingerprint")
                    }
                    OutlinedButton(
                        onClick = { activeBiometricSetup = BiometricModality.FACE },
                        modifier = Modifier.testTag("settings_face_enroll_btn")
                    ) {
                        Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Face")
                    }
                }
                SettingSwitchRow("Privacy: Hide in Recents (FLAG_SECURE)", settings.hideInRecents) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(hideInRecents = checked) } }
                }
                Text(
                    "PINs are stored locally as salted SHA-256 hashes inside DataStore. Fingerprint and Face unlock use Android BiometricPrompt — N Manager never stores raw biometric images or templates.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 6. ADVANCED
        item {
            SettingsCard(title = "Advanced", icon = Icons.Default.Tune) {
                Text("All Files Access: ${if (perms.hasAllFilesAccess) "Granted" else "Not granted"}", style = MaterialTheme.typography.bodySmall)
                Text("Install Packages: ${if (perms.hasInstallPackagesPermission) "Allowed" else "Prompt on install"}", style = MaterialTheme.typography.bodySmall)
                Text("Notifications (API ${perms.sdkInt}): ${if (perms.hasNotificationsPermission) "Granted" else "Not granted"}", style = MaterialTheme.typography.bodySmall)
                Text("Camera Access: ${if (perms.hasCameraPermission) "Granted" else "Not granted (requested only when needed)"}", style = MaterialTheme.typography.bodySmall)
                Text("Photo/Media Picker: Zero-permission Android Photo Picker", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { context.startActivity(StoragePermissionManager.buildAllFilesAccessIntent(context)) }) {
                        Text("Storage")
                    }
                    OutlinedButton(onClick = { context.startActivity(StoragePermissionManager.buildNotificationsIntent(context)) }) {
                        Text("Notifications")
                    }
                    OutlinedButton(onClick = { context.startActivity(StoragePermissionManager.buildAppDetailsIntent(context)) }) {
                        Text("App Info")
                    }
                    OutlinedButton(onClick = { safLauncher.launch(null) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mount SAF")
                    }
                }
                safMounts.forEach { mount ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(mount.displayName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        IconButton(onClick = { viewModel.removeSafMount(mount.uriString) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Unmount ${mount.displayName}")
                        }
                    }
                }
                HorizontalDivider()
                Text(
                    "Shizuku Integration: ${if (!privStatus.shizukuInstalled) "Not installed" else if (privStatus.shizukuPermissionGranted) "Connected & Authorized (v${privStatus.shizukuVersion})" else if (privStatus.shizukuBinderAlive) "Running (Needs permission)" else "Installed (Service stopped)"}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (privStatus.shizukuInstalled && privStatus.shizukuBinderAlive && !privStatus.shizukuPermissionGranted) {
                    Button(onClick = { PrivilegedAccessManager.requestShizukuPermission() }) {
                        Text("Authorize Shizuku")
                    }
                }
                HorizontalDivider()
                Text("Root Access Status: ${privStatus.rootStatusSummary}", style = MaterialTheme.typography.bodySmall)
                if (privStatus.rootBinaryDetected) {
                    OutlinedButton(onClick = { showRootWarningDialog = true }) {
                        Text("Test Explicit Root Approval")
                    }
                }
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.BugReport,
                    title = "Debug Information",
                    subtitle = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • ${Build.SUPPORTED_ABIS.firstOrNull() ?: "—"}",
                    testTag = "settings_debug_info",
                    onClick = { showDebugDialog = true }
                )
            }
        }

        // 6.5 PERFORMANCE & DIAGNOSTICS
        item {
            val strings = com.niamo.nmanager.settings.LocalNStrings.current
            val memSnap = remember(context) { CrashLogManager.inspectMemory(context) }
            val currentPerfMode = remember(settings.performanceMode) {
                com.niamo.nmanager.performance.PerformanceMode.fromStored(settings.performanceMode)
            }
            SettingsCard(title = strings.performanceCenter, icon = Icons.Default.Speed) {
                Text(strings.performanceModeTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.niamo.nmanager.performance.PerformanceMode.entries.forEach { mode ->
                        androidx.compose.material3.FilterChip(
                            selected = currentPerfMode == mode,
                            onClick = {
                                scope.launch { viewModel.settingsRepo.update { it.copy(performanceMode = mode.id) } }
                            },
                            label = { Text(mode.shortLabel, maxLines = 1) },
                            modifier = Modifier.weight(1f).testTag("settings_perf_mode_${mode.name.lowercase()}")
                        )
                    }
                }
                Text(
                    currentPerfMode.summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SettingSwitchRow(strings.autoOptimize, settings.autoOptimizeEnabled) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(autoOptimizeEnabled = checked) } }
                }
                SettingSwitchRow("Reduce Animations (Low-End Mode)", settings.reduceAnimations) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(reduceAnimations = checked) } }
                }
                SettingsNavRow(
                    icon = Icons.Default.Speed,
                    title = strings.performanceCenter,
                    subtitle = "Live FPS, jank, RAM/CPU, thermal & optimization report",
                    testTag = "settings_open_perf_center",
                    onClick = { viewModel.openViewer(ActiveViewer.PerformanceDiagnostics) }
                )
                Text(
                    "Heap: ${memSnap.usedHeapMb}/${memSnap.maxHeapMb} MB • System RAM free: ${memSnap.freeSystemMb}/${memSnap.totalSystemMb} MB • LowRAM=${memSnap.isLowRamDevice}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val removed = CrashLogManager.cleanupStaleTempFiles(context, maxAgeMs = 0L)
                                viewModel.showToast("Cleaned $removed temporary cache item(s).")
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("settings_clean_temp_btn")
                    ) {
                        Text("Clean Temp Cache", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                crashLogs = CrashLogManager.listLogs(context)
                                showCrashLogsDialog = true
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("settings_crash_logs_btn")
                    ) {
                        Text("Crash Logs", maxLines = 1)
                    }
                }
            }
        }

        // 7. ABOUT
        item {
            SettingsCard(title = "About", icon = Icons.Default.Info) {
                Button(onClick = {
                    scope.launch {
                        val json = viewModel.settingsRepo.exportSettingsJson(settings)
                        val out = withContext(Dispatchers.IO) {
                            val dir = NManagerStorage.backupsDir(context)
                            File(dir, "nmanager_settings_backup.json").also { it.writeText(json) }
                        }
                        viewModel.showToast("Exported backup to ${NManagerStorage.displayPath(context, NManagerStorage.Subfolder.BACKUPS)}/${out.name}")
                    }
                }) {
                    Icon(Icons.Default.Backup, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export Preferences Backup")
                }
                HorizontalDivider()
                Text("N Manager", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Developed by Niamo.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Offline-first native Android dual-pane file manager, archive manager, syntax-highlighted code editor, streaming hex editor, SQLite inspector, and authorized APK/DEX/ARSC analysis toolkit.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Package: com.niamo.nmanager • v1.0.0", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.SystemUpdate,
                    title = "Check for updates",
                    subtitle = "Current installed version: v1.0.0 (offline check)",
                    testTag = "settings_check_updates",
                    onClick = {
                        infoDialogTitleAndBody = "Check for updates" to
                            "N Manager v1.0.0 (com.niamo.nmanager)\n\n" +
                            "You are running the latest bundled build. N Manager operates offline-first without background telemetry."
                    }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Policy,
                    title = "Privacy policy",
                    subtitle = "Offline-first storage & biometric privacy",
                    testTag = "settings_privacy_policy",
                    onClick = {
                        infoDialogTitleAndBody = "Privacy Policy" to
                            "N Manager is an offline-first utility. All files, bookmarks, editor history, and preferences stay strictly on your device.\n\n" +
                            "• PINs are stored only as salted SHA-256 hashes inside local DataStore.\n" +
                            "• Fingerprint and Face unlock use Android BiometricPrompt — N Manager never captures, uploads, or stores raw biometric images or templates.\n" +
                            "• Diagnostic reports are generated locally only when you tap Contact support."
                    }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Description,
                    title = "Terms of service",
                    subtitle = "Authorized use guidelines",
                    testTag = "settings_terms_of_service",
                    onClick = {
                        infoDialogTitleAndBody = "Terms of Service" to
                            "Use N Manager only to manage, inspect, back up, edit, and sign files and Android packages that you own or are explicitly authorized to modify.\n\n" +
                            "Modifying protected third-party software without authorization may violate applicable laws or app store terms."
                    }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Gavel,
                    title = "Open source licenses",
                    subtitle = "AndroidX, Compose, Room, DataStore, apksig, smali & Shizuku",
                    testTag = "settings_licenses",
                    onClick = { showLicensesDialog = true }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.MailOutline,
                    title = "Contact support",
                    subtitle = "sahibpro032@gmail.com • Save diagnostic summary",
                    testTag = "settings_contact_support",
                    onClick = {
                        scope.launch {
                            val reportText = buildString {
                                appendLine("N Manager Diagnostic Summary")
                                appendLine("Version: 1.0.0 (com.niamo.nmanager)")
                                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                                appendLine("Active Theme: ${settings.selectedThemeId}")
                                appendLine("Active Logo: ${settings.selectedLogoId}")
                                appendLine("All Files Access: ${perms.hasAllFilesAccess}")
                            }
                            val savedFile = withContext(Dispatchers.IO) {
                                runCatching {
                                    File(NManagerStorage.logsDir(context), "diagnostic_report.txt").apply {
                                        writeText(reportText)
                                    }
                                }.getOrNull()
                            }
                            val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:sahibpro032@gmail.com")
                                putExtra(Intent.EXTRA_SUBJECT, "N Manager v1.0.0 Support")
                                putExtra(Intent.EXTRA_TEXT, reportText)
                            }
                            runCatching { context.startActivity(emailIntent) }.onFailure {
                                val pathMsg = savedFile?.absolutePath ?: "logs/diagnostic_report.txt"
                                viewModel.showToast("Saved diagnostic report to $pathMsg")
                            }
                        }
                    }
                )
                HorizontalDivider()
                SettingsNavRow(
                    icon = Icons.Default.Info,
                    title = "About N Manager",
                    subtitle = "Developed by Niamo • Package info",
                    testTag = "settings_about_app",
                    onClick = {
                        infoDialogTitleAndBody = "About N Manager" to
                            "N Manager v1.0.0\n" +
                            "Package: com.niamo.nmanager\n" +
                            "Developed by Niamo.\n\n" +
                            "Offline-first dual-pane file manager, archive manager, code editor, hex editor, SQLite inspector, and authorized APK/DEX/ARSC analysis studio."
                    }
                )
            }
        }
    }

    if (showRootWarningDialog) {
        AlertDialog(
            onDismissRequest = { showRootWarningDialog = false },
            title = { Text("Explicit Root Approval") },
            text = { Text("Only proceed if you explicitly authorize invoking 'su -c id' to verify root access. N Manager never executes root commands silently.") },
            confirmButton = {
                Button(onClick = {
                    showRootWarningDialog = false
                    scope.launch {
                        PrivilegedAccessManager.checkRootApprovalExplicit()
                            .onSuccess { viewModel.showToast("Root approved: $it") }
                            .onFailure { viewModel.showToast("Root denied: ${it.message}") }
                    }
                }) { Text("Approve") }
            },
            dismissButton = { TextButton(onClick = { showRootWarningDialog = false }) { Text("Cancel") } }
        )
    }

    if (showPinSetupDialog) {
        var step by remember { mutableStateOf(1) }
        var firstPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var reenterPin by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }

        val stepTitle = when (step) {
            1 -> "Step 1 of 3 — Set PIN"
            2 -> "Step 2 of 3 — Confirm PIN"
            else -> "Step 3 of 3 — Re-enter PIN"
        }
        val activeValue = when (step) {
            1 -> firstPin
            2 -> confirmPin
            else -> reenterPin
        }

        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text(stepTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when (step) {
                            1 -> "Choose a 4–8 digit PIN to protect N Manager."
                            2 -> "Confirm the PIN you just entered."
                            else -> "Re-enter your PIN one final time to activate App Lock."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = activeValue,
                        onValueChange = { raw ->
                            val clean = raw.filter(Char::isDigit).take(8)
                            when (step) {
                                1 -> firstPin = clean
                                2 -> confirmPin = clean
                                else -> reenterPin = clean
                            }
                            pinError = null
                        },
                        label = { Text(if (step == 1) "New PIN (4-8 digits)" else if (step == 2) "Confirm PIN" else "Re-enter PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinError != null,
                        supportingText = pinError?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth().testTag("pin_setup_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (step) {
                            1 -> {
                                if (firstPin.length < 4) pinError = "Enter at least 4 digits."
                                else {
                                    step = 2
                                    pinError = null
                                }
                            }
                            2 -> {
                                if (confirmPin != firstPin) {
                                    pinError = "Confirmation PIN does not match."
                                    confirmPin = ""
                                } else {
                                    step = 3
                                    pinError = null
                                }
                            }
                            else -> {
                                if (reenterPin != firstPin) {
                                    pinError = "Re-entered PIN does not match."
                                    reenterPin = ""
                                } else {
                                    val hash = SettingsPreferencesRepository.hashPin(firstPin)
                                    scope.launch {
                                        viewModel.settingsRepo.update { it.copy(appLockEnabled = true, appLockPinHash = hash) }
                                        viewModel.showToast("3-step App Lock PIN enabled")
                                    }
                                    showPinSetupDialog = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("pin_setup_next_btn")
                ) {
                    Text(if (step < 3) "Next" else "Activate PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (step > 1) {
                        step -= 1
                        pinError = null
                    } else {
                        showPinSetupDialog = false
                    }
                }) { Text(if (step > 1) "Back" else "Cancel") }
            }
        )
    }

    activeBiometricSetup?.let { modality ->
        var bioError by remember(modality) { mutableStateOf<String?>(null) }
        val capability = remember(context, modality) { BiometricAuthHelper.checkCapability(context, modality) }
        val activity = context as? FragmentActivity
        val isModalitySupported = if (modality == BiometricModality.FACE) {
            capability.canUseFaceBiometric
        } else {
            capability.canPromptBiometricOnly
        }
        val canFallbackToDeviceCredential = capability.deviceCredentialReady && activity != null

        AlertDialog(
            onDismissRequest = { activeBiometricSetup = null },
            icon = {
                Icon(
                    if (modality == BiometricModality.FACE) Icons.Default.Face else Icons.Default.Fingerprint,
                    contentDescription = modality.label,
                    tint = if (isModalitySupported) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    if (isModalitySupported) "Enable ${modality.label} Unlock"
                    else "${modality.label} Unlock Unavailable"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (modality == BiometricModality.FACE && !isModalitySupported) {
                            BiometricAuthHelper.FACE_UNSUPPORTED_MESSAGE
                        } else {
                            capability.statusMessage
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isModalitySupported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                    )
                    if (!isModalitySupported) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Hardware Diagnostics", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                Text(capability.diagnosticsSummary, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                            }
                        }
                        if (modality == BiometricModality.FACE && capability.hasFingerprintHardware && capability.canPromptBiometricOnly) {
                            OutlinedButton(
                                onClick = { activeBiometricSetup = BiometricModality.FINGERPRINT },
                                modifier = Modifier.fillMaxWidth().testTag("biometric_switch_to_fp_btn")
                            ) {
                                Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Use Fingerprint Instead")
                            }
                        }
                    }
                    if (bioError != null) {
                        Text(bioError!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    Text(
                        "Verification runs strictly through Android BiometricPrompt. N Manager never simulates biometric scans and never captures or saves face images or biometric templates.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                when {
                    isModalitySupported && activity != null -> {
                        Button(
                            onClick = {
                                BiometricAuthHelper.promptAuthenticate(
                                    activity = activity,
                                    title = "Verify ${modality.label} Unlock",
                                    subtitle = "Confirm using Android system ${modality.label} prompt",
                                    allowDeviceCredentialFallback = false,
                                    onSuccess = {
                                        scope.launch {
                                            viewModel.settingsRepo.update {
                                                if (modality == BiometricModality.FACE) {
                                                    it.copy(
                                                        appLockEnabled = true,
                                                        faceUnlockEnabled = true,
                                                        faceConfirmedSteps = 1
                                                    )
                                                } else {
                                                    it.copy(
                                                        appLockEnabled = true,
                                                        fingerprintUnlockEnabled = true,
                                                        fingerprintConfirmedSteps = 1
                                                    )
                                                }
                                            }
                                            viewModel.showToast("${modality.label} Unlock enabled")
                                        }
                                        activeBiometricSetup = null
                                    },
                                    onError = { msg -> bioError = msg }
                                )
                            },
                            modifier = Modifier.testTag("biometric_verify_btn")
                        ) {
                            Text("Verify ${modality.label}")
                        }
                    }
                    canFallbackToDeviceCredential -> {
                        Button(
                            onClick = {
                                BiometricAuthHelper.promptAuthenticate(
                                    activity = activity!!,
                                    title = "Verify Device Credentials",
                                    subtitle = "Use your PIN, Pattern, or Password",
                                    allowDeviceCredentialFallback = true,
                                    onSuccess = {
                                        scope.launch {
                                            viewModel.settingsRepo.update { it.copy(appLockEnabled = true) }
                                            viewModel.showToast("Verified via device credentials (App Lock active)")
                                        }
                                        activeBiometricSetup = null
                                    },
                                    onError = { msg -> bioError = msg }
                                )
                            },
                            modifier = Modifier.testTag("biometric_device_cred_btn")
                        ) {
                            Text("Use Device PIN/Pattern")
                        }
                    }
                    else -> {
                        Button(
                            onClick = {
                                runCatching { context.startActivity(BiometricAuthHelper.buildEnrollIntent()) }
                                    .onFailure { viewModel.showToast("Open Android Security Settings to enroll biometrics.") }
                            },
                            modifier = Modifier.testTag("biometric_open_settings_btn")
                        ) {
                            Text("Open Android Settings")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { activeBiometricSetup = null }) { Text("Close") }
            }
        )
    }

    if (showKeyRegistryDialog) {
        val records = remember { AppProtectionEngine.listKeyRegistry(context) }
        AlertDialog(
            onDismissRequest = { showKeyRegistryDialog = false },
            title = { Text("Secure Key Registry") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (records.isEmpty()) {
                        Text("No protection jobs recorded yet.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        records.forEach { rec ->
                            Text(rec, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showKeyRegistryDialog = false }) { Text("Close") } }
        )
    }

    if (showDebugDialog) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val infoText = buildString {
            appendLine("App: N Manager (com.niamo.nmanager)")
            appendLine("Version: 1.0.0")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("RAM Available: ${FileManagerRepository.formatSize(memInfo.availMem)} / ${FileManagerRepository.formatSize(memInfo.totalMem)}")
            if (stat != null) {
                appendLine("Data Storage Free: ${FileManagerRepository.formatSize(stat.availableBytes)} / ${FileManagerRepository.formatSize(stat.totalBytes)}")
            }
            appendLine("Active Theme: ${settings.selectedThemeId}")
            appendLine("Active Logo: ${settings.selectedLogoId}")
            appendLine("Themes Loaded: ${ThemeCatalog.allThemes.size} built-in, ${settings.customThemes.size} custom")
            appendLine("Logos Available: ${LauncherIconCatalog.logos.size} generated + Default")
        }
        AlertDialog(
            onDismissRequest = { showDebugDialog = false },
            title = { Text("Debug Information") },
            text = {
                Text(infoText.trim(), fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
            },
            confirmButton = { TextButton(onClick = { showDebugDialog = false }) { Text("Close") } }
        )
    }

    if (showLicensesDialog) {
        val licenses = listOf(
            "AndroidX Jetpack Compose / Material 3 — Apache 2.0",
            "AndroidX Room / DataStore / DocumentFile — Apache 2.0",
            "Kotlin Coroutines & Serialization — Apache 2.0",
            "com.android.tools.build:apksig — Apache 2.0",
            "com.android.tools.smali (smali / baksmali / dexlib2) — BSD 3-Clause",
            "Shizuku API — Apache 2.0",
            "BouncyCastle Crypto — MIT"
        )
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Open Source Licenses") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    licenses.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLicensesDialog = false }) { Text("Close") } }
        )
    }

    if (showLauncherIconDialog) {
        LauncherIconCustomizerDialog(
            initialBgStyle = settings.launcherIconBgStyle,
            initialColorId = settings.launcherIconColorId,
            initialFollowTheme = settings.launcherIconFollowTheme,
            onDismiss = { showLauncherIconDialog = false },
            onOpenFullStudio = { viewModel.openViewer(ActiveViewer.AppIconStudio) },
            onConfirm = { bgStyle, colorId, followTheme ->
                showLauncherIconDialog = false
                scope.launch {
                    viewModel.settingsRepo.update {
                        it.copy(
                            launcherIconBgStyle = bgStyle,
                            launcherIconColorId = colorId,
                            launcherIconFollowTheme = followTheme
                        )
                    }
                    viewModel.showToast("Launcher icon style saved")
                }
            }
        )
    }

    if (showActionMenuLayoutDialog) {
        ActionMenuLayoutDialog(
            initialOrderCsv = settings.actionMenuOrderCsv,
            onDismiss = { showActionMenuLayoutDialog = false },
            onSave = { csv ->
                showActionMenuLayoutDialog = false
                scope.launch {
                    viewModel.settingsRepo.update { it.copy(actionMenuOrderCsv = csv) }
                    viewModel.showToast("Action menu layout updated")
                }
            }
        )
    }

    if (showStartupPathsDialog) {
        StartupPathsDialog(
            leftModeName = settings.leftStartupPathMode,
            rightModeName = settings.rightStartupPathMode,
            onDismiss = { showStartupPathsDialog = false },
            onSave = { leftMode, rightMode ->
                showStartupPathsDialog = false
                scope.launch {
                    viewModel.settingsRepo.update {
                        it.copy(
                            leftStartupPathMode = leftMode,
                            rightStartupPathMode = rightMode
                        )
                    }
                    viewModel.showToast("Startup paths updated")
                }
            }
        )
    }

    if (showRegexMakerDialog) {
        RegexSmaliMakerDialog(
            initialJson = settings.regexSmaliSnippetsJson,
            onDismiss = { showRegexMakerDialog = false },
            onSaveJson = { json ->
                showRegexMakerDialog = false
                scope.launch {
                    viewModel.settingsRepo.update { it.copy(regexSmaliSnippetsJson = json) }
                    viewModel.showToast("Regex Smali snippets saved")
                }
            }
        )
    }

    if (showCurrentActivityDialog) {
        CurrentActivityViewDialog(onDismiss = { showCurrentActivityDialog = false })
    }

    if (showProgressAnimDialog) {
        ProgressbarAnimationDialog(
            currentStyleName = settings.progressbarAnimationStyle,
            currentSpeed = settings.animationSpeed,
            currentIntensity = settings.animationIntensity,
            currentColorHex = settings.animationColorHex,
            onRequestVip = {
                showProgressAnimDialog = false
                viewModel.openVipGate(VipFeature.PREMIUM_ANIMATIONS)
            },
            onDismiss = { showProgressAnimDialog = false },
            onSelect = { styleName, speed, intensity, colorHex ->
                if (VipManager.isAnimationStyleLocked(styleName)) {
                    showProgressAnimDialog = false
                    viewModel.openVipGate(VipFeature.PREMIUM_ANIMATIONS)
                    return@ProgressbarAnimationDialog
                }
                showProgressAnimDialog = false
                scope.launch {
                    viewModel.settingsRepo.update {
                        it.copy(
                            progressbarAnimationStyle = styleName,
                            animationSpeed = speed,
                            animationIntensity = intensity,
                            animationColorHex = colorHex
                        )
                    }
                    viewModel.showToast("Animation bar updated")
                }
            }
        )
    }

    infoDialogTitleAndBody?.let { (title, body) ->
        SimplePolicyInfoDialog(
            title = title,
            body = body,
            onDismiss = { infoDialogTitleAndBody = null }
        )
    }

    if (showProfileNameDialog) {
        var nameInput by remember { mutableStateOf(settings.profileName) }
        AlertDialog(
            onDismissRequest = { showProfileNameDialog = false },
            title = { Text("Profile Name") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(32) },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_name_input")
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = nameInput.trim().ifBlank { "N Manager User" }
                    showProfileNameDialog = false
                    scope.launch {
                        viewModel.settingsRepo.update { it.copy(profileName = clean) }
                        viewModel.showToast("Profile name saved")
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showProfileNameDialog = false
                        scope.launch {
                            viewModel.settingsRepo.update { it.copy(profileName = "N Manager User") }
                            viewModel.showToast("Profile name reset")
                        }
                    }) { Text("Reset") }
                    TextButton(onClick = { showProfileNameDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    if (showProfileLogoChooser) {
        AlertDialog(
            onDismissRequest = { showProfileLogoChooser = false },
            title = { Text("Select Profile Logo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose a photo from your Gallery or pick an image file.", style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            showProfileLogoChooser = false
                            profileGalleryPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Choose from Gallery") }
                    OutlinedButton(
                        onClick = {
                            showProfileLogoChooser = false
                            profileDocPicker.launch(arrayOf("image/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Choose with File Picker") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProfileLogoChooser = false }) { Text("Close") }
            }
        )
    }

    if (showCrashLogsDialog) {
        AlertDialog(
            onDismissRequest = { showCrashLogsDialog = false },
            title = { Text("Crash & Error Logs (${crashLogs.size})") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (crashLogs.isEmpty()) {
                        Text(
                            "No crash logs recorded locally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        crashLogs.forEach { entry ->
                            Surface(
                                onClick = {
                                    scope.launch {
                                        val fullText = withContext(Dispatchers.IO) {
                                            runCatching { entry.file.readText() }.getOrDefault(entry.preview)
                                        }
                                        selectedCrashBody = entry.title to fullText
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2
                                    )
                                    Text(
                                        "${entry.file.name} • ${entry.sizeBytes} bytes",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCrashLogsDialog = false }) { Text("Close") }
            },
            dismissButton = {
                if (crashLogs.isNotEmpty()) {
                    TextButton(onClick = {
                        scope.launch {
                            val deleted = CrashLogManager.clearAllLogs(context)
                            crashLogs = emptyList()
                            viewModel.showToast("Cleared $deleted crash log(s).")
                        }
                    }) { Text("Clear All", color = MaterialTheme.colorScheme.error) }
                }
            }
        )
    }

    selectedCrashBody?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { selectedCrashBody = null },
            title = { Text(title, maxLines = 2) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        body,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedCrashBody = null }) { Text("Close") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, body)
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, "Share crash log")) }
                }) { Text("Share") }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    showVipBadge: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false))
                if (showVipBadge) {
                    VipBadgeChip()
                }
            }
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
