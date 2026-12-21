package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.niamo.nmanager.apk.AppFilterMode
import com.niamo.nmanager.apk.AppSortMode
import com.niamo.nmanager.apk.InstalledAppInfo
import com.niamo.nmanager.apk.InstalledAppsEngine
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import com.niamo.nmanager.ui.components.GridMenuAction
import com.niamo.nmanager.ui.components.MtApkMetadataDialog
import com.niamo.nmanager.ui.components.MtExtractApkDialog
import com.niamo.nmanager.ui.components.OpenWithChooserDialog
import com.niamo.nmanager.ui.components.TwoColumnActionMenuDialog
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Composable
fun InstalledAppsScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var filterMode by remember { mutableStateOf(AppFilterMode.USER) }
    var sortMode by remember { mutableStateOf(AppSortMode.NAME) }
    var sortAscending by remember { mutableStateOf(true) }
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var longPressApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var extractTargetApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var openWithApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var cloneTargetApk by remember { mutableStateOf<File?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            apps = InstalledAppsEngine.loadInstalledApps(context)
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }
    BackHandler { viewModel.closeViewer() }

    val displayed = remember(apps, filterMode, sortMode, sortAscending, query) {
        InstalledAppsEngine.filterAndSort(apps, filterMode, sortMode, sortAscending, query)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(semantic.paneBackground)
    ) {
        // MT-style Top Toolbar: <- Installed Apps  🔍  ⋮
        Surface(color = semantic.toolbarSurface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    "Installed Apps",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = { showSearch = !showSearch },
                    modifier = Modifier.testTag("installed_apps_search_btn")
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search installed apps")
                }
                Box {
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "App list options")
                    }
                    DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Refresh List") },
                            onClick = { showOverflowMenu = false; reload() }
                        )
                        DropdownMenuItem(
                            text = { Text("Show All Apps (${apps.size})") },
                            onClick = { showOverflowMenu = false; filterMode = AppFilterMode.ALL }
                        )
                        HorizontalDivider()
                        AppSortMode.entries.forEach { m ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Sort: ${m.label} (${if (sortMode == m && sortAscending) "Asc" else "Desc"})",
                                        fontWeight = if (sortMode == m) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    if (sortMode == m) sortAscending = !sortAscending else {
                                        sortMode = m
                                        sortAscending = m == AppSortMode.NAME || m == AppSortMode.PACKAGE
                                    }
                                    showOverflowMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showSearch) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(semantic.toolbarSurface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search app name or package ID…") },
                    singleLine = true,
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("installed_apps_search_input")
                )
            }
        }

        // Two-tab USER APP | SYSTEM APP bar matching MT Manager reference
        val userCount = remember(apps) { apps.count { !it.isSystemApp || it.isUpdatedSystemApp } }
        val systemCount = remember(apps) { apps.count { it.isSystemApp } }
        val tabIndex = if (filterMode == AppFilterMode.SYSTEM) 1 else 0

        TabRow(
            selectedTabIndex = tabIndex,
            containerColor = semantic.toolbarSurface,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = { positions ->
                if (filterMode != AppFilterMode.ALL) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(positions[tabIndex]),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        ) {
            Tab(
                selected = filterMode == AppFilterMode.USER,
                onClick = { filterMode = AppFilterMode.USER },
                text = {
                    Text(
                        "USER APP ($userCount)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (filterMode == AppFilterMode.USER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier.testTag("app_filter_user")
            )
            Tab(
                selected = filterMode == AppFilterMode.SYSTEM,
                onClick = { filterMode = AppFilterMode.SYSTEM },
                text = {
                    Text(
                        "SYSTEM APP ($systemCount)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (filterMode == AppFilterMode.SYSTEM) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier.testTag("app_filter_system")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator()
                    Text("Loading installed applications…", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else if (displayed.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No matching installed packages visible in this filter.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(displayed, key = { it.packageName }) { app ->
                    MtInstalledAppRow(
                        app = app,
                        onClick = { selectedApp = app },
                        onLongClick = { longPressApp = app }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
        }
    }

    selectedApp?.let { chosen ->
        MtApkMetadataDialog(
            apkFile = chosen.baseApkFile,
            installedApp = chosen,
            isInstalledMode = true,
            viewModel = viewModel,
            onDismiss = { selectedApp = null }
        )
    }

    longPressApp?.let { app ->
        val actions = listOf(
            GridMenuAction("copy_apk", "Copy APK", Icons.Default.ContentCopy) {
                scope.launch {
                    val out = withContext(Dispatchers.IO) {
                        val dir = NManagerStorage.apkDir(context)
                        val dest = File(dir, "${app.packageName}_v${app.versionName}.apk")
                        app.baseApkFile.copyTo(dest, overwrite = true)
                    }
                    viewModel.showToast("Copied to ${NManagerStorage.displayPath(context, NManagerStorage.Subfolder.APK)}/${out.name}")
                }
            },
            GridMenuAction("extract_apk", "Extract APK", Icons.Default.Unarchive) {
                extractTargetApp = app
            },
            GridMenuAction("launch_app", "Launch App", Icons.AutoMirrored.Filled.OpenInNew) {
                val launch = context.packageManager.getLaunchIntentForPackage(app.packageName)
                if (launch != null) {
                    runCatching { context.startActivity(launch) }
                        .onFailure { viewModel.showToast("Cannot launch: ${it.message}") }
                } else {
                    viewModel.showToast("No launchable activity for ${app.appName}")
                }
            },
            GridMenuAction("app_info", "App Info", Icons.Default.Tune) {
                runCatching {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", app.packageName, null)
                    }
                    context.startActivity(intent)
                }.onFailure { viewModel.showToast("Cannot open App Info: ${it.message}") }
            },
            GridMenuAction("uninstall", "Uninstall", Icons.Default.Delete, isDestructive = true) {
                if (app.isSystemApp) {
                    viewModel.showToast("System apps cannot be uninstalled normally.")
                } else {
                    runCatching {
                        val intent = Intent(Intent.ACTION_DELETE).apply {
                            data = Uri.parse("package:${app.packageName}")
                        }
                        context.startActivity(intent)
                    }.onFailure { viewModel.showToast("Uninstall failed: ${it.message}") }
                }
            },
            GridMenuAction("compress", "Compress", Icons.Default.FolderZip) {
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = NManagerStorage.extractedApkDir(context)
                            val outZip = File(dir, "${app.packageName}_v${app.versionName}.zip")
                            ZipOutputStream(FileOutputStream(outZip)).use { zos ->
                                zos.putNextEntry(ZipEntry("base.apk"))
                                app.baseApkFile.inputStream().use { it.copyTo(zos) }
                                zos.closeEntry()
                                app.splitApks.forEach { split ->
                                    zos.putNextEntry(ZipEntry("${split.splitName}.apk"))
                                    split.file.inputStream().use { it.copyTo(zos) }
                                    zos.closeEntry()
                                }
                            }
                            outZip
                        }
                    }
                    res.onSuccess { viewModel.showToast("Compressed: ${it.name}") }
                        .onFailure { viewModel.showToast("Compress failed: ${it.message}") }
                }
            },
            GridMenuAction("properties", "Properties", Icons.Default.Info) {
                selectedApp = app
            },
            GridMenuAction("share", "Share", Icons.Default.Share) {
                scope.launch {
                    runCatching {
                        val shareFile = InstalledAppsEngine.prepareShareableApkCopy(context, app.baseApkFile, "${app.packageName}_v${app.versionName}")
                        val uri = FileProvider.getUriForFile(context, "com.niamo.nmanager.fileprovider", shareFile)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/vnd.android.package-archive"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share ${app.appName}"))
                    }.onFailure { viewModel.showToast("Share failed: ${it.message}") }
                }
            },
            GridMenuAction("view_apk", "View APK", Icons.Default.Visibility) {
                viewModel.closeViewer()
                viewModel.selectTopSection(TopSection.FILES)
                viewModel.openApkInPane(PaneSide.LEFT, app.baseApkFile)
            },
            GridMenuAction("sign_apk", "Sign APK", Icons.Default.Draw) {
                viewModel.openViewer(ActiveViewer.ApkSignerTool(app.baseApkFile))
            },
            GridMenuAction("open_with", "Open with…", Icons.Default.Archive) {
                openWithApp = app
            },
            GridMenuAction("bookmark", "Add to bookmarks", Icons.Default.BookmarkAdd) {
                viewModel.addBookmarkForFile(app.baseApkFile, app.appName, favorite = true)
            }
        )
        TwoColumnActionMenuDialog(
            actions = actions,
            headerTitle = app.appName,
            headerSubtitle = "${app.packageName} • v${app.versionName}",
            onDismiss = { longPressApp = null },
            testTag = "installed_app_long_press_menu"
        )
    }

    extractTargetApp?.let { chosen ->
        MtExtractApkDialog(
            apkFile = chosen.baseApkFile,
            report = null,
            installedInfo = chosen,
            viewModel = viewModel,
            onDismiss = { extractTargetApp = null }
        )
    }

    openWithApp?.let { chosen ->
        OpenWithChooserDialog(
            title = chosen.appName,
            options = listOf(
                "DEX Editor plus" to { viewModel.openViewer(ActiveViewer.DexAnalyzer(chosen.baseApkFile)) },
                "Manifest Editor" to { viewModel.openViewer(ActiveViewer.ManifestEditor(chosen.baseApkFile)) },
                "ARSC / Resources Inspector" to { viewModel.openViewer(ActiveViewer.ApkInspector(chosen.baseApkFile, initialTab = 2)) },
                "Clone APK" to { cloneTargetApk = chosen.baseApkFile },
                "Optimize APK" to { viewModel.openViewer(ActiveViewer.OptimizeApkTool(chosen.baseApkFile)) },
                "Signature Information" to { viewModel.openViewer(ActiveViewer.SignatureViewer(chosen.baseApkFile)) }
            ),
            onDismiss = { openWithApp = null }
        )
    }

    cloneTargetApk?.let { target ->
        com.niamo.nmanager.ui.components.MtNativeCloneApkDialog(
            initialApkFile = target,
            viewModel = viewModel,
            onDismiss = { cloneTargetApk = null },
            onOpenAdvanced = { viewModel.openViewer(ActiveViewer.CloneApkTool(target)) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MtInstalledAppRow(
    app: InstalledAppInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val iconBitmap by produceState<Bitmap?>(initialValue = null, app.packageName) {
        value = withContext(Dispatchers.IO) {
            InstalledAppsEngine.loadAppIconBitmap(context, app.packageName)
        }
    }

    val splitBytes = app.splitApks.sumOf { it.sizeBytes }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("installed_app_${app.packageName}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap!!.asImageBitmap(),
                contentDescription = app.appName,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Android, contentDescription = app.appName, tint = MaterialTheme.colorScheme.primary)
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = app.appName,
                    fontSize = 14.5.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (app.splitApks.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "SPLIT +${formatAppCompactSize(splitBytes)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${app.versionName}  ${formatAppCompactSize(app.baseSizeBytes)}",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = app.packageName,
                    fontSize = 11.5.sp,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun formatAppCompactSize(bytes: Long): String {
    if (bytes < 1024L) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.2fK", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2fM", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2fG", gb)
}
