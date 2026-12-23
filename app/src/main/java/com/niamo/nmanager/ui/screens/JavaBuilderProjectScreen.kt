package com.niamo.nmanager.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.niamo.nmanager.builder.JavaBuilderEngine
import com.niamo.nmanager.builder.JavaBuilderProject
import com.niamo.nmanager.builder.JavaBuilderProjectConfig
import com.niamo.nmanager.builder.JavaProblemSeverity
import com.niamo.nmanager.builder.JavaValidationIssue
import com.niamo.nmanager.editor.AsyncSyntaxHighlighter
import com.niamo.nmanager.editor.EditorLanguage
import com.niamo.nmanager.editor.rememberAsyncHighlightTransformation
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val IDE_TABS = listOf("Explorer", "Java", "XML", "Design", "Problems", "Build", "Logcat")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JavaBuilderProjectScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current
    val projectsRoot = remember { JavaBuilderEngine.projectsRoot(context) }

    var projects by remember { mutableStateOf(JavaBuilderEngine.listProjects(projectsRoot)) }
    var activeProject by remember { mutableStateOf<JavaBuilderProject?>(null) }
    var activeTab by remember { mutableStateOf(1) }
    var selectedRelPath by remember { mutableStateOf("") }
    var editorText by remember { mutableStateOf("") }
    var editorDirty by remember { mutableStateOf(false) }
    val undoStack = remember { mutableStateListOf<String>() }

    var isTabletPreview by remember { mutableStateOf(false) }
    var isLandscapePreview by remember { mutableStateOf(false) }
    var isDarkPreview by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableStateOf(1.0f) }

    var problems by remember { mutableStateOf<List<JavaValidationIssue>>(emptyList()) }
    var problemFilter by remember { mutableStateOf<JavaProblemSeverity?>(null) }
    var buildOutputLog by remember { mutableStateOf("Press Run Validation or Export ZIP to populate Build Output.") }
    var lastExportPath by remember { mutableStateOf<String?>(null) }
    var logcatLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var logcatStatus by remember { mutableStateOf("Tap Refresh to read logcat snapshot.") }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showConfigDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showBuildResultDialog by remember { mutableStateOf(false) }
    var searchInEditor by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showConfigDialog -> showConfigDialog = false
            showNewFileDialog -> showNewFileDialog = false
            showBuildResultDialog -> showBuildResultDialog = false
            showCreateDialog -> showCreateDialog = false
            activeProject != null -> activeProject = null
            else -> viewModel.closeViewer()
        }
    }

    fun openFileInEditor(proj: JavaBuilderProject, relPath: String) {
        val target = proj.files.firstOrNull { it.relativePath == relPath } ?: return
        selectedRelPath = target.relativePath
        editorText = runCatching { target.file.readText(Charsets.UTF_8) }.getOrDefault("")
        editorDirty = false
        undoStack.clear()
        activeTab = if (target.displayName.endsWith(".xml", true) || target.displayName.endsWith(".gradle", true)) 2 else 1
    }

    fun openProject(proj: JavaBuilderProject) {
        activeProject = proj
        val mainJava = proj.files.firstOrNull { it.displayName == "MainActivity.java" }?.relativePath
            ?: proj.files.firstOrNull()?.relativePath.orEmpty()
        openFileInEditor(proj, mainJava)
        scope.launch {
            problems = withContext(Dispatchers.IO) { JavaBuilderEngine.validateProject(proj) }
        }
    }

    fun saveCurrentFile(silent: Boolean = false) {
        val proj = activeProject ?: return
        val pf = proj.files.firstOrNull { it.relativePath == selectedRelPath } ?: return
        runCatching { pf.file.writeText(editorText, Charsets.UTF_8) }
            .onSuccess {
                editorDirty = false
                if (!silent) viewModel.showToast("Saved ${pf.displayName}")
            }
            .onFailure { if (!silent) viewModel.showToast("Save failed: ${it.message}") }
    }

    fun runBuildValidation(openResult: Boolean) {
        val proj = activeProject ?: return
        saveCurrentFile(silent = true)
        scope.launch {
            val (issues, tc) = withContext(Dispatchers.IO) {
                JavaBuilderEngine.validateProject(proj) to JavaBuilderEngine.inspectOnDeviceToolchain()
            }
            problems = issues
            val errors = issues.count { it.severity == JavaProblemSeverity.ERROR }
            val warnings = issues.count { it.severity == JavaProblemSeverity.WARNING }
            buildOutputLog = buildString {
                appendLine("== N Manager Java Builder Diagnostics ==")
                appendLine("Project: ${proj.config.appName} (${proj.config.packageName})")
                appendLine("Version: ${proj.config.versionName} (${proj.config.versionCode}) • SDK ${proj.config.minSdk}-${proj.config.targetSdk}")
                appendLine("Validation: $errors error(s), $warnings warning(s)")
                issues.forEach { appendLine("  [${it.severity.label}] ${it.file}:${it.line}:${it.column} — ${it.message}") }
                appendLine()
                appendLine("Toolchain Check:")
                appendLine(tc.summary)
            }
            if (openResult) showBuildResultDialog = true
            else activeTab = 5
        }
    }

    fun exportZipProject() {
        val proj = activeProject ?: return
        saveCurrentFile(silent = true)
        scope.launch {
            val outZip = JavaBuilderEngine.uniqueOutputFile(
                NManagerStorage.webProjectsDir(context),
                "${proj.config.appName}_android_src",
                "zip"
            )
            val res = withContext(Dispatchers.IO) { JavaBuilderEngine.exportProjectZip(proj, outZip) }
            res.onSuccess { zip ->
                lastExportPath = zip.absolutePath
                buildOutputLog = "Exported Android Studio / GitHub Actions ZIP:\n${zip.absolutePath}\n\nSize: ${zip.length()} bytes\nNote: Real APK compilation requires javac/d8/aapt2 toolchain (not renamed ZIP)."
                showBuildResultDialog = true
            }.onFailure { err ->
                viewModel.showToast("Export failed: ${err.message}")
            }
        }
    }

    // Debounced auto-save for active edited file
    LaunchedEffect(editorText, editorDirty) {
        if (!editorDirty) return@LaunchedEffect
        delay(1200L)
        saveCurrentFile(silent = true)
    }

    val currentProject = activeProject
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = { if (activeProject != null) activeProject = null else viewModel.closeViewer() },
                        modifier = Modifier.testTag("java_builder_back_btn")
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = {
                    Column {
                        Text(currentProject?.config?.appName ?: "Java Android Builder", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            currentProject?.config?.let { "${it.packageName} • v${it.versionName}" } ?: "7-Tab Native Java + XML IDE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    if (currentProject != null) {
                        IconButton(onClick = { showConfigDialog = true }, modifier = Modifier.testTag("java_builder_cfg_btn")) {
                            Icon(Icons.Default.Settings, contentDescription = "App Config")
                        }
                        IconButton(onClick = {
                            if (undoStack.isNotEmpty()) {
                                editorText = undoStack.removeAt(undoStack.lastIndex)
                                editorDirty = true
                            }
                        }) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }
                        IconButton(onClick = { saveCurrentFile() }, modifier = Modifier.testTag("java_builder_save_btn")) {
                            Icon(Icons.Default.Save, contentDescription = "Save file")
                        }
                        IconButton(onClick = { runBuildValidation(openResult = true) }, modifier = Modifier.testTag("java_builder_validate_btn")) {
                            Icon(Icons.Default.Build, contentDescription = "Validate & Build")
                        }
                    } else {
                        IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("java_builder_new_btn")) {
                            Icon(Icons.Default.Add, contentDescription = "New Java Project")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        if (currentProject == null) {
            Column(modifier = Modifier.fillMaxSize().padding(padding).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Native Java Android IDE", fontWeight = FontWeight.Bold)
                        Text(
                            "Full Java + XML workspace with Project Explorer, async syntax highlighting, live XML Design Preview, Problems diagnostics, Build Output, Logcat snapshot, and Gradle ZIP export.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Button(onClick = { showCreateDialog = true }, modifier = Modifier.fillMaxWidth().testTag("java_create_project_btn")) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("New Java Android Project")
                }
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(projects, key = { it.config.id }) { proj ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth().clickable { openProject(proj) }
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(proj.config.appName, fontWeight = FontWeight.SemiBold)
                                    Text("${proj.config.packageName} • v${proj.config.versionName} • ${proj.files.size} files", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    JavaBuilderEngine.duplicateProject(projectsRoot, proj)
                                        .onSuccess { projects = JavaBuilderEngine.listProjects(projectsRoot); viewModel.showToast("Duplicated project") }
                                }) { Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate project") }
                                IconButton(onClick = {
                                    proj.rootDir.deleteRecursively()
                                    projects = JavaBuilderEngine.listProjects(projectsRoot)
                                }) { Icon(Icons.Default.Delete, contentDescription = "Delete project") }
                            }
                        }
                    }
                }
            }
        } else {
            val activeFile = currentProject.files.firstOrNull { it.relativePath == selectedRelPath }
            val errorCount = problems.count { it.severity == JavaProblemSeverity.ERROR }

            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                ScrollableTabRow(selectedTabIndex = activeTab, edgePadding = 6.dp) {
                    IDE_TABS.forEachIndexed { idx, title ->
                        val badge = if (idx == 4 && errorCount > 0) " ($errorCount)" else ""
                        Tab(
                            selected = activeTab == idx,
                            onClick = {
                                activeTab = idx
                                if (idx == 6 && logcatLines.isEmpty()) {
                                    scope.launch {
                                        val (l, s) = withContext(Dispatchers.IO) { JavaBuilderEngine.readLogcatSnapshot() }
                                        logcatLines = l; logcatStatus = s
                                    }
                                }
                            },
                            text = { Text("$title$badge", fontSize = 12.sp, maxLines = 1) },
                            modifier = Modifier.testTag("java_ide_tab_$idx")
                        )
                    }
                }

                when (activeTab) {
                    0 -> { // Project Explorer
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { showNewFileDialog = true }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("New File")
                                }
                                OutlinedButton(onClick = { exportZipProject() }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Export ZIP")
                                }
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                items(currentProject.files, key = { it.relativePath }) { pf ->
                                    val isCur = pf.relativePath == selectedRelPath
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isCur) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            saveCurrentFile(silent = true)
                                            openFileInEditor(currentProject, pf.relativePath)
                                        }
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(pf.displayName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                            Text(pf.relativePath, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1, 2 -> { // Java / XML Code Editor with async highlighting & formatter
                        val lang = if (activeFile?.displayName?.endsWith(".xml", true) == true) EditorLanguage.XML else EditorLanguage.JAVA
                        val defaultColor = MaterialTheme.colorScheme.onBackground
                        val highlightTx = rememberAsyncHighlightTransformation(
                            text = editorText,
                            language = lang,
                            semantic = semantic,
                            defaultColor = defaultColor,
                            debounceMs = 110L
                        )
                        val lineCount = remember(editorText) { AsyncSyntaxHighlighter.countLines(editorText) }
                        val gutter = remember(lineCount) { (1..lineCount).joinToString("\n") }

                        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${activeFile?.displayName ?: "No file"}${if (editorDirty) " *" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { showSearchBar = !showSearchBar }) { Icon(Icons.Default.Code, contentDescription = "Toggle Search") }
                                IconButton(onClick = {
                                    undoStack.add(editorText)
                                    editorText = JavaBuilderEngine.formatCode(editorText, isXml = lang == EditorLanguage.XML)
                                    editorDirty = true
                                    viewModel.showToast("Formatted code")
                                }) { Icon(Icons.Default.AutoFixHigh, contentDescription = "Format code") }
                            }
                            if (showSearchBar) {
                                OutlinedTextField(
                                    value = searchInEditor,
                                    onValueChange = { searchInEditor = it },
                                    placeholder = { Text("Search text in active file…") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .background(semantic.codeBackground, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Box(modifier = Modifier.background(semantic.codeGutter).padding(horizontal = 8.dp, vertical = 10.dp)) {
                                    Text(gutter, fontFamily = JetBrainsMonoFamily, fontSize = 11.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                BasicTextField(
                                    value = editorText,
                                    onValueChange = { next ->
                                        if (undoStack.size >= 20) undoStack.removeAt(0)
                                        undoStack.add(editorText)
                                        editorText = next
                                        editorDirty = true
                                    },
                                    textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 11.5.sp, lineHeight = 17.sp, color = defaultColor),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    visualTransformation = highlightTx,
                                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(10.dp).testTag("java_code_editor_field")
                                )
                            }
                        }
                    }

                    3 -> { // Design Preview
                        val xmlSource = remember(selectedRelPath, editorText, currentProject) {
                            if (activeFile?.displayName?.endsWith(".xml", true) == true && activeFile.relativePath.contains("layout")) editorText
                            else currentProject.files.firstOrNull { it.displayName == "activity_main.xml" }?.file?.readText(Charsets.UTF_8).orEmpty()
                        }
                        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { isTabletPreview = !isTabletPreview }) {
                                    Icon(if (isTabletPreview) Icons.Default.Tablet else Icons.Default.PhoneAndroid, contentDescription = "Device size")
                                }
                                IconButton(onClick = { isLandscapePreview = !isLandscapePreview }) {
                                    Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate preview")
                                }
                                IconButton(onClick = { isDarkPreview = !isDarkPreview }) {
                                    Icon(if (isDarkPreview) Icons.Default.LightMode else Icons.Default.DarkMode, contentDescription = "Light/Dark preview")
                                }
                                IconButton(onClick = { zoomScale = (zoomScale - 0.1f).coerceAtLeast(0.6f) }) {
                                    Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out")
                                }
                                IconButton(onClick = { zoomScale = (zoomScale + 0.1f).coerceAtMost(1.5f) }) {
                                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in")
                                }
                                IconButton(onClick = { runBuildValidation(openResult = false) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh preview")
                                }
                            }
                            AndroidXmlLayoutPreview(
                                xmlContent = xmlSource,
                                isTablet = isTabletPreview,
                                isLandscape = isLandscapePreview,
                                isDarkPreview = isDarkPreview,
                                zoomScale = zoomScale
                            )
                        }
                    }

                    4 -> { // Problems & Diagnostics
                        val shown = problems.filter { problemFilter == null || it.severity == problemFilter }
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(selected = problemFilter == null, onClick = { problemFilter = null }, label = { Text("All (${problems.size})") })
                                FilterChip(selected = problemFilter == JavaProblemSeverity.ERROR, onClick = { problemFilter = JavaProblemSeverity.ERROR }, label = { Text("Errors") })
                                FilterChip(selected = problemFilter == JavaProblemSeverity.WARNING, onClick = { problemFilter = JavaProblemSeverity.WARNING }, label = { Text("Warn") })
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { runBuildValidation(openResult = false) }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh diagnostics") }
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                if (shown.isEmpty()) {
                                    item { Text("No diagnostics issues detected in this filter.", style = MaterialTheme.typography.bodySmall) }
                                }
                                items(shown) { issue ->
                                    Card(
                                        shape = RoundedCornerShape(10.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            openFileInEditor(currentProject, issue.file)
                                            viewModel.showToast("Opened ${issue.file} line ${issue.line}")
                                        }
                                    ) {
                                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(
                                                if (issue.severity == JavaProblemSeverity.ERROR) Icons.Default.Error else Icons.Default.Warning,
                                                contentDescription = issue.severity.label,
                                                tint = if (issue.severity == JavaProblemSeverity.ERROR) MaterialTheme.colorScheme.error else semantic.warning
                                            )
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text("${issue.file}:${issue.line}:${issue.column}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold)
                                                Text(issue.message, style = MaterialTheme.typography.bodySmall)
                                                if (issue.suggestion.isNotBlank()) {
                                                    Text("Tip: ${issue.suggestion}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    5 -> { // Build Output
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { runBuildValidation(openResult = false) }, modifier = Modifier.weight(1f)) { Text("Validate") }
                                OutlinedButton(onClick = { exportZipProject() }, modifier = Modifier.weight(1f)) { Text("Export ZIP") }
                            }
                            Surface(color = semantic.codeBackground, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Text(
                                    buildOutputLog,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp)
                                )
                            }
                        }
                    }

                    6 -> { // Logcat
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(logcatStatus, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    scope.launch {
                                        val (l, s) = withContext(Dispatchers.IO) { JavaBuilderEngine.readLogcatSnapshot() }
                                        logcatLines = l; logcatStatus = s
                                    }
                                }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh Logcat") }
                            }
                            HorizontalDivider()
                            Surface(color = semantic.codeBackground, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Text(
                                    if (logcatLines.isEmpty()) "No log entries loaded." else logcatLines.joinToString("\n"),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("My Java App") }
        var pkg by remember { mutableStateOf("com.niamo.samplejava") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Java Android Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("App Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Package Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cfg = JavaBuilderProjectConfig(
                        id = "java_${System.currentTimeMillis()}",
                        appName = name.trim().ifBlank { "My Java App" },
                        packageName = pkg.trim().ifBlank { "com.niamo.samplejava" }
                    )
                    val created = JavaBuilderEngine.createProject(projectsRoot, cfg)
                    projects = JavaBuilderEngine.listProjects(projectsRoot)
                    showCreateDialog = false
                    openProject(created)
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }

    if (showConfigDialog && currentProject != null) {
        JavaProjectConfigDialog(
            initial = currentProject.config,
            onDismiss = { showConfigDialog = false },
            onSave = { updated ->
                val saved = JavaBuilderEngine.updateProjectConfig(currentProject, updated)
                activeProject = saved
                projects = JavaBuilderEngine.listProjects(projectsRoot)
                showConfigDialog = false
                viewModel.showToast("Saved app configuration")
            }
        )
    }

    if (showNewFileDialog && currentProject != null) {
        JavaNewFileDialog(
            packageName = currentProject.config.packageName,
            onDismiss = { showNewFileDialog = false },
            onCreate = { relPath, content ->
                JavaBuilderEngine.addProjectFile(currentProject, relPath, content)
                    .onSuccess { updated ->
                        activeProject = updated
                        showNewFileDialog = false
                        openFileInEditor(updated, relPath)
                        viewModel.showToast("Created $relPath")
                    }
                    .onFailure { viewModel.showToast("Create failed: ${it.message}") }
            }
        )
    }

    if (showBuildResultDialog) {
        JavaBuildResultDialog(
            title = "Build & Validation Result",
            reportText = buildOutputLog,
            outputPath = lastExportPath,
            onDismiss = { showBuildResultDialog = false },
            onOpenFolder = {
                showBuildResultDialog = false
                val dir = lastExportPath?.let { File(it).parent } ?: NManagerStorage.webProjectsDir(context).absolutePath
                viewModel.closeViewer()
                viewModel.navigateTo(viewModel.activePane.value, dir, isSaf = false)
            },
            onCopyPath = { p ->
                clipboard.setText(AnnotatedString(p))
                viewModel.showToast("Copied path")
            },
            onShare = { p ->
                runCatching {
                    val file = File(p)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share Android Studio Project ZIP"))
                }.onFailure { viewModel.showToast("Share failed: ${it.message}") }
            },
            onBuildAgain = {
                showBuildResultDialog = false
                runBuildValidation(openResult = true)
            }
        )
    }
}
