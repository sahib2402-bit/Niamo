package com.niamo.nmanager.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.ProtectionMode
import com.niamo.nmanager.permissions.StoragePermissionManager
import com.niamo.nmanager.security.AppProtectionEngine
import com.niamo.nmanager.security.PrivilegedAccessManager
import com.niamo.nmanager.settings.IconStyle
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.settings.ListDensity
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.settings.SortField
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.NManagerLogoImage
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val safMounts by viewModel.safMounts.collectAsStateWithLifecycle()
    val perms by viewModel.permissionSnapshot.collectAsStateWithLifecycle()
    val privStatus by viewModel.privilegedStatus.collectAsStateWithLifecycle()

    var showRootWarningDialog by remember { mutableStateOf(false) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showKeyRegistryDialog by remember { mutableStateOf(false) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }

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
                NManagerLogoImage(
                    logoId = settings.selectedLogoId,
                    contentDescription = "Active N Manager logo",
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                )
                Column {
                    Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "${activeThemeDef.name} • Icon: $activeLogoLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                    subtitle = "12 generated logo designs • Active: $activeLogoLabel",
                    testTag = "settings_icon_studio",
                    onClick = { viewModel.openViewer(ActiveViewer.AppIconStudio) }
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

        // 3. EDITOR
        item {
            SettingsCard(title = "Editor", icon = Icons.Default.Code) {
                Text("Default Encoding", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("UTF-8", "UTF-16LE", "ISO-8859-1", "US-ASCII").forEach { enc ->
                        FilterChip(
                            selected = settings.defaultEncoding == enc,
                            onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(defaultEncoding = enc) } } },
                            label = { Text(enc) }
                        )
                    }
                }
                SettingSwitchRow("Syntax Highlighting", settings.editorSyntaxHighlighting) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(editorSyntaxHighlighting = checked) } }
                }
                Text("Font Size: ${settings.editorFontSizeSp} sp", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = settings.editorFontSizeSp.toFloat(),
                    onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(editorFontSizeSp = v.toInt()) } } },
                    valueRange = 9f..24f
                )
                SettingSwitchRow("Auto Save", settings.editorAutoSave) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(editorAutoSave = checked) } }
                }
                SettingSwitchRow("Word Wrap", settings.editorWordWrap) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(editorWordWrap = checked) } }
                }
            }
        }

        // 4. FILE MANAGER
        item {
            SettingsCard(title = "File Manager", icon = Icons.Default.FolderOpen) {
                Text("Default Storage", style = MaterialTheme.typography.titleSmall)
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
                    OutlinedButton(onClick = { showPinSetupDialog = true }) {
                        Text(if (settings.appLockPinHash.isBlank()) "Set PIN" else "Change PIN")
                    }
                    if (settings.appLockPinHash.isNotBlank()) {
                        TextButton(onClick = {
                            scope.launch {
                                viewModel.settingsRepo.update { it.copy(appLockEnabled = false, appLockPinHash = "") }
                                viewModel.showToast("App Lock PIN removed")
                            }
                        }) { Text("Remove PIN") }
                    }
                }
                SettingSwitchRow("Privacy: Hide in Recents (FLAG_SECURE)", settings.hideInRecents) { checked ->
                    scope.launch { viewModel.settingsRepo.update { it.copy(hideInRecents = checked) } }
                }
                Text(
                    "PINs are stored locally as salted SHA-256 hashes inside DataStore. Protection keys derive AES-256-GCM keys via PBKDF2WithHmacSHA256; plaintext passphrases are never persisted.",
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { context.startActivity(StoragePermissionManager.buildAllFilesAccessIntent(context)) }) {
                        Text("Storage Permissions")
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

        // 7. ABOUT
        item {
            SettingsCard(title = "About", icon = Icons.Default.Info) {
                Button(onClick = {
                    scope.launch {
                        val json = viewModel.settingsRepo.exportSettingsJson(settings)
                        val out = File(viewModel.fileRepo.appWorkspaceDir, "nmanager_settings_backup.json")
                        out.writeText(json)
                        viewModel.showToast("Exported backup to Workspace: ${out.name}")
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
                    icon = Icons.Default.Gavel,
                    title = "Open Source Licenses",
                    subtitle = "AndroidX, Compose, Room, DataStore, apksig, smali & Shizuku",
                    testTag = "settings_licenses",
                    onClick = { showLicensesDialog = true }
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
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text("Configure App Lock PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it.filter(Char::isDigit).take(8); pinError = null },
                        label = { Text("New PIN (4-8 digits)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it.filter(Char::isDigit).take(8); pinError = null },
                        label = { Text("Confirm PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinError != null,
                        supportingText = pinError?.let { { Text(it) } }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    when {
                        newPin.length < 4 -> pinError = "Enter at least 4 digits."
                        newPin != confirmPin -> pinError = "PINs do not match."
                        else -> {
                            val hash = SettingsPreferencesRepository.hashPin(newPin)
                            scope.launch {
                                viewModel.settingsRepo.update { it.copy(appLockEnabled = true, appLockPinHash = hash) }
                                viewModel.showToast("App Lock PIN enabled")
                            }
                            showPinSetupDialog = false
                        }
                    }
                }) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showPinSetupDialog = false }) { Text("Cancel") } }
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
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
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
