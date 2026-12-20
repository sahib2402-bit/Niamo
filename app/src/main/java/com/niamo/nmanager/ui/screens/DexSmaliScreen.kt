package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.dex.DexClassInfo
import com.niamo.nmanager.dex.DexEditorTreeBuilder
import com.niamo.nmanager.dex.DexFilterOptions
import com.niamo.nmanager.dex.DexHistoryEntry
import com.niamo.nmanager.dex.DexSearchHit
import com.niamo.nmanager.dex.DexSearchOptions
import com.niamo.nmanager.dex.DexSearchType
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.dex.DexTreeRow
import com.niamo.nmanager.dex.LoadedDexContainer
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val STRING_PAGE_SIZE = 200

@Composable
fun DexSmaliScreen(
    sourceFile: File,
    viewModel: NManagerViewModel,
    projectId: Long? = null,
    initialDexNames: List<String> = emptyList()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val projects by viewModel.apkProjects.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val linkedProject = remember(projectId, sourceFile.absolutePath, projects) {
        if (projectId != null) projects.firstOrNull { it.id == projectId }
        else projects.firstOrNull {
            sourceFile.absolutePath.startsWith(it.workspaceDir) || it.originalApkPath == sourceFile.absolutePath
        }
    }

    var container by remember { mutableStateOf<LoadedDexContainer?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeTab by remember { mutableIntStateOf(0) } // 0=EXPLORER, 1=HISTORY, 2=SEARCH, 3=STRINGS

    // Explorer tree state
    var expandedPaths by remember { mutableStateOf(setOf<String>()) }

    // History state
    val historyItems = remember { mutableStateListOf<DexHistoryEntry>() }

    val clipboardManager = LocalClipboardManager.current

    // Search state
    var searchOptions by remember { mutableStateOf(DexSearchOptions()) }
    var searchHistory by remember { mutableStateOf(listOf<String>()) }
    var searchResults by remember { mutableStateOf<List<DexSearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showSearchInResultsDialog by remember { mutableStateOf(false) }
    var showResultsOverflow by remember { mutableStateOf(false) }
    var collapsedResultPackages by remember { mutableStateOf(setOf<String>()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    // Strings state
    var stringFilter by remember { mutableStateOf(DexFilterOptions()) }
    var stringItems by remember { mutableStateOf<List<String>>(emptyList()) }
    var stringTotalCount by remember { mutableIntStateOf(0) }
    var stringsLoading by remember { mutableStateOf(false) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var showReplaceDialog by remember { mutableStateOf(false) }
    var editingStringValue by remember { mutableStateOf<String?>(null) }
    var replaceInitialFind by remember { mutableStateOf("") }
    var replacingStrings by remember { mutableStateOf(false) }
    var stringsJob by remember { mutableStateOf<Job?>(null) }

    // Active Smali Editor state
    var activeClass by remember { mutableStateOf<DexClassInfo?>(null) }
    var activeSmali by remember { mutableStateOf<String?>(null) }
    var assembling by remember { mutableStateOf(false) }
    var editorPrefs by remember { mutableStateOf(SmaliEditorPrefs()) }

    // Menus
    var showTopOverflow by remember { mutableStateOf(false) }
    var showDrawerOverflow by remember { mutableStateOf(false) }

    fun loadDexContainer(dexSubset: List<String> = initialDexNames) {
        scope.launch {
            loading = true
            DexSmaliEngine.loadFromApkOrDex(sourceFile, dexSubset)
                .onSuccess {
                    container = it
                    errorMsg = null
                }
                .onFailure { errorMsg = it.message ?: "Failed to load DEX" }
            loading = false
        }
    }

    fun loadStrings(append: Boolean = false) {
        val loaded = container ?: return
        stringsJob?.cancel()
        stringsJob = scope.launch {
            stringsLoading = true
            val offset = if (append) stringItems.size else 0
            val (page, total) = DexSmaliEngine.loadStringPool(loaded, stringFilter, offset, STRING_PAGE_SIZE)
            stringItems = if (append) stringItems + page else page
            stringTotalCount = total
            stringsLoading = false
        }
    }

    fun runSearch(opts: DexSearchOptions) {
        val loaded = container ?: return
        searchOptions = opts
        if (opts.query.isNotBlank()) {
            searchHistory = (listOf(opts.query) + searchHistory.filterNot { it == opts.query }).take(10)
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            searching = true
            searchResults = DexSmaliEngine.searchAdvanced(loaded, opts)
            searching = false
        }
    }

    fun openClass(cls: DexClassInfo) {
        val loaded = container ?: return
        activeClass = cls
        activeSmali = null
        historyItems.removeAll { it.dexName == cls.dexName && it.classDescriptor == cls.descriptor }
        historyItems.add(0, DexHistoryEntry(cls.dexName, cls.descriptor, cls.simpleName, cls.readableName))
        if (historyItems.size > 50) historyItems.removeAt(historyItems.lastIndex)
        scope.launch {
            DexSmaliEngine.disassembleClassToSmali(loaded, cls.dexName, cls.descriptor)
                .onSuccess { activeSmali = it }
                .onFailure { activeSmali = "Disassembly error: ${it.message}" }
        }
    }

    LaunchedEffect(sourceFile.absolutePath, initialDexNames) {
        loadDexContainer(initialDexNames)
    }

    LaunchedEffect(activeTab, container) {
        if (activeTab == 3 && container != null && stringItems.isEmpty() && !stringsLoading) {
            loadStrings(append = false)
        }
    }

    BackHandler {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            activeClass != null -> {
                activeClass = null
                activeSmali = null
            }
            else -> viewModel.closeViewer()
        }
    }

    val projectSubtitle = linkedProject?.name ?: "Temporary project"

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = DexEditorPalette.DialogBg,
                modifier = Modifier.width(290.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DexEditorPalette.TopBar)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                projectSubtitle,
                                color = DexEditorPalette.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                sourceFile.name,
                                color = DexEditorPalette.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            scope.launch { drawerState.close() }
                            if (linkedProject == null && sourceFile.extension.equals("apk", true)) {
                                viewModel.importApkProject(sourceFile)
                            } else {
                                viewModel.showToast("Project workspace active: $projectSubtitle")
                            }
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Save as project", tint = DexEditorPalette.TextPrimary)
                        }
                        Box {
                            IconButton(onClick = { showDrawerOverflow = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Project menu", tint = DexEditorPalette.TextPrimary)
                            }
                            DropdownMenu(
                                expanded = showDrawerOverflow,
                                onDismissRequest = { showDrawerOverflow = false },
                                containerColor = DexEditorPalette.DialogBg
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Save all", color = DexEditorPalette.TextPrimary) },
                                    onClick = {
                                        showDrawerOverflow = false
                                        scope.launch { drawerState.close() }
                                        viewModel.showToast(
                                            if (linkedProject != null) "All assembled Smali changes are stored in ${linkedProject.name}."
                                            else "Import as project to persist Smali modifications."
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Save as Project", color = DexEditorPalette.TextPrimary) },
                                    onClick = {
                                        showDrawerOverflow = false
                                        scope.launch { drawerState.close() }
                                        if (sourceFile.extension.equals("apk", true)) {
                                            viewModel.importApkProject(sourceFile)
                                        } else {
                                            viewModel.showToast("Standalone DEX saved in workspace.")
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Backup", color = DexEditorPalette.TextPrimary) },
                                    onClick = {
                                        showDrawerOverflow = false
                                        scope.launch {
                                            drawerState.close()
                                            val backup = withContext(Dispatchers.IO) {
                                                val dir = NManagerStorage.backupsDir(context)
                                                val out = File(dir, "${sourceFile.nameWithoutExtension}_backup.${sourceFile.extension}")
                                                sourceFile.copyTo(out, overwrite = true)
                                            }
                                            viewModel.showToast("Backup saved: ${NManagerStorage.displayPath(context, NManagerStorage.Subfolder.BACKUPS)}/${backup.name}")
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Reset project", color = DexEditorPalette.TextPrimary) },
                                    onClick = {
                                        showDrawerOverflow = false
                                        scope.launch { drawerState.close() }
                                        expandedPaths = emptySet()
                                        searchResults = emptyList()
                                        stringItems = emptyList()
                                        activeClass = null
                                        activeSmali = null
                                        loadDexContainer(initialDexNames)
                                    }
                                )
                                HorizontalDivider(color = DexEditorPalette.Divider)
                                DropdownMenuItem(
                                    text = { Text("Exit", color = DexEditorPalette.TextPrimary) },
                                    onClick = {
                                        showDrawerOverflow = false
                                        scope.launch { drawerState.close() }
                                        viewModel.closeViewer()
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    DexDrawerItem(
                        icon = Icons.Default.Code,
                        label = "Dex Editor plus",
                        selected = true,
                        onClick = { scope.launch { drawerState.close() } }
                    )
                    DexDrawerItem(
                        icon = Icons.Default.Translate,
                        label = "Arsc Editor plus",
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            viewModel.openViewer(ActiveViewer.ApkInspector(sourceFile, initialTab = 2))
                        }
                    )
                }
            }
        }
    ) {
        val currentClass = activeClass
        val currentContainer = container
        if (currentClass != null && currentContainer != null) {
            val (methods, fields) = remember(currentClass, currentContainer) {
                DexSmaliEngine.getMethodsAndFields(currentContainer, currentClass.dexName, currentClass.descriptor)
            }
            SmaliEditorView(
                classInfo = currentClass,
                initialSmali = activeSmali ?: "// Disassembling ${currentClass.readableName}…",
                methods = methods,
                fields = fields,
                canAssembleToProject = linkedProject != null,
                assembling = assembling,
                prefs = editorPrefs,
                protectedDisplayMode = settings.dexProtectedDisplayMode,
                onUpdatePrefs = { editorPrefs = it },
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onClose = {
                    activeClass = null
                    activeSmali = null
                },
                onAssembleSave = { editedText ->
                    val proj = linkedProject ?: return@SmaliEditorView
                    assembling = true
                    scope.launch {
                        val unpacked = File(proj.workspaceDir, "unpacked")
                        DexSmaliEngine.assembleSmaliIntoProjectDex(
                            projectUnpackedDir = unpacked,
                            dexName = currentClass.dexName,
                            originalClassDescriptor = currentClass.descriptor,
                            editedSmali = editedText
                        ).onSuccess { msg ->
                            activeSmali = editedText
                            val idx = historyItems.indexOfFirst { it.classDescriptor == currentClass.descriptor }
                            if (idx >= 0) historyItems[idx] = historyItems[idx].copy(edited = true)
                            viewModel.showToast(msg)
                            loadDexContainer(initialDexNames)
                        }.onFailure { err ->
                            viewModel.showToast("Smali error: ${err.message}")
                        }
                        assembling = false
                    }
                },
                onExportSmali = { smaliText ->
                    scope.launch {
                        val out = withContext(Dispatchers.IO) {
                            val dir = NManagerStorage.exportsDir(context)
                            File(dir, "${currentClass.simpleName}.smali").also { it.writeText(smaliText) }
                        }
                        viewModel.showToast("Exported to ${NManagerStorage.displayPath(context, NManagerStorage.Subfolder.EXPORTS)}/${out.name}")
                    }
                },
                onOpenSwitchDex = {
                    activeClass = null
                    activeSmali = null
                    activeTab = 0
                },
                onToast = { viewModel.showToast(it) }
            )
            return@ModalNavigationDrawer
        }

        Column(modifier = Modifier.fillMaxSize().background(DexEditorPalette.ContentBg)) {
            // Exact MT Manager Top Bar: Hamburger | Dex Editor plus / Temporary project | Hammer | Overflow
            Surface(color = DexEditorPalette.TopBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { scope.launch { drawerState.open() } },
                        modifier = Modifier.testTag("dex_drawer_btn")
                    ) {
                        Icon(Icons.Default.Menu, contentDescription = "Open project drawer", tint = DexEditorPalette.TextPrimary)
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            text = "Dex Editor plus",
                            color = DexEditorPalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = projectSubtitle,
                            color = DexEditorPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            if (linkedProject != null) {
                                viewModel.openViewer(ActiveViewer.ApkProjects(initialProjectId = linkedProject.id))
                            } else if (sourceFile.extension.equals("apk", true)) {
                                viewModel.importApkProject(sourceFile)
                            } else {
                                viewModel.showToast("DEX loaded (${container?.summaries?.size ?: 0} file(s)).")
                            }
                        },
                        modifier = Modifier.testTag("dex_build_btn")
                    ) {
                        Icon(Icons.Default.Build, contentDescription = "Compile / build project", tint = DexEditorPalette.TextPrimary)
                    }
                    Box {
                        IconButton(
                            onClick = { showTopOverflow = true },
                            modifier = Modifier.testTag("dex_top_overflow_btn")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = DexEditorPalette.TextPrimary)
                        }
                        DropdownMenu(
                            expanded = showTopOverflow,
                            onDismissRequest = { showTopOverflow = false },
                            containerColor = DexEditorPalette.DialogBg
                        ) {
                            DropdownMenuItem(
                                text = { Text("Reload DEX", color = DexEditorPalette.TextPrimary) },
                                onClick = { showTopOverflow = false; loadDexContainer(initialDexNames) }
                            )
                            DropdownMenuItem(
                                text = { Text("Expand all visible", color = DexEditorPalette.TextPrimary) },
                                onClick = {
                                    showTopOverflow = false
                                    val c = container ?: return@DropdownMenuItem
                                    scope.launch {
                                        val topFolders = withContext(Dispatchers.Default) {
                                            val classes = DexSmaliEngine.listClasses(c)
                                            val idx = DexEditorTreeBuilder.buildIndex(classes)
                                            idx.childFolders[""].orEmpty().toSet()
                                        }
                                        expandedPaths = topFolders
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (settings.dexProtectedDisplayMode) "✓ Protected display mask" else "Protected display mask",
                                        color = DexEditorPalette.TextPrimary
                                    )
                                },
                                onClick = {
                                    showTopOverflow = false
                                    val next = !settings.dexProtectedDisplayMode
                                    scope.launch {
                                        viewModel.settingsRepo.update { it.copy(dexProtectedDisplayMode = next) }
                                    }
                                    viewModel.showToast(
                                        if (next) "Display mask ON (viewer-only, DEX on disk is unchanged)"
                                        else "Display mask OFF"
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Collapse all", color = DexEditorPalette.TextPrimary) },
                                onClick = { showTopOverflow = false; expandedPaths = emptySet() }
                            )
                            DropdownMenuItem(
                                text = { Text("Backup APK/DEX", color = DexEditorPalette.TextPrimary) },
                                onClick = {
                                    showTopOverflow = false
                                    scope.launch {
                                        val out = withContext(Dispatchers.IO) {
                                            File(NManagerStorage.backupsDir(context), sourceFile.name).also {
                                                sourceFile.copyTo(it, overwrite = true)
                                            }
                                        }
                                        viewModel.showToast("Backed up to Backups/${out.name}")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Close", color = DexEditorPalette.TextPrimary) },
                                onClick = { showTopOverflow = false; viewModel.closeViewer() }
                            )
                        }
                    }
                }
            }

            // Exact 4 Tabs: EXPLORER | HISTORY | SEARCH | STRINGS
            val tabs = listOf("EXPLORER", "HISTORY", "SEARCH", "STRINGS")
            TabRow(
                selectedTabIndex = activeTab,
                containerColor = DexEditorPalette.TabBar,
                contentColor = DexEditorPalette.TextPrimary,
                indicator = { tabPositions ->
                    if (activeTab in tabPositions.indices) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[activeTab]),
                            height = 2.5.dp,
                            color = DexEditorPalette.AccentBlue
                        )
                    }
                },
                divider = { HorizontalDivider(color = DexEditorPalette.Divider) }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = activeTab == index,
                        onClick = { activeTab = index },
                        modifier = Modifier.testTag("dex_tab_${title.lowercase()}"),
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (activeTab == index) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (activeTab == index) DexEditorPalette.TextPrimary else DexEditorPalette.TextSecondary,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = DexEditorPalette.AccentBlue)
                        Text(
                            if (initialDexNames.isNotEmpty()) "Loading ${initialDexNames.size} DEX file(s)…"
                            else "Loading DEX packages…",
                            color = DexEditorPalette.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
                return@Column
            }

            errorMsg?.let { err ->
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(err, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                }
                return@Column
            }

            val loaded = container ?: return@Column
            val dexSnapshot by produceState(
                initialValue = emptyList<DexClassInfo>() to DexEditorTreeBuilder.buildIndex(emptyList()),
                key1 = loaded
            ) {
                value = withContext(Dispatchers.Default) {
                    val classes = DexSmaliEngine.listClasses(loaded)
                    classes to DexEditorTreeBuilder.buildIndex(classes)
                }
            }
            val allClasses = dexSnapshot.first
            val treeIndex = dexSnapshot.second
            val visibleRows = remember(treeIndex, expandedPaths) {
                DexEditorTreeBuilder.flattenVisible(treeIndex, expandedPaths)
            }

            when (activeTab) {
                // EXPLORER
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("dex_explorer_list"),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(visibleRows, key = { it.stableKey }) { row ->
                            when (row) {
                                is DexTreeRow.FolderRow -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clickable {
                                                expandedPaths = if (row.isExpanded) {
                                                    expandedPaths - row.fullPath
                                                } else {
                                                    expandedPaths + row.fullPath
                                                }
                                            }
                                            .padding(start = (6 + row.depth * 18).dp, end = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (row.isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                                            contentDescription = if (row.isExpanded) "Collapse" else "Expand",
                                            tint = DexEditorPalette.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(DexEditorPalette.FolderBadge),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = DexEditorPalette.TextPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = row.displayName,
                                            color = DexEditorPalette.TextPrimary,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                is DexTreeRow.ClassRow -> {
                                    val c = row.classInfo
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clickable { openClass(c) }
                                            .padding(start = (24 + row.depth * 18).dp, end = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier.size(24.dp).clip(CircleShape).background(DexEditorPalette.ClassBadge),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("C", color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = c.simpleName,
                                                color = DexEditorPalette.TextPrimary,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${c.dexName} • ${c.methodCount}m, ${c.fieldCount}f",
                                                color = DexEditorPalette.TextSecondary,
                                                fontSize = 11.sp,
                                                fontFamily = JetBrainsMonoFamily,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // HISTORY
                1 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        DexSectionHeader(
                            title = "Recent classes",
                            trailingIcon = if (historyItems.isNotEmpty()) Icons.Default.DeleteSweep else null,
                            trailingDesc = "Clear history",
                            onTrailingClick = { historyItems.clear() }
                        )
                        if (historyItems.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No recently opened classes yet.", color = DexEditorPalette.TextSecondary, fontSize = 14.sp)
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(historyItems, key = { "${it.dexName}:${it.classDescriptor}" }) { item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 52.dp)
                                            .clickable {
                                                val match = allClasses.firstOrNull {
                                                    it.dexName == item.dexName && it.descriptor == item.classDescriptor
                                                }
                                                if (match != null) openClass(match)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier.size(26.dp).clip(CircleShape).background(DexEditorPalette.ClassBadge),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("C", color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (item.edited) "${item.simpleName} (edited)" else item.simpleName,
                                                color = DexEditorPalette.TextPrimary,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = "${item.readableName} • ${item.dexName}",
                                                color = DexEditorPalette.TextSecondary,
                                                fontSize = 11.sp,
                                                fontFamily = JetBrainsMonoFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = DexEditorPalette.Divider)
                                }
                            }
                        }
                    }
                }

                // SEARCH (Exact reference screenshot layout: 4 Function rows + grouped hierarchical results)
                2 -> {
                    val groupedResults = remember(searchResults) {
                        searchResults.groupBy { hit ->
                            hit.readableClass.substringBeforeLast('.', "(default)")
                        }.toSortedMap()
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        DexSectionHeader(title = "Function")
                        DexActionRow(Icons.Default.Search, "Start a new search", "dex_start_new_search_row") {
                            showSearchDialog = true
                        }
                        DexActionRow(Icons.Default.ManageSearch, "Search in current results", "dex_search_in_results_row") {
                            if (searchResults.isEmpty()) viewModel.showToast("Run a search first.")
                            else showSearchInResultsDialog = true
                        }
                        DexActionRow(Icons.Default.FindReplace, "Replace in current results", "dex_search_replace_row") {
                            replaceInitialFind = searchOptions.query
                            showReplaceDialog = true
                        }
                        DexActionRow(Icons.Default.Clear, "Clear search results", "dex_search_clear_row") {
                            searchResults = emptyList()
                            collapsedResultPackages = emptySet()
                            searchOptions = DexSearchOptions()
                        }

                        // Results header bar: "search results (N) - query" with 3-dot overflow menu
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(DexEditorPalette.SectionHeaderBg)
                                .padding(start = 14.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (searchOptions.query.isNotBlank()) {
                                    "search results (${searchResults.size}) -  ${searchOptions.query}"
                                } else {
                                    "search results (${searchResults.size})"
                                },
                                color = DexEditorPalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box {
                                IconButton(
                                    onClick = { showResultsOverflow = true },
                                    modifier = Modifier.testTag("dex_results_overflow_btn")
                                ) {
                                    Icon(
                                        Icons.Default.MoreVert,
                                        contentDescription = "Search results options",
                                        tint = DexEditorPalette.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showResultsOverflow,
                                    onDismissRequest = { showResultsOverflow = false },
                                    containerColor = DexEditorPalette.DialogBg
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Expand all", color = DexEditorPalette.TextPrimary) },
                                        onClick = { showResultsOverflow = false; collapsedResultPackages = emptySet() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Collapse all", color = DexEditorPalette.TextPrimary) },
                                        onClick = { showResultsOverflow = false; collapsedResultPackages = groupedResults.keys.toSet() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Copy query", color = DexEditorPalette.TextPrimary) },
                                        onClick = {
                                            showResultsOverflow = false
                                            if (searchOptions.query.isNotBlank()) {
                                                clipboardManager.setText(AnnotatedString(searchOptions.query))
                                                viewModel.showToast("Copied search query")
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Clear results", color = DexEditorPalette.TextPrimary) },
                                        onClick = {
                                            showResultsOverflow = false
                                            searchResults = emptyList()
                                            searchOptions = DexSearchOptions()
                                        }
                                    )
                                }
                            }
                        }

                        if (searching || replacingStrings) {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = DexEditorPalette.AccentBlue, modifier = Modifier.size(28.dp))
                            }
                        } else if (searchResults.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text("No search results yet.", color = DexEditorPalette.TextSecondary, fontSize = 13.5.sp)
                            }
                        } else {
                            val highlightBg = MaterialTheme.colorScheme.primaryContainer
                            val highlightFg = MaterialTheme.colorScheme.primary
                            LazyColumn(modifier = Modifier.fillMaxSize().testTag("dex_search_results_list")) {
                                groupedResults.forEach { (pkgName, hitsInPkg) ->
                                    val isCollapsed = pkgName in collapsedResultPackages
                                    item(key = "pkg:$pkgName") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clickable {
                                                    collapsedResultPackages = if (isCollapsed) collapsedResultPackages - pkgName else collapsedResultPackages + pkgName
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (isCollapsed) Icons.Default.ChevronRight else Icons.Default.ExpandMore,
                                                contentDescription = if (isCollapsed) "Expand" else "Collapse",
                                                tint = DexEditorPalette.TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(DexEditorPalette.FolderBadge),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Default.Folder,
                                                    contentDescription = null,
                                                    tint = DexEditorPalette.AccentBlue,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = pkgName,
                                                color = DexEditorPalette.TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        HorizontalDivider(color = DexEditorPalette.Divider)
                                    }

                                    if (!isCollapsed) {
                                        val byClass = hitsInPkg.groupBy { it.dexName to it.classDescriptor }
                                        byClass.forEach { (_, classHits) ->
                                            val firstHit = classHits.first()
                                            item(key = "cls:${firstHit.dexName}:${firstHit.classDescriptor}") {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            val match = allClasses.firstOrNull {
                                                                it.dexName == firstHit.dexName && it.descriptor == firstHit.classDescriptor
                                                            }
                                                            if (match != null) openClass(match)
                                                        }
                                                        .padding(start = 26.dp, end = 14.dp, top = 6.dp, bottom = 6.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(22.dp)
                                                                .clip(CircleShape)
                                                                .background(DexEditorPalette.ClassBadge),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text("C", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                        Spacer(Modifier.width(10.dp))
                                                        Text(
                                                            text = firstHit.simpleName,
                                                            color = DexEditorPalette.TextPrimary,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Text(
                                                            text = firstHit.dexName,
                                                            color = DexEditorPalette.TextSecondary,
                                                            fontSize = 10.sp,
                                                            fontFamily = JetBrainsMonoFamily
                                                        )
                                                    }
                                                    Spacer(Modifier.height(4.dp))
                                                    classHits.forEach { hit ->
                                                        val highlightedDetail = remember(hit.detail, searchOptions.query, highlightBg, highlightFg) {
                                                            highlightMatchText(hit.detail, searchOptions.query, highlightBg, highlightFg)
                                                        }
                                                        Text(
                                                            text = highlightedDetail,
                                                            color = DexEditorPalette.TextPrimary,
                                                            fontSize = 12.sp,
                                                            fontFamily = JetBrainsMonoFamily,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.padding(start = 32.dp, top = 2.dp, bottom = 2.dp)
                                                        )
                                                    }
                                                }
                                                HorizontalDivider(color = DexEditorPalette.Divider)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // STRINGS (Exact reference screenshot layout: Reload / Filter / Replace in current results + Filter header + Edit Dialog)
                3 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        DexSectionHeader(title = "Function")
                        DexActionRow(Icons.Default.Refresh, "Reload", "dex_strings_reload_row") {
                            loadStrings(append = false)
                        }
                        DexActionRow(
                            Icons.Default.FilterList,
                            if (stringFilter.query.isNotBlank()) "Filter (${stringFilter.query})" else "Filter",
                            "dex_strings_filter_row"
                        ) { showFilterDialog = true }
                        DexActionRow(Icons.Default.FindReplace, "Replace in current results", "dex_strings_replace_row") {
                            replaceInitialFind = stringFilter.query
                            showReplaceDialog = true
                        }
                        DexSectionHeader(
                            title = if (stringFilter.query.isNotBlank()) {
                                "Filter: ${stringFilter.query} ($stringTotalCount)"
                            } else {
                                "String pool ($stringTotalCount)"
                            }
                        )
                        if ((stringsLoading && stringItems.isEmpty()) || replacingStrings) {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = DexEditorPalette.AccentBlue, modifier = Modifier.size(28.dp))
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(stringItems) { str ->
                                    Text(
                                        text = str,
                                        color = DexEditorPalette.TextPrimary,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 13.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clickable {
                                                editingStringValue = str
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                    HorizontalDivider(color = DexEditorPalette.Divider)
                                }
                                if (stringItems.size < stringTotalCount) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clickable { loadStrings(append = true) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                "Load more (${stringTotalCount - stringItems.size} remaining)",
                                                color = DexEditorPalette.AccentBlue,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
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
    }

    if (showSearchDialog) {
        DexSearchDialog(
            initialOptions = searchOptions,
            searchHistory = searchHistory,
            onDismiss = { showSearchDialog = false },
            onConfirm = { opts ->
                showSearchDialog = false
                runSearch(opts)
            }
        )
    }

    if (showFilterDialog) {
        DexStringFilterDialog(
            initialFilter = stringFilter,
            onDismiss = { showFilterDialog = false },
            onConfirm = { filter ->
                showFilterDialog = false
                stringFilter = filter
                loadStrings(append = false)
            }
        )
    }

    if (showSearchInResultsDialog) {
        DexStringFilterDialog(
            initialFilter = DexFilterOptions(),
            onDismiss = { showSearchInResultsDialog = false },
            onConfirm = { subFilter ->
                showSearchInResultsDialog = false
                if (subFilter.query.isNotBlank()) {
                    searchResults = searchResults.filter { hit ->
                        DexEditorTreeBuilder.matchesQuery(hit.detail, subFilter.query, subFilter.matchCase, subFilter.regex, subFilter.exactlyMatch) ||
                            DexEditorTreeBuilder.matchesQuery(hit.readableClass, subFilter.query, subFilter.matchCase, subFilter.regex, subFilter.exactlyMatch)
                    }
                    viewModel.showToast("Filtered to ${searchResults.size} result(s).")
                }
            }
        )
    }

    if (showReplaceDialog) {
        DexStringReplaceDialog(
            initialFind = replaceInitialFind,
            hasProjectWorkspace = linkedProject != null,
            onDismiss = { showReplaceDialog = false },
            onSearchAndOpenClass = { find ->
                showReplaceDialog = false
                activeTab = 2
                runSearch(DexSearchOptions(query = find, type = DexSearchType.STRING))
            },
            onReplaceStrings = { find, replace, matchCase ->
                val proj = linkedProject ?: return@DexStringReplaceDialog
                val loaded = container ?: return@DexStringReplaceDialog
                showReplaceDialog = false
                replacingStrings = true
                scope.launch {
                    val unpacked = File(proj.workspaceDir, "unpacked")
                    DexSmaliEngine.replaceStringInProjectDex(loaded, unpacked, find, replace, matchCase = matchCase, exactOnly = false)
                        .onSuccess { count ->
                            viewModel.showToast("Replaced string in $count class(es).")
                            loadDexContainer(initialDexNames)
                            loadStrings(append = false)
                        }
                        .onFailure { err ->
                            viewModel.showToast("Replace failed: ${err.message}")
                        }
                    replacingStrings = false
                }
            }
        )
    }

    editingStringValue?.let { original ->
        DexEditStringDialog(
            originalValue = original,
            hasProjectWorkspace = linkedProject != null,
            onDismiss = { editingStringValue = null },
            onSearch = { target ->
                editingStringValue = null
                activeTab = 2
                runSearch(DexSearchOptions(query = target, type = DexSearchType.STRING, exactlyMatch = true))
            },
            onSave = { updated ->
                editingStringValue = null
                if (updated == original) return@DexEditStringDialog
                val proj = linkedProject
                val loaded = container
                if (proj == null || loaded == null) {
                    viewModel.showToast("Read-only APK: tap the hammer icon to import as a Project Workspace before saving edits.")
                } else {
                    replacingStrings = true
                    scope.launch {
                        val unpacked = File(proj.workspaceDir, "unpacked")
                        DexSmaliEngine.replaceStringInProjectDex(loaded, unpacked, original, updated, matchCase = true, exactOnly = true)
                            .onSuccess { count ->
                                viewModel.showToast(
                                    if (count > 0) "Updated string in $count class(es)."
                                    else "No direct const-string instruction matched."
                                )
                                loadDexContainer(initialDexNames)
                                loadStrings(append = false)
                            }
                            .onFailure { err ->
                                viewModel.showToast("String update failed: ${err.message}")
                            }
                        replacingStrings = false
                    }
                }
            }
        )
    }
}

private fun highlightMatchText(
    source: String,
    query: String,
    highlightBg: Color,
    highlightFg: Color
): AnnotatedString = buildAnnotatedString {
    append(source)
    if (query.isBlank()) return@buildAnnotatedString
    var start = 0
    while (start < source.length) {
        val idx = source.indexOf(query, startIndex = start, ignoreCase = true)
        if (idx < 0) break
        addStyle(
            style = SpanStyle(
                background = highlightBg,
                color = highlightFg,
                fontWeight = FontWeight.SemiBold
            ),
            start = idx,
            end = (idx + query.length).coerceAtMost(source.length)
        )
        start = idx + query.length.coerceAtLeast(1)
    }
}

@Composable
private fun DexSectionHeader(
    title: String,
    trailingIcon: ImageVector? = null,
    trailingDesc: String? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DexEditorPalette.SectionHeaderBg)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = DexEditorPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        if (trailingIcon != null && onTrailingClick != null) {
            IconButton(onClick = onTrailingClick) {
                Icon(trailingIcon, contentDescription = trailingDesc, tint = DexEditorPalette.TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun DexActionRow(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = DexEditorPalette.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = DexEditorPalette.TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    HorizontalDivider(color = DexEditorPalette.Divider)
}

@Composable
private fun DexDrawerItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .background(if (selected) DexEditorPalette.AccentBlue.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) DexEditorPalette.AccentBlue else DexEditorPalette.TextSecondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            color = if (selected) DexEditorPalette.AccentBlue else DexEditorPalette.TextPrimary,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
        )
    }
}
