package com.niamo.nmanager.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.niamo.nmanager.NManagerApp
import com.niamo.nmanager.apk.ApkAnalyzerEngine
import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.archive.ArchiveEngine
import com.niamo.nmanager.archive.ArchiveEntryItem
import com.niamo.nmanager.archive.ArchiveFormat
import com.niamo.nmanager.archive.ArchiveInfo
import com.niamo.nmanager.archive.ArchiveProgress
import com.niamo.nmanager.database.ApkProjectEntity
import com.niamo.nmanager.database.BookmarkEntity
import com.niamo.nmanager.database.NetworkProfileEntity
import com.niamo.nmanager.database.RecentFileEntity
import com.niamo.nmanager.database.SafMountEntity
import com.niamo.nmanager.database.SavedRegexEntity
import com.niamo.nmanager.database.TrashEntryEntity
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.dex.LoadedDexContainer
import com.niamo.nmanager.editor.EditorTabState
import com.niamo.nmanager.editor.TextEditorEngine
import com.niamo.nmanager.filesystem.BatchRenameConfig
import com.niamo.nmanager.filesystem.ClipboardMode
import com.niamo.nmanager.filesystem.FileClipboard
import com.niamo.nmanager.filesystem.FileEntry
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.FileOperationProgress
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.filesystem.StorageAnalysisReport
import com.niamo.nmanager.filesystem.StorageRoot
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.permissions.PermissionStatusSnapshot
import com.niamo.nmanager.permissions.StoragePermissionManager
import com.niamo.nmanager.security.PrivilegedAccessManager
import com.niamo.nmanager.security.PrivilegedEnvironmentStatus
import com.niamo.nmanager.settings.NManagerSettings
import com.niamo.nmanager.settings.SortField
import com.niamo.nmanager.settings.StartupPathMode
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

enum class PaneSide { LEFT, RIGHT }

enum class FileSubTab(val label: String) {
    BROWSE("Browser"),
    BOOKMARKS("Bookmarks"),
    RECENT("Recent"),
    TRASH("Trash"),
    STORAGE("Analyzer")
}

data class ApkBrowseContext(
    val apkFile: File,
    val innerDir: String = ""
)

data class PaneHistoryEntry(
    val pathOrUri: String,
    val isSaf: Boolean,
    val apkBrowse: ApkBrowseContext? = null
)

data class VolumeStorageStats(
    val usedBytes: Long,
    val availableBytes: Long,
    val totalBytes: Long,
    val usedPercent: Int
)

data class PaneState(
    val side: PaneSide,
    val currentPath: String,
    val isSaf: Boolean = false,
    val rootPath: String,
    val apkBrowse: ApkBrowseContext? = null,
    val backStack: List<PaneHistoryEntry> = emptyList(),
    val forwardStack: List<PaneHistoryEntry> = emptyList(),
    val entries: List<FileEntry> = emptyList(),
    val folderCount: Int = 0,
    val fileCount: Int = 0,
    val selectedIds: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val searchQuery: String = "",
    val searchResults: List<FileEntry>? = null,
    val isSearchVisible: Boolean = false,
    val sortFieldOverride: SortField? = null,
    val sortAscendingOverride: Boolean? = null
)

class NManagerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NManagerApp
    val db = app.database
    val settingsRepo = app.settingsRepository
    val fileRepo = FileManagerRepository(application, db)
    val apkEngine = ApkAnalyzerEngine(application, db)

    val settings: StateFlow<NManagerSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NManagerSettings())

    val bookmarks: StateFlow<List<BookmarkEntity>> = db.bookmarkDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentFiles: StateFlow<List<RecentFileEntity>> = db.recentFileDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashEntries: StateFlow<List<TrashEntryEntity>> = db.trashDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val apkProjects: StateFlow<List<ApkProjectEntity>> = db.apkProjectDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val networkProfiles: StateFlow<List<NetworkProfileEntity>> = db.networkProfileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedRegexes: StateFlow<List<SavedRegexEntity>> = db.savedRegexDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val safMounts: StateFlow<List<SafMountEntity>> = db.safMountDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _topSection = MutableStateFlow(TopSection.FILES)
    val topSection: StateFlow<TopSection> = _topSection.asStateFlow()

    private val _activeViewer = MutableStateFlow<ActiveViewer>(ActiveViewer.None)
    val activeViewer: StateFlow<ActiveViewer> = _activeViewer.asStateFlow()

    private val _viewerBackStack = ArrayDeque<Pair<ActiveViewer, TopSection>>()
    private val _backStackDepth = MutableStateFlow(0)
    val backStackDepth: StateFlow<Int> = _backStackDepth.asStateFlow()

    private val _fileSubTab = MutableStateFlow(FileSubTab.BROWSE)
    val fileSubTab: StateFlow<FileSubTab> = _fileSubTab.asStateFlow()

    private val _activePane = MutableStateFlow(PaneSide.LEFT)
    val activePane: StateFlow<PaneSide> = _activePane.asStateFlow()

    private val initialHome: String = run {
        val ext = android.os.Environment.getExternalStorageDirectory()
        if (ext != null && ext.exists() && ext.canRead()) ext.absolutePath else fileRepo.appWorkspaceDir.absolutePath
    }

    private val _leftPane = MutableStateFlow(
        PaneState(PaneSide.LEFT, currentPath = initialHome, rootPath = initialHome)
    )
    val leftPane: StateFlow<PaneState> = _leftPane.asStateFlow()

    private val _rightPane = MutableStateFlow(
        PaneState(
            PaneSide.RIGHT,
            currentPath = fileRepo.appWorkspaceDir.absolutePath,
            rootPath = fileRepo.appWorkspaceDir.absolutePath
        )
    )
    val rightPane: StateFlow<PaneState> = _rightPane.asStateFlow()

    private val _storageRoots = MutableStateFlow<List<StorageRoot>>(emptyList())
    val storageRoots: StateFlow<List<StorageRoot>> = _storageRoots.asStateFlow()

    private val _permissionSnapshot = MutableStateFlow(StoragePermissionManager.inspect(application))
    val permissionSnapshot: StateFlow<PermissionStatusSnapshot> = _permissionSnapshot.asStateFlow()

    private val _privilegedStatus = MutableStateFlow(PrivilegedAccessManager.inspectEnvironment(application))
    val privilegedStatus: StateFlow<PrivilegedEnvironmentStatus> = _privilegedStatus.asStateFlow()

    private val _clipboard = MutableStateFlow<FileClipboard?>(null)
    val clipboard: StateFlow<FileClipboard?> = _clipboard.asStateFlow()

    private val _operationProgress = MutableStateFlow<FileOperationProgress?>(null)
    val operationProgress: StateFlow<FileOperationProgress?> = _operationProgress.asStateFlow()

    private val _archiveProgress = MutableStateFlow<ArchiveProgress?>(null)
    val archiveProgress: StateFlow<ArchiveProgress?> = _archiveProgress.asStateFlow()

    private val _storageReport = MutableStateFlow<StorageAnalysisReport?>(null)
    val storageReport: StateFlow<StorageAnalysisReport?> = _storageReport.asStateFlow()

    private val _isAnalyzingStorage = MutableStateFlow(false)
    val isAnalyzingStorage: StateFlow<Boolean> = _isAnalyzingStorage.asStateFlow()

    private val _editorTabs = MutableStateFlow<List<EditorTabState>>(emptyList())
    val editorTabs: StateFlow<List<EditorTabState>> = _editorTabs.asStateFlow()

    private val _activeEditorTabId = MutableStateFlow<String?>(null)
    val activeEditorTabId: StateFlow<String?> = _activeEditorTabId.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var activeFileOpJob: Job? = null
    private var activeArchiveJob: Job? = null
    private var leftRefreshJob: Job? = null
    private var rightRefreshJob: Job? = null
    private var leftSearchJob: Job? = null
    private var rightSearchJob: Job? = null

    private val _storageInitState = MutableStateFlow<NManagerStorage.StorageInitState>(NManagerStorage.StorageInitState.Initializing)
    val storageInitState: StateFlow<NManagerStorage.StorageInitState> = _storageInitState.asStateFlow()

    init {
        com.niamo.nmanager.vip.VipManager.loadStatus(app)
        retryStorageInit()
        viewModelScope.launch(Dispatchers.IO) {
            val saved = runCatching { settingsRepo.settingsFlow.first() }.getOrNull()
            if (saved != null) {
                val leftTarget = runCatching { resolveStartupPath(saved.leftStartupPathMode, saved.lastLeftPath, initialHome) }.getOrDefault(initialHome)
                val rightTarget = runCatching { resolveStartupPath(saved.rightStartupPathMode, saved.lastRightPath, fileRepo.appWorkspaceDir.absolutePath) }.getOrDefault(fileRepo.appWorkspaceDir.absolutePath)
                withContext(Dispatchers.Main) {
                    if (leftTarget != _leftPane.value.currentPath) {
                        _leftPane.update { it.copy(currentPath = leftTarget, rootPath = leftTarget) }
                        refreshPane(PaneSide.LEFT)
                    }
                    if (rightTarget != _rightPane.value.currentPath) {
                        _rightPane.update { it.copy(currentPath = rightTarget, rootPath = rightTarget) }
                        refreshPane(PaneSide.RIGHT)
                    }
                }
            }
        }
        seedWorkspaceSampleFilesIfEmpty()
        viewModelScope.launch {
            safMounts.collectLatest { mounts ->
                _storageRoots.value = fileRepo.getAvailableStorageRoots(
                    mounts.map { it.uriString to it.displayName }
                )
            }
        }
        viewModelScope.launch {
            settings
                .map { s ->
                    listOf(
                        s.showHiddenFiles,
                        s.defaultSortField,
                        s.sortAscending,
                        s.foldersFirst,
                        s.showFolderItemCounts
                    )
                }
                .distinctUntilChanged()
                .collectLatest {
                    refreshPane(PaneSide.LEFT)
                    refreshPane(PaneSide.RIGHT)
                }
        }
    }

    fun retryStorageInit() {
        _storageInitState.value = NManagerStorage.StorageInitState.Initializing
        viewModelScope.launch(Dispatchers.IO) {
            val result = NManagerStorage.ensureStructureSafe(app)
            _storageInitState.value = result
            if (result is NManagerStorage.StorageInitState.Ready && result.layout.rejectedDirectories.isNotEmpty()) {
                val bad = result.layout.rejectedDirectories.keys.joinToString(", ")
                withContext(Dispatchers.Main) {
                    showToast("Storage recovered with fallback. Skipped: $bad")
                }
            }
        }
    }

    private fun seedWorkspaceSampleFilesIfEmpty() {
        viewModelScope.launch {
            val ws = fileRepo.appWorkspaceDir
            if (ws.listFiles().isNullOrEmpty()) {
                File(ws, "README.md").writeText(
                    """
                    # N Manager Workspace
                    Developed by Niamo

                    This private workspace is always readable and writable on all Android devices, even before granting All Files Access.
                    You can create folders, edit code, inspect hex, compress archives, or mount external folders via Storage Access Framework.
                    """.trimIndent()
                )
                File(ws, "sample_config.json").writeText(
                    """
                    {
                      "app": "N Manager",
                      "developer": "Niamo",
                      "offlineFirst": true,
                      "modules": ["FileManager", "Archive", "CodeEditor", "HexEditor", "ApkToolkit", "DexSmali", "Sqlite"]
                    }
                    """.trimIndent()
                )
            }
            refreshPane(PaneSide.LEFT)
            refreshPane(PaneSide.RIGHT)
        }
    }

    fun refreshPermissionsAndPrivileges() {
        _permissionSnapshot.value = StoragePermissionManager.inspect(app)
        _privilegedStatus.value = PrivilegedAccessManager.inspectEnvironment(app)
        val ext = android.os.Environment.getExternalStorageDirectory()
        if (ext != null && ext.exists() && ext.canRead() && _leftPane.value.currentPath == fileRepo.appWorkspaceDir.absolutePath) {
            navigateTo(PaneSide.LEFT, ext.absolutePath, false)
        } else {
            refreshPane(PaneSide.LEFT)
            refreshPane(PaneSide.RIGHT)
        }
    }

    fun clearNavigationStack() {
        _viewerBackStack.clear()
        _backStackDepth.value = 0
    }

    fun selectTopSection(section: TopSection) {
        if (section != TopSection.WORKSPACE && _activeViewer.value !is ActiveViewer.None) {
            clearNavigationStack()
            _activeViewer.value = ActiveViewer.None
        }
        _topSection.value = section
    }

    fun setFileSubTab(tab: FileSubTab) {
        _fileSubTab.value = tab
    }

    fun navigateToHomeDirectory() {
        clearNavigationStack()
        _activeViewer.value = ActiveViewer.None
        _topSection.value = TopSection.FILES
        _fileSubTab.value = FileSubTab.BROWSE
        navigateTo(_activePane.value, initialHome, isSaf = false)
    }

    fun navigateToInternalStorage() {
        val ext = android.os.Environment.getExternalStorageDirectory()
        val target = if (ext != null && ext.exists() && ext.canRead()) ext.absolutePath else fileRepo.appWorkspaceDir.absolutePath
        clearNavigationStack()
        _activeViewer.value = ActiveViewer.None
        _topSection.value = TopSection.FILES
        _fileSubTab.value = FileSubTab.BROWSE
        navigateTo(_activePane.value, target, isSaf = false)
    }

    fun navigateToDownloads() {
        val dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        val target = if (dl != null && dl.exists() && dl.canRead()) dl.absolutePath else fileRepo.appWorkspaceDir.absolutePath
        clearNavigationStack()
        _activeViewer.value = ActiveViewer.None
        _topSection.value = TopSection.FILES
        _fileSubTab.value = FileSubTab.BROWSE
        navigateTo(_activePane.value, target, isSaf = false)
        if (dl == null || !dl.canRead()) {
            showToast("Downloads requires storage access; opened Workspace")
        }
    }

    fun navigateToRootDirectory() {
        val target = if (File("/").canRead()) "/" else fileRepo.appWorkspaceDir.absolutePath
        clearNavigationStack()
        _activeViewer.value = ActiveViewer.None
        _topSection.value = TopSection.FILES
        _fileSubTab.value = FileSubTab.BROWSE
        navigateTo(_activePane.value, target, isSaf = false)
    }

    fun navigateToNManagerFolder() {
        clearNavigationStack()
        _activeViewer.value = ActiveViewer.None
        _topSection.value = TopSection.FILES
        _fileSubTab.value = FileSubTab.BROWSE
        viewModelScope.launch(Dispatchers.IO) {
            val state = NManagerStorage.ensureStructureSafe(app)
            _storageInitState.value = state
            val target = when (state) {
                is NManagerStorage.StorageInitState.Ready -> state.layout.rootDir.absolutePath
                is NManagerStorage.StorageInitState.Error -> {
                    withContext(Dispatchers.Main) { showToast(state.message) }
                    fileRepo.appWorkspaceDir.absolutePath
                }
                NManagerStorage.StorageInitState.Initializing -> fileRepo.appWorkspaceDir.absolutePath
            }
            withContext(Dispatchers.Main) {
                navigateTo(_activePane.value, target, isSaf = false)
            }
        }
    }

    fun getVolumeStats(path: String): VolumeStorageStats {
        return runCatching {
            val f = File(path).let { if (it.exists()) it else fileRepo.appWorkspaceDir }
            val stat = android.os.StatFs(f.absolutePath)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val avail = stat.availableBytes.coerceAtLeast(0L)
            val used = (total - avail).coerceAtLeast(0L)
            val pct = ((used * 100L) / total).toInt().coerceIn(0, 100)
            VolumeStorageStats(used, avail, total, pct)
        }.getOrDefault(VolumeStorageStats(0L, 0L, 1L, 0))
    }

    fun getStorageSummaryText(path: String): String {
        return runCatching {
            val f = File(path).let { if (it.exists()) it else fileRepo.appWorkspaceDir }
            val stat = android.os.StatFs(f.absolutePath)
            val free = FileManagerRepository.formatSize(stat.availableBytes)
            val total = FileManagerRepository.formatSize(stat.totalBytes)
            "$free/$total"
        }.getOrDefault("")
    }

    fun setActivePane(side: PaneSide) {
        _activePane.value = side
    }

    fun getPaneFlow(side: PaneSide): StateFlow<PaneState> = if (side == PaneSide.LEFT) _leftPane else _rightPane

    fun currentPaneState(): PaneState = if (_activePane.value == PaneSide.LEFT) _leftPane.value else _rightPane.value

    fun oppositePaneState(): PaneState = if (_activePane.value == PaneSide.LEFT) _rightPane.value else _leftPane.value

    fun navigateTo(side: PaneSide, pathOrUri: String, isSaf: Boolean) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { prev ->
            val pushed = PaneHistoryEntry(prev.currentPath, prev.isSaf, prev.apkBrowse)
            val nextBack = if (prev.currentPath == pathOrUri && prev.isSaf == isSaf && prev.apkBrowse == null) {
                prev.backStack
            } else {
                (prev.backStack + pushed).takeLast(30)
            }
            prev.copy(
                currentPath = pathOrUri,
                isSaf = isSaf,
                apkBrowse = null,
                backStack = nextBack,
                forwardStack = emptyList(),
                selectedIds = emptySet(),
                searchResults = null,
                searchQuery = "",
                error = null
            )
        }
        refreshPane(side)
        if (!isSaf) {
            viewModelScope.launch {
                settingsRepo.update {
                    if (side == PaneSide.LEFT) it.copy(lastLeftPath = pathOrUri)
                    else it.copy(lastRightPath = pathOrUri)
                }
            }
        }
    }

    private fun resolveStartupPath(modeName: String, lastPath: String, fallback: String): String {
        val mode = runCatching { StartupPathMode.valueOf(modeName) }.getOrDefault(StartupPathMode.LAST_PATH)
        val candidate = when (mode) {
            StartupPathMode.LAST_PATH -> lastPath.takeIf { it.isNotBlank() } ?: fallback
            StartupPathMode.HOME -> initialHome
            StartupPathMode.INTERNAL_STORAGE -> android.os.Environment.getExternalStorageDirectory()?.absolutePath ?: fallback
            StartupPathMode.DOWNLOADS -> android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)?.absolutePath ?: fallback
            StartupPathMode.NMANAGER_FOLDER -> when (val st = NManagerStorage.ensureStructureSafe(app)) {
                is NManagerStorage.StorageInitState.Ready -> st.layout.rootDir.absolutePath
                else -> fallback
            }
            StartupPathMode.WORKSPACE -> fileRepo.appWorkspaceDir.absolutePath
        }
        val f = File(candidate)
        return if (f.exists() && f.isDirectory && f.canRead()) f.absolutePath else fallback
    }

    fun openApkInPane(side: PaneSide, apkFile: File) {
        navigateInApkPane(side, apkFile, "")
    }

    fun navigateInApkPane(side: PaneSide, apkFile: File, innerDir: String) {
        val normalized = innerDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val displayPath = "${apkFile.absolutePath}/$normalized"
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { prev ->
            val pushed = PaneHistoryEntry(prev.currentPath, prev.isSaf, prev.apkBrowse)
            val nextBack = (prev.backStack + pushed).takeLast(30)
            prev.copy(
                currentPath = displayPath,
                isSaf = false,
                apkBrowse = ApkBrowseContext(apkFile, normalized),
                backStack = nextBack,
                forwardStack = emptyList(),
                selectedIds = emptySet(),
                searchResults = null,
                searchQuery = "",
                error = null
            )
        }
        refreshPane(side)
    }

    fun navigateBackHistory(side: PaneSide): Boolean {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        val cur = flow.value
        val target = cur.backStack.lastOrNull() ?: return false
        val forwardEntry = PaneHistoryEntry(cur.currentPath, cur.isSaf, cur.apkBrowse)
        flow.update { prev ->
            prev.copy(
                currentPath = target.pathOrUri,
                isSaf = target.isSaf,
                apkBrowse = target.apkBrowse,
                backStack = prev.backStack.dropLast(1),
                forwardStack = (prev.forwardStack + forwardEntry).takeLast(30),
                selectedIds = emptySet(),
                searchResults = null,
                searchQuery = "",
                error = null
            )
        }
        refreshPane(side)
        return true
    }

    fun navigateForwardHistory(side: PaneSide): Boolean {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        val cur = flow.value
        val target = cur.forwardStack.lastOrNull() ?: return false
        val backEntry = PaneHistoryEntry(cur.currentPath, cur.isSaf, cur.apkBrowse)
        flow.update { prev ->
            prev.copy(
                currentPath = target.pathOrUri,
                isSaf = target.isSaf,
                apkBrowse = target.apkBrowse,
                backStack = (prev.backStack + backEntry).takeLast(30),
                forwardStack = prev.forwardStack.dropLast(1),
                selectedIds = emptySet(),
                searchResults = null,
                searchQuery = "",
                error = null
            )
        }
        refreshPane(side)
        return true
    }

    fun syncOppositePaneToActive() {
        val active = currentPaneState()
        val targetSide = if (_activePane.value == PaneSide.LEFT) PaneSide.RIGHT else PaneSide.LEFT
        val apkCtx = active.apkBrowse
        if (apkCtx != null) {
            navigateInApkPane(targetSide, apkCtx.apkFile, apkCtx.innerDir)
        } else {
            navigateTo(targetSide, active.currentPath, active.isSaf)
        }
        showToast("Synced opposite pane to active location")
    }

    fun navigateUp(side: PaneSide): Boolean {
        val state = getPaneFlow(side).value
        if (state.searchResults != null) {
            clearSearch(side)
            return true
        }
        val apkCtx = state.apkBrowse
        if (apkCtx != null) {
            val clean = apkCtx.innerDir.trimEnd('/')
            if (clean.isEmpty()) {
                val parent = apkCtx.apkFile.parentFile ?: return false
                navigateTo(side, parent.absolutePath, false)
            } else {
                val parentInner = if ('/' in clean) clean.substringBeforeLast('/') else ""
                navigateInApkPane(side, apkCtx.apkFile, parentInner)
            }
            return true
        }
        if (state.isSaf) return false
        val current = File(state.currentPath)
        val parent = current.parentFile ?: return false
        if (!parent.canRead()) return false
        navigateTo(side, parent.absolutePath, false)
        return true
    }

    fun refreshPane(side: PaneSide) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        val state = flow.value
        val s = settings.value
        if (side == PaneSide.LEFT) leftRefreshJob?.cancel() else rightRefreshJob?.cancel()
        val job = viewModelScope.launch {
            flow.update { it.copy(isLoading = true, error = null) }
            val apkCtx = state.apkBrowse
            if (apkCtx != null) {
                val result = listApkDirectoryEntries(apkCtx.apkFile, apkCtx.innerDir)
                result.onSuccess { entries ->
                    flow.update {
                        it.copy(
                            entries = entries,
                            folderCount = entries.count { e -> e.isDirectory },
                            fileCount = entries.count { e -> !e.isDirectory },
                            isLoading = false,
                            error = null
                        )
                    }
                }.onFailure { err ->
                    flow.update { it.copy(entries = emptyList(), folderCount = 0, fileCount = 0, isLoading = false, error = err.message ?: "Unable to read APK") }
                }
            } else {
                val result = fileRepo.listDirectory(
                    pathOrUri = state.currentPath,
                    isSaf = state.isSaf,
                    showHidden = s.showHiddenFiles,
                    sortField = state.sortFieldOverride ?: s.defaultSortField,
                    ascending = state.sortAscendingOverride ?: s.sortAscending,
                    foldersFirst = s.foldersFirst,
                    includeFolderCounts = s.showFolderItemCounts
                )
                result.onSuccess { entries ->
                    flow.update {
                        it.copy(
                            entries = entries,
                            folderCount = entries.count { e -> e.isDirectory },
                            fileCount = entries.count { e -> !e.isDirectory },
                            isLoading = false,
                            error = null
                        )
                    }
                }.onFailure { err ->
                    flow.update { it.copy(entries = emptyList(), folderCount = 0, fileCount = 0, isLoading = false, error = err.message ?: "Unable to read directory") }
                }
            }
        }
        if (side == PaneSide.LEFT) leftRefreshJob = job else rightRefreshJob = job
    }

    private suspend fun listApkDirectoryEntries(apkFile: File, innerDir: String): Result<List<FileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val prefix = innerDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
            val seenDirs = linkedMapOf<String, Long>()
            val files = mutableListOf<FileEntry>()
            val apkMtime = apkFile.lastModified()

            ZipFile(apkFile).use { zip ->
                val eEnum = zip.entries()
                while (eEnum.hasMoreElements()) {
                    val ze = eEnum.nextElement()
                    val name = ze.name
                    if (!name.startsWith(prefix)) continue
                    val rel = name.removePrefix(prefix)
                    if (rel.isEmpty()) continue
                    val slashIdx = rel.indexOf('/')
                    if (slashIdx >= 0) {
                        val subDirName = rel.substring(0, slashIdx)
                        if (subDirName.isNotEmpty() && !seenDirs.containsKey(subDirName)) {
                            seenDirs[subDirName] = if (ze.time > 0) ze.time else apkMtime
                        }
                    } else if (!ze.isDirectory) {
                        val fullEntryPath = "$prefix$rel"
                        val ext = rel.substringAfterLast('.', "")
                        files += FileEntry(
                            id = "apk://$fullEntryPath",
                            name = rel,
                            path = fullEntryPath,
                            isDirectory = false,
                            sizeBytes = ze.size.coerceAtLeast(0L),
                            lastModifiedMillis = if (ze.time > 0) ze.time else apkMtime,
                            extension = ext,
                            mimeType = "application/octet-stream",
                            isHidden = rel.startsWith("."),
                            canRead = true,
                            canWrite = false
                        )
                    }
                }
            }

            val dirEntries = seenDirs.entries.sortedBy { it.key.lowercase() }.map { (dirName, ts) ->
                val dirPath = "$prefix$dirName/"
                FileEntry(
                    id = "apk://$dirPath",
                    name = dirName,
                    path = dirPath,
                    isDirectory = true,
                    sizeBytes = 0L,
                    lastModifiedMillis = ts,
                    extension = "",
                    mimeType = "inode/directory",
                    isHidden = dirName.startsWith("."),
                    canRead = true,
                    canWrite = false
                )
            }
            dirEntries + files.sortedBy { it.name.lowercase() }
        }
    }

    fun openApkZipEntry(
        apkFile: File,
        entry: FileEntry,
        onShowMultiDex: (allDex: List<String>, tappedDex: String) -> Unit
    ) {
        if (entry.isDirectory) {
            navigateInApkPane(_activePane.value, apkFile, entry.path)
            return
        }
        val entryName = entry.path
        val lower = entryName.lowercase()
        when {
            lower == "androidmanifest.xml" -> openViewer(ActiveViewer.ManifestEditor(apkFile))
            lower == "resources.arsc" -> openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 2))
            lower.endsWith(".dex") && !entryName.contains('/') -> {
                viewModelScope.launch {
                    val dexList = withContext(Dispatchers.IO) {
                        runCatching {
                            ZipFile(apkFile).use { zip ->
                                zip.entries().toList()
                                    .filter { !it.isDirectory && !it.name.contains('/') && it.name.endsWith(".dex", ignoreCase = true) }
                                    .map { it.name }
                                    .sortedWith(compareBy<String> { it != "classes.dex" }.thenBy { it.length }.thenBy { it })
                            }
                        }.getOrDefault(listOf(entryName))
                    }
                    onShowMultiDex(dexList.ifEmpty { listOf(entryName) }, entryName)
                }
            }
            else -> {
                viewModelScope.launch {
                    val extracted = withContext(Dispatchers.IO) {
                        runCatching {
                            val cacheSub = File(app.cacheDir, "apk_view_${apkFile.nameWithoutExtension}").apply { mkdirs() }
                            val safeLeaf = entryName.replace('/', '_')
                            val out = File(cacheSub, safeLeaf)
                            var bytes = ZipFile(apkFile).use { zip ->
                                val ze = zip.getEntry(entryName) ?: throw IllegalStateException("Entry missing: $entryName")
                                zip.getInputStream(ze).readBytes()
                            }
                            if (lower.endsWith(".xml")) {
                                val resMap = runCatching {
                                    ZipFile(apkFile).use { z ->
                                        val arscEntry = z.getEntry("resources.arsc")
                                        if (arscEntry != null) {
                                            ArscParser.parse(z.getInputStream(arscEntry).readBytes()).getOrNull()?.idToRefMap ?: emptyMap()
                                        } else emptyMap()
                                    }
                                }.getOrDefault(emptyMap())
                                val decoded = AxmlParser.decodeXml(bytes, resMap).getOrNull()
                                if (decoded != null) {
                                    bytes = decoded.toByteArray(Charsets.UTF_8)
                                }
                            }
                            out.writeBytes(bytes)
                            out
                        }.getOrNull()
                    }
                    if (extracted != null) {
                        routeFileToViewer(extracted)
                    } else {
                        showToast("Unable to extract $entryName from APK")
                    }
                }
            }
        }
    }

    fun toggleSelection(side: PaneSide, entryId: String) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { st ->
            val next = if (entryId in st.selectedIds) st.selectedIds - entryId else st.selectedIds + entryId
            st.copy(selectedIds = next)
        }
    }

    fun selectAll(side: PaneSide) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { st ->
            val list = st.searchResults ?: st.entries
            st.copy(selectedIds = list.map { it.id }.toSet())
        }
    }

    fun clearSelection(side: PaneSide) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { it.copy(selectedIds = emptySet()) }
    }

    fun runSearch(side: PaneSide, query: String) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        val state = flow.value
        if (side == PaneSide.LEFT) leftSearchJob?.cancel() else rightSearchJob?.cancel()
        if (query.isBlank()) {
            clearSearch(side)
            return
        }
        flow.update { it.copy(searchQuery = query, isLoading = true) }
        val job = viewModelScope.launch {
            val hits = if (state.isSaf) {
                state.entries.filter { it.name.contains(query, ignoreCase = true) }
            } else {
                fileRepo.searchFiles(state.currentPath, query, settings.value.showHiddenFiles)
            }
            flow.update { it.copy(searchResults = hits, isLoading = false) }
        }
        if (side == PaneSide.LEFT) leftSearchJob = job else rightSearchJob = job
    }

    fun togglePaneSearch(side: PaneSide) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { st ->
            if (st.isSearchVisible) {
                st.copy(isSearchVisible = false, searchQuery = "", searchResults = null)
            } else {
                st.copy(isSearchVisible = true)
            }
        }
    }

    fun clearSearch(side: PaneSide) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { it.copy(searchQuery = "", searchResults = null, isSearchVisible = false) }
    }

    fun setSortForPane(side: PaneSide, field: SortField, ascending: Boolean) {
        val flow = if (side == PaneSide.LEFT) _leftPane else _rightPane
        flow.update { it.copy(sortFieldOverride = field, sortAscendingOverride = ascending) }
        refreshPane(side)
    }

    fun createFolder(side: PaneSide, name: String) {
        val st = getPaneFlow(side).value
        viewModelScope.launch {
            fileRepo.createFolder(st.currentPath, name, st.isSaf)
                .onSuccess {
                    showToast("Created folder '$name'")
                    refreshPane(side)
                }
                .onFailure { showToast(it.message ?: "Create folder failed") }
        }
    }

    fun createFile(side: PaneSide, name: String) {
        val st = getPaneFlow(side).value
        viewModelScope.launch {
            fileRepo.createFile(st.currentPath, name, st.isSaf)
                .onSuccess { entry ->
                    showToast("Created file '${entry.name}'")
                    refreshPane(side)
                }
                .onFailure { showToast(it.message ?: "Create file failed") }
        }
    }

    fun renameEntry(side: PaneSide, entry: FileEntry, newName: String) {
        viewModelScope.launch {
            fileRepo.renameEntry(entry, newName)
                .onSuccess {
                    showToast("Renamed to '$newName'")
                    clearSelection(side)
                    refreshPane(side)
                }
                .onFailure { showToast(it.message ?: "Rename failed") }
        }
    }

    fun batchRename(side: PaneSide, entries: List<FileEntry>, config: BatchRenameConfig) {
        viewModelScope.launch {
            fileRepo.batchRename(entries, config)
                .onSuccess { count ->
                    showToast("Renamed $count item(s)")
                    clearSelection(side)
                    refreshPane(side)
                }
                .onFailure { showToast(it.message ?: "Batch rename failed") }
        }
    }

    fun copyToClipboard(mode: ClipboardMode, entries: List<FileEntry>) {
        _clipboard.value = FileClipboard(mode, entries)
        showToast("${entries.size} item(s) ready to ${if (mode == ClipboardMode.COPY) "copy" else "move"}")
    }

    fun pasteClipboard(targetSide: PaneSide) {
        val clip = _clipboard.value ?: return
        val target = getPaneFlow(targetSide).value
        executeCopyOrMove(clip.entries, target.currentPath, target.isSaf, clip.mode == ClipboardMode.MOVE)
        if (clip.mode == ClipboardMode.MOVE) _clipboard.value = null
    }

    fun transferToOppositePane(fromSide: PaneSide, entries: List<FileEntry>, move: Boolean) {
        val destSide = if (fromSide == PaneSide.LEFT) PaneSide.RIGHT else PaneSide.LEFT
        val target = getPaneFlow(destSide).value
        executeCopyOrMove(entries, target.currentPath, target.isSaf, move)
    }

    fun linkToOppositePane(fromSide: PaneSide, entry: FileEntry) {
        val destSide = if (fromSide == PaneSide.LEFT) PaneSide.RIGHT else PaneSide.LEFT
        val target = getPaneFlow(destSide).value
        if (entry.isSafDocument || target.isSaf || target.apkBrowse != null) {
            showToast("Symbolic links require local filesystem folders on both panes.")
            return
        }
        viewModelScope.launch {
            val src = File(entry.path)
            val destLink = File(target.currentPath, src.name)
            fileRepo.createSymlink(src, destLink)
                .onSuccess {
                    showToast("Created link: ${destLink.name}")
                    refreshPane(destSide)
                }
                .onFailure { err ->
                    showToast(err.message ?: "Failed to create symbolic link")
                }
        }
    }

    private fun executeCopyOrMove(
        entries: List<FileEntry>,
        targetDirPath: String,
        targetIsSaf: Boolean,
        move: Boolean
    ) {
        activeFileOpJob?.cancel()
        activeFileOpJob = viewModelScope.launch {
            try {
                fileRepo.copyOrMoveEntries(
                    entries = entries,
                    targetDirPath = targetDirPath,
                    targetIsSaf = targetIsSaf,
                    move = move,
                    overwrite = !settings.value.confirmBeforeOverwrite
                ).collect { progress ->
                    _operationProgress.value = if (progress.isFinished) null else progress
                }
                showToast(if (move) "Move completed" else "Copy completed")
                refreshPane(PaneSide.LEFT)
                refreshPane(PaneSide.RIGHT)
            } catch (t: Throwable) {
                _operationProgress.value = null
                showToast(t.message ?: "Operation cancelled or failed")
            }
        }
    }

    fun cancelFileOperation() {
        activeFileOpJob?.cancel()
        _operationProgress.value = null
        showToast("File operation cancelled")
    }

    fun deleteEntries(side: PaneSide, entries: List<FileEntry>, permanent: Boolean) {
        viewModelScope.launch {
            val useTrash = !permanent && settings.value.moveDeletedToTrash
            fileRepo.deleteEntries(entries, moveToTrash = useTrash)
                .onSuccess { count ->
                    showToast(if (useTrash) "Moved $count item(s) to Trash" else "Permanently deleted $count item(s)")
                    clearSelection(side)
                    refreshPane(PaneSide.LEFT)
                    refreshPane(PaneSide.RIGHT)
                }
                .onFailure { showToast(it.message ?: "Delete failed") }
        }
    }

    fun restoreTrashItem(item: TrashEntryEntity) {
        viewModelScope.launch {
            fileRepo.restoreFromTrash(item)
                .onSuccess {
                    showToast("Restored ${item.name}")
                    refreshPane(PaneSide.LEFT)
                    refreshPane(PaneSide.RIGHT)
                }
                .onFailure { showToast(it.message ?: "Restore failed") }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            fileRepo.emptyTrash().onSuccess { showToast("Trash emptied") }
        }
    }

    fun addBookmark(entry: FileEntry, favorite: Boolean = false) {
        viewModelScope.launch {
            db.bookmarkDao().insert(
                BookmarkEntity(
                    title = entry.name,
                    path = entry.path,
                    isSafUri = entry.isSafDocument,
                    category = if (entry.isDirectory) "folder" else entry.extension.lowercase(),
                    isFavorite = favorite
                )
            )
            showToast("Bookmarked '${entry.name}'")
        }
    }

    fun addBookmarkForFile(file: File, label: String = file.name, favorite: Boolean = true) {
        viewModelScope.launch {
            db.bookmarkDao().insert(
                BookmarkEntity(
                    title = label,
                    path = file.absolutePath,
                    isSafUri = false,
                    category = if (file.isDirectory) "folder" else file.extension.lowercase(),
                    isFavorite = favorite
                )
            )
            showToast("Bookmarked '$label'")
        }
    }

    fun toggleBookmarkFavorite(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            db.bookmarkDao().update(bookmark.copy(isFavorite = !bookmark.isFavorite))
        }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch { db.bookmarkDao().delete(bookmark) }
    }

    fun clearRecentFiles() {
        viewModelScope.launch { db.recentFileDao().clearAll() }
    }

    fun addSafMount(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val doc = DocumentFile.fromTreeUri(app, uri)
            val name = doc?.name ?: uri.lastPathSegment ?: "Mounted Folder"
            db.safMountDao().insert(SafMountEntity(uri.toString(), name))
            navigateTo(_activePane.value, uri.toString(), isSaf = true)
            showToast("Mounted SAF folder: $name")
        }
    }

    fun removeSafMount(uriString: String) {
        viewModelScope.launch { db.safMountDao().deleteByUri(uriString) }
    }

    fun runStorageAnalysis(rootPath: String) {
        viewModelScope.launch {
            _isAnalyzingStorage.value = true
            runCatching { fileRepo.analyzeStorage(rootPath) }
                .onSuccess { _storageReport.value = it }
                .onFailure { showToast("Analysis failed: ${it.message}") }
            _isAnalyzingStorage.value = false
        }
    }

    fun createArchive(
        sources: List<File>,
        outputFile: File,
        format: ArchiveFormat,
        level: Int,
        password: String?
    ) {
        activeArchiveJob?.cancel()
        activeArchiveJob = viewModelScope.launch {
            try {
                ArchiveEngine.createArchive(sources, outputFile, format, level, password).collect { p ->
                    _archiveProgress.value = if (p.isFinished) null else p
                }
                showToast("Created ${outputFile.name}")
                refreshPane(PaneSide.LEFT)
                refreshPane(PaneSide.RIGHT)
            } catch (t: Throwable) {
                _archiveProgress.value = null
                showToast("Archive error: ${t.message}")
            }
        }
    }

    fun extractArchive(archiveFile: File, destDir: File) {
        activeArchiveJob?.cancel()
        activeArchiveJob = viewModelScope.launch {
            try {
                ArchiveEngine.extractArchive(archiveFile, destDir).collect { p ->
                    _archiveProgress.value = if (p.isFinished) null else p
                }
                showToast("Extracted to ${destDir.name}")
                refreshPane(PaneSide.LEFT)
                refreshPane(PaneSide.RIGHT)
            } catch (t: Throwable) {
                _archiveProgress.value = null
                showToast("Extract error: ${t.message}")
            }
        }
    }

    fun cancelArchiveOperation() {
        activeArchiveJob?.cancel()
        _archiveProgress.value = null
        showToast("Archive operation cancelled")
    }

    fun openEntry(entry: FileEntry) {
        if (entry.isDirectory) {
            navigateTo(_activePane.value, entry.path, entry.isSafDocument)
            return
        }
        viewModelScope.launch { fileRepo.recordRecent(entry) }

        if (entry.isSafDocument) {
            // Copy SAF document to cache workspace for tools needing random-access File
            viewModelScope.launch {
                val cached = copySafToTemp(entry)
                if (cached != null) routeFileToViewer(cached)
            }
            return
        }
        routeFileToViewer(File(entry.path))
    }

    private suspend fun copySafToTemp(entry: FileEntry): File? {
        val uri = entry.safUri ?: return null
        return runCatching {
            val dir = File(app.cacheDir, "saf_preview").apply { mkdirs() }
            val out = File(dir, entry.name)
            app.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
            out
        }.getOrElse {
            showToast("Failed to open SAF file: ${it.message}")
            null
        }
    }

    fun routeFileToViewer(file: File) {
        val ext = file.extension.lowercase()
        val viewer = when {
            ext == "apk" -> ActiveViewer.ApkActionWorkspace(file)
            ext == "dex" -> ActiveViewer.DexAnalyzer(file)
            ext in setOf("db", "sqlite", "sqlite3", "db3") -> ActiveViewer.SqliteInspector(file)
            ext in setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz4", "rar") ||
                file.name.lowercase().endsWith(".tar.gz") -> ActiveViewer.ArchiveViewer(file)
            ext in setOf("png", "jpg", "jpeg", "webp", "gif", "svg", "mp3", "wav", "aac", "flac", "ogg", "m4a", "mp4", "mkv", "webm") ->
                ActiveViewer.MediaViewer(file)
            ext in setOf(
                "txt", "xml", "json", "html", "htm", "css", "js", "ts", "kt", "kts", "java",
                "py", "smali", "md", "properties", "ini", "yaml", "yml", "csv", "log", "sh", "toml", "gradle"
            ) -> {
                openInTextEditor(file)
                ActiveViewer.TextEditor(file)
            }
            else -> ActiveViewer.HexEditor(file)
        }
        openViewer(viewer)
    }

    fun openVipGate(feature: com.niamo.nmanager.vip.VipFeature) {
        com.niamo.nmanager.vip.VipManager.requestUnlockForFeature(feature)
        showToast(com.niamo.nmanager.vip.VipManager.LOCKED_FEATURE_MESSAGE)
        openViewer(ActiveViewer.PurchaseVip)
    }

    fun openViewer(viewer: ActiveViewer, resetStack: Boolean = false) {
        val targetViewer = if (viewer !is ActiveViewer.PurchaseVip && !com.niamo.nmanager.vip.VipManager.isViewerAllowed(viewer)) {
            val req = com.niamo.nmanager.vip.VipManager.requiredFeatureForViewer(viewer)
            if (req != null) {
                com.niamo.nmanager.vip.VipManager.requestUnlockForFeature(req)
            }
            showToast(com.niamo.nmanager.vip.VipManager.LOCKED_FEATURE_MESSAGE)
            ActiveViewer.PurchaseVip
        } else {
            viewer
        }

        if (resetStack) {
            clearNavigationStack()
        } else {
            val currentViewer = _activeViewer.value
            val currentSection = _topSection.value
            if (currentViewer != targetViewer) {
                if (_viewerBackStack.size >= 24) _viewerBackStack.removeFirst()
                _viewerBackStack.addLast(currentViewer to currentSection)
                _backStackDepth.value = _viewerBackStack.size
            }
        }
        if (targetViewer is ActiveViewer.TextEditor && targetViewer.initialFile != null) {
            loadFileIntoTextEditor(targetViewer.initialFile, null)
        }
        _activeViewer.value = targetViewer
        _topSection.value = TopSection.WORKSPACE
    }

    fun closeViewer() {
        if (_viewerBackStack.isNotEmpty()) {
            val (prevViewer, prevSection) = _viewerBackStack.removeLast()
            _backStackDepth.value = _viewerBackStack.size
            _activeViewer.value = prevViewer
            _topSection.value = prevSection
        } else {
            _activeViewer.value = ActiveViewer.None
            _topSection.value = TopSection.FILES
        }
    }

    fun closeToRoot() {
        clearNavigationStack()
        _activeViewer.value = ActiveViewer.None
        _topSection.value = TopSection.FILES
    }

    fun openInTextEditor(file: File, encoding: String? = null) {
        val current = _activeViewer.value
        if (current !is ActiveViewer.TextEditor) {
            if (_viewerBackStack.size >= 24) _viewerBackStack.removeFirst()
            _viewerBackStack.addLast(current to _topSection.value)
            _backStackDepth.value = _viewerBackStack.size
        }
        loadFileIntoTextEditor(file, encoding)
        _activeViewer.value = ActiveViewer.TextEditor(file)
        _topSection.value = TopSection.WORKSPACE
    }

    private fun loadFileIntoTextEditor(file: File, encoding: String?) {
        val existing = _editorTabs.value.firstOrNull { it.filePath == file.absolutePath }
        if (existing != null) {
            _activeEditorTabId.value = existing.id
            return
        }
        viewModelScope.launch {
            TextEditorEngine.loadFile(file, encoding)
                .onSuccess { tab ->
                    _editorTabs.update { it + tab }
                    _activeEditorTabId.value = tab.id
                }
                .onFailure { err ->
                    showToast(err.message ?: "Unable to open text file")
                }
        }
    }

    fun updateEditorTab(updated: EditorTabState) {
        _editorTabs.update { tabs -> tabs.map { if (it.id == updated.id) updated else it } }
    }

    fun selectEditorTab(tabId: String) {
        _activeEditorTabId.value = tabId
    }

    fun closeEditorTab(tabId: String) {
        _editorTabs.update { tabs ->
            val next = tabs.filterNot { it.id == tabId }
            if (_activeEditorTabId.value == tabId) {
                _activeEditorTabId.value = next.lastOrNull()?.id
            }
            next
        }
    }

    fun saveEditorTab(tab: EditorTabState, targetFile: File = File(tab.filePath)) {
        viewModelScope.launch {
            TextEditorEngine.saveFileAtomically(targetFile, tab.text, tab.encodingName)
                .onSuccess {
                    updateEditorTab(
                        tab.copy(
                            filePath = targetFile.absolutePath,
                            title = targetFile.name,
                            isDirty = false
                        )
                    )
                    showToast("Saved ${targetFile.name}")
                    refreshPane(PaneSide.LEFT)
                    refreshPane(PaneSide.RIGHT)
                }
                .onFailure { showToast("Save failed: ${it.message}") }
        }
    }

    fun importApkProject(apkFile: File) {
        viewModelScope.launch {
            showToast("Importing APK workspace...")
            apkEngine.importAuthorizedProject(apkFile)
                .onSuccess { proj ->
                    showToast("Imported project: ${proj.name}")
                    openViewer(ActiveViewer.ApkProjects(initialProjectId = proj.id))
                }
                .onFailure { showToast("Import failed: ${it.message}") }
        }
    }

    fun showToast(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearToast() {
        _snackbarMessage.value = null
    }
}
