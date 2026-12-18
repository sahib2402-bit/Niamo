package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.editor.EditorLanguage
import com.niamo.nmanager.editor.SyntaxHighlighter
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.resources.EditableComponent
import com.niamo.nmanager.resources.EditableManifestModel
import com.niamo.nmanager.resources.EditableMetaData
import com.niamo.nmanager.resources.ManifestDomHelper
import com.niamo.nmanager.resources.ManifestParsedInfo
import com.niamo.nmanager.resources.XmlValidationResult
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManifestEditorScreen(
    apkFile: File,
    projectId: Long?,
    viewModel: NManagerViewModel
) {
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current
    val projects by viewModel.apkProjects.collectAsStateWithLifecycle()

    var activeProject by remember(projectId, projects) {
        mutableStateOf(
            if (projectId != null) projects.firstOrNull { it.id == projectId }
            else projects.firstOrNull { it.originalApkPath == apkFile.absolutePath }
        )
    }

    var parsed by remember { mutableStateOf<ManifestParsedInfo?>(null) }
    var domModel by remember { mutableStateOf<EditableManifestModel?>(null) }
    var arscRefToId by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var xmlText by remember { mutableStateOf("") }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    var isDirty by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var validationResult by remember { mutableStateOf<XmlValidationResult?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var rebuilding by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }

    fun pushXmlEdit(nextXml: String) {
        if (nextXml == xmlText) return
        undoStack.add(xmlText)
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
        xmlText = nextXml
        isDirty = true
        domModel = ManifestDomHelper.parseDomModel(nextXml).getOrNull() ?: domModel
        runCatching { AxmlParser.parseManifestFromXml(nextXml) }.getOrNull()?.let { parsed = it }
    }

    fun applyDomTransform(transform: (String) -> Result<String>) {
        transform(xmlText)
            .onSuccess { updated ->
                pushXmlEdit(updated)
                validationResult = AxmlEncoder.validateXml(updated)
            }
            .onFailure { err ->
                validationResult = XmlValidationResult(false, err.message ?: "Manifest update failed")
                viewModel.showToast(err.message ?: "Manifest update failed")
            }
    }

    suspend fun ensureWritableProject(): com.niamo.nmanager.database.ApkProjectEntity? {
        activeProject?.let { return it }
        return viewModel.apkEngine.importAuthorizedProject(apkFile).fold(
            onSuccess = { proj ->
                activeProject = proj
                proj
            },
            onFailure = { err ->
                viewModel.showToast("Workspace setup failed: ${err.message}")
                null
            }
        )
    }

    LaunchedEffect(apkFile.absolutePath, activeProject?.id) {
        loading = true
        val proj = activeProject
        if (proj != null) {
            val binaryManifest = File(proj.workspaceDir, "unpacked/AndroidManifest.xml")
            val targetApk = if (File(proj.backupApkPath).exists()) File(proj.backupApkPath) else apkFile
            viewModel.apkEngine.inspectApk(targetApk).onSuccess { rep ->
                arscRefToId = rep.arscTable?.entries?.associate { "${it.typeName}/${it.entryName}" to it.id } ?: emptyMap()
                val decodedFromBinary = withContext(Dispatchers.IO) {
                    if (binaryManifest.exists()) {
                        AxmlParser.parseManifest(binaryManifest.readBytes(), rep.arscTable?.idToRefMap ?: emptyMap()).getOrNull()
                    } else null
                }
                val resolved = decodedFromBinary ?: rep.manifest
                parsed = resolved
                val decodedFile = File(proj.workspaceDir, "decoded_AndroidManifest.xml")
                val loadedXml = if (decodedFile.exists()) decodedFile.readText() else resolved.xmlText
                xmlText = loadedXml
                domModel = ManifestDomHelper.parseDomModel(loadedXml).getOrNull()
            }.onFailure {
                viewModel.showToast("Failed to inspect manifest: ${it.message}")
            }
        } else {
            viewModel.apkEngine.inspectApk(apkFile).onSuccess { rep ->
                parsed = rep.manifest
                arscRefToId = rep.arscTable?.entries?.associate { "${it.typeName}/${it.entryName}" to it.id } ?: emptyMap()
                xmlText = rep.manifest.xmlText
                domModel = ManifestDomHelper.parseDomModel(rep.manifest.xmlText).getOrNull()
            }.onFailure {
                viewModel.showToast("Failed to parse manifest: ${it.message}")
            }
        }
        loading = false
    }

    BackHandler {
        if (isDirty) showUnsavedDialog = true else viewModel.closeViewer()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (isDirty) showUnsavedDialog = true else viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isDirty) "AndroidManifest.xml *" else "AndroidManifest.xml",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        activeProject?.let { "Workspace: ${it.name}" } ?: "Editable (auto-creates backup workspace on Save)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
                IconButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            redoStack.add(xmlText)
                            xmlText = prev
                            isDirty = true
                            domModel = ManifestDomHelper.parseDomModel(prev).getOrNull()
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                }
                IconButton(
                    enabled = redoStack.isNotEmpty(),
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            val next = redoStack.removeAt(redoStack.lastIndex)
                            undoStack.add(xmlText)
                            xmlText = next
                            isDirty = true
                            domModel = ManifestDomHelper.parseDomModel(next).getOrNull()
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                }
                IconButton(onClick = { showFindReplace = !showFindReplace }) {
                    Icon(Icons.Default.FindReplace, contentDescription = "Find and Replace")
                }
                IconButton(
                    onClick = { validationResult = AxmlEncoder.validateXml(xmlText) },
                    modifier = Modifier.testTag("validate_manifest_btn")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "Validate XML")
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            val proj = ensureWritableProject() ?: return@launch
                            viewModel.apkEngine.saveAndCompileManifest(proj, xmlText, arscRefToId)
                                .onSuccess { updated ->
                                    activeProject = updated.first
                                    parsed = updated.second
                                    isDirty = false
                                    validationResult = XmlValidationResult(true, "Compiled binary AndroidManifest.xml cleanly")
                                    viewModel.showToast("Manifest compiled into workspace")
                                }
                                .onFailure { err ->
                                    validationResult = XmlValidationResult(false, err.message ?: "Compile failed")
                                    viewModel.showToast("Compile failed: ${err.message}")
                                }
                        }
                    },
                    modifier = Modifier.testTag("save_compile_manifest_btn")
                ) {
                    Icon(Icons.Default.Save, contentDescription = "Save and compile binary manifest")
                }
            }
        }

        validationResult?.let { vr ->
            Surface(
                color = if (vr.isValid) semantic.success.copy(alpha = 0.16f) else MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        if (vr.isValid) Icons.Default.CheckCircle else Icons.Default.Error,
                        contentDescription = null,
                        tint = if (vr.isValid) semantic.success else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        if (vr.line != null) "Line ${vr.line}: ${vr.message}" else vr.message,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (showFindReplace) {
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = findQuery, onValueChange = { findQuery = it }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = replaceQuery, onValueChange = { replaceQuery = it }, label = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = findQuery.isNotEmpty(),
                        onClick = {
                            if (xmlText.contains(findQuery)) {
                                pushXmlEdit(xmlText.replaceFirst(findQuery, replaceQuery))
                            } else viewModel.showToast("No match found")
                        }
                    ) { Text("Replace Next") }
                    Button(
                        enabled = findQuery.isNotEmpty(),
                        onClick = {
                            val count = Regex(Regex.escape(findQuery)).findAll(xmlText).count()
                            if (count > 0) {
                                pushXmlEdit(xmlText.replace(findQuery, replaceQuery))
                                viewModel.showToast("Replaced $count match(es)")
                            } else viewModel.showToast("No match found")
                        }
                    ) { Text("Replace All") }
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        val tabs = listOf("XML Source", "App & SDK", "Permissions", "Components", "Meta-Data")
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
            tabs.forEachIndexed { i, title ->
                Tab(
                    selected = selectedTab == i,
                    onClick = { selectedTab = i },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("manifest_tab_$i")
                )
            }
        }

        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedTab) {
                0 -> {
                    val defaultColor = MaterialTheme.colorScheme.onBackground
                    val highlightTransformation = remember(semantic, defaultColor) {
                        VisualTransformation { text ->
                            val builder = AnnotatedString.Builder()
                            val lines = text.text.lines()
                            lines.forEachIndexed { idx, line ->
                                builder.append(SyntaxHighlighter.highlightLine(line, EditorLanguage.XML, semantic, defaultColor))
                                if (idx < lines.lastIndex) builder.append('\n')
                            }
                            TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(semantic.codeBackground)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        BasicTextField(
                            value = xmlText,
                            onValueChange = { pushXmlEdit(it) },
                            textStyle = TextStyle(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                color = defaultColor
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = highlightTransformation,
                            modifier = Modifier.fillMaxWidth().testTag("manifest_xml_editor")
                        )
                    }
                }

                1 -> {
                    val model = domModel
                    if (model == null) {
                        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text("Fix XML syntax errors in XML Source tab to use the visual editor.")
                        }
                    } else {
                        var pkg by remember(xmlText) { mutableStateOf(model.packageName) }
                        var vCode by remember(xmlText) { mutableStateOf(model.versionCode) }
                        var vName by remember(xmlText) { mutableStateOf(model.versionName) }
                        var minSdk by remember(xmlText) { mutableStateOf(model.minSdk) }
                        var targetSdk by remember(xmlText) { mutableStateOf(model.targetSdk) }

                        var appLabel by remember(xmlText) { mutableStateOf(model.appLabel) }
                        var appClass by remember(xmlText) { mutableStateOf(model.appClassName) }
                        var allowBackup by remember(xmlText) { mutableStateOf(model.allowBackup) }
                        var debuggable by remember(xmlText) { mutableStateOf(model.debuggable) }
                        var cleartext by remember(xmlText) { mutableStateOf(model.usesCleartextTraffic) }
                        var supportsRtl by remember(xmlText) { mutableStateOf(model.supportsRtl) }
                        var extractLibs by remember(xmlText) { mutableStateOf(model.extractNativeLibs) }

                        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                Card {
                                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Package & SDK Configuration", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Package Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = vCode, onValueChange = { vCode = it }, label = { Text("versionCode") }, singleLine = true, modifier = Modifier.weight(1f))
                                            OutlinedTextField(value = vName, onValueChange = { vName = it }, label = { Text("versionName") }, singleLine = true, modifier = Modifier.weight(1f))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = minSdk, onValueChange = { minSdk = it }, label = { Text("minSdkVersion") }, singleLine = true, modifier = Modifier.weight(1f))
                                            OutlinedTextField(value = targetSdk, onValueChange = { targetSdk = it }, label = { Text("targetSdkVersion") }, singleLine = true, modifier = Modifier.weight(1f))
                                        }
                                        Button(
                                            onClick = {
                                                applyDomTransform { ManifestDomHelper.updatePackageAndSdk(it, pkg, vCode, vName, minSdk, targetSdk) }
                                            },
                                            modifier = Modifier.testTag("manifest_apply_pkg_btn")
                                        ) { Text("Apply Package & SDK Changes") }
                                    }
                                }
                            }

                            item {
                                Card {
                                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("<application> Attributes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        OutlinedTextField(value = appLabel, onValueChange = { appLabel = it }, label = { Text("android:label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        OutlinedTextField(value = appClass, onValueChange = { appClass = it }, label = { Text("android:name (Application class)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = allowBackup, onValueChange = { allowBackup = it }, label = { Text("allowBackup (true/false)") }, singleLine = true, modifier = Modifier.weight(1f))
                                            OutlinedTextField(value = debuggable, onValueChange = { debuggable = it }, label = { Text("debuggable (true/false)") }, singleLine = true, modifier = Modifier.weight(1f))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = cleartext, onValueChange = { cleartext = it }, label = { Text("usesCleartextTraffic") }, singleLine = true, modifier = Modifier.weight(1f))
                                            OutlinedTextField(value = supportsRtl, onValueChange = { supportsRtl = it }, label = { Text("supportsRtl") }, singleLine = true, modifier = Modifier.weight(1f))
                                        }
                                        OutlinedTextField(value = extractLibs, onValueChange = { extractLibs = it }, label = { Text("extractNativeLibs") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        Button(
                                            onClick = {
                                                applyDomTransform {
                                                    ManifestDomHelper.updateApplicationAttributes(
                                                        it, appLabel, appClass, allowBackup, debuggable, cleartext, supportsRtl, extractLibs
                                                    )
                                                }
                                            },
                                            modifier = Modifier.testTag("manifest_apply_app_btn")
                                        ) { Text("Apply Application Changes") }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val perms = domModel?.permissions ?: parsed?.permissions.orEmpty()
                    var showAddPerm by remember { mutableStateOf(false) }
                    var editingPerm by remember { mutableStateOf<String?>(null) }

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Declared Permissions (${perms.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Button(onClick = { showAddPerm = true }, modifier = Modifier.testTag("manifest_add_perm_btn")) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                        LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(perms) { perm ->
                                Card {
                                    Row(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(perm, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        IconButton(onClick = { editingPerm = perm }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit $perm")
                                        }
                                        IconButton(onClick = { applyDomTransform { ManifestDomHelper.removePermission(it, perm) } }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove $perm", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (showAddPerm) {
                        var newPerm by remember { mutableStateOf("android.permission.") }
                        val presets = listOf(
                            "android.permission.INTERNET",
                            "android.permission.VIBRATE",
                            "android.permission.CAMERA",
                            "android.permission.POST_NOTIFICATIONS",
                            "android.permission.ACCESS_NETWORK_STATE",
                            "android.permission.WAKE_LOCK"
                        )
                        AlertDialog(
                            onDismissRequest = { showAddPerm = false },
                            title = { Text("Add Permission") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = newPerm, onValueChange = { newPerm = it }, label = { Text("Permission Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        presets.forEach { preset ->
                                            FilterChip(
                                                selected = newPerm == preset,
                                                onClick = { newPerm = preset },
                                                label = { Text(preset.substringAfterLast('.')) }
                                            )
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                Button(onClick = {
                                    applyDomTransform { ManifestDomHelper.addPermission(it, newPerm) }
                                    showAddPerm = false
                                }) { Text("Add") }
                            },
                            dismissButton = { TextButton(onClick = { showAddPerm = false }) { Text("Cancel") } }
                        )
                    }

                    editingPerm?.let { oldP ->
                        var edited by remember(oldP) { mutableStateOf(oldP) }
                        AlertDialog(
                            onDismissRequest = { editingPerm = null },
                            title = { Text("Edit Permission") },
                            text = {
                                OutlinedTextField(value = edited, onValueChange = { edited = it }, label = { Text("Permission Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            },
                            confirmButton = {
                                Button(onClick = {
                                    applyDomTransform { ManifestDomHelper.updatePermission(it, oldP, edited) }
                                    editingPerm = null
                                }) { Text("Update") }
                            },
                            dismissButton = { TextButton(onClick = { editingPerm = null }) { Text("Cancel") } }
                        )
                    }
                }

                3 -> {
                    val comps = domModel?.components.orEmpty()
                    var compFilter by remember { mutableStateOf("all") }
                    var showCompDialog by remember { mutableStateOf<Pair<String, EditableComponent?>?>(null) }

                    val filtered = remember(comps, compFilter) {
                        if (compFilter == "all") comps else comps.filter { it.tagType == compFilter }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("all" to "All", "activity" to "Activity", "service" to "Service", "receiver" to "Receiver", "provider" to "Provider").forEach { (k, lbl) ->
                                    FilterChip(selected = compFilter == k, onClick = { compFilter = k }, label = { Text(lbl) })
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Button(onClick = {
                                val defaultTag = if (compFilter == "all") "activity" else compFilter
                                showCompDialog = defaultTag to null
                            }) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filtered) { comp ->
                                Card {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("<${comp.tagType}> ${comp.name}", style = MaterialTheme.typography.titleSmall, fontFamily = JetBrainsMonoFamily)
                                                Text(
                                                    "exported=${comp.exported.ifBlank { "default" }} • enabled=${comp.enabled.ifBlank { "true" }}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(onClick = { showCompDialog = comp.tagType to comp }) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit component")
                                            }
                                            IconButton(onClick = {
                                                applyDomTransform { ManifestDomHelper.removeComponent(it, comp.tagType, comp.index) }
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete component", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        if (comp.intentActions.isNotEmpty() || comp.intentCategories.isNotEmpty()) {
                                            Text(
                                                "Intent-Filter: actions=${comp.intentActions.joinToString()} categories=${comp.intentCategories.joinToString()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    showCompDialog?.let { (initialTag, existing) ->
                        var tagType by remember { mutableStateOf(existing?.tagType ?: initialTag) }
                        var name by remember { mutableStateOf(existing?.name.orEmpty()) }
                        var exported by remember { mutableStateOf(existing?.exported.orEmpty()) }
                        var enabled by remember { mutableStateOf(existing?.enabled.orEmpty()) }
                        var permission by remember { mutableStateOf(existing?.permission.orEmpty()) }
                        var authorities by remember { mutableStateOf(existing?.authorities.orEmpty()) }
                        var addAction by remember { mutableStateOf("") }
                        var addCategory by remember { mutableStateOf("") }

                        AlertDialog(
                            onDismissRequest = { showCompDialog = null },
                            title = { Text(if (existing == null) "Add Manifest Component" else "Edit <$tagType>") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    if (existing == null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                            listOf("activity", "service", "receiver", "provider").forEach { t ->
                                                FilterChip(selected = tagType == t, onClick = { tagType = t }, label = { Text(t) })
                                            }
                                        }
                                    }
                                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("android:name") }, singleLine = true)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(value = exported, onValueChange = { exported = it }, label = { Text("exported") }, singleLine = true, modifier = Modifier.weight(1f))
                                        OutlinedTextField(value = enabled, onValueChange = { enabled = it }, label = { Text("enabled") }, singleLine = true, modifier = Modifier.weight(1f))
                                    }
                                    OutlinedTextField(value = permission, onValueChange = { permission = it }, label = { Text("android:permission (optional)") }, singleLine = true)
                                    if (tagType == "provider") {
                                        OutlinedTextField(value = authorities, onValueChange = { authorities = it }, label = { Text("android:authorities") }, singleLine = true)
                                    }
                                    OutlinedTextField(value = addAction, onValueChange = { addAction = it }, label = { Text("Add intent-filter action (optional)") }, singleLine = true)
                                    OutlinedTextField(value = addCategory, onValueChange = { addCategory = it }, label = { Text("intent-filter category (optional)") }, singleLine = true)
                                }
                            },
                            confirmButton = {
                                Button(onClick = {
                                    applyDomTransform {
                                        ManifestDomHelper.addOrUpdateComponent(
                                            xmlText = it,
                                            tagType = tagType,
                                            editIndex = existing?.index,
                                            name = name,
                                            exported = exported,
                                            enabled = enabled,
                                            permission = permission,
                                            authorities = authorities,
                                            intentAction = addAction.takeIf { a -> a.isNotBlank() },
                                            intentCategory = addCategory.takeIf { c -> c.isNotBlank() }
                                        )
                                    }
                                    showCompDialog = null
                                }) { Text(if (existing == null) "Add" else "Save") }
                            },
                            dismissButton = { TextButton(onClick = { showCompDialog = null }) { Text("Cancel") } }
                        )
                    }
                }

                4 -> {
                    val metas = domModel?.metaDataList.orEmpty()
                    var metaDialog by remember { mutableStateOf<Pair<Boolean, EditableMetaData?>>(false to null) }

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("<meta-data> Entries (${metas.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Button(onClick = { metaDialog = true to null }) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(metas) { _, md ->
                                Card {
                                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(md.name, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.titleSmall)
                                            if (md.value.isNotBlank()) Text("value = ${md.value}", style = MaterialTheme.typography.bodySmall)
                                            if (md.resource.isNotBlank()) Text("resource = ${md.resource}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        IconButton(onClick = { metaDialog = true to md }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit meta-data")
                                        }
                                        IconButton(onClick = { applyDomTransform { ManifestDomHelper.removeMetaData(it, md.index) } }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete meta-data", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (metaDialog.first) {
                        val existing = metaDialog.second
                        var mName by remember { mutableStateOf(existing?.name.orEmpty()) }
                        var mVal by remember { mutableStateOf(existing?.value.orEmpty()) }
                        var mRes by remember { mutableStateOf(existing?.resource.orEmpty()) }
                        AlertDialog(
                            onDismissRequest = { metaDialog = false to null },
                            title = { Text(if (existing == null) "Add <meta-data>" else "Edit <meta-data>") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = mName, onValueChange = { mName = it }, label = { Text("android:name") }, singleLine = true)
                                    OutlinedTextField(value = mVal, onValueChange = { mVal = it }, label = { Text("android:value") }, singleLine = true)
                                    OutlinedTextField(value = mRes, onValueChange = { mRes = it }, label = { Text("android:resource (optional)") }, singleLine = true)
                                }
                            },
                            confirmButton = {
                                Button(onClick = {
                                    applyDomTransform {
                                        ManifestDomHelper.addOrUpdateMetaData(it, existing?.index, mName, mVal, mRes)
                                    }
                                    metaDialog = false to null
                                }) { Text("Apply") }
                            },
                            dismissButton = { TextButton(onClick = { metaDialog = false to null }) { Text("Cancel") } }
                        )
                    }
                }
            }
        }

        // Persistent Bottom Action Bar for Binary Compilation & APK Rebuild
        Surface(tonalElevation = 3.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val proj = ensureWritableProject() ?: return@launch
                            viewModel.apkEngine.saveAndCompileManifest(proj, xmlText, arscRefToId)
                                .onSuccess { (updatedProj, parsedInfo) ->
                                    activeProject = updatedProj
                                    parsed = parsedInfo
                                    isDirty = false
                                    validationResult = XmlValidationResult(true, "Saved & compiled binary AndroidManifest.xml")
                                    viewModel.showToast("Manifest saved & compiled")
                                }
                                .onFailure {
                                    validationResult = XmlValidationResult(false, it.message ?: "Compile error")
                                }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Save & Compile") }

                Button(
                    enabled = !rebuilding,
                    onClick = {
                        rebuilding = true
                        scope.launch {
                            val proj = ensureWritableProject()
                            if (proj == null) {
                                rebuilding = false
                                return@launch
                            }
                            val saveRes = if (isDirty || !File(proj.workspaceDir, "decoded_AndroidManifest.xml").exists()) {
                                viewModel.apkEngine.saveAndCompileManifest(proj, xmlText, arscRefToId).map { it.first }
                            } else Result.success(proj)

                            saveRes.fold(
                                onSuccess = { readyProj ->
                                    isDirty = false
                                    viewModel.apkEngine.rebuildAndSignProject(readyProj)
                                        .onSuccess { built ->
                                            activeProject = built
                                            viewModel.showToast("Rebuilt & signed APK: ${built.buildStatus}")
                                            viewModel.openViewer(ActiveViewer.ApkProjects(built.id, initialTab = 6))
                                        }
                                        .onFailure { viewModel.showToast("Rebuild failed: ${it.message}") }
                                },
                                onFailure = { err ->
                                    validationResult = XmlValidationResult(false, err.message ?: "Compile error")
                                }
                            )
                            rebuilding = false
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("manifest_rebuild_apk_btn")
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (rebuilding) "Building…" else "Rebuild & Sign APK")
                }
            }
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text("Unsaved Manifest Changes") },
            text = { Text("Save and compile changes to AndroidManifest.xml before leaving?") },
            confirmButton = {
                Button(onClick = {
                    showUnsavedDialog = false
                    scope.launch {
                        val proj = ensureWritableProject() ?: return@launch
                        viewModel.apkEngine.saveAndCompileManifest(proj, xmlText, arscRefToId)
                            .onSuccess {
                                isDirty = false
                                viewModel.closeViewer()
                            }
                            .onFailure { err ->
                                validationResult = XmlValidationResult(false, err.message ?: "Compile error")
                            }
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { showUnsavedDialog = false; viewModel.closeViewer() }) { Text("Discard") }
                    TextButton(onClick = { showUnsavedDialog = false }) { Text("Cancel") }
                }
            }
        )
    }
}
