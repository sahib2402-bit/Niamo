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
import androidx.compose.material.icons.filled.Bookmark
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
import com.niamo.nmanager.ui.screens.NCleanerScreen
import com.niamo.nmanager.ui.screens.NGamesHubScreen
import com.niamo.nmanager.ui.screens.NMusicSettingsScreen
import com.niamo.nmanager.ui.screens.NThreatScannerScreen
import com.niamo.nmanager.ui.screens.NetworkManagerScreen
import com.niamo.nmanager.ui.screens.OptimizeApkScreen
import com.niamo.nmanager.ui.screens.RegexToolkitScreen
import com.niamo.nmanager.ui.screens.SettingsScreen
import com.niamo.nmanager.ui.screens.SignatureInfoScreen
import com.niamo.nmanager.ui.screens.SplashSettingsScreen
import com.niamo.nmanager.ui.screens.SqliteEditorScreen
import com.niamo.nmanager.ui.screens.TextEditorScreen
import com.niamo.nmanager.ui.screens.ThemeStudioScreen
import com.niamo.nmanager.ui.screens.ToolsHubScreen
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
    showStartupSplash: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val topSection by viewModel.topSection.collectAsStateWithLifecycle()
    val activeViewer by viewModel.activeViewer.collectAsStateWithLifecycle()
    val activePane by viewModel.activePane.collectAsStateWithLifecycle()
    val leftPane by viewModel.leftPane.collectAsStateWithLifecycle()
    val rightPane by viewModel.rightPane.collectAsStateWithLifecycle()
    val toast by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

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

    NManagerTheme(
        themeMode = settings.themeMode,
        accentPreset = settings.accentPreset,
        selectedThemeId = settings.selectedThemeId,
        customAccentHex = settings.customAccentHex,
        customThemes = settings.customThemes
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
                                    "N Manager • Local Suite",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                                Icon(Icons.Default.WbSunny, contentDescription = "Switch theme")
                            }
                            Box {
                                IconButton(onClick = { showDrawerHeaderMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Drawer options")
                                }
                                DropdownMenu(
                                    expanded = showDrawerHeaderMenu,
                                    onDismissRequest = { showDrawerHeaderMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Settings") },
                                        onClick = {
                                            showDrawerHeaderMenu = false
                                            closeDrawerAndRun {
                                                viewModel.closeViewer()
                                                viewModel.selectTopSection(TopSection.SETTINGS)
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("About N Manager") },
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
                            title = "Local",
                            expanded = localExpanded,
                            onClick = { localExpanded = !localExpanded }
                        )
                        AnimatedVisibility(visible = localExpanded) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                DrawerStorageItem(
                                    icon = Icons.Default.PhoneAndroid,
                                    title = "Root Directory",
                                    stats = rootStats,
                                    testTagName = "drawer_root_directory",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToRootDirectory() } }
                                )
                                DrawerStorageItem(
                                    icon = Icons.Default.SdStorage,
                                    title = "Storage Directory",
                                    stats = extStats,
                                    testTagName = "drawer_internal_storage",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToInternalStorage() } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Home,
                                    label = "Home",
                                    testTagName = "drawer_home",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToHomeDirectory() } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Download,
                                    label = "Downloads",
                                    testTagName = "drawer_downloads",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToDownloads() } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Folder,
                                    label = "N Manager Folder",
                                    testTagName = "drawer_nmanager_folder",
                                    onClick = { closeDrawerAndRun { viewModel.navigateToNManagerFolder() } }
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Tools Collapsible Section (all free local engineering tools; zero VIP/login)
                        DrawerSectionHeader(
                            title = "Tools",
                            expanded = toolsExpanded,
                            onClick = { toolsExpanded = !toolsExpanded }
                        )
                        AnimatedVisibility(visible = toolsExpanded) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                DrawerToolRow(
                                    icon = Icons.Default.CleaningServices,
                                    label = "N Cleaner",
                                    testTagName = "drawer_n_cleaner",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NCleaner) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Security,
                                    label = "N Threat Scanner",
                                    testTagName = "drawer_n_scanner",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NThreatScanner()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Shield,
                                    label = "N Protection",
                                    testTagName = "drawer_n_protection",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.N_ENCRYPTION)) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.SportsEsports,
                                    label = "N Games (10 Offline)",
                                    testTagName = "drawer_n_games",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NGamesHub) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.MusicNote,
                                    label = "N Music",
                                    testTagName = "drawer_n_music",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NMusicSettings) } }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Delete,
                                    label = "Recycle Bin",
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
                                    label = "Bookmarks",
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
                                    label = "Remote Manager",
                                    testTagName = "drawer_remote_manager",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.NetworkBrowser) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Layers,
                                    label = "Installed Apps",
                                    testTagName = "drawer_installed_apps",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.InstalledApps) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Description,
                                    label = "Text Editor",
                                    testTagName = "drawer_text_editor",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.TextEditor()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.Terminal,
                                    label = "Terminal Simulator",
                                    testTagName = "drawer_terminal",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.LocalTerminal) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.History,
                                    label = "Recent Files",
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
                                    label = "Archives",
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
                                    label = "HEX Editor",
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
                                    label = "SQLite Editor",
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
                                    label = "APK Workspaces",
                                    testTagName = "drawer_apk_workspaces",
                                    onClick = { closeDrawerAndRun { viewModel.openViewer(ActiveViewer.ApkProjects()) } }
                                )
                                DrawerToolRow(
                                    icon = Icons.Default.MoreHoriz,
                                    label = "More Tools",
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
                                    label = "Settings",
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
                                    label = "About N Manager",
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
                                        topSection.label
                                    }
                                    val subLine = if (topSection == TopSection.FILES) {
                                        val diskPart = if (storageSummary.isNotBlank()) "  Disk: $storageSummary" else ""
                                        "Folders: ${currentPaneState.folderCount}  Files: ${currentPaneState.fileCount}$diskPart"
                                    } else {
                                        "Niamo Engineering Toolkit"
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
                                    Icon(Icons.Default.Search, contentDescription = "Search current directory")
                                }

                                Box {
                                    IconButton(
                                        onClick = { showMoreMenu = true },
                                        modifier = Modifier.testTag("toolbar_more_btn")
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "More options")
                                    }
                                    DropdownMenu(
                                        expanded = showMoreMenu,
                                        onDismissRequest = { showMoreMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Dual Pane (${if (settings.dualPaneEnabled) "On" else "Off"})") },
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
                                            text = { Text(if (settings.gridViewEnabled) "List View" else "Grid View") },
                                            onClick = {
                                                showMoreMenu = false
                                                scope.launch {
                                                    viewModel.settingsRepo.update { it.copy(gridViewEnabled = !it.gridViewEnabled) }
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Show Hidden Files (${if (settings.showHiddenFiles) "On" else "Off"})") },
                                            onClick = {
                                                showMoreMenu = false
                                                scope.launch {
                                                    viewModel.settingsRepo.update { it.copy(showHiddenFiles = !it.showHiddenFiles) }
                                                }
                                            }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Bookmarks") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.FILES)
                                                viewModel.setFileSubTab(FileSubTab.BOOKMARKS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Recent Files") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.FILES)
                                                viewModel.setFileSubTab(FileSubTab.RECENT)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Storage Analyzer") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.FILES)
                                                viewModel.setFileSubTab(FileSubTab.STORAGE)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Installed Apps") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.openViewer(ActiveViewer.InstalledApps)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("APK Workspaces") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.openViewer(ActiveViewer.ApkProjects())
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Tools Hub") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.TOOLS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Settings") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.selectTopSection(TopSection.SETTINGS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Refresh Active Pane") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.refreshPane(activePane)
                                            }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("About N Manager") },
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
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (val viewer = activeViewer) {
                            is ActiveViewer.None -> {
                                when (topSection) {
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
                            is ActiveViewer.NGamesHub -> NGamesHubScreen(viewModel)
                            is ActiveViewer.NMusicSettings -> NMusicSettingsScreen(viewModel)
                        }
                    }
                }
            }
        }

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
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("About N Manager") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("N Manager (by Niamo)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Native dual-pane Android File Manager & APK Engineering Suite.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Includes Installed Apps extraction (with split APK support), Binary AndroidManifest.xml decoding & editing, Multi-DEX & Smali browser/assembler, APK v1/v2/v3 signing & optimization, Encrypted DEX inspection, Code/HEX/SQLite editors, and Archive management.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("Close") }
            }
        )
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
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
