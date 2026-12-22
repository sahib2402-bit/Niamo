package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.builder.JavaBuilderEngine
import com.niamo.nmanager.builder.JavaBuilderProject
import com.niamo.nmanager.builder.JavaBuilderProjectConfig
import com.niamo.nmanager.builder.JavaValidationIssue
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JavaBuilderProjectScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val projectsRoot = remember { JavaBuilderEngine.projectsRoot(context) }

    var projects by remember { mutableStateOf(JavaBuilderEngine.listProjects(projectsRoot)) }
    var activeProject by remember { mutableStateOf<JavaBuilderProject?>(null) }
    var selectedFileIdx by remember { mutableStateOf(0) }
    var editorText by remember { mutableStateOf("") }
    val undoStack = remember { mutableStateListOf<String>() }
    var viewMode by remember { mutableStateOf(0) } // 0=Code, 1=Design, 2=Split
    var isTabletPreview by remember { mutableStateOf(false) }
    var isLandscapePreview by remember { mutableStateOf(false) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showBuildReportDialog by remember { mutableStateOf(false) }
    var buildReportText by remember { mutableStateOf("") }
    var validationIssues by remember { mutableStateOf<List<JavaValidationIssue>>(emptyList()) }

    BackHandler {
        if (activeProject != null) activeProject = null
        else viewModel.closeViewer()
    }

    fun openProject(proj: JavaBuilderProject) {
        activeProject = proj
        selectedFileIdx = proj.files.indexOfFirst { it.displayName == "MainActivity.java" }.coerceAtLeast(0)
        editorText = proj.files.getOrNull(selectedFileIdx)?.file?.readText(Charsets.UTF_8).orEmpty()
        undoStack.clear()
    }

    fun saveCurrentFile() {
        val proj = activeProject ?: return
        val pf = proj.files.getOrNull(selectedFileIdx) ?: return
        runCatching { pf.file.writeText(editorText, Charsets.UTF_8) }
            .onSuccess { viewModel.showToast("Saved ${pf.displayName}") }
            .onFailure { viewModel.showToast("Save failed: ${it.message}") }
    }

    val currentProject = activeProject
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activeProject != null) activeProject = null else viewModel.closeViewer()
                        },
                        modifier = Modifier.testTag("java_builder_back_btn")
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = {
                    Column {
                        Text(currentProject?.config?.appName ?: "Java Android Builder", fontWeight = FontWeight.SemiBold)
                        Text(
                            currentProject?.config?.packageName ?: "Native Java + XML + Gradle Studio",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (currentProject != null) {
                        IconButton(onClick = {
                            if (undoStack.isNotEmpty()) {
                                editorText = undoStack.removeAt(undoStack.lastIndex)
                            }
                        }) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }
                        IconButton(onClick = { saveCurrentFile() }, modifier = Modifier.testTag("java_builder_save_btn")) {
                            Icon(Icons.Default.Save, contentDescription = "Save file")
                        }
                        IconButton(onClick = {
                            saveCurrentFile()
                            scope.launch {
                                val (issues, tc) = withContext(Dispatchers.IO) {
                                    JavaBuilderEngine.validateProject(currentProject) to JavaBuilderEngine.inspectOnDeviceToolchain()
                                }
                                validationIssues = issues
                                buildReportText = buildString {
                                    appendLine("Project: ${currentProject.config.appName} (${currentProject.config.packageName})")
                                    appendLine("Validation: ${issues.count { it.isError }} error(s), ${issues.count { !it.isError }} warning(s)")
                                    issues.forEach { appendLine("  • ${it.file}:${it.line} — ${it.message}") }
                                    appendLine()
                                    appendLine("Compiler Status:")
                                    appendLine(tc.summary)
                                }
                                showBuildReportDialog = true
                            }
                        }, modifier = Modifier.testTag("java_builder_validate_btn")) {
                            Icon(Icons.Default.Build, contentDescription = "Validate & Build Status")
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
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Native Java Android IDE", fontWeight = FontWeight.Bold)
                        Text(
                            "Create and edit real Android projects (AndroidManifest.xml, MainActivity.java, activity_main.xml, Gradle scripts) with live XML layout preview and ZIP export for Android Studio/GitHub Actions.",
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
                                    Text("${proj.config.packageName} • v${proj.config.versionName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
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
            val activeFile = currentProject.files.getOrNull(selectedFileIdx)
            val isXmlLayout = activeFile?.displayName == "activity_main.xml"

            Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 10.dp)) {
                // File Tabs
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    currentProject.files.forEachIndexed { idx, pf ->
                        FilterChip(
                            selected = idx == selectedFileIdx,
                            onClick = {
                                saveCurrentFile()
                                selectedFileIdx = idx
                                editorText = pf.file.readText(Charsets.UTF_8)
                                undoStack.clear()
                            },
                            label = { Text(pf.displayName, fontSize = 11.5.sp) }
                        )
                    }
                }

                // Mode Switcher for XML Layout + Export ZIP
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isXmlLayout) {
                        FilterChip(selected = viewMode == 0, onClick = { viewMode = 0 }, label = { Text("Code") })
                        FilterChip(selected = viewMode == 1, onClick = { viewMode = 1 }, label = { Text("Design") })
                        FilterChip(selected = viewMode == 2, onClick = { viewMode = 2 }, label = { Text("Split") })
                        IconButton(onClick = { isTabletPreview = !isTabletPreview }) {
                            Icon(if (isTabletPreview) Icons.Default.Tablet else Icons.Default.PhoneAndroid, contentDescription = "Toggle Phone/Tablet")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = {
                            saveCurrentFile()
                            scope.launch {
                                val outZip = File(NManagerStorage.exportsDir(context), "${currentProject.config.packageName}_java_project.zip")
                                val res = withContext(Dispatchers.IO) { JavaBuilderEngine.exportProjectZip(currentProject, outZip) }
                                res.onSuccess { viewModel.showToast("Exported ZIP: ${it.name}") }
                                    .onFailure { viewModel.showToast("Export failed: ${it.message}") }
                            }
                        },
                        modifier = Modifier.testTag("java_builder_export_zip_btn")
                    ) {
                        Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ZIP")
                    }
                }

                Spacer(Modifier.height(6.dp))
                val layoutXml = remember(editorText, activeFile, viewMode) {
                    if (isXmlLayout) editorText
                    else currentProject.files.firstOrNull { it.displayName == "activity_main.xml" }?.file?.readText(Charsets.UTF_8).orEmpty()
                }

                when {
                    isXmlLayout && viewMode == 1 -> {
                        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !isLandscapePreview, onClick = { isLandscapePreview = false }, label = { Text("Portrait") })
                                FilterChip(selected = isLandscapePreview, onClick = { isLandscapePreview = true }, label = { Text("Landscape") })
                            }
                            Spacer(Modifier.height(8.dp))
                            AndroidXmlLayoutPreview(layoutXml, isTabletPreview, isLandscapePreview)
                        }
                    }
                    isXmlLayout && viewMode == 2 -> {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AndroidXmlLayoutPreview(layoutXml, isTabletPreview, isLandscapePreview, modifier = Modifier.weight(1f))
                            OutlinedTextField(
                                value = editorText,
                                onValueChange = {
                                    if (undoStack.size > 40) undoStack.removeAt(0)
                                    undoStack.add(editorText)
                                    editorText = it
                                },
                                textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 11.5.sp),
                                modifier = Modifier.fillMaxWidth().weight(1f)
                            )
                        }
                    }
                    else -> {
                        OutlinedTextField(
                            value = editorText,
                            onValueChange = {
                                if (undoStack.size > 40) undoStack.removeAt(0)
                                undoStack.add(editorText)
                                editorText = it
                            },
                            textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp),
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 8.dp).testTag("java_builder_editor")
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var appName by remember { mutableStateOf("My Java App") }
        var pkgName by remember { mutableStateOf("com.example.myjavaapp") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Java Android Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = appName, onValueChange = { appName = it }, label = { Text("App Name") }, singleLine = true)
                    OutlinedTextField(value = pkgName, onValueChange = { pkgName = it }, label = { Text("Package Name") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cfg = JavaBuilderProjectConfig(
                        id = "${pkgName}_${System.currentTimeMillis()}",
                        appName = appName.trim().ifBlank { "My Java App" },
                        packageName = pkgName.trim().ifBlank { "com.example.myjavaapp" }
                    )
                    val proj = JavaBuilderEngine.createProject(projectsRoot, cfg)
                    projects = JavaBuilderEngine.listProjects(projectsRoot)
                    showCreateDialog = false
                    openProject(proj)
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }

    if (showBuildReportDialog) {
        AlertDialog(
            onDismissRequest = { showBuildReportDialog = false },
            title = { Text("Project Validation & Toolchain") },
            text = {
                Text(buildReportText, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
            },
            confirmButton = { TextButton(onClick = { showBuildReportDialog = false }) { Text("Close") } }
        )
    }
}
