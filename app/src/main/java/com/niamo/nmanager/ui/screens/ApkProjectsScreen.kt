package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.apk.ApkSignatureReport
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.database.ApkProjectEntity
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.ArscTableResult
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApkProjectsScreen(
    viewModel: NManagerViewModel,
    initialProjectId: Long? = null,
    initialTab: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current
    val projects by viewModel.apkProjects.collectAsStateWithLifecycle()

    var selectedProject by remember(initialProjectId) {
        mutableStateOf(projects.firstOrNull { it.id == initialProjectId })
    }
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 6)) }
    var cloneTarget by remember { mutableStateOf<ApkProjectEntity?>(null) }

    LaunchedEffect(initialProjectId, projects) {
        if (initialProjectId != null && selectedProject == null) {
            selectedProject = projects.firstOrNull { it.id == initialProjectId }
        } else if (selectedProject != null) {
            projects.firstOrNull { it.id == selectedProject!!.id }?.let { selectedProject = it }
        }
    }

    val importApkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val importedFile = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "imported.apk"
                val dir = File(context.cacheDir, "project_imports").apply { mkdirs() }
                val out = File(dir, name)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    out.outputStream().use { dst -> inp.copyTo(dst) }
                }
                out
            }
            viewModel.importApkProject(importedFile)
        }
    }

    BackHandler {
        if (selectedProject != null) selectedProject = null else viewModel.closeViewer()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (selectedProject != null) selectedProject = null else viewModel.closeViewer() },
                    modifier = Modifier.testTag("projects_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        selectedProject?.name ?: "APK Project Editor & Workspaces",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    selectedProject?.let {
                        Text(it.packageName, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                    }
                }
                if (selectedProject == null) {
                    IconButton(
                        onClick = { importApkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                        modifier = Modifier.testTag("import_new_apk_project_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Import APK Project")
                    }
                }
            }
        }

        val current = selectedProject
        if (current == null) {
            if (projects.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("No APK Projects Yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Import an authorized APK file to unpack its manifest, DEX bytecode, resources, and files into an isolated workspace with original backup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { importApkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import APK Workspace")
                        }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(projects, key = { it.id }) { proj ->
                        Card(
                            onClick = { selectedProject = proj },
                            modifier = Modifier.fillMaxWidth().testTag("project_card_${proj.id}")
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${proj.name} (v${proj.versionName})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(proj.packageName, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                    Text("${proj.buildStatus} • ${proj.signingStatus}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { cloneTarget = proj }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Clone project")
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        File(proj.workspaceDir).deleteRecursively()
                                        viewModel.db.apkProjectDao().delete(proj)
                                        viewModel.showToast("Deleted project '${proj.name}'")
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete project")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val tabTitles = listOf("Overview", "Manifest", "DEX", "Resources", "Files", "Certificate", "Build")
            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
                tabTitles.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("project_tab_${title.lowercase()}")
                    )
                }
            }

            val workspaceDir = remember(current.workspaceDir) { File(current.workspaceDir) }
            val unpackedDir = remember(current.workspaceDir) { File(workspaceDir, "unpacked") }
            val backupApk = remember(current.backupApkPath, current.originalApkPath) {
                File(current.backupApkPath).takeIf { it.exists() } ?: File(current.originalApkPath)
            }
            val signedOut = remember(current.workspaceDir, current.packageName) {
                File(workspaceDir, "${current.packageName}_signed.apk")
            }

            when (selectedTab) {
                0 -> {
                    // Tab 1: Overview
                    var notes by remember(current.id) { mutableStateOf(current.notes) }
                    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Card {
                                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Project Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("Name: ${current.name}", style = MaterialTheme.typography.bodySmall)
                                    Text("Package: ${current.packageName}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                    Text("Version: ${current.versionName} (${current.versionCode})", style = MaterialTheme.typography.bodySmall)
                                    Text("Build Status: ${current.buildStatus}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    Text("Signing: ${current.signingStatus}", style = MaterialTheme.typography.bodySmall)
                                    Text("Validation: ${current.validationStatus}", style = MaterialTheme.typography.bodySmall)
                                    Text("Original Backup: ${current.backupApkPath}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { cloneTarget = current },
                                    modifier = Modifier.testTag("project_clone_btn")
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Clone Project")
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val outZip = File(viewModel.fileRepo.appWorkspaceDir, "${current.packageName}_project.zip")
                                            viewModel.apkEngine.exportProjectZip(current, outZip)
                                                .onSuccess { viewModel.showToast("Exported ZIP: ${it.name}") }
                                                .onFailure { viewModel.showToast("Export failed: ${it.message}") }
                                        }
                                    },
                                    modifier = Modifier.testTag("project_export_zip_btn")
                                ) {
                                    Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export Project ZIP")
                                }
                                OutlinedButton(onClick = {
                                    viewModel.navigateTo(PaneSide.LEFT, unpackedDir.absolutePath, false)
                                    viewModel.selectTopSection(TopSection.FILES)
                                }) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Browse Workspace")
                                }
                            }
                        }

                        item {
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Project Notes") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val updated = current.copy(notes = notes, updatedAt = System.currentTimeMillis())
                                    viewModel.db.apkProjectDao().update(updated)
                                    selectedProject = updated
                                    viewModel.showToast("Saved project notes")
                                }
                            }) { Text("Save Notes") }
                        }
                    }
                }

                1 -> {
                    // Tab 2: Manifest
                    var manifestPreview by remember(current.id, current.updatedAt) { mutableStateOf("") }
                    LaunchedEffect(current.id, current.updatedAt) {
                        manifestPreview = withContext(Dispatchers.IO) {
                            val dec = File(workspaceDir, "decoded_AndroidManifest.xml")
                            if (dec.exists()) dec.readText()
                            else {
                                val bin = File(unpackedDir, "AndroidManifest.xml")
                                if (bin.exists()) AxmlParser.decodeXml(bin.readBytes()).getOrElse { "Binary AndroidManifest.xml (${bin.length()} bytes)" }
                                else "AndroidManifest.xml not found in workspace"
                            }
                        }
                    }
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.openViewer(ActiveViewer.ManifestEditor(backupApk, projectId = current.id)) },
                            modifier = Modifier.fillMaxWidth().testTag("project_open_manifest_editor_btn")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Binary Manifest Editor & Compiler")
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(semantic.codeBackground)
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        ) {
                            Text(manifestPreview, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                2 -> {
                    // Tab 3: DEX
                    var dexFiles by remember(current.id, current.updatedAt) { mutableStateOf<List<File>>(emptyList()) }
                    LaunchedEffect(current.id, current.updatedAt) {
                        dexFiles = withContext(Dispatchers.IO) {
                            unpackedDir.listFiles()?.filter { it.isFile && it.extension.equals("dex", true) }?.sortedBy { it.name }
                                ?: emptyList()
                        }
                    }
                    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.openViewer(ActiveViewer.DexAnalyzer(backupApk, projectId = current.id)) },
                                    modifier = Modifier.testTag("project_open_dex_editor_btn")
                                ) {
                                    Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open DEX & Smali Editor")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.openViewer(ActiveViewer.EncryptedDexInspector(backupApk)) }
                                ) {
                                    Icon(Icons.Default.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Encrypted DEX Check")
                                }
                            }
                        }
                        items(dexFiles, key = { it.absolutePath }) { dex ->
                            Card(onClick = { viewModel.openViewer(ActiveViewer.DexAnalyzer(dex, projectId = current.id)) }) {
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dex.name, style = MaterialTheme.typography.titleSmall, fontFamily = JetBrainsMonoFamily)
                                        Text(FileManagerRepository.formatSize(dex.length()), style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text("Inspect", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                3 -> {
                    // Tab 4: Resources
                    var arsc by remember(current.id) { mutableStateOf<ArscTableResult?>(null) }
                    var resFileCount by remember(current.id) { mutableIntStateOf(0) }
                    var query by remember { mutableStateOf("") }
                    LaunchedEffect(current.id) {
                        withContext(Dispatchers.IO) {
                            val arscFile = File(unpackedDir, "resources.arsc")
                            arsc = if (arscFile.exists()) ArscParser.parse(arscFile.readBytes()).getOrNull() else null
                            val resDir = File(unpackedDir, "res")
                            resFileCount = if (resDir.exists()) resDir.walkTopDown().count { it.isFile } else 0
                        }
                    }
                    val entries = remember(arsc, query) {
                        val all = arsc?.entries ?: emptyList()
                        if (query.isBlank()) all.take(250)
                        else all.filter {
                            it.entryName.contains(query, true) || it.valueText.contains(query, true) || it.typeName.contains(query, true)
                        }.take(250)
                    }
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "ARSC Entries: ${arsc?.entries?.size ?: 0} • res/ files: $resFileCount",
                            style = MaterialTheme.typography.labelMedium
                        )
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Search resources…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(entries) { e ->
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    Text("${e.typeName}/${e.entryName} (${e.idHex})", style = MaterialTheme.typography.labelMedium, fontFamily = JetBrainsMonoFamily)
                                    Text("[${e.configQualifier}] ${e.valueText}", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            }
                        }
                    }
                }

                4 -> {
                    // Tab 5: Files
                    var allFiles by remember(current.id, current.updatedAt) { mutableStateOf<List<File>>(emptyList()) }
                    var fileFilter by remember { mutableStateOf("") }
                    var xmlDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
                    LaunchedEffect(current.id, current.updatedAt) {
                        allFiles = withContext(Dispatchers.IO) {
                            if (unpackedDir.exists()) unpackedDir.walkTopDown().filter { it.isFile }.sortedBy { it.path }.take(800).toList()
                            else emptyList()
                        }
                    }
                    val filtered = remember(allFiles, fileFilter) {
                        if (fileFilter.isBlank()) allFiles.take(300)
                        else allFiles.filter { it.relativeTo(unpackedDir).path.contains(fileFilter, true) }.take(300)
                    }
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fileFilter,
                            onValueChange = { fileFilter = it },
                            label = { Text("Filter workspace files (${allFiles.size})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(filtered, key = { it.absolutePath }) { f ->
                                val rel = f.relativeTo(unpackedDir).path
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            when {
                                                f.extension.equals("dex", true) -> viewModel.openViewer(ActiveViewer.DexAnalyzer(f, projectId = current.id))
                                                f.extension.equals("xml", true) -> {
                                                    scope.launch {
                                                        val dec = withContext(Dispatchers.IO) {
                                                            AxmlParser.decodeXml(f.readBytes()).getOrElse { f.readText() }
                                                        }
                                                        xmlDialog = rel to dec
                                                    }
                                                }
                                                f.extension.lowercase() in setOf("txt", "json", "properties", "smali", "kt", "java") -> {
                                                    viewModel.openInTextEditor(f)
                                                }
                                                else -> viewModel.openViewer(ActiveViewer.HexEditor(f))
                                            }
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(rel, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, modifier = Modifier.weight(1f))
                                    Text(FileManagerRepository.formatSize(f.length()), style = MaterialTheme.typography.labelSmall)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            }
                        }
                    }
                    xmlDialog?.let { (path, content) ->
                        AlertDialog(
                            onDismissRequest = { xmlDialog = null },
                            title = { Text(path) },
                            text = {
                                Box(modifier = Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                                    Text(content, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                }
                            },
                            confirmButton = { TextButton(onClick = { xmlDialog = null }) { Text("Close") } }
                        )
                    }
                }

                5 -> {
                    // Tab 6: Certificate
                    val targetToInspect = if (signedOut.exists()) signedOut else backupApk
                    var sigReport by remember(targetToInspect.absolutePath, current.updatedAt) { mutableStateOf<ApkSignatureReport?>(null) }
                    LaunchedEffect(targetToInspect.absolutePath, current.updatedAt) {
                        sigReport = withContext(Dispatchers.IO) { ApkSigningEngine.verifyApkDetailed(targetToInspect) }
                    }
                    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Text("Inspecting: ${targetToInspect.name}", style = MaterialTheme.typography.labelMedium, fontFamily = JetBrainsMonoFamily)
                        }
                        sigReport?.let { sig ->
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (sig.isVerified) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer
                                    )
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            if (sig.isVerified) Icons.Default.VerifiedUser else Icons.Default.Error,
                                            contentDescription = null,
                                            tint = if (sig.isVerified) semantic.success else MaterialTheme.colorScheme.error
                                        )
                                        Column {
                                            Text(if (sig.isVerified) "Signature Verified" else "Invalid / Unsigned", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text("v1=${sig.v1Scheme}  v2=${sig.v2Scheme}  v3=${sig.v3Scheme}  v4=${sig.v4Scheme}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                        }
                                    }
                                }
                            }
                            items(sig.certificates) { cert ->
                                Card {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(cert.subject, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                        Text("Issuer: ${cert.issuer}", style = MaterialTheme.typography.labelSmall)
                                        Text("Algorithm: ${cert.algorithm}", style = MaterialTheme.typography.labelSmall)
                                        Text("SHA-256: ${cert.sha256}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                        Text("SHA-1: ${cert.sha1}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = { viewModel.openViewer(ActiveViewer.SignatureViewer(targetToInspect)) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Open Full Certificate Inspector") }
                        }
                    }
                }

                6 -> {
                    // Tab 7: Build
                    var useDevKs by remember { mutableStateOf(true) }
                    var customKsFile by remember { mutableStateOf<File?>(null) }
                    var storePass by remember { mutableStateOf("android") }
                    var alias by remember { mutableStateOf("nmanager_dev") }
                    var keyPass by remember { mutableStateOf("android") }
                    var v1 by remember { mutableStateOf(true) }
                    var v2 by remember { mutableStateOf(true) }
                    var v3 by remember { mutableStateOf(true) }
                    var rebuilding by remember { mutableStateOf(false) }

                    val ksPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                        if (uri == null) return@rememberLauncherForActivityResult
                        scope.launch {
                            val copied = withContext(Dispatchers.IO) {
                                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "keystore.p12"
                                val dir = File(viewModel.fileRepo.appWorkspaceDir, "keystores").apply { mkdirs() }
                                val out = File(dir, name)
                                context.contentResolver.openInputStream(uri)?.use { inp ->
                                    out.outputStream().use { dst -> inp.copyTo(dst) }
                                }
                                out
                            }
                            useDevKs = false
                            customKsFile = copied
                            viewModel.showToast("Selected keystore: ${copied.name}")
                        }
                    }

                    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Card {
                                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Signing Configuration", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = useDevKs,
                                            onClick = {
                                                useDevKs = true
                                                customKsFile = null
                                                storePass = "android"
                                                alias = "nmanager_dev"
                                                keyPass = "android"
                                            },
                                            label = { Text("Dev Keystore") }
                                        )
                                        OutlinedButton(onClick = { ksPicker.launch(arrayOf("*/*")) }) {
                                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(customKsFile?.name ?: "Choose .p12/.jks")
                                        }
                                    }
                                    OutlinedTextField(
                                        value = alias,
                                        onValueChange = { alias = it },
                                        label = { Text("Key Alias") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = storePass,
                                            onValueChange = { storePass = it },
                                            label = { Text("Store Password") },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = keyPass,
                                            onValueChange = { keyPass = it },
                                            label = { Text("Key Password") },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = v1, onCheckedChange = { v1 = it })
                                            Text("v1", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = v2, onCheckedChange = { v2 = it })
                                            Text("v2", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = v3, onCheckedChange = { v3 = it })
                                            Text("v3", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = {
                                    rebuilding = true
                                    scope.launch {
                                        viewModel.apkEngine.rebuildAndSignProject(
                                            project = current,
                                            keystoreFile = if (useDevKs) null else customKsFile,
                                            keystorePassword = storePass,
                                            keyAlias = alias,
                                            keyPassword = keyPass,
                                            v1Enabled = v1,
                                            v2Enabled = v2,
                                            v3Enabled = v3
                                        ).onSuccess { updated ->
                                            selectedProject = updated
                                            viewModel.showToast("Rebuilt & signed APK successfully")
                                        }.onFailure { viewModel.showToast("Rebuild failed: ${it.message}") }
                                        rebuilding = false
                                    }
                                },
                                enabled = !rebuilding,
                                modifier = Modifier.fillMaxWidth().testTag("rebuild_sign_apk_btn")
                            ) {
                                if (rebuilding) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Rebuilding & Signing…")
                                } else {
                                    Icon(Icons.Default.Build, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Rebuild & Sign APK")
                                }
                            }
                        }

                        if (signedOut.exists()) {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(viewModel.apkEngine.buildInstallApkIntent(signedOut))
                                            }.onFailure { viewModel.showToast("Install launch failed: ${it.message}") }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Install Signed APK")
                                    }
                                    OutlinedButton(onClick = {
                                        val entry = viewModel.fileRepo.fileToEntry(signedOut)
                                        runCatching {
                                            context.startActivity(Intent.createChooser(viewModel.fileRepo.buildShareIntent(entry), "Share Signed APK"))
                                        }
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = "Share signed APK")
                                    }
                                }
                            }
                        }

                        item {
                            HorizontalDivider()
                            Text("Build & Validation Logs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    current.lastLog,
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    cloneTarget?.let { src ->
        var cloneName by remember(src.id) { mutableStateOf("${src.name} Copy") }
        AlertDialog(
            onDismissRequest = { cloneTarget = null },
            title = { Text("Clone APK Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Duplicates the workspace, manifest, and resources into a new isolated project while keeping the original backup.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = cloneName,
                        onValueChange = { cloneName = it },
                        label = { Text("New Project Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        viewModel.apkEngine.cloneProjectWorkspace(src, cloneName)
                            .onSuccess { cloned ->
                                cloneTarget = null
                                selectedProject = cloned
                                viewModel.showToast("Cloned project: ${cloned.name}")
                            }
                            .onFailure { viewModel.showToast("Clone failed: ${it.message}") }
                    }
                }) { Text("Clone") }
            },
            dismissButton = {
                TextButton(onClick = { cloneTarget = null }) { Text("Cancel") }
            }
        )
    }
}
