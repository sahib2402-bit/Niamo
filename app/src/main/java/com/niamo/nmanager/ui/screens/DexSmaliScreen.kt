package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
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
import com.niamo.nmanager.dex.DexClassInfo
import com.niamo.nmanager.dex.DexReferenceHit
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.dex.LoadedDexContainer
import com.niamo.nmanager.editor.EditorLanguage
import com.niamo.nmanager.editor.SyntaxHighlighter
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun DexSmaliScreen(
    sourceFile: File,
    viewModel: NManagerViewModel,
    projectId: Long? = null,
    initialDexNames: List<String> = emptyList()
) {
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current
    val projects by viewModel.apkProjects.collectAsStateWithLifecycle()

    val linkedProject = remember(projectId, sourceFile.absolutePath, projects) {
        if (projectId != null) projects.firstOrNull { it.id == projectId }
        else projects.firstOrNull {
            sourceFile.absolutePath.startsWith(it.workspaceDir) || it.originalApkPath == sourceFile.absolutePath
        }
    }

    var container by remember { mutableStateOf<LoadedDexContainer?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedDexFilter by remember(initialDexNames) {
        mutableStateOf(if (initialDexNames.size == 1) initialDexNames.first() else null)
    }
    var selectedDexSubset by remember(initialDexNames) {
        mutableStateOf(if (initialDexNames.size > 1) initialDexNames.toSet() else emptySet())
    }
    var selectedPackageFilter by remember { mutableStateOf<String?>(null) }
    var subTab by remember { mutableIntStateOf(0) }

    var classQuery by remember { mutableStateOf("") }
    var stringQuery by remember { mutableStateOf("") }
    var stringHits by remember { mutableStateOf<List<String>>(emptyList()) }
    var refQuery by remember { mutableStateOf("") }
    var refHits by remember { mutableStateOf<List<DexReferenceHit>>(emptyList()) }

    var activeClass by remember { mutableStateOf<DexClassInfo?>(null) }
    var activeSmali by remember { mutableStateOf<String?>(null) }
    var editSmaliMode by remember { mutableStateOf(false) }
    var editedSmaliBuffer by remember { mutableStateOf("") }
    var assembling by remember { mutableStateOf(false) }

    fun loadDexContainer() {
        scope.launch {
            loading = true
            DexSmaliEngine.loadFromApkOrDex(sourceFile)
                .onSuccess {
                    container = it
                    errorMsg = null
                }
                .onFailure { errorMsg = it.message ?: "Failed to load DEX" }
            loading = false
        }
    }

    LaunchedEffect(sourceFile.absolutePath) { loadDexContainer() }

    BackHandler {
        when {
            editSmaliMode -> editSmaliMode = false
            activeClass != null -> {
                activeClass = null
                activeSmali = null
            }
            else -> viewModel.closeViewer()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    when {
                        editSmaliMode -> editSmaliMode = false
                        activeClass != null -> {
                            activeClass = null
                            activeSmali = null
                        }
                        else -> viewModel.closeViewer()
                    }
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(activeClass?.simpleName ?: "DEX & Smali Browser: ${sourceFile.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(
                        activeClass?.readableName
                            ?: if (linkedProject != null) "Project Workspace: ${linkedProject.name}"
                            else "Multi-DEX & Baksmali Inspection",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        maxLines = 1
                    )
                }
                if (activeClass == null) {
                    IconButton(onClick = { viewModel.openViewer(ActiveViewer.EncryptedDexInspector(sourceFile)) }) {
                        Icon(Icons.Default.EnhancedEncryption, contentDescription = "Encrypted DEX Inspection")
                    }
                    IconButton(onClick = { viewModel.openViewer(ActiveViewer.CompareTool(leftFile = sourceFile)) }) {
                        Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = "Compare DEX")
                    }
                }
                if (activeClass != null && activeSmali != null) {
                    if (linkedProject != null && !editSmaliMode) {
                        IconButton(
                            onClick = {
                                editedSmaliBuffer = activeSmali.orEmpty()
                                editSmaliMode = true
                            },
                            modifier = Modifier.testTag("dex_edit_smali_btn")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Smali in Project")
                        }
                    } else if (!editSmaliMode) {
                        IconButton(onClick = {
                            val out = File(viewModel.fileRepo.appWorkspaceDir, "${activeClass!!.simpleName}.smali")
                            out.writeText(activeSmali!!)
                            viewModel.openInTextEditor(out)
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Export Smali to Code Editor")
                        }
                    }
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        errorMsg?.let { err ->
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(err, color = MaterialTheme.colorScheme.error)
            }
            return
        }

        val loaded = container ?: return

        // Viewing or editing a disassembled class
        val cls = activeClass
        if (cls != null) {
            val (methods, fields) = remember(cls) {
                DexSmaliEngine.getMethodsAndFields(loaded, cls.dexName, cls.descriptor)
            }
            if (editSmaliMode && linkedProject != null) {
                val defaultColor = MaterialTheme.colorScheme.onBackground
                val highlightTransformation = remember(semantic, defaultColor) {
                    VisualTransformation { text ->
                        val builder = AnnotatedString.Builder()
                        val lines = text.text.lines()
                        lines.forEachIndexed { idx, line ->
                            builder.append(SyntaxHighlighter.highlightLine(line, EditorLanguage.SMALI, semantic, defaultColor))
                            if (idx < lines.lastIndex) builder.append('\n')
                        }
                        TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
                    }
                }
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Editing ${cls.simpleName} (${cls.dexName})", style = MaterialTheme.typography.labelMedium)
                            Button(
                                enabled = !assembling,
                                onClick = {
                                    assembling = true
                                    scope.launch {
                                        val unpacked = File(linkedProject.workspaceDir, "unpacked")
                                        DexSmaliEngine.assembleSmaliIntoProjectDex(
                                            projectUnpackedDir = unpacked,
                                            dexName = cls.dexName,
                                            originalClassDescriptor = cls.descriptor,
                                            editedSmali = editedSmaliBuffer
                                        ).onSuccess { msg ->
                                            activeSmali = editedSmaliBuffer
                                            editSmaliMode = false
                                            viewModel.showToast(msg)
                                            loadDexContainer()
                                        }.onFailure { err ->
                                            viewModel.showToast("Smali error: ${err.message}")
                                        }
                                        assembling = false
                                    }
                                },
                                modifier = Modifier.testTag("dex_assemble_smali_btn")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (assembling) "Assembling…" else "Assemble to DEX")
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(semantic.codeBackground)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        BasicTextField(
                            value = editedSmaliBuffer,
                            onValueChange = { editedSmaliBuffer = it },
                            textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = defaultColor),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = highlightTransformation,
                            modifier = Modifier.fillMaxWidth().testTag("smali_code_editor")
                        )
                    }
                }
                return
            }

            var classTab by remember { mutableIntStateOf(0) }
            TabRow(selectedTabIndex = classTab) {
                Tab(selected = classTab == 0, onClick = { classTab = 0 }, text = { Text("Smali") })
                Tab(selected = classTab == 1, onClick = { classTab = 1 }, text = { Text("Methods (${methods.size})") })
                Tab(selected = classTab == 2, onClick = { classTab = 2 }, text = { Text("Fields (${fields.size})") })
            }
            when (classTab) {
                0 -> {
                    val smali = activeSmali ?: "Disassembling…"
                    val lines = remember(smali) { smali.lines() }
                    val defaultColor = MaterialTheme.colorScheme.onBackground
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(semantic.codeBackground)
                            .horizontalScroll(rememberScrollState()),
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        items(lines.size) { i ->
                            Row {
                                Text(
                                    text = "${(i + 1).toString().padStart(4)} ",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = SyntaxHighlighter.highlightLine(lines[i], EditorLanguage.SMALI, semantic, defaultColor),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
                1 -> {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(methods) { m ->
                            Card {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                    Text("${m.name}(${m.parameters.joinToString(", ")}): ${m.returnType}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("${m.instructionCount} instructions", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                2 -> {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(fields) { f ->
                            Card {
                                Text("${f.name}: ${f.type}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(10.dp))
                            }
                        }
                    }
                }
            }
            return
        }

        if (linkedProject == null && sourceFile.extension.equals("apk", ignoreCase = true)) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Read-only DEX browser. Import project to edit & assemble Smali.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { viewModel.importApkProject(sourceFile) }) {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit Project")
                    }
                }
            }
        }

        // Multi-DEX Filter Pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedDexFilter == null && selectedDexSubset.isEmpty(),
                onClick = {
                    selectedDexFilter = null
                    selectedDexSubset = emptySet()
                },
                label = { Text("All DEX (${loaded.summaries.sumOf { it.classCount }})") }
            )
            if (selectedDexSubset.isNotEmpty()) {
                FilterChip(
                    selected = selectedDexFilter == null,
                    onClick = { selectedDexFilter = null },
                    label = { Text("Selected (${selectedDexSubset.size} DEX)") }
                )
            }
            loaded.summaries.forEach { s ->
                FilterChip(
                    selected = selectedDexFilter == s.dexName || (selectedDexFilter == null && s.dexName in selectedDexSubset),
                    onClick = {
                        selectedDexSubset = emptySet()
                        selectedDexFilter = s.dexName
                    },
                    label = { Text("${s.dexName} (${s.classCount})") }
                )
            }
        }

        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Classes") }, modifier = Modifier.testTag("dex_classes_tab"))
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Packages") }, modifier = Modifier.testTag("dex_packages_tab"))
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("DEX Files") }, modifier = Modifier.testTag("dex_files_tab"))
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("Strings") }, modifier = Modifier.testTag("dex_strings_tab"))
            Tab(selected = subTab == 4, onClick = { subTab = 4 }, text = { Text("Refs") }, modifier = Modifier.testTag("dex_refs_tab"))
        }

        val allClasses = remember(loaded, selectedDexFilter, selectedDexSubset) {
            val base = DexSmaliEngine.listClasses(loaded, selectedDexFilter)
            if (selectedDexFilter == null && selectedDexSubset.isNotEmpty()) {
                base.filter { it.dexName in selectedDexSubset }
            } else {
                base
            }
        }

        when (subTab) {
            0 -> {
                val filtered = remember(allClasses, classQuery, selectedPackageFilter) {
                    allClasses.filter { c ->
                        (selectedPackageFilter == null || c.packageName == selectedPackageFilter) &&
                            (classQuery.isBlank() || c.readableName.contains(classQuery, true))
                    }.take(400)
                }
                Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedPackageFilter != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = true,
                                onClick = { selectedPackageFilter = null },
                                label = { Text("Package: $selectedPackageFilter  ✕") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = classQuery,
                        onValueChange = { classQuery = it },
                        label = { Text("Search ${allClasses.size} classes or methods…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { "${it.dexName}:${it.descriptor}" }) { c ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        activeClass = c
                                        activeSmali = null
                                        scope.launch {
                                            DexSmaliEngine.disassembleClassToSmali(loaded, c.dexName, c.descriptor)
                                                .onSuccess { activeSmali = it }
                                                .onFailure { activeSmali = "Disassembly error: ${it.message}" }
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.simpleName, style = MaterialTheme.typography.titleSmall)
                                    Text("${c.packageName} • ${c.dexName} (${c.methodCount}m, ${c.fieldCount}f)", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }

            1 -> {
                val packages = remember(allClasses) { DexSmaliEngine.listPackages(allClasses) }
                LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(packages, key = { it.packageName }) { pkg ->
                        Card(onClick = {
                            selectedPackageFilter = if (pkg.packageName == "(default)") "" else pkg.packageName
                            subTab = 0
                        }) {
                            Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pkg.packageName, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("${pkg.classCount} classes • ${pkg.methodCount} methods", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(loaded.summaries, key = { it.dexName }) { sum ->
                        Card(onClick = {
                            selectedDexFilter = sum.dexName
                            subTab = 0
                        }) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(sum.dexName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "DEX v${sum.dexVersion} • Size ${FileManagerRepository.formatSize(sum.fileSizeBytes)} • Adler32 ${sum.checksumHex}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily
                                )
                                Text(
                                    "${sum.classCount} classes • ${sum.methodCount} methods • ${sum.fieldCount} fields • ${sum.stringCount} strings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = stringQuery,
                            onValueChange = { stringQuery = it },
                            label = { Text("Search DEX string pool") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            scope.launch { stringHits = DexSmaliEngine.searchStrings(loaded, stringQuery) }
                        }) { Text("Search") }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(stringHits) { s ->
                            Card {
                                Text(s, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(8.dp))
                            }
                        }
                    }
                }
            }

            4 -> {
                Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = refQuery,
                            onValueChange = { refQuery = it },
                            label = { Text("Search method / field / string refs") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            scope.launch { refHits = DexSmaliEngine.searchReferences(loaded, refQuery) }
                        }) { Text("Find") }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(refHits) { hit ->
                            Card {
                                Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                                    Text("${hit.callerClass}.${hit.callerMethod}()", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    Text("-> ${hit.targetDescription}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
