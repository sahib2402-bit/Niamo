package com.niamo.nmanager.ui

import android.app.Activity
import android.net.Uri
import android.os.Environment
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.ProtectionMode
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.settings.AppThemeMode
import com.niamo.nmanager.ui.components.AppLockOverlay
import com.niamo.nmanager.ui.components.DynamicIslandMusicBar
import com.niamo.nmanager.ui.components.NManagerLogoImage
import com.niamo.nmanager.ui.components.ProfileAvatarImage
import com.niamo.nmanager.ui.components.SplashScreenOverlay
import com.niamo.nmanager.ui.screens.ApkActionWorkspaceScreen
import com.niamo.nmanager.ui.screens.ApkProjectsScreen
import com.niamo.nmanager.ui.screens.ApkSigningScreen
import com.niamo.nmanager.ui.screens.ApkToolkitScreen
import com.niamo.nmanager.ui.screens.AppIconStudioScreen
import com.niamo.nmanager.ui.screens.AppProtectionStudioScreen
import com.niamo.nmanager.ui.screens.ArchiveScreen
import com.niamo.nmanager.ui.screens.CloneApkScreen
import com.niamo.nmanager.ui.screens.CompareScreen
import com.niamo.nmanager.ui.screens.CustomColorStudioScreen
import com.niamo.nmanager.ui.screens.DexSmaliScreen
import com.niamo.nmanager.ui.screens.EncryptedDexScreen
import com.niamo.nmanager.ui.screens.FileManagerScreen
import com.niamo.nmanager.ui.screens.HexEditorScreen
import com.niamo.nmanager.ui.screens.InstalledAppsScreen
import com.niamo.nmanager.ui.screens.LocalTerminalScreen
import com.niamo.nmanager.ui.screens.ManifestEditorScreen
import com.niamo.nmanager.ui.screens.MediaViewerScreen
import com.niamo.nmanager.ui.screens.DecompileP4iripScreen
import com.niamo.nmanager.ui.screens.ModdingKeywordsScreen
import com.niamo.nmanager.ui.screens.NApkEditorScreen
import com.niamo.nmanager.ui.screens.NAutoSmaliPatcherScreen
import com.niamo.nmanager.ui.screens.NCleanerScreen
import com.niamo.nmanager.ui.screens.NGamesHubScreen
import com.niamo.nmanager.ui.screens.NMusicSettingsScreen
import com.niamo.nmanager.ui.screens.NThreatScannerScreen
import com.niamo.nmanager.ui.screens.NetworkManagerScreen
import com.niamo.nmanager.ui.screens.OptimizeApkScreen
import com.niamo.nmanager.ui.screens.RegexToolkitScreen
import com.niamo.nmanager.ui.screens.SettingsScreen
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.CompositionLocalProvider
import com.niamo.nmanager.ui.screens.ArchivePasswordManagerScreen
import com.niamo.nmanager.ui.screens.DocumentsProvidersScreen
import com.niamo.nmanager.ui.screens.HtmlViewerScreen
import com.niamo.nmanager.ui.screens.NProtectionDashboardScreen
import com.niamo.nmanager.ui.screens.OfflineOcrScreen
import com.niamo.nmanager.ui.screens.RecycleBinScreen
import com.niamo.nmanager.ui.screens.SignatureInfoScreen
import com.niamo.nmanager.ui.screens.SplashSettingsScreen
import com.niamo.nmanager.ui.screens.SqliteEditorScreen
import com.niamo.nmanager.ui.screens.TextEditorScreen
import com.niamo.nmanager.ui.screens.ThemeStudioScreen
import com.niamo.nmanager.ui.screens.ToolsHubScreen
import com.niamo.nmanager.ui.screens.WebPreviewStudioScreen
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.ui.components.ShowFpsOverlay
import com.niamo.nmanager.ui.screens.NBuilderScreen
import com.niamo.nmanager.ui.screens.NConverterScreen
import com.niamo.nmanager.ui.screens.NSleepScreen
import com.niamo.nmanager.ui.screens.PerformanceDiagnosticsScreen
import com.niamo.nmanager.ui.screens.ShowFpsSettingsScreen
import com.niamo.nmanager.ui.screens.SignatureVerificationManagerScreen
import com.niamo.nmanager.ui.screens.MultiDexActionScreen
import com.niamo.nmanager.ui.screens.NFontManagerScreen
import com.niamo.nmanager.ui.screens.JavaBuilderProjectScreen
import com.niamo.nmanager.ui.screens.PurchaseVipScreen
import com.niamo.nmanager.ui.components.PremiumAboutDialog
import com.niamo.nmanager.ui.components.VipBadgeChip
import com.niamo.nmanager.ui.components.VipPurchaseSuccessDialog
import com.niamo.nmanager.vip.VipManager
import com.niamo.nmanager.filesystem.NManagerStorage
import androidx.compose.material.icons.filled.Warning
import com.niamo.nmanager.ui.theme.LocalReduceAnimations
import com.niamo.nmanager.ui.theme.NManagerMotion
import com.niamo.nmanager.ui.theme.NManagerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class DrawerPickTarget { ARCHIVE, HEX, SQLITE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NManagerRoot(
    viewModel: NManagerViewModel = viewModel(),
    showStartupSplash: Boolean = false,
    initialShortcutToolId: String? = null,
    onShortcutConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val topSection by viewModel.topSection.collectAsStateWithLifecycle()
    val activeViewer by viewModel.activeViewer.collectAsStateWithLifecycle()
    val activePane by viewModel.activePane.collectAsStateWithLifecycle()
    val leftPane by viewModel.leftPane.collectAsStateWithLifecycle()
    val rightPane by viewModel.rightPane.collectAsStateWithLifecycle()
    val storageInitState by viewModel.storageInitState.collectAsStateWithLifecycle()
    val toast by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val vipStatus by VipManager.status.collectAsStateWithLifecycle()
    val vipIsActive = remember(vipStatus) { VipManager.isVipActiveNow(vipStatus) }
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    LaunchedEffect(context) {
        VipManager.loadStatus(context)
    }

    var showMoreMenu by remember { mutableStateOf(false) }
    var showDrawerHeaderMenu by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var pendingDrawerPick by remember { mutableStateOf<DrawerPickTarget?>(null) }

    var localExpanded by remember { mutableStateOf(true) }
    var toolsExpanded by remember { mutableStateOf(true) }
    var splashDismissed by remember { mutableStateOf(!showStartupSplash) }
    var isPinUnlocked by remember { mutableStateOf(false) }

    DisposableEffect(context, settings.hideInRecents) {
        val window = (context as? Activity)?.window
        if (settings.hideInRecents) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose { }
    }

    val drawerFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val target = pendingDrawerPick ?: return@rememberLauncherForActivityResult
        pendingDrawerPick = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "picked_file"
                val dir = File(context.cacheDir, "drawer_picks").apply { mkdirs() }
                val out = File(dir, name)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    out.outputStream().use { dst -> inp.copyTo(dst) }
                }
                out
            }
            when (target) {
                DrawerPickTarget.ARCHIVE -> viewModel.openViewer(ActiveViewer.ArchiveViewer(file))
                DrawerPickTarget.HEX -> viewModel.openViewer(ActiveViewer.HexEditor(file))
                DrawerPickTarget.SQLITE -> viewModel.openViewer(ActiveViewer.SqliteInspector(file))
            }
        }
    }

    LaunchedEffect(toast) {
        toast?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    LaunchedEffect(initialShortcutToolId) {
        val toolId = initialShortcutToolId ?: return@LaunchedEffect
        val viewer = when (toolId) {
            "web_preview_studio" -> ActiveViewer.WebPreviewStudio()
            "offline_ocr" -> ActiveViewer.OfflineOcr()
            "html_viewer" -> ActiveViewer.HtmlViewer()
            "n_apk_editor" -> ActiveViewer.NApkEditor()
            "modding_keywords" -> ActiveViewer.ModdingKeywords
            "decompile_p4irip" -> ActiveViewer.DecompileP4irip
            "installed_apps" -> ActiveViewer.InstalledApps
            "documents_providers" -> ActiveViewer.DocumentsProviders
            "recycle_bin" -> ActiveViewer.RecycleBin
            "n_cleaner" -> ActiveViewer.NCleaner
            "archive_password_vault" -> ActiveViewer.ArchivePasswordManager
            "n_protection" -> ActiveViewer.AppProtectionStudio(ProtectionMode.N_ENCRYPTION)
            "n_protection_engine" -> ActiveViewer.NProtectionDashboard()
            "n_threat_scanner" -> ActiveViewer.NThreatScanner()
            "apk_projects" -> ActiveViewer.ApkProjects()
            "apk_signer" -> ActiveViewer.ApkSignerTool()
            "file_compare" -> ActiveViewer.CompareTool()
            "regex_toolkit" -> ActiveViewer.RegexToolkit
            "local_terminal" -> ActiveViewer.LocalTerminal
            "network_manager" -> ActiveViewer.NetworkBrowser
            "n_games" -> ActiveViewer.NGamesHub
            "n_music" -> ActiveViewer.NMusicSettings
            "signature_verification_manager" -> ActiveViewer.SignatureVerificationManager()
            "performance_diagnostics" -> ActiveViewer.PerformanceDiagnostics
            "n_builder" -> ActiveViewer.NBuilder
            "show_fps" -> ActiveViewer.ShowFps
            "n_converter" -> ActiveViewer.NConverter
            "n_sleep" -> ActiveViewer.NSleep
            else -> null
        }
        if (viewer != null) {
            viewModel.selectTopSection(TopSection.TOOLS)
            viewModel.openViewer(viewer)
        }
        onShortcutConsumed()
    }

    val currentPaneState = if (activePane == PaneSide.LEFT) leftPane else rightPane
    val storageSummary = remember(currentPaneState.currentPath) {
        viewModel.getStorageSummaryText(currentPaneState.currentPath)
    }

    val rootStats by produceState(initialValue = VolumeStorageStats(0L, 0L, 0L, 0)) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            viewModel.getVolumeStats("/")
        }
    }
    val extStoragePath = remember {
        Environment.getExternalStorageDirectory()?.absolutePath ?: viewModel.fileRepo.appWorkspaceDir.absolutePath
    }
    val extStats by produceState(initialValue = VolumeStorageStats(0L, 0L, 0L, 0), extStoragePath) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            viewModel.getVolumeStats(extStoragePath)
        }
    }

    fun closeDrawerAndRun(block: () -> Unit) {
        scope.launch {
            drawerState.close()
            block()
        }
    }

    BackHandler(enabled = activeViewer is ActiveViewer.None && topSection != TopSection.FILES) {
        viewModel.selectTopSection(TopSection.FILES)
    }

    val activePerfMode = remember(settings.performanceMode) {
        com.niamo.nmanager.performance.PerformanceMode.fromStored(settings.performanceMode)
    }
    val perfSnapForPolicy by PerformanceMonitor.snapshot.collectAsStateWithLifecycle()
    val activePerfPolicy = remember(
        activePerfMode,
        settings.autoOptimizeEnabled,
        settings.reduceAnimations,
        perfSnapForPolicy.isLowMemory,
        perfSnapForPolicy.deviceHealth.thermalSeverity,
        perfSnapForPolicy.activeBackgroundTasks
    ) {
        val isLowRam = NManagerMotion.shouldReduceAnimations(context, false)
        com.niamo.nmanager.performance.PerformanceManager.updateConfiguration(
            mode = activePerfMode,
            autoOptimize = settings.autoOptimizeEnabled,
            userReduceAnimations = settings.reduceAnimations,
            systemAnimatorZero = false,
            isLowRamDevice = isLowRam,
            isThermalSevere = (perfSnapForPolicy.deviceHealth.thermalSeverity ?: 0) >= 3,
            isMemoryPressure = perfSnapForPolicy.isLowMemory,
            isHeavyTaskActive = PerformanceMonitor.isBuildingApk() || perfSnapForPolicy.activeBackgroundTasks > 0
        )
    }
    val reducedMotion = remember(context, settings.reduceAnimations, activePerfPolicy.reduceAnimations) {
        activePerfPolicy.reduceAnimations || NManagerMotion.shouldReduceAnimations(context, settings.reduceAnimations)
    }

    val currentScreenName = remember(activeViewer, topSection) {
        when (activeViewer) {
            is ActiveViewer.None -> topSection.label
            is ActiveViewer.DexAnalyzer -> "DEX Editor"
            is ActiveViewer.NApkEditor -> "N APK Editor"
            is ActiveViewer.NBuilder -> "N Builder"
            is ActiveViewer.OfflineOcr -> "Offline OCR"
            is ActiveViewer.WebPreviewStudio -> "Web Preview"
            is ActiveViewer.ApkSignerTool -> "Sign APK"
            is ActiveViewer.SignatureVerificationManager -> "Signature Manager"
            is ActiveViewer.ShowFps -> "Show FPS"
            is ActiveViewer.PerformanceDiagnostics -> "Performance"
            is ActiveViewer.NGamesHub -> "N Games"
            is ActiveViewer.NConverter -> "N Converter"
            is ActiveViewer.NSleep -> "N Sleep"
            is ActiveViewer.MultiDexActions -> "Multi-DEX Actions"
            is ActiveViewer.NFontManager -> "N Font"
            is ActiveViewer.JavaAndroidBuilder -> "Java Builder"
            is ActiveViewer.PurchaseVip -> "Purchase VIP"
            else -> activeViewer::class.simpleName ?: topSection.label
        }
    }

    LaunchedEffect(currentScreenName) {
        PerformanceMonitor.onScreenChanged(currentScreenName)
    }

    val activeCustomFontFamily = remember(settings.selectedFontId, settings.customFontPath) {
        com.niamo.nmanager.settings.NFontCatalog.resolveFontFamily(settings.selectedFontId, settings.customFontPath)
    }
    val activeStrings = remember(settings.languageCode) {
        com.niamo.nmanager.settings.NLocalization.stringsFor(settings.languageCode)
    }
    val activeLayoutDirection = remember(settings.languageCode) {
        com.niamo.nmanager.settings.NLocalization.layoutDirectionFor(settings.languageCode)
    }

    val activeGlobalAnimConfig = remember(
        settings.progressbarAnimationStyle,
        settings.animationSpeed,
        settings.animationIntensity,
        settings.animationColorHex
    ) {
        com.niamo.nmanager.ui.components.GlobalAnimationConfig(
            style = com.niamo.nmanager.settings.ProgressbarAnimationStyle.fromStored(settings.progressbarAnimationStyle),
            speed = settings.animationSpeed,
            intensity = settings.animationIntensity,
            colorHex = settings.animationColorHex
        )
    }

    NManagerTheme(
        themeMode = settings.themeMode,
        accentPreset = settings.accentPreset,
        selectedThemeId = settings.selectedThemeId,
        customAccentHex = settings.customAccentHex,
        customThemes = settings.customThemes,
        customFontFamily = activeCustomFontFamily
    ) {
        CompositionLocalProvider(
            LocalReduceAnimations provides reducedMotion,
            com.niamo.nmanager.performance.LocalPerformancePolicy provides activePerfPolicy,
            com.niamo.nmanager.settings.LocalNStrings provides activeStrings,
            com.niamo.nmanager.ui.components.LocalGlobalAnimationConfig provides activeGlobalAnimConfig,
            androidx.compose.ui.platform.LocalLayoutDirection provides activeLayoutDirection
        ) {
        Box(modifier = Modifier.fillMaxSize()) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = activeViewer is ActiveViewer.None,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.width(300.dp).testTag("navigation_drawer")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 20.dp)
                    ) {
                        // Drawer Header (Screenshot 3 style: icon + N Manager + Niamo + sun theme + overflow)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        closeDrawerAndRun { showAboutDialog = true }
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp)
                                    .testTag("drawer_profile_header"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProfileAvatarImage(
                                    profileLogoPath = settings.profileLogoPath,
                                    fallbackLogoId = settings.selectedLogoId,
                                    contentDescription = "User profile logo",
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        settings.profileName.ifBlank { "N Manager User" },
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "${vipStatus.state.badgeLabel} • ${activeStrings.tapForAbout}",
                                        fontSize = 11.5.sp,
                                        color = if (vipIsActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("drawer_membership_label")
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val (nextMode, nextId) = when (settings.themeMode) {
                                            AppThemeMode.DARK -> AppThemeMode.LIGHT to "arctic_white"
                                            AppThemeMode.LIGHT -> AppThemeMode.NAVY_CYAN to "midnight_blue"
                                            AppThemeMode.NAVY_CYAN -> AppThemeMode.AMOLED to "amoled_black"
                                            AppThemeMode.AMOLED -> AppThemeMode.DARK to "dark_carbon"
                                        }
                                        viewModel.settingsRepo.update {
                                            it.copy(themeMode = nextMode, selectedThemeId = nextId, customAccentHex = null)
                                        }
                                        viewModel.showToast("Theme: ${nextMode.label}")
                                    }
                                },
                                modifier = Modifier.testTag("drawer_theme_toggle")
                            ) {
                                Icon(Icons.Default.WbSunny, contentDescription = activeStrings.switchTheme)
                            }
                            Box {
                                IconButton(onClick = { showDrawerHeaderMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = activeStrings.moreOptions)
                                }
                                DropdownMenu(
                                    expanded = showDrawerHeaderMenu,
                                    onDismissRequest = { showDrawerHeaderMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(activeStrings.settings) },
                                        onClick = {
                                            showDrawerHeaderMenu = false
                                            closeDrawerAndRun {
                                                viewModel.closeViewer()
                                                viewModel.selectTopSection(TopSection.SETTINGS)
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(activeStrings.aboutLabel) },
                                        onClick = {
                                            showDrawerHeaderMenu = false
                                            closeDrawerAndRun { showAboutDialog = true }
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Local Collapsible Section
                        DrawerSectionHeader(
                            title = activeStrings.localSection,
                            expanded = localExpanded,
                            onClick = { localExpanded = !localExpanded }
                        )
                        AnimatedVisibility(visible = localExpanded) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                DrawerStorageItem(
                                    icon = Icons.Default.PhoneAndroid,
                                    title = activeStrings.rootDirectory,
                                    stats = rootStats,
                                    testTagName = "drawer_root_directory",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToRootDirectory() } }
                                )
                                DrawerStorageItem(
                                    icon = Icons.Default.SdStorage,
                                    title = activeStrings.storageDirectory,
                                    stats = extStats,
                                    testTagName = "drawer_internal_storage",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToInternalStorage() } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Home,
                                    label = activeStrings.homeLabel,
                                    testTagName = "drawer_home",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToHomeDirectory() } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Download,
                                    label = activeStrings.downloadsLabel,
                                    testTagName = "drawer_downloads",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToDownloads() } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Folder,
                                    label = activeStrings.nManagerFolder,
                                    testTagName = "drawer_nmanager_folder",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToNManagerFolder() } }
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Tools Collapsible Section (all free local engineering tools; zero VIP/login)
                        DrawerSectionHeader(
                            title = activeStrings.tools,
                            expanded = toolsExpanded,
                            onClick = { toolsExpanded = !toolsExpanded }
                        )
                        AnimatedVisibility(visible = toolsExpanded) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                DrawerToolRow(
                                    icon = Icons.Default.CleaningServices,
                                    label = activeStrings.nCleaner,
                                    testTagName = "drawer_n_cleaner",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NCleaner) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Security,
                                    label = activeStrings.nThreatScanner,
                                    testTagName = "drawer_n_scanner",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NThreatScanner()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Shield,
                                    label = activeStrings.nProtection,
                                    testTagName = "drawer_n_protection",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.N_ENCRYPTION)) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.SportsEsports,
                                    label = activeStrings.nGames,
                                    testTagName = "drawer_n_games",
                                    showVipBadge = !vipIsActive,
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NGamesHub) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.MusicNote,
                                    label = activeStrings.nMusic,
                                    testTagName = "drawer_n_music",
                                    showVipBadge = !vipIsActive,
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NMusicSettings) } }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Delete,
                                    label = activeStrings.recycleBin,
                                    testTagName = "drawer_recycle_bin",
                                    onClick = {
                                        closeDrawerAndRun {
                                            viewModel.closeViewer()
                                            viewModel.selectTopSection(TopSection.FILES)
                                            viewModel.setFileSubTab(FileSubTab.TRASH)
                                        }
                                    }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Bookmark,
                                    label = activeStrings.bookmarks,
                                    testTagName = "drawer_bookmarks",
                                    onClick = {
                                        closeDrawerAndRun {
                                            viewModel.closeViewer()
                                            viewModel.selectTopSection(TopSection.FILES)
                                            viewModel.setFileSubTab(FileSubTab.BOOKMARKS)
                                        }
                                    }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Dns,
                                    label = activeStrings.remoteManager,
                                    testTagName = "drawer_remote_manager",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NetworkBrowser) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Layers,
                                    label = activeStrings.installedApps,
                                    testTagName = "drawer_installed_apps",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.InstalledApps) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Description,
                                    label = activeStrings.textEditor,
                                    testTagName = "drawer_text_editor",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.TextEditor()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Terminal,
                                    label = activeStrings.terminalSimulator,
                                    testTagName = "drawer_terminal",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.LocalTerminal) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.History,
                                    label = activeStrings.recentFiles,
                                    testTagName = "drawer_recent_files",
                                    onClick = {
                                        closeDrawerAndRun {
                                            viewModel.closeViewer()
                                            viewModel.selectTopSection(TopSection.FILES)
                                            viewModel.setFileSubTab(FileSubTab.RECENT)
                                        }
                                    }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Archive,
                                    label = activeStrings.archives,
                                    testTagName = "drawer_archives",
                                    onClick = {
                                        closeDrawerAndRun {
                                            pendingDrawerPick = DrawerPickTarget.ARCHIVE
                                            drawerFilePicker.launch(arrayOf("*/*"))
                                        }
                                    }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Memory,
                                    label = activeStrings.hexEditor,
                                    testTagName = "drawer_hex_editor",
                                    onClick = {
                                        closeDrawerAndRun {
                                            pendingDrawerPick = DrawerPickTarget.HEX
                                            drawerFilePicker.launch(arrayOf("*/*"))
                                        }
                                    }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.TableChart,
                                    label = activeStrings.sqliteEditor,
                                    testTagName = "drawer_sqlite_editor",
                                    onClick = {
                                        closeDrawerAndRun {
                                            pendingDrawerPick = DrawerPickTarget.SQLITE
                                            drawerFilePicker.launch(arrayOf("*/*"))
                                        }
                                    }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Code,
                                    label = activeStrings.apkWorkspaces,
                                    testTagName = "drawer_apk_workspaces",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.ApkProjects()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Build,
                                    label = activeStrings.toolNApkEditor,
                                    testTagName = "drawer_n_apk_editor",
                                    showVipBadge = !vipIsActive,
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NApkEditor()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Code,
                                    label = activeStrings.autoSmaliPatcher,
                                    testTagName = "drawer_auto_smali_patcher",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.AutoSmaliPatcher()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.AutoMirrored.Filled.Label,
                                    label = activeStrings.moddingKeywords,
                                    testTagName = "drawer_modding_keywords",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.ModdingKeywords) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Science,
                                    label = "DeComPile P4IRiP",
                                    testTagName = "drawer_decompile_p4irip",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.DecompileP4irip) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.MoreHoriz,
                                    label = activeStrings.tools,
                                    testTagName = "drawer_apk_tools",
                                    onClick = {
                                        closeDrawerAndRun {
                                            viewModel.closeViewer()
                                            viewModel.selectTopSection(TopSection.TOOLS)
                                        }
                                    }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Settings,
                                    label = activeStrings.settings,
                                    testTagName = "drawer_settings",
                                    onClick = {
                                        closeDrawerAndRun {
                                            viewModel.closeViewer()
                                            viewModel.selectTopSection(TopSection.SETTINGS)
                                        }
                                    }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Info,
                                    label = activeStrings.aboutLabel,
                                    testTagName = "drawer_about",
                                    onClick = { closeDrawerAndRun { showAboutDialog = true } }
                                )
                            }
                        }
                    }
                }
            }
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (activeViewer is ActiveViewer.None) {
                        TopAppBar(
                            navigationIcon = {
                                if (topSection == TopSection.FILES) {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("drawer_menu_btn")
                                    ) {
                                        Icon(Icons.Default.Menu, contentDescription = "Open navigation menu")
                                    }
                                } else {
                                    IconButton(
                                        onClick = { viewModel.selectTopSection(TopSection.FILES) },
                                        modifier = Modifier.testTag("section_back_btn")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to file browser")
                                    }
                                }
                            },
                            title = {
                                Column {
                                    val primaryTitle = if (topSection == TopSection.FILES) {
                                        val pathText = currentPaneState.currentPath
                                        if (pathText.endsWith("/")) pathText else "$pathText/"
                                    } else {
                                        when (topSection) {
                                            TopSection.FILES -> activeStrings.files
                                            TopSection.TOOLS -> activeStrings.tools
                                            TopSection.WORKSPACE -> activeStrings.workspace
                                            TopSection.SETTINGS -> activeStrings.settings
                                        }
                                    }
                                    val subLine = if (topSection == TopSection.FILES) {
                                        val diskPart = if (storageSummary.isNotBlank()) "  ${activeStrings.diskLabel}: $storageSummary" else ""
                                        "${activeStrings.foldersCountLabel}: ${currentPaneState.folderCount}  ${activeStrings.filesCountLabel}: ${currentPaneState.fileCount}$diskPart"
                                    } else {
                                        activeStrings.toolkitSubtitle
                                    }
                                    Text(
                                        text = primaryTitle,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = subLine,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = {
                                        if (topSection != TopSection.FILES) {
                                            viewModel.selectTopSection(TopSection.FILES)
                                        }
                                        viewModel.setFileSubTab(FileSubTab.BROWSE)
                                        viewModel.togglePaneSearch(activePane)
                                    },
                                    modifier = Modifier.testTag("toolbar_search_btn")
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = activeStrings.search)
                                }

                                Box {
                                    IconButton(
                                        onClick = { showMoreMenu = true },
                                        modifier = Modifier.testTag("toolbar_more_btn")
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = activeStrings.moreOptions)
                                    }
                                    DropdownMenu(
                                        expanded = showMoreMenu,
                                        onDismissRequest = { showMoreMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("${activeStrings.dualPane} (${if (settings.dualPaneEnabled) activeStrings.onLabel else activeStrings.offLabel})") },
                                            trailingIcon = {
                                                Switch(
                                                    checked = settings.dualPaneEnabled,
                                                    onCheckedChange = null,
                                                    modifier = Modifier.testTag("dual_pane_switch")
                                                )
                                            },
                                            onClick = {
                                                scope.launch {
                                                    viewModel.settingsRepo.update { it.copy(dualPaneEnabled = !it.dualPaneEnabled) }
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (settings.gridViewEnabled) activeStrings.listView else activeStrings.gridView) },
                                            onClick = {
                                                showMoreMenu = false
                                                scope.launch {
                                                    viewModel.settingsRepo.update { it.copy(gridViewEnabled = !it.gridViewEnabled) }
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("${activeStrings.hiddenFiles} (${if (settings.showHiddenFiles) activeStrings.onLabel else activeStrings.offLabel})") },
                                            onClick = {
                                                showMoreMenu = false
                                                scope.launch {
                                                    viewModel.settingsRepo.update { it.copy(showHiddenFiles = !it.showHiddenFiles) }
                                                }
                                            }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.bookmarks) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.FILES)
                                                viewModel.setFileSubTab(FileSubTab.BOOKMARKS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.recentFiles) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.FILES)
                                                viewModel.setFileSubTab(FileSubTab.RECENT)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.storageAnalyzer) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.FILES)
                                                viewModel.setFileSubTab(FileSubTab.STORAGE)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.installedApps) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.openViewer(ActiveViewer.InstalledApps)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.apkWorkspaces) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.openViewer(ActiveViewer.ApkProjects())
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.toolsHub) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.TOOLS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.settings) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.SETTINGS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.refreshActivePane) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.refreshPane(activePane)
                                            }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(activeStrings.aboutLabel) },
                                            onClick = {
                                                showMoreMenu = false
                                                showAboutDialog = true
                                            }
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    DynamicIslandMusicBar(
                        enabled = settings.nMusicEnabled,
                        onOpenPlaylist = { viewModel.openViewer(ActiveViewer.NMusicSettings) }
                    )
                    val errState = storageInitState
                    if (errState is NManagerStorage.StorageInitState.Error) {
                        androidx.compose.material3.Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("storage_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = "Storage error",
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        errState.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        errState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { viewModel.retryStorageInit() },
                                    modifier = Modifier.testTag("storage_error_retry_btn")
                                ) {
                                    Text(activeStrings.retry, color = MaterialTheme.colorScheme.error)
                                }
                                TextButton(
                                    onClick = {
                                        viewModel.closeViewer()
                                        viewModel.selectTopSection(TopSection.SETTINGS)
                                    },
                                    modifier = Modifier.testTag("storage_error_settings_btn")
                                ) {
                                    Text(activeStrings.settings)
                                }
                            }
                        }
                    }
                    val trashEntries by viewModel.trashEntries.collectAsStateWithLifecycle()
                    val safMounts by viewModel.safMounts.collectAsStateWithLifecycle()
                    val navState = activeViewer to topSection
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = navState,
                            transitionSpec = { NManagerMotion.pageTransition(reducedMotion) },
                            label = "nmanager_main_transition"
                        ) { (viewer, section) ->
                        when (viewer) {
                            is ActiveViewer.None -> {
                                when (section) {
                                    TopSection.FILES -> FileManagerScreen(viewModel)
                                    TopSection.TOOLS -> ToolsHubScreen(viewModel)
                                    TopSection.WORKSPACE -> TextEditorScreen(viewModel)
                                    TopSection.SETTINGS -> SettingsScreen(viewModel)
                                }
                            }
                            is ActiveViewer.TextEditor -> TextEditorScreen(viewModel)
                            is ActiveViewer.HexEditor -> HexEditorScreen(viewer.file, viewModel)
                            is ActiveViewer.ArchiveViewer -> ArchiveScreen(viewer.file, viewModel)
                            is ActiveViewer.ApkInspector -> ApkToolkitScreen(viewer.file, viewModel, viewer.initialTab)
                            is ActiveViewer.DexAnalyzer -> DexSmaliScreen(viewer.file, viewModel, viewer.projectId, viewer.initialDexNames)
                            is ActiveViewer.SqliteInspector -> SqliteEditorScreen(viewer.file, viewModel)
                            is ActiveViewer.MediaViewer -> MediaViewerScreen(viewer.file, viewModel)
                            is ActiveViewer.CompareTool -> CompareScreen(viewer.leftFile, viewer.rightFile, viewModel)
                            is ActiveViewer.NetworkBrowser -> NetworkManagerScreen(viewModel)
                            is ActiveViewer.RegexToolkit -> RegexToolkitScreen(viewModel)
                            is ActiveViewer.LocalTerminal -> LocalTerminalScreen(viewModel)
                            is ActiveViewer.ApkProjects -> ApkProjectsScreen(viewModel, viewer.initialProjectId, viewer.initialTab)
                            is ActiveViewer.InstalledApps -> InstalledAppsScreen(viewModel)
                            is ActiveViewer.ApkActionWorkspace -> ApkActionWorkspaceScreen(viewer.apkFile, viewer.installedPackageName, viewModel)
                            is ActiveViewer.ManifestEditor -> ManifestEditorScreen(viewer.apkFile, viewer.projectId, viewModel)
                            is ActiveViewer.SignatureViewer -> SignatureInfoScreen(viewer.apkFile, viewModel)
                            is ActiveViewer.ApkSignerTool -> ApkSigningScreen(viewer.initialApkFile, viewModel)
                            is ActiveViewer.CloneApkTool -> CloneApkScreen(viewer.apkFile, viewModel)
                            is ActiveViewer.OptimizeApkTool -> OptimizeApkScreen(viewer.apkFile, viewModel)
                            is ActiveViewer.EncryptedDexInspector -> EncryptedDexScreen(viewer.targetFile, viewModel)
                            is ActiveViewer.AppIconStudio -> AppIconStudioScreen(viewModel)
                            is ActiveViewer.ThemeStudio -> ThemeStudioScreen(viewModel)
                            is ActiveViewer.CustomColorStudio -> CustomColorStudioScreen(viewModel)
                            is ActiveViewer.SplashSettings -> SplashSettingsScreen(viewModel)
                            is ActiveViewer.AppProtectionStudio -> AppProtectionStudioScreen(viewer.mode, viewer.initialApkFile, viewModel)
                            is ActiveViewer.NCleaner -> NCleanerScreen(viewModel)
                            is ActiveViewer.NThreatScanner -> NThreatScannerScreen(viewer.initialTargetFile, viewModel)
                            is ActiveViewer.NGamesHub -> if (vipIsActive) NGamesHubScreen(viewModel) else {
                                LaunchedEffect(Unit) { viewModel.openVipGate(com.niamo.nmanager.vip.VipFeature.N_GAMES) }
                                PurchaseVipScreen(onBack = { viewModel.closeViewer() }, onMessage = { viewModel.showToast(it) })
                            }
                            is ActiveViewer.NMusicSettings -> if (vipIsActive) NMusicSettingsScreen(viewModel) else {
                                LaunchedEffect(Unit) { viewModel.openVipGate(com.niamo.nmanager.vip.VipFeature.N_MUSIC) }
                                PurchaseVipScreen(onBack = { viewModel.closeViewer() }, onMessage = { viewModel.showToast(it) })
                            }
                            is ActiveViewer.NApkEditor -> if (vipIsActive) NApkEditorScreen(viewer.initialApkFile, viewModel) else {
                                LaunchedEffect(Unit) { viewModel.openVipGate(com.niamo.nmanager.vip.VipFeature.N_APK_EDITOR) }
                                PurchaseVipScreen(onBack = { viewModel.closeViewer() }, onMessage = { viewModel.showToast(it) })
                            }
                            is ActiveViewer.ModdingKeywords -> ModdingKeywordsScreen(viewModel)
                            is ActiveViewer.DecompileP4irip -> DecompileP4iripScreen(viewModel)
                            is ActiveViewer.WebPreviewStudio -> WebPreviewStudioScreen(
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.HtmlViewer -> HtmlViewerScreen(
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.OfflineOcr -> OfflineOcrScreen(
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.DocumentsProviders -> DocumentsProvidersScreen(
                                safMounts = safMounts,
                                onAddSafMount = { viewModel.addSafMount(it) },
                                onRemoveSafMount = { viewModel.removeSafMount(it) },
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.RecycleBin -> RecycleBinScreen(
                                trashEntries = trashEntries,
                                onRestore = { viewModel.restoreTrashItem(it) },
                                onDeletePermanently = { item ->
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val f = File(item.trashedPath)
                                            if (f.exists()) f.deleteRecursively()
                                            viewModel.db.trashDao().delete(item)
                                        }
                                        viewModel.showToast("Deleted '${item.name}' permanently")
                                    }
                                },
                                onEmptyTrash = { viewModel.emptyTrash() },
                                onBack = { viewModel.closeViewer() }
                            )
                            is ActiveViewer.ArchivePasswordManager -> ArchivePasswordManagerScreen(
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.NProtectionDashboard -> NProtectionDashboardScreen(
                                initialApkFile = viewer.initialApkFile,
                                onBack = { viewModel.closeViewer() },
                                onOpenFolder = { folderPath ->
                                    viewModel.closeViewer()
                                    viewModel.navigateTo(activePane, folderPath, isSaf = false)
                                },
                                onOpenInNManager = { apkFile ->
                                    viewModel.closeViewer()
                                    viewModel.openViewer(ActiveViewer.ApkActionWorkspace(apkFile))
                                },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.SignatureVerificationManager -> SignatureVerificationManagerScreen(
                                initialPrimaryApk = viewer.initialApkFile,
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.PerformanceDiagnostics -> PerformanceDiagnosticsScreen(
                                onBack = { viewModel.closeViewer() },
                                onOpenShowFps = { viewModel.openViewer(ActiveViewer.ShowFps) },
                                activeMode = activePerfMode,
                                autoOptimizeEnabled = settings.autoOptimizeEnabled,
                                onSelectMode = { mode ->
                                    scope.launch {
                                        viewModel.settingsRepo.update { it.copy(performanceMode = mode.id) }
                                    }
                                },
                                onToggleAutoOptimize = { enabled ->
                                    scope.launch {
                                        viewModel.settingsRepo.update { it.copy(autoOptimizeEnabled = enabled) }
                                    }
                                }
                            )
                            is ActiveViewer.NBuilder -> NBuilderScreen(
                                onBack = { viewModel.closeViewer() },
                                onOpenApkLocation = { folderPath ->
                                    viewModel.closeViewer()
                                    viewModel.navigateTo(activePane, folderPath, isSaf = false)
                                },
                                onOpenJavaBuilder = { viewModel.openViewer(ActiveViewer.JavaAndroidBuilder) },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.ShowFps -> ShowFpsSettingsScreen(
                                viewModel = viewModel,
                                onBack = { viewModel.closeViewer() }
                            )
                            is ActiveViewer.NConverter -> NConverterScreen(
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.NSleep -> NSleepScreen(
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.MultiDexActions -> MultiDexActionScreen(
                                apkFile = viewer.apkFile,
                                selectedDexNames = viewer.selectedDexNames,
                                viewModel = viewModel
                            )
                            is ActiveViewer.NFontManager -> if (vipIsActive) NFontManagerScreen(viewModel) else {
                                LaunchedEffect(Unit) { viewModel.openVipGate(com.niamo.nmanager.vip.VipFeature.N_FONT) }
                                PurchaseVipScreen(onBack = { viewModel.closeViewer() }, onMessage = { viewModel.showToast(it) })
                            }
                            is ActiveViewer.JavaAndroidBuilder -> if (vipIsActive) JavaBuilderProjectScreen(viewModel) else {
                                LaunchedEffect(Unit) { viewModel.openVipGate(com.niamo.nmanager.vip.VipFeature.JAVA_BUILDER) }
                                PurchaseVipScreen(onBack = { viewModel.closeViewer() }, onMessage = { viewModel.showToast(it) })
                            }
                            is ActiveViewer.PurchaseVip -> PurchaseVipScreen(
                                onBack = { viewModel.closeViewer() },
                                onMessage = { viewModel.showToast(it) }
                            )
                            is ActiveViewer.AutoSmaliPatcher -> NAutoSmaliPatcherScreen(
                                initialApkFile = viewer.initialApkFile,
                                onBack = { viewModel.closeViewer() },
                                onOpenApkWorkspace = { outApk ->
                                    viewModel.openViewer(ActiveViewer.ApkActionWorkspace(outApk))
                                },
                                onMessage = { viewModel.showToast(it) }
                            )
                        }
                        }
                    }
                }
            }
        }

        ShowFpsOverlay(
            settings = settings,
            currentScreenName = currentScreenName
        )

        if (settings.appLockEnabled && settings.appLockPinHash.isNotBlank() && !isPinUnlocked) {
            AppLockOverlay(
                expectedPinHash = settings.appLockPinHash,
                fingerprintEnabled = settings.fingerprintUnlockEnabled,
                faceEnabled = settings.faceUnlockEnabled,
                onUnlocked = { isPinUnlocked = true }
            )
        }

        if (!splashDismissed && settings.splashEnabled) {
            SplashScreenOverlay(
                settings = settings,
                onFinished = { splashDismissed = true }
            )
        }

        if (showAboutDialog) {
            PremiumAboutDialog(
                profileName = settings.profileName,
                profileLogoPath = settings.profileLogoPath,
                selectedLogoId = settings.selectedLogoId,
                vipStatus = vipStatus,
                onOpenUrlFallback = { msg -> viewModel.showToast(msg) },
                onDismiss = { showAboutDialog = false }
            )
        }

        if (vipStatus.pendingThankYouPopup && vipIsActive) {
            VipPurchaseSuccessDialog(
                onDismiss = { VipManager.consumeThankYouPopup() }
            )
        }
        }
        }
    }
}

@Composable
private fun DrawerSectionHeader(
    title: String,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun DrawerStorageItem(
    icon: ImageVector,
    title: String,
    stats: VolumeStorageStats,
    testTagName: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 14.5.sp, color = MaterialTheme.colorScheme.onSurface)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { (stats.usedPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant
                )
                Text(
                    "${stats.usedPercent}%",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                "${FileManagerRepository.formatSize(stats.usedBytes)} used, ${FileManagerRepository.formatSize(stats.availableBytes)} available",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DrawerToolRow(
    icon: ImageVector,
    label: String,
    testTagName: String,
    showVipBadge: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.width(18.dp))
        Text(
            text = label,
            fontSize = 14.5.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (showVipBadge) {
            VipBadgeChip()
        }
    }
}
