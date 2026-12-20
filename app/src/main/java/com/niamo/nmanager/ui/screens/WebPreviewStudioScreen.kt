package com.niamo.nmanager.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.web.SafeWebAssetHelper
import com.niamo.nmanager.web.WebProjectFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class StudioViewport(val label: String, val maxWidthDp: Int?) {
    MOBILE_SM("360dp", 360),
    MOBILE("412dp", 412),
    TABLET("768dp", 768),
    FULL("Full", null),
}

private data class JsConsoleEntry(
    val level: String,
    val message: String,
    val source: String,
)

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebPreviewStudioScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val projectsRoot = remember { NManagerStorage.webProjectsDir(context) }

    var projectDir by remember { mutableStateOf<File?>(null) }
    var projectFiles by remember { mutableStateOf<List<WebProjectFile>>(emptyList()) }
    var activePagePath by remember { mutableStateOf("index.html") }
    var activeEditFile by remember { mutableStateOf<WebProjectFile?>(null) }
    var editorText by remember { mutableStateOf("") }
    var isDirty by remember { mutableStateOf(false) }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Preview, 1=Code, 2=Console
    var liveReload by remember { mutableStateOf(true) }
    var viewport by remember { mutableStateOf(StudioViewport.FULL) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var rendererCrashed by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("page.html") }
    var showProjectPicker by remember { mutableStateOf(false) }
    var projectDirs by remember { mutableStateOf<List<File>>(emptyList()) }

    val consoleLogs = remember { mutableStateListOf<JsConsoleEntry>() }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    fun refreshProjectsAndLoad(target: File) {
        scope.launch {
            val (dirs, files) = withContext(Dispatchers.IO) {
                val allDirs = projectsRoot.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name.lowercase() }.orEmpty()
                val loadedFiles = SafeWebAssetHelper.listProjectFiles(target)
                allDirs to loadedFiles
            }
            projectDirs = dirs
            projectDir = target
            projectFiles = files
            val firstHtml = files.firstOrNull {
                it.relativePath.endsWith(".html", true) || it.relativePath.endsWith(".htm", true)
            } ?: files.firstOrNull()
            if (firstHtml != null) {
                activePagePath = firstHtml.relativePath
                activeEditFile = firstHtml
                editorText = withContext(Dispatchers.IO) {
                    runCatching { firstHtml.file.readText() }.getOrDefault("")
                }
                isDirty = false
            }
            rendererCrashed = false
            reloadNonce++
        }
    }

    LaunchedEffect(Unit) {
        val starter = withContext(Dispatchers.IO) { SafeWebAssetHelper.ensureStarterProject(context) }
        refreshProjectsAndLoad(starter)
    }

    // Debounced live reload saves current file and refreshes WebView cleanly.
    LaunchedEffect(editorText, liveReload, activeEditFile) {
        if (!liveReload || !isDirty) return@LaunchedEffect
        val file = activeEditFile ?: return@LaunchedEffect
        delay(550)
        withContext(Dispatchers.IO) {
            runCatching { file.file.writeText(editorText) }
        }
        isDirty = false
        reloadNonce++
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val dir = projectDir ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    val rawName = doc?.name?.replace(Regex("[^a-zA-Z0-9._-]"), "_") ?: "imported.html"
                    val target = File(dir, rawName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { out -> input.copyTo(out) }
                    } ?: error("Unable to read selected file.")
                    target
                }
            }
            imported.onSuccess { file ->
                onMessage("Imported ${file.name}")
                refreshProjectsAndLoad(dir)
            }.onFailure { err ->
                onMessage("Import failed: ${err.message}")
            }
        }
    }

    val importFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val importedDir = withContext(Dispatchers.IO) {
                runCatching {
                    val docTree = DocumentFile.fromTreeUri(context, treeUri) ?: error("Folder unreadable.")
                    val safeName = (docTree.name ?: "ImportedSite").replace(Regex("[^a-zA-Z0-9._ -]"), "_").take(40)
                    val destDir = File(projectsRoot, safeName.ifBlank { "ImportedSite" }).apply { mkdirs() }
                    fun copyRecursive(src: DocumentFile, dst: File, depth: Int) {
                        if (depth > 3) return
                        src.listFiles().take(60).forEach { child ->
                            val name = child.name?.replace(Regex("[^a-zA-Z0-9._-]"), "_") ?: return@forEach
                            if (child.isDirectory) {
                                val next = File(dst, name).apply { mkdirs() }
                                copyRecursive(child, next, depth + 1)
                            } else if (child.isFile && child.length() <= 5 * 1024 * 1024) {
                                val outFile = File(dst, name)
                                context.contentResolver.openInputStream(child.uri)?.use { input ->
                                    outFile.outputStream().use { out -> input.copyTo(out) }
                                }
                            }
                        }
                    }
                    copyRecursive(docTree, destDir, 0)
                    destDir
                }
            }
            importedDir.onSuccess { dir ->
                onMessage("Imported project '${dir.name}'")
                refreshProjectsAndLoad(dir)
            }.onFailure { err ->
                onMessage("Folder import failed: ${err.message}")
            }
        }
    }

    val issues = remember(editorText, activeEditFile) {
        val name = activeEditFile?.relativePath.orEmpty()
        if (name.endsWith(".html", true) || name.endsWith(".htm", true)) {
            SafeWebAssetHelper.validateHtml(editorText)
        } else {
            emptyList()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.let { view ->
                view.stopLoading()
                view.loadUrl("about:blank")
                view.removeAllViews()
                view.destroy()
            }
            webViewRef.value = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Web Preview Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = projectDir?.name ?: "Loading local project...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("web_studio_back"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showProjectPicker = true },
                        modifier = Modifier.testTag("web_studio_projects_button"),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = "Switch project")
                    }
                    IconButton(
                        onClick = {
                            val file = activeEditFile
                            if (file != null) {
                                scope.launch {
                                    withContext(Dispatchers.IO) { file.file.writeText(editorText) }
                                    isDirty = false
                                    reloadNonce++
                                    onMessage("Saved ${file.relativePath}")
                                }
                            } else {
                                reloadNonce++
                            }
                        },
                        modifier = Modifier.testTag("web_studio_save_button"),
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save file")
                    }
                    IconButton(
                        onClick = {
                            rendererCrashed = false
                            reloadNonce++
                        },
                        modifier = Modifier.testTag("web_studio_reload_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reload preview")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Preview", maxLines = 1) },
                    icon = { Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("web_studio_tab_preview"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(if (isDirty) "Code *" else "Code", maxLines = 1) },
                    icon = { Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("web_studio_tab_code"),
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Console (${consoleLogs.size})", maxLines = 1) },
                    icon = { Icon(Icons.Filled.Terminal, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("web_studio_tab_console"),
                )
            }

            // Project file pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                projectFiles.forEach { file ->
                    val isSelected = activeEditFile?.relativePath == file.relativePath
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            scope.launch {
                                activeEditFile?.let { prev ->
                                    if (isDirty) {
                                        withContext(Dispatchers.IO) { prev.file.writeText(editorText) }
                                    }
                                }
                                activeEditFile = file
                                editorText = withContext(Dispatchers.IO) {
                                    runCatching { file.file.readText() }.getOrDefault("")
                                }
                                isDirty = false
                                if (file.relativePath.endsWith(".html", true) || file.relativePath.endsWith(".htm", true)) {
                                    activePagePath = file.relativePath
                                    reloadNonce++
                                }
                            }
                        },
                        label = { Text(file.relativePath, maxLines = 1) },
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { showNewFileDialog = true },
                    label = { Text("New") },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                FilterChip(
                    selected = false,
                    onClick = { importFileLauncher.launch(arrayOf("text/*", "application/javascript", "image/*", "*/*")) },
                    label = { Text("Asset") },
                    leadingIcon = { Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
            }

            when (selectedTab) {
                0 -> {
                    // Responsive inspector + Live Reload bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StudioViewport.entries.forEach { vp ->
                            FilterChip(
                                selected = viewport == vp,
                                onClick = { viewport = vp },
                                label = { Text(vp.label) },
                                leadingIcon = when (vp) {
                                    StudioViewport.MOBILE_SM, StudioViewport.MOBILE -> {
                                        { Icon(Icons.Filled.PhoneAndroid, contentDescription = null, modifier = Modifier.size(15.dp)) }
                                    }
                                    StudioViewport.TABLET -> {
                                        { Icon(Icons.Filled.TabletAndroid, contentDescription = null, modifier = Modifier.size(15.dp)) }
                                    }
                                    StudioViewport.FULL -> {
                                        { Icon(Icons.Filled.Web, contentDescription = null, modifier = Modifier.size(15.dp)) }
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Live", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Switch(
                            checked = liveReload,
                            onCheckedChange = { liveReload = it },
                            modifier = Modifier.testTag("web_studio_live_reload_switch"),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(if (viewport.maxWidthDp != null) 12.dp else 0.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        val currentDir = projectDir
                        if (rendererCrashed) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.padding(24.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        "WebView renderer stopped unexpectedly.",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Button(onClick = {
                                        rendererCrashed = false
                                        reloadNonce++
                                    }) {
                                        Text("Restart Preview")
                                    }
                                }
                            }
                        } else if (currentDir != null) {
                            val widthMod = viewport.maxWidthDp?.let {
                                Modifier.widthIn(max = it.dp).fillMaxWidth()
                            } ?: Modifier.fillMaxWidth()

                            Surface(
                                modifier = widthMod.fillMaxHeight(),
                                shape = RoundedCornerShape(if (viewport.maxWidthDp != null) 16.dp else 0.dp),
                                border = if (viewport.maxWidthDp != null) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                                color = MaterialTheme.colorScheme.surface,
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            settings.apply {
                                                javaScriptEnabled = true
                                                domStorageEnabled = true
                                                allowFileAccess = false
                                                allowContentAccess = false
                                                allowFileAccessFromFileURLs = false
                                                allowUniversalAccessFromFileURLs = false
                                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                                cacheMode = WebSettings.LOAD_NO_CACHE
                                            }
                                            webChromeClient = object : WebChromeClient() {
                                                override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                                                    consoleLogs.add(
                                                        0,
                                                        JsConsoleEntry(
                                                            level = msg.messageLevel().name,
                                                            message = msg.message(),
                                                            source = "${msg.sourceId().substringAfterLast('/')}:${msg.lineNumber()}",
                                                        ),
                                                    )
                                                    if (consoleLogs.size > 200) {
                                                        consoleLogs.removeAt(consoleLogs.lastIndex)
                                                    }
                                                    return true
                                                }
                                            }
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldInterceptRequest(
                                                    view: WebView?,
                                                    request: WebResourceRequest,
                                                ): WebResourceResponse? {
                                                    val dir = projectDir ?: return null
                                                    return SafeWebAssetHelper.interceptLocalAsset(
                                                        projectDir = dir,
                                                        requestHost = request.url.host,
                                                        requestPath = request.url.encodedPath,
                                                    )
                                                }

                                                override fun shouldOverrideUrlLoading(
                                                    view: WebView?,
                                                    request: WebResourceRequest,
                                                ): Boolean {
                                                    val host = request.url.host
                                                    return !host.equals(SafeWebAssetHelper.VIRTUAL_ORIGIN_HOST, ignoreCase = true)
                                                }

                                                override fun onReceivedError(
                                                    view: WebView?,
                                                    request: WebResourceRequest,
                                                    error: WebResourceError,
                                                ) {
                                                    consoleLogs.add(
                                                        0,
                                                        JsConsoleEntry(
                                                            level = "ERROR",
                                                            message = "${error.description} (${request.url.path})",
                                                            source = "network",
                                                        ),
                                                    )
                                                }

                                                override fun onRenderProcessGone(
                                                    view: WebView?,
                                                    detail: RenderProcessGoneDetail?,
                                                ): Boolean {
                                                    rendererCrashed = true
                                                    view?.destroy()
                                                    webViewRef.value = null
                                                    return true
                                                }
                                            }
                                            webViewRef.value = this
                                        }
                                    },
                                    update = { view ->
                                        val targetUrl = "${SafeWebAssetHelper.VIRTUAL_ORIGIN_URL}${activePagePath.trimStart('/')}?r=$reloadNonce"
                                        if (view.tag != targetUrl) {
                                            view.tag = targetUrl
                                            view.loadUrl(targetUrl)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                1 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (issues.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(
                                    text = "${issues.size} markup note(s): ${issues.first().message} (line ${issues.first().line})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            BasicTextField(
                                value = editorText,
                                onValueChange = {
                                    editorText = it
                                    isDirty = true
                                },
                                textStyle = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp)
                                    .testTag("web_studio_code_editor"),
                            )
                        }
                    }
                }

                2 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "JavaScript Console & Markup Checks",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            TextButton(onClick = { consoleLogs.clear() }) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (consoleLogs.isEmpty() && issues.isEmpty()) {
                                item {
                                    Text(
                                        "No console logs or HTML warnings yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            }
                            items(issues) { issue ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        "[HTML ${issue.severity}] Line ${issue.line}: ${issue.message}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                            items(consoleLogs) { entry ->
                                val bg = when (entry.level) {
                                    "ERROR" -> MaterialTheme.colorScheme.errorContainer
                                    "WARNING" -> MaterialTheme.colorScheme.tertiaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                                }
                                val fg = when (entry.level) {
                                    "ERROR" -> MaterialTheme.colorScheme.onErrorContainer
                                    "WARNING" -> MaterialTheme.colorScheme.onTertiaryContainer
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = bg,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            "[${entry.level}] ${entry.source}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = fg,
                                        )
                                        Text(
                                            entry.message,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = fg,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("Create Project File") },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    label = { Text("File name (e.g. contact.html, app.js)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val dir = projectDir
                    val safe = newFileName.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    if (dir != null && safe.isNotBlank()) {
                        scope.launch {
                            val created = withContext(Dispatchers.IO) {
                                val f = File(dir, safe)
                                if (!f.exists()) {
                                    val starter = when {
                                        safe.endsWith(".html", true) || safe.endsWith(".htm", true) ->
                                            "<!DOCTYPE html>\n<html lang=\"en\">\n<head><meta charset=\"UTF-8\"><title>$safe</title><link rel=\"stylesheet\" href=\"styles.css\"></head>\n<body><main class=\"card\"><h1>$safe</h1></main></body>\n</html>"
                                        safe.endsWith(".css", true) -> "/* Local stylesheet */\n"
                                        safe.endsWith(".js", true) -> "console.log('$safe loaded');\n"
                                        else -> ""
                                    }
                                    f.writeText(starter)
                                }
                                f
                            }
                            showNewFileDialog = false
                            refreshProjectsAndLoad(dir)
                            onMessage("Created ${created.name}")
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showProjectPicker) {
        AlertDialog(
            onDismissRequest = { showProjectPicker = false },
            title = { Text("Local Web Projects") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    projectDirs.forEach { dir ->
                        Surface(
                            onClick = {
                                showProjectPicker = false
                                refreshProjectsAndLoad(dir)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (dir == projectDir) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                dir.name,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                fontWeight = if (dir == projectDir) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            showProjectPicker = false
                            importFolderLauncher.launch(null)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Import Project Folder")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProjectPicker = false }) { Text("Close") }
            },
        )
    }
}
