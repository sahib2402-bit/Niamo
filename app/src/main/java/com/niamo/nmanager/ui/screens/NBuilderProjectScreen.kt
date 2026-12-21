package com.niamo.nmanager.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.apk.ApkValidationAndDiagnosticsEngine
import com.niamo.nmanager.builder.NBuilderBuildProgress
import com.niamo.nmanager.builder.NBuilderBuildType
import com.niamo.nmanager.builder.NBuilderEngine
import com.niamo.nmanager.builder.NBuilderOutputKind
import com.niamo.nmanager.builder.NBuilderProject
import com.niamo.nmanager.builder.NBuilderSigningConfig
import com.niamo.nmanager.builder.NBuilderSplashMode
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import com.niamo.nmanager.web.SafeWebAssetHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material3.minimumInteractiveComponentSize
import com.niamo.nmanager.builder.NBuilderOrientation
import com.niamo.nmanager.filesystem.NManagerStorage

private val NBUILDER_TABS = listOf("Details", "HTML", "Assets", "Icon", "Splash", "Preview", "Build")
private val SPLASH_COLOR_SWATCHES = listOf("#FFFFFF", "#F5F3FF", "#6D28D9", "#1E1B4B", "#0F172A", "#059669")
private val BAR_COLOR_SWATCHES = listOf("#6D28D9", "#4C1D95", "#FFFFFF", "#F5F3FF", "#0F172A", "#059669")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NBuilderProjectScreen(
    initialProject: NBuilderProject,
    templateApkFile: File?,
    onPickTemplateApk: () -> Unit,
    onProjectUpdated: (NBuilderProject) -> Unit,
    onOpenApkLocation: ((String) -> Unit)? = null,
    onBack: () -> Unit,
    onMessage: (String) -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var project by remember(initialProject.id) { mutableStateOf(initialProject) }
    var tab by remember { mutableIntStateOf(0) }
    var webAssets by remember(project.id) { mutableStateOf(NBuilderEngine.listWebAssets(project)) }
    var selectedHtmlRel by remember(project.id) { mutableStateOf(project.entryHtml) }
    var htmlEditorText by remember(selectedHtmlRel, project.id) {
        mutableStateOf(
            runCatching { File(project.webDir, selectedHtmlRel).takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")
        )
    }

    // Editable fields
    var appName by remember(project.id) { mutableStateOf(project.appName) }
    var pkgName by remember(project.id) { mutableStateOf(project.packageName) }
    var verName by remember(project.id) { mutableStateOf(project.versionName) }
    var verCode by remember(project.id) { mutableStateOf(project.versionCode.toString()) }
    var entryHtml by remember(project.id) { mutableStateOf(project.entryHtml) }
    var requireInternet by remember(project.id) { mutableStateOf(project.requireInternet) }
    var minSdkText by remember(project.id) { mutableStateOf(project.minSdk.toString()) }
    var targetSdkText by remember(project.id) { mutableStateOf(project.targetSdk.toString()) }
    var statusBarHex by remember(project.id) { mutableStateOf(project.statusBarColorHex) }
    var navBarHex by remember(project.id) { mutableStateOf(project.navigationBarColorHex) }
    var orientation by remember(project.id) { mutableStateOf(project.orientation) }
    var fullscreen by remember(project.id) { mutableStateOf(project.fullscreen) }
    var enableFilePicker by remember(project.id) { mutableStateOf(project.enableFilePicker) }
    var enableZoom by remember(project.id) { mutableStateOf(project.enableZoom) }

    // Build state
    var buildJob by remember { mutableStateOf<Job?>(null) }
    var buildProgress by remember { mutableStateOf<NBuilderBuildProgress?>(null) }
    var previewReloadKey by remember { mutableIntStateOf(0) }

    fun currentEditedProject(): NBuilderProject {
        val code = verCode.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        val minSdkVal = (minSdkText.trim().toIntOrNull() ?: project.minSdk).coerceIn(24, 35)
        val targetSdkVal = (targetSdkText.trim().toIntOrNull() ?: project.targetSdk).coerceIn(minSdkVal, 36)
        return project.copy(
            appName = appName.trim().ifBlank { project.appName },
            packageName = pkgName.trim(),
            versionName = verName.trim().ifBlank { "1.0.0" },
            versionCode = code,
            entryHtml = entryHtml.trim().trimStart('/').ifBlank { "index.html" },
            requireInternet = requireInternet,
            minSdk = minSdkVal,
            targetSdk = targetSdkVal,
            statusBarColorHex = statusBarHex.trim().ifBlank { "#6D28D9" },
            navigationBarColorHex = navBarHex.trim().ifBlank { "#FFFFFF" },
            orientation = orientation,
            fullscreen = fullscreen,
            enableFilePicker = enableFilePicker,
            enableZoom = enableZoom
        )
    }

    fun saveMetadata() {
        val updated = currentEditedProject()
        NBuilderEngine.validatePackageName(updated.packageName)?.let { err ->
            onMessage(err)
            return
        }
        NBuilderEngine.validateProject(updated)?.let { err ->
            onMessage(err)
            return
        }
        scope.launch {
            NBuilderEngine.saveProject(updated).onSuccess {
                project = updated
                onProjectUpdated(updated)
                onMessage("Project settings saved.")
            }.onFailure { onMessage(it.message ?: "Failed to save settings.") }
        }
    }

    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            NBuilderEngine.saveCustomIconFromUri(context, project, uri).onSuccess { updated ->
                project = updated
                onProjectUpdated(updated)
                onMessage("Generated 5 density-scaled launcher icons (mdpi–xxxhdpi).")
            }.onFailure { onMessage(it.message ?: "Icon import failed.") }
        }
    }

    val splashPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            NBuilderEngine.saveSplashImageFromUri(context, project, uri).onSuccess { updated ->
                project = updated
                onProjectUpdated(updated)
                onMessage("Splash image saved.")
            }.onFailure { onMessage(it.message ?: "Splash image import failed.") }
        }
    }

    val assetPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "asset_${System.currentTimeMillis()}"
        scope.launch {
            NBuilderEngine.importAssetIntoProject(context, project, uri, name).onSuccess {
                webAssets = NBuilderEngine.listWebAssets(project)
                onMessage("Added asset: $name")
            }.onFailure { onMessage(it.message ?: "Failed to import asset.") }
        }
    }

    val iconBitmap = remember(project.customIconRelativePath, project.updatedAtMs) {
        project.customIconFile?.let { BitmapFactory.decodeFile(it.absolutePath) }
    }
    val splashBitmap = remember(project.splash.imageRelativePath, project.updatedAtMs) {
        project.customSplashImageFile?.let { BitmapFactory.decodeFile(it.absolutePath) }
    }

    fun shareOutput(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (file.extension.equals("apk", ignoreCase = true)) "application/vnd.android.package-archive" else "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
        }.onFailure { onMessage(it.message ?: "Could not share file.") }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("nbuilder_proj_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to projects")
                    }
                },
                title = {
                    Column {
                        Text(project.appName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                        Text(
                            project.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { saveMetadata() }, modifier = Modifier.testTag("nbuilder_save_btn")) {
                        Icon(Icons.Filled.Save, contentDescription = "Save project")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(
                selectedTabIndex = tab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                edgePadding = 12.dp
            ) {
                NBUILDER_TABS.forEachIndexed { idx, label ->
                    Tab(
                        selected = tab == idx,
                        onClick = {
                            if (idx == 5) previewReloadKey++
                            tab = idx
                        },
                        text = { Text(label) },
                        modifier = Modifier.testTag("nbuilder_proj_tab_${label.lowercase()}")
                    )
                }
            }

            when (tab) {
                // 0: DETAILS
                0 -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        OutlinedTextField(value = appName, onValueChange = { appName = it }, label = { Text("App Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    item {
                        OutlinedTextField(value = pkgName, onValueChange = { pkgName = it }, label = { Text("Package Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(value = verName, onValueChange = { verName = it }, label = { Text("Version Name") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = verCode, onValueChange = { verCode = it.filter(Char::isDigit) }, label = { Text("Version Code") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        OutlinedTextField(value = entryHtml, onValueChange = { entryHtml = it }, label = { Text("Entry HTML File") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = minSdkText,
                                onValueChange = { minSdkText = it.filter(Char::isDigit).take(2) },
                                label = { Text("Min SDK (24–35)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("nbuilder_min_sdk_input")
                            )
                            OutlinedTextField(
                                value = targetSdkText,
                                onValueChange = { targetSdkText = it.filter(Char::isDigit).take(2) },
                                label = { Text("Target SDK (24–36)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("nbuilder_target_sdk_input")
                            )
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Screen Orientation", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NBuilderOrientation.entries.forEach { ord ->
                                    FilterChip(
                                        selected = orientation == ord,
                                        onClick = { orientation = ord },
                                        label = { Text(ord.label) },
                                        modifier = Modifier.testTag("nbuilder_orient_${ord.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Status Bar Color", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BAR_COLOR_SWATCHES.forEach { hex ->
                                    val c = Color(android.graphics.Color.parseColor(hex))
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                            .border(
                                                width = if (statusBarHex.equals(hex, true)) 3.dp else 1.dp,
                                                color = if (statusBarHex.equals(hex, true)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .clickable { statusBarHex = hex }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = statusBarHex,
                                onValueChange = { statusBarHex = it.take(7) },
                                label = { Text("Status Bar Hex") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("nbuilder_status_color_input")
                            )
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Navigation Bar Color", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BAR_COLOR_SWATCHES.forEach { hex ->
                                    val c = Color(android.graphics.Color.parseColor(hex))
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                            .border(
                                                width = if (navBarHex.equals(hex, true)) 3.dp else 1.dp,
                                                color = if (navBarHex.equals(hex, true)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .clickable { navBarHex = hex }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = navBarHex,
                                onValueChange = { navBarHex = it.take(7) },
                                label = { Text("Navigation Bar Hex") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("nbuilder_nav_color_input")
                            )
                        }
                    }
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Require INTERNET Permission", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("Keep OFF for offline-only WebView apps (least privilege).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = requireInternet, onCheckedChange = { requireInternet = it })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Fullscreen Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("Hides status & navigation bars in the built app.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = fullscreen, onCheckedChange = { fullscreen = it })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("HTML File Picker Support", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("Enables <input type=\"file\"> chooser inside WebView.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = enableFilePicker, onCheckedChange = { enableFilePicker = it })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Pinch-to-Zoom", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("Allows users to zoom WebView content.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = enableZoom, onCheckedChange = { enableZoom = it })
                                }
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NBuilderBuildType.entries.forEach { bt ->
                                FilterChip(
                                    selected = project.buildType == bt,
                                    onClick = {
                                        val updated = currentEditedProject().copy(buildType = bt)
                                        project = updated
                                        scope.launch { NBuilderEngine.saveProject(updated) }
                                    },
                                    label = { Text("${bt.label} Build") }
                                )
                            }
                        }
                    }
                    item {
                        Button(onClick = { saveMetadata() }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Details")
                        }
                    }
                }

                // 1: HTML FILES
                1 -> Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        webAssets.filter { it.first.endsWith(".html", true) || it.first.endsWith(".htm", true) || it.first.endsWith(".css", true) || it.first.endsWith(".js", true) }.forEach { (rel, _) ->
                            FilterChip(
                                selected = selectedHtmlRel == rel,
                                onClick = { selectedHtmlRel = rel },
                                label = { Text(rel, maxLines = 1) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = htmlEditorText,
                        onValueChange = { htmlEditorText = it },
                        label = { Text("Editing: $selectedHtmlRel") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            runCatching {
                                val target = File(project.webDir, selectedHtmlRel)
                                target.parentFile?.mkdirs()
                                target.writeText(htmlEditorText)
                                webAssets = NBuilderEngine.listWebAssets(project)
                                onMessage("Saved $selectedHtmlRel")
                            }.onFailure { onMessage(it.message ?: "Failed to save file.") }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("nbuilder_save_html_btn")
                    ) {
                        Text("Save $selectedHtmlRel")
                    }
                }

                // 2: ASSETS
                2 -> Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { assetPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().testTag("nbuilder_add_asset_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import CSS / JS / Image / Font Asset")
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        items(webAssets, key = { it.first }) { (rel, file) ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rel, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(FileManagerRepository.formatSize(file.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                // 3: APP ICON
                3 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (iconBitmap != null) {
                                            Image(bitmap = iconBitmap.asImageBitmap(), contentDescription = "Rounded square launcher preview", modifier = Modifier.fillMaxSize())
                                        } else {
                                            Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                                        }
                                    }
                                    Box(
                                        modifier = Modifier.size(84.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (iconBitmap != null) {
                                            Image(bitmap = iconBitmap.asImageBitmap(), contentDescription = "Adaptive circle launcher preview", modifier = Modifier.fillMaxSize())
                                        } else {
                                            Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                                        }
                                    }
                                }
                                Text(
                                    if (iconBitmap != null) "Density PNGs generated: mdpi (48), hdpi (72), xhdpi (96), xxhdpi (144), xxxhdpi (192)"
                                    else "Pick a PNG/JPEG/WEBP image. N Builder center-crops to square and generates all 5 launcher densities.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    modifier = Modifier.testTag("nbuilder_pick_icon_btn")
                                ) {
                                    Text(if (iconBitmap != null) "Change App Icon" else "Select App Icon")
                                }
                            }
                        }
                    }
                }

                // 4: SPLASH
                4 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Enable Splash Screen", fontWeight = FontWeight.Bold)
                                        Text("Optional startup splash before WebView loads.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = project.splash.enabled,
                                        onCheckedChange = { en ->
                                            val updated = project.copy(splash = project.splash.copy(enabled = en))
                                            project = updated
                                            scope.launch { NBuilderEngine.saveProject(updated) }
                                        }
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NBuilderSplashMode.entries.filter { it != NBuilderSplashMode.NONE }.forEach { m ->
                                        FilterChip(
                                            selected = project.splash.mode == m,
                                            onClick = {
                                                val updated = project.copy(splash = project.splash.copy(mode = m))
                                                project = updated
                                                scope.launch { NBuilderEngine.saveProject(updated) }
                                            },
                                            label = { Text(m.label) }
                                        )
                                    }
                                }
                                Text("Background Color: ${project.splash.backgroundColorHex}", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SPLASH_COLOR_SWATCHES.forEach { hex ->
                                        val c = Color(android.graphics.Color.parseColor(hex))
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(c)
                                                .border(
                                                    width = if (project.splash.backgroundColorHex.equals(hex, true)) 3.dp else 1.dp,
                                                    color = if (project.splash.backgroundColorHex.equals(hex, true)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    val updated = project.copy(splash = project.splash.copy(backgroundColorHex = hex))
                                                    project = updated
                                                    scope.launch { NBuilderEngine.saveProject(updated) }
                                                }
                                        )
                                    }
                                }
                                Text("Duration: ${project.splash.durationMs} ms", style = MaterialTheme.typography.labelLarge)
                                Slider(
                                    value = project.splash.durationMs.toFloat(),
                                    onValueChange = { project = project.copy(splash = project.splash.copy(durationMs = it.toInt())) },
                                    onValueChangeFinished = { scope.launch { NBuilderEngine.saveProject(project) } },
                                    valueRange = 400f..3500f
                                )
                                OutlinedButton(
                                    onClick = { splashPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    modifier = Modifier.testTag("nbuilder_pick_splash_btn")
                                ) {
                                    Text(if (splashBitmap != null) "Replace Splash Image" else "Select Custom Splash Image")
                                }
                            }
                        }
                    }
                }

                // 5: PREVIEW
                5 -> Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Live WebView: ${project.entryHtml}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { previewReloadKey++ }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reload preview")
                        }
                    }
                    AndroidView(
                        factory = { ctx ->
                            @SuppressLint("SetJavaScriptEnabled")
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                webChromeClient = WebChromeClient()
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                        SafeWebAssetHelper.interceptLocalAsset(project.webDir, request.url.host, request.url.path)
                                }
                            }
                        },
                        update = { wv ->
                            wv.loadUrl("${SafeWebAssetHelper.VIRTUAL_ORIGIN_URL}${project.entryHtml}?r=$previewReloadKey")
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                // 6: BUILD APK
                6 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        val isRunning = buildProgress != null && buildProgress?.isFinished == false
                        val draft = currentEditedProject()
                        val apkOutputDisplay = remember { NManagerStorage.displayPath(context, NManagerStorage.Subfolder.APK) }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Real HTML to APK Compiler", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Compiles your HTML/CSS/JS project directly into a real signed Android APK (binary AndroidManifest.xml, UTF-8 resources.arsc, multi-density icons, Dalvik WebView classes.dex, Zip-aligned & V1/V2/V3 signed).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "Output: $apkOutputDisplay/",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "API ${draft.minSdk}–${draft.targetSdk} • ${draft.orientation.label} • ${if (draft.requireInternet) "Internet ON" else "Offline"} • ${if (draft.splash.enabled) "Splash ON" else "No Splash"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            val ready = currentEditedProject()
                                            NBuilderEngine.validateProject(ready)?.let { err ->
                                                onMessage(err)
                                                return@Button
                                            }
                                            project = ready
                                            buildJob = scope.launch {
                                                NBuilderEngine.saveProject(ready)
                                                onProjectUpdated(ready)
                                                NBuilderEngine.buildRealApk(
                                                    context = context,
                                                    project = ready,
                                                    signingConfig = NBuilderSigningConfig()
                                                ).collect { prog ->
                                                    buildProgress = prog
                                                }
                                            }
                                        },
                                        enabled = !isRunning,
                                        modifier = Modifier.weight(1f).testTag("nbuilder_build_apk_btn")
                                    ) {
                                        Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Build APK")
                                    }
                                    if (isRunning) {
                                        OutlinedButton(onClick = { buildJob?.cancel() }) {
                                            Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Cancel")
                                        }
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val ready = currentEditedProject()
                                            project = ready
                                            buildJob = scope.launch {
                                                NBuilderEngine.saveProject(ready)
                                                onProjectUpdated(ready)
                                                NBuilderEngine.buildProject(
                                                    context = context,
                                                    project = ready,
                                                    signingConfig = NBuilderSigningConfig(templateApkFile = null)
                                                ).collect { prog ->
                                                    buildProgress = prog
                                                }
                                            }
                                        },
                                        enabled = !isRunning,
                                        modifier = Modifier.testTag("nbuilder_export_zip_btn")
                                    ) {
                                        Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Export Project ZIP")
                                    }
                                    OutlinedButton(
                                        onClick = onPickTemplateApk,
                                        enabled = !isRunning,
                                        modifier = Modifier.testTag("nbuilder_template_apk_btn")
                                    ) {
                                        Text(if (templateApkFile != null) "Template: ${templateApkFile.name}" else "Use Template APK")
                                    }
                                    if (templateApkFile != null) {
                                        OutlinedButton(
                                            onClick = {
                                                val ready = currentEditedProject()
                                                project = ready
                                                buildJob = scope.launch {
                                                    NBuilderEngine.saveProject(ready)
                                                    NBuilderEngine.buildProject(
                                                        context = context,
                                                        project = ready,
                                                        signingConfig = NBuilderSigningConfig(templateApkFile = templateApkFile)
                                                    ).collect { prog ->
                                                        buildProgress = prog
                                                    }
                                                }
                                            },
                                            enabled = !isRunning
                                        ) {
                                            Text("Build from Template")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    buildProgress?.let { prog ->
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Step ${prog.stageNumber}/${prog.totalStages}: ${prog.stageTitle}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    LinearProgressIndicator(
                                        progress = { (prog.stageNumber.toFloat() / prog.totalStages).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    prog.logs.forEach { log ->
                                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(
                                                when {
                                                    log.isError -> Icons.Filled.Error
                                                    log.isWarning -> Icons.Filled.Warning
                                                    else -> Icons.Filled.CheckCircle
                                                },
                                                contentDescription = null,
                                                tint = when {
                                                    log.isError -> MaterialTheme.colorScheme.error
                                                    log.isWarning -> semantic.warning
                                                    else -> semantic.success
                                                },
                                                modifier = Modifier.size(16.dp).padding(top = 2.dp)
                                            )
                                            Text(
                                                "${log.stageNumber}. ${log.title}: ${log.detail}",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }

                                    prog.result?.let { res ->
                                        Text(
                                            res.outputFile.absolutePath,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(top = 6.dp)
                                        ) {
                                            if (res.outputKind == NBuilderOutputKind.SIGNED_APK) {
                                                Button(
                                                    onClick = {
                                                        ApkValidationAndDiagnosticsEngine.installViaPackageInstaller(context, res.outputFile) { installRes ->
                                                            onMessage("${installRes.androidErrorCode}: ${installRes.message}")
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("nbuilder_install_apk_btn")
                                                ) {
                                                    Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Install APK")
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        val folderPath = res.outputFile.parentFile?.absolutePath
                                                            ?: NManagerStorage.apkDir(context).absolutePath
                                                        if (onOpenApkLocation != null) {
                                                            onOpenApkLocation(folderPath)
                                                        } else {
                                                            onMessage("Saved in: $folderPath")
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("nbuilder_open_location_btn")
                                                ) {
                                                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Open APK Location")
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = { shareOutput(res.outputFile) },
                                                modifier = Modifier.testTag("nbuilder_share_btn")
                                            ) {
                                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (res.outputKind == NBuilderOutputKind.SIGNED_APK) "Share APK" else "Share ZIP")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val ready = currentEditedProject()
                                                    project = ready
                                                    buildProgress = null
                                                    buildJob = scope.launch {
                                                        NBuilderEngine.saveProject(ready)
                                                        if (res.outputKind == NBuilderOutputKind.SIGNED_APK && templateApkFile == null) {
                                                            NBuilderEngine.buildRealApk(context, ready).collect { buildProgress = it }
                                                        } else {
                                                            NBuilderEngine.buildProject(
                                                                context,
                                                                ready,
                                                                NBuilderSigningConfig(templateApkFile = if (res.outputKind == NBuilderOutputKind.SIGNED_APK) templateApkFile else null)
                                                            ).collect { buildProgress = it }
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.testTag("nbuilder_build_again_btn")
                                            ) {
                                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Build Again")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
