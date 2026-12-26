package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.niamo.nmanager.filesystem.ClipboardMode
import com.niamo.nmanager.filesystem.FileEntry
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.permissions.StoragePermissionManager
import com.niamo.nmanager.settings.LocalNStrings
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.settings.SortField
import com.niamo.nmanager.ui.FileSubTab
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import com.niamo.nmanager.ui.PaneState
import com.niamo.nmanager.ui.components.GridMenuAction
import com.niamo.nmanager.ui.components.MtApkMetadataDialog
import com.niamo.nmanager.ui.components.MtEntryIcon
import com.niamo.nmanager.ui.components.MtMultiDexDialog
import com.niamo.nmanager.ui.components.NEntryIcon
import com.niamo.nmanager.ui.components.OpenWithChooserDialog
import com.niamo.nmanager.ui.components.TwoColumnActionMenuDialog
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MultiDexPromptState(
    val apkFile: File,
    val allDex: List<String>,
    val tappedDex: String
)

@Composable
fun FileManagerScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val subTab by viewModel.fileSubTab.collectAsStateWithLifecycle()
    val activePane by viewModel.activePane.collectAsStateWithLifecycle()
    val leftPane by viewModel.leftPane.collectAsStateWithLifecycle()
    val rightPane by viewModel.rightPane.collectAsStateWithLifecycle()
    val perms by viewModel.permissionSnapshot.collectAsStateWithLifecycle()
    val clipboard by viewModel.clipboard.collectAsStateWithLifecycle()
    val opProgress by viewModel.operationProgress.collectAsStateWithLifecycle()
    val archiveProgress by viewModel.archiveProgress.collectAsStateWithLifecycle()
    val semantic = LocalNManagerColors.current
    val strings = LocalNStrings.current

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.addSafMount(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPermissionsAndPrivileges()
    }

    val currentPaneState = if (activePane == PaneSide.LEFT) leftPane else rightPane
    BackHandler(
        enabled = subTab != FileSubTab.BROWSE ||
            currentPaneState.selectedIds.isNotEmpty() ||
            currentPaneState.searchResults != null ||
            currentPaneState.apkBrowse != null
    ) {
        when {
            subTab != FileSubTab.BROWSE -> viewModel.setFileSubTab(FileSubTab.BROWSE)
            currentPaneState.selectedIds.isNotEmpty() -> viewModel.clearSelection(activePane)
            currentPaneState.searchResults != null -> viewModel.clearSearch(activePane)
            currentPaneState.apkBrowse != null -> viewModel.navigateUp(activePane)
        }
    }

    var showCreateFolderFor by remember { mutableStateOf<PaneSide?>(null) }
    var showCreateFileFor by remember { mutableStateOf<PaneSide?>(null) }
    var renameTarget by remember { mutableStateOf<Pair<PaneSide, FileEntry>?>(null) }
    var batchRenameTargets by remember { mutableStateOf<Pair<PaneSide, List<FileEntry>>?>(null) }
    var deleteTargets by remember { mutableStateOf<Pair<PaneSide, List<FileEntry>>?>(null) }
    var archiveTargets by remember { mutableStateOf<Pair<PaneSide, List<FileEntry>>?>(null) }
    var propertiesTarget by remember { mutableStateOf<FileEntry?>(null) }

    var apkDialogTarget by remember { mutableStateOf<Pair<PaneSide, File>?>(null) }
    var multiDexPrompt by remember { mutableStateOf<MultiDexPromptState?>(null) }

    var showBottomAddMenu by remember { mutableStateOf(false) }
    var showSortSubMenu by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(semantic.paneBackground)) {
        // Slim Scoped Storage / SAF bar (non-blocking; disappears when granted)
        if (!perms.hasAllFilesAccess && subTab == FileSubTab.BROWSE) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        "Grant All Files Access or mount a SAF folder.",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = { safTreeLauncher.launch(null) },
                        modifier = Modifier.testTag("saf_mount_banner_btn")
                    ) { Text("SAF", style = MaterialTheme.typography.labelSmall) }
                    TextButton(
                        onClick = {
                            context.startActivity(StoragePermissionManager.buildAllFilesAccessIntent(context))
                        },
                        modifier = Modifier.testTag("grant_storage_btn")
                    ) { Text("Allow", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                }
            }
        }

        opProgress?.let { prog ->
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${prog.operationName}: ${prog.currentFile} (${prog.processedItems}/${prog.totalItems})", style = MaterialTheme.typography.labelMedium)
                        val fraction = if (prog.totalBytes > 0) (prog.bytesCopied.toFloat() / prog.totalBytes).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    IconButton(onClick = { viewModel.cancelFileOperation() }) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel operation")
                    }
                }
            }
        }

        archiveProgress?.let { prog ->
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${prog.taskLabel}: ${prog.currentEntry}", style = MaterialTheme.typography.labelMedium)
                        val fraction = if (prog.totalEntries > 0) (prog.processedEntries.toFloat() / prog.totalEntries).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    IconButton(onClick = { viewModel.cancelArchiveOperation() }) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel archive")
                    }
                }
            }
        }

        if (subTab != FileSubTab.BROWSE) {
            Surface(color = semantic.toolbarSurface, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.setFileSubTab(FileSubTab.BROWSE) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to file browser")
                    }
                    Text(subTab.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        when (subTab) {
            FileSubTab.BROWSE -> {
                if (settings.dualPaneEnabled) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        MtFilePaneColumn(
                            paneState = leftPane,
                            isActive = activePane == PaneSide.LEFT,
                            viewModel = viewModel,
                            onActivate = { viewModel.setActivePane(PaneSide.LEFT) },
                            onMountSaf = { safTreeLauncher.launch(null) },
                            onOpenApk = { apkFile -> apkDialogTarget = PaneSide.LEFT to apkFile },
                            onShowMultiDex = { apkFile, allDex, tapped ->
                                multiDexPrompt = MultiDexPromptState(apkFile, allDex, tapped)
                            },
                            onCreateFolder = { showCreateFolderFor = PaneSide.LEFT },
                            onRename = { renameTarget = PaneSide.LEFT to it },
                            onBatchRename = { batchRenameTargets = PaneSide.LEFT to it },
                            onDelete = { deleteTargets = PaneSide.LEFT to it },
                            onCompress = { archiveTargets = PaneSide.LEFT to it },
                            onProperties = { propertiesTarget = it },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        VerticalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        MtFilePaneColumn(
                            paneState = rightPane,
                            isActive = activePane == PaneSide.RIGHT,
                            viewModel = viewModel,
                            onActivate = { viewModel.setActivePane(PaneSide.RIGHT) },
                            onMountSaf = { safTreeLauncher.launch(null) },
                            onOpenApk = { apkFile -> apkDialogTarget = PaneSide.RIGHT to apkFile },
                            onShowMultiDex = { apkFile, allDex, tapped ->
                                multiDexPrompt = MultiDexPromptState(apkFile, allDex, tapped)
                            },
                            onCreateFolder = { showCreateFolderFor = PaneSide.RIGHT },
                            onRename = { renameTarget = PaneSide.RIGHT to it },
                            onBatchRename = { batchRenameTargets = PaneSide.RIGHT to it },
                            onDelete = { deleteTargets = PaneSide.RIGHT to it },
                            onCompress = { archiveTargets = PaneSide.RIGHT to it },
                            onProperties = { propertiesTarget = it },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                } else {
                    MtFilePaneColumn(
                        paneState = currentPaneState,
                        isActive = true,
                        viewModel = viewModel,
                        onActivate = {},
                        onMountSaf = { safTreeLauncher.launch(null) },
                        onOpenApk = { apkFile -> apkDialogTarget = activePane to apkFile },
                        onShowMultiDex = { apkFile, allDex, tapped ->
                            multiDexPrompt = MultiDexPromptState(apkFile, allDex, tapped)
                        },
                        onCreateFolder = { showCreateFolderFor = activePane },
                        onRename = { renameTarget = activePane to it },
                        onBatchRename = { batchRenameTargets = activePane to it },
                        onDelete = { deleteTargets = activePane to it },
                        onCompress = { archiveTargets = activePane to it },
                        onProperties = { propertiesTarget = it },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                // Bottom 5-icon MT Manager Navigation Bar (<, >, +, <->, ^)
                Surface(color = semantic.toolbarSurface, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val canGoBack = currentPaneState.backStack.isNotEmpty()
                            val canGoForward = currentPaneState.forwardStack.isNotEmpty()

                            IconButton(
                                onClick = { viewModel.navigateBackHistory(activePane) },
                                enabled = canGoBack,
                                modifier = Modifier.weight(1f).testTag("bottom_back_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Back",
                                    tint = if (canGoBack) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                            }

                            IconButton(
                                onClick = { viewModel.navigateForwardHistory(activePane) },
                                enabled = canGoForward,
                                modifier = Modifier.weight(1f).testTag("bottom_forward_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Forward",
                                    tint = if (canGoForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                            }

                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                IconButton(
                                    onClick = { showBottomAddMenu = true },
                                    modifier = Modifier.fillMaxWidth().testTag("bottom_add_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "New or Actions")
                                }
                                DropdownMenu(expanded = showBottomAddMenu, onDismissRequest = { showBottomAddMenu = false }) {
                                    if (currentPaneState.apkBrowse == null) {
                                        DropdownMenuItem(
                                            text = { Text(strings.newFolder) },
                                            leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                                            onClick = { showBottomAddMenu = false; showCreateFolderFor = activePane }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(strings.newFile) },
                                            leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null) },
                                            onClick = { showBottomAddMenu = false; showCreateFileFor = activePane }
                                        )
                                    }
                                    if (clipboard != null && currentPaneState.apkBrowse == null) {
                                        DropdownMenuItem(
                                            text = { Text("${strings.paste} (${clipboard!!.entries.size})") },
                                            leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                                            onClick = { showBottomAddMenu = false; viewModel.pasteClipboard(activePane) }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(strings.all) },
                                        leadingIcon = { Icon(Icons.Default.CheckBox, contentDescription = null) },
                                        onClick = { showBottomAddMenu = false; viewModel.selectAll(activePane) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(strings.sort) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null) },
                                        onClick = { showBottomAddMenu = false; showSortSubMenu = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Mount SAF Folder…") },
                                        leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                        onClick = { showBottomAddMenu = false; safTreeLauncher.launch(null) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(strings.refresh) },
                                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                        onClick = { showBottomAddMenu = false; viewModel.refreshPane(activePane) }
                                    )
                                }
                                DropdownMenu(expanded = showSortSubMenu, onDismissRequest = { showSortSubMenu = false }) {
                                    SortField.entries.forEach { field ->
                                        DropdownMenuItem(
                                            text = { Text("${field.label} (Asc)") },
                                            onClick = { showSortSubMenu = false; viewModel.setSortForPane(activePane, field, true) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("${field.label} (Desc)") },
                                            onClick = { showSortSubMenu = false; viewModel.setSortForPane(activePane, field, false) }
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = { viewModel.syncOppositePaneToActive() },
                                modifier = Modifier.weight(1f).testTag("bottom_sync_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = "Sync opposite pane")
                            }

                            IconButton(
                                onClick = { viewModel.navigateUp(activePane) },
                                modifier = Modifier.weight(1f).testTag("bottom_up_btn")
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Parent folder")
                            }
                        }
                    }
                }
            }

            FileSubTab.BOOKMARKS -> BookmarksTabContent(viewModel)
            FileSubTab.RECENT -> RecentFilesTabContent(viewModel)
            FileSubTab.TRASH -> TrashTabContent(viewModel)
            FileSubTab.STORAGE -> StorageAnalyzerTabContent(viewModel, leftPane.currentPath)
        }
    }

    // APK Metadata & Function Modal (Screen 2 / Screen 5 / Screen 1)
    apkDialogTarget?.let { (side, apkFile) ->
        MtApkMetadataDialog(
            apkFile = apkFile,
            installedApp = null,
            isInstalledMode = false,
            viewModel = viewModel,
            onDismiss = { apkDialogTarget = null },
            onViewInPane = { viewModel.openApkInPane(side, apkFile) }
        )
    }

    // MultiDex Modal (Screen 7)
    multiDexPrompt?.let { prompt ->
        MtMultiDexDialog(
            dexEntries = prompt.allDex,
            initialSelectedDex = prompt.tappedDex,
            onDismiss = { multiDexPrompt = null },
            onConfirm = { chosenDexList ->
                val targetApk = prompt.apkFile
                multiDexPrompt = null
                viewModel.openViewer(ActiveViewer.MultiDexActions(targetApk, chosenDexList))
            }
        )
    }

    // File Dialogs
    showCreateFolderFor?.let { side ->
        CreateEntryDialog(
            title = "New Folder",
            label = "Folder Name",
            onDismiss = { showCreateFolderFor = null },
            onConfirm = { name ->
                viewModel.createFolder(side, name)
                showCreateFolderFor = null
            }
        )
    }
    showCreateFileFor?.let { side ->
        CreateEntryDialog(
            title = "New File",
            label = "File Name (e.g. notes.txt, config.json)",
            onDismiss = { showCreateFileFor = null },
            onConfirm = { name ->
                viewModel.createFile(side, name)
                showCreateFileFor = null
            }
        )
    }
    renameTarget?.let { (side, entry) ->
        RenameDialog(
            currentName = entry.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                viewModel.renameEntry(side, entry, newName)
                renameTarget = null
            }
        )
    }
    batchRenameTargets?.let { (side, entries) ->
        BatchRenameDialog(
            entries = entries,
            onDismiss = { batchRenameTargets = null },
            onConfirm = { cfg ->
                viewModel.batchRename(side, entries, cfg)
                batchRenameTargets = null
            }
        )
    }
    deleteTargets?.let { (side, entries) ->
        ConfirmDeleteDialog(
            entries = entries,
            moveToTrashDefault = settings.moveDeletedToTrash,
            onDismiss = { deleteTargets = null },
            onConfirm = { permanent ->
                viewModel.deleteEntries(side, entries, permanent)
                deleteTargets = null
            }
        )
    }
    archiveTargets?.let { (side, entries) ->
        CreateArchiveDialog(
            selectedEntries = entries,
            defaultLevel = settings.defaultArchiveCompressionLevel,
            onDismiss = { archiveTargets = null },
            onConfirm = { fileName, format, level, pwd ->
                val pane = viewModel.getPaneFlow(side).value
                if (pane.isSaf || pane.apkBrowse != null) {
                    viewModel.showToast("Create archives in a local folder or N Manager Workspace.")
                } else {
                    val out = File(pane.currentPath, fileName)
                    val sources = entries.map { File(it.path) }
                    viewModel.createArchive(sources, out, format, level, pwd)
                    viewModel.clearSelection(side)
                }
                archiveTargets = null
            }
        )
    }
    propertiesTarget?.let { entry ->
        FilePropertiesDialog(
            entry = entry,
            onDismiss = { propertiesTarget = null },
            onOpenAsText = { viewModel.openInTextEditor(it) },
            onOpenAsHex = { viewModel.openViewer(ActiveViewer.HexEditor(it)) },
            onOpenAsApk = { viewModel.openViewer(ActiveViewer.ApkInspector(it)) },
            onOpenAsArchive = { viewModel.openViewer(ActiveViewer.ArchiveViewer(it)) },
            onOpenAsSqlite = { viewModel.openViewer(ActiveViewer.SqliteInspector(it)) },
            onOpenAsDex = { viewModel.openViewer(ActiveViewer.DexAnalyzer(it)) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MtFilePaneColumn(
    paneState: PaneState,
    isActive: Boolean,
    viewModel: NManagerViewModel,
    onActivate: () -> Unit,
    onMountSaf: () -> Unit,
    onOpenApk: (File) -> Unit,
    onShowMultiDex: (apkFile: File, allDex: List<String>, tappedDex: String) -> Unit,
    onCreateFolder: () -> Unit,
    onRename: (FileEntry) -> Unit,
    onBatchRename: (List<FileEntry>) -> Unit,
    onDelete: (List<FileEntry>) -> Unit,
    onCompress: (List<FileEntry>) -> Unit,
    onProperties: (FileEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val semantic = LocalNManagerColors.current
    val strings = LocalNStrings.current

    var searchInput by remember(paneState.side) { mutableStateOf(paneState.searchQuery) }
    var contextEntry by remember { mutableStateOf<FileEntry?>(null) }
    var openWithEntry by remember { mutableStateOf<FileEntry?>(null) }
    var cloneTargetApk by remember { mutableStateOf<File?>(null) }
    var addToApkRequest by remember { mutableStateOf<Triple<File, List<File>, String>?>(null) }

    val oppositePaneState by (if (paneState.side == PaneSide.LEFT) viewModel.rightPane else viewModel.leftPane)
        .collectAsStateWithLifecycle()
    val oppositeApkBrowse = oppositePaneState.apkBrowse

    val displayedEntries = paneState.searchResults ?: paneState.entries
    val selectedEntries = remember(displayedEntries, paneState.selectedIds) {
        displayedEntries.filter { it.id in paneState.selectedIds }
    }

    val paneBg = if (isActive) semantic.paneBackground else semantic.paneBackground.copy(alpha = 0.94f)

    Column(
        modifier = modifier
            .background(paneBg)
            .clickable(onClick = onActivate)
    ) {
        // Subtle 2dp active pane indicator line at the very top
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent)
        )

        if (paneState.isSearchVisible) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    placeholder = { Text(strings.searchHint, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { viewModel.runSearch(paneState.side, searchInput) }) {
                    Text(strings.search, fontSize = 12.sp)
                }
                IconButton(onClick = {
                    searchInput = ""
                    viewModel.clearSearch(paneState.side)
                }) {
                    Icon(Icons.Default.Close, contentDescription = "Close search")
                }
            }
        }

        if (selectedEntries.isNotEmpty() && paneState.apkBrowse == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${selectedEntries.size}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 6.dp))
                IconButton(onClick = { viewModel.transferToOppositePane(paneState.side, selectedEntries, move = false) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy to opposite pane")
                }
                IconButton(onClick = { viewModel.transferToOppositePane(paneState.side, selectedEntries, move = true) }) {
                    Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move to opposite pane")
                }
                IconButton(onClick = {
                    if (selectedEntries.size == 1) onRename(selectedEntries.first())
                    else onBatchRename(selectedEntries)
                }) {
                    Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename")
                }
                IconButton(onClick = { onCompress(selectedEntries) }) {
                    Icon(Icons.Default.Archive, contentDescription = "Compress archive")
                }
                IconButton(onClick = { onDelete(selectedEntries) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
                if (selectedEntries.size == 1) {
                    IconButton(onClick = { onProperties(selectedEntries.first()) }) {
                        Icon(Icons.Default.Info, contentDescription = "Properties")
                    }
                }
                IconButton(onClick = { viewModel.clearSelection(paneState.side) }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear selection")
                }
            }
        }

        when {
            paneState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(strings.loading, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            paneState.error != null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(paneState.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onMountSaf) { Text("Mount SAF") }
                    Spacer(Modifier.height(4.dp))
                    Button(onClick = {
                        viewModel.navigateTo(paneState.side, viewModel.fileRepo.appWorkspaceDir.absolutePath, false)
                    }) { Text(strings.workspace) }
                }
            }

            settings.gridViewEnabled -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(settings.gridColumns),
                    contentPadding = PaddingValues(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayedEntries, key = { it.id }) { entry ->
                        val selected = entry.id in paneState.selectedIds
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        onActivate()
                                        handleEntryClick(paneState, entry, viewModel, onOpenApk, onShowMultiDex)
                                    },
                                    onLongClick = {
                                        onActivate()
                                        contextEntry = entry
                                    }
                                )
                        ) {
                            Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                MtEntryIcon(entry.name, entry.isDirectory, entry.extension, size = 34.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(entry.name, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    // MT-style `..` Parent Directory row at top
                    if (paneState.searchResults == null) {
                        item(key = "__parent_up__") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable {
                                        onActivate()
                                        viewModel.navigateUp(paneState.side)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_n_folder_base),
                                    contentDescription = "Parent Directory",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "..",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                    }

                    if (displayedEntries.isEmpty()) {
                        item(key = "__empty__") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                Text(strings.emptyFolder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        items(displayedEntries, key = { it.id }) { entry ->
                            val selected = entry.id in paneState.selectedIds
                            MtFileRowItem(
                                entry = entry,
                                selected = selected,
                                isInsideApk = paneState.apkBrowse != null,
                                onClick = {
                                    onActivate()
                                    if (paneState.selectedIds.isNotEmpty() && paneState.apkBrowse == null) {
                                        viewModel.toggleSelection(paneState.side, entry.id)
                                    } else {
                                        handleEntryClick(paneState, entry, viewModel, onOpenApk, onShowMultiDex)
                                    }
                                },
                                onLongClick = {
                                    onActivate()
                                    contextEntry = entry
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                    }
                }
            }
        }
    }

    contextEntry?.let { entry ->
        val isInsideApk = paneState.apkBrowse != null
        val isApk = !entry.isDirectory && entry.extension.equals("apk", ignoreCase = true)
        val isArchive = !entry.isDirectory && entry.extension.lowercase() in setOf("zip", "7z", "tar", "gz", "bz2", "xz", "rar", "jar", "apk", "apks", "xapk")
        val entryFile = if (!entry.isSafDocument && !isInsideApk) File(entry.path) else null
        val copyArrow = if (paneState.side == PaneSide.RIGHT) "<- Copy" else "Copy ->"
        val moveArrow = if (paneState.side == PaneSide.RIGHT) "<- Move" else "Move ->"
        val linkArrow = if (paneState.side == PaneSide.RIGHT) "<- Link" else "Link ->"

        if (isInsideApk && paneState.apkBrowse != null) {
            val apkFile = paneState.apkBrowse.apkFile
            val addArrow = if (paneState.side == PaneSide.RIGHT) "<- Extract" else "Extract ->"
            val apkActions = listOf(
                GridMenuAction("add", addArrow, Icons.Default.Add, enabled = !entry.isDirectory) {
                    viewModel.openApkZipEntry(apkFile, entry) { allDex, tapped ->
                        onShowMultiDex(apkFile, allDex, tapped)
                    }
                },
                GridMenuAction("move", moveArrow, Icons.Default.ContentCut, enabled = false) {},
                GridMenuAction("link", linkArrow, Icons.Default.Link, enabled = false) {},
                GridMenuAction("rename", "Rename", Icons.Default.DriveFileRenameOutline, enabled = false) {},
                GridMenuAction("delete", "Delete", Icons.Default.Delete, isDestructive = true, enabled = false) {},
                GridMenuAction("compress", "Compress", Icons.Default.FolderZip, enabled = false) {},
                GridMenuAction("properties", "Properties", Icons.Default.Info) {
                    onProperties(entry)
                },
                GridMenuAction("share", "Share", Icons.Default.Share, enabled = false) {},
                GridMenuAction("open_with", "Open with…", Icons.Default.Archive) {
                    handleEntryClick(paneState, entry, viewModel, onOpenApk, onShowMultiDex)
                },
                GridMenuAction("bookmark", "Add to bookmarks", Icons.Default.BookmarkAdd, enabled = false) {},
            )
            TwoColumnActionMenuDialog(
                actions = apkActions,
                headerTitle = entry.name,
                headerSubtitle = "Inside ${apkFile.name}",
                onDismiss = { contextEntry = null },
                testTag = "apk_inner_context_menu"
            )
        } else {
            val addArrowLabel = if (paneState.side == PaneSide.RIGHT) "<- Add" else "Add ->"
            val actionMap = linkedMapOf<String, GridMenuAction>()
            if (oppositeApkBrowse != null && entryFile != null) {
                actionMap["add_to_apk"] = GridMenuAction("add_to_apk", addArrowLabel, Icons.Default.Add) {
                    val batch = if (selectedEntries.isNotEmpty() && selectedEntries.any { it.id == entry.id }) {
                        selectedEntries.filter { !it.isSafDocument }.map { File(it.path) }
                    } else {
                        listOf(entryFile)
                    }
                    addToApkRequest = Triple(oppositeApkBrowse.apkFile, batch, oppositeApkBrowse.innerDir)
                }
            }
            actionMap["copy"] = GridMenuAction("copy", copyArrow, Icons.Default.ContentCopy) {
                viewModel.transferToOppositePane(paneState.side, listOf(entry), move = false)
            }
            actionMap["move"] = GridMenuAction("move", moveArrow, Icons.Default.ContentCut) {
                viewModel.transferToOppositePane(paneState.side, listOf(entry), move = true)
            }
            actionMap["link"] = GridMenuAction("link", linkArrow, Icons.Default.Link) {
                viewModel.linkToOppositePane(paneState.side, entry)
            }
            actionMap["rename"] = GridMenuAction("rename", "Rename", Icons.Default.DriveFileRenameOutline) {
                onRename(entry)
            }
            actionMap["delete"] = GridMenuAction("delete", "Delete", Icons.Default.Delete, isDestructive = true) {
                onDelete(listOf(entry))
            }
            actionMap["compress"] = GridMenuAction("compress", "Compress", Icons.Default.FolderZip) {
                onCompress(listOf(entry))
            }
            actionMap["properties"] = GridMenuAction("properties", "Properties", Icons.Default.Info) {
                onProperties(entry)
            }
            actionMap["share"] = GridMenuAction("share", "Share", Icons.Default.Share) {
                if (entry.isDirectory) {
                    viewModel.showToast("Compress a folder before sharing.")
                } else {
                    runCatching {
                        context.startActivity(Intent.createChooser(viewModel.fileRepo.buildShareIntent(entry), "Share ${entry.name}"))
                    }.onFailure { viewModel.showToast("Share failed: ${it.message}") }
                }
            }
            actionMap["extract_to"] = GridMenuAction("extract_to", "Extract to…", Icons.Default.Unarchive) {
                if (entryFile != null && isArchive) {
                    val destDir = File(NManagerStorage.extractedApkDir(context), entryFile.nameWithoutExtension)
                    destDir.mkdirs()
                    viewModel.extractArchive(entryFile, destDir)
                } else {
                    viewModel.showToast("Select a ZIP/APK/archive file to extract.")
                }
            }
            actionMap["sign_file"] = GridMenuAction("sign_file", "Sign file", Icons.Default.Draw) {
                if (isApk && entryFile != null) {
                    viewModel.openViewer(ActiveViewer.ApkSignerTool(entryFile))
                } else {
                    viewModel.showToast("Only APK files can be signed with APK Signer.")
                }
            }
            actionMap["open_with"] = GridMenuAction("open_with", "Open with…", Icons.Default.Archive) {
                openWithEntry = entry
            }
            actionMap["bookmark"] = GridMenuAction("bookmark", "Add to bookmarks", Icons.Default.BookmarkAdd) {
                viewModel.addBookmark(entry, favorite = true)
            }
            val orderedIds = SettingsPreferencesRepository.parseActionMenuOrder(settings.actionMenuOrderCsv)
            val orderedActions = buildList {
                actionMap["add_to_apk"]?.let { add(it) }
                addAll(orderedIds.mapNotNull { actionMap[it] })
            }
            TwoColumnActionMenuDialog(
                actions = orderedActions,
                onDismiss = { contextEntry = null },
                testTag = "file_long_press_menu"
            )
        }
    }

    openWithEntry?.let { entry ->
        val entryFile = if (!entry.isSafDocument) File(entry.path) else null
        val isApk = !entry.isDirectory && entry.extension.equals("apk", ignoreCase = true)
        val options = buildList<Pair<String, () -> Unit>> {
            if (isApk && entryFile != null) {
                add("APK Info Modal" to { onOpenApk(entryFile) })
                add("View Contents in Pane" to { viewModel.openApkInPane(paneState.side, entryFile) })
                add("DEX Editor plus" to { viewModel.openViewer(ActiveViewer.DexAnalyzer(entryFile)) })
                add("Manifest Editor" to { viewModel.openViewer(ActiveViewer.ManifestEditor(entryFile)) })
                add("ARSC / Resources Inspector" to { viewModel.openViewer(ActiveViewer.ApkInspector(entryFile, initialTab = 2)) })
                add("Clone APK" to { cloneTargetApk = entryFile })
                add("Optimize APK" to { viewModel.openViewer(ActiveViewer.OptimizeApkTool(entryFile)) })
                add("APK Action Workspace" to { viewModel.openViewer(ActiveViewer.ApkActionWorkspace(entryFile)) })
            }
            if (entryFile != null && !entry.isDirectory) {
                add("Text Editor" to { viewModel.openInTextEditor(entryFile) })
                add("HEX Editor" to { viewModel.openViewer(ActiveViewer.HexEditor(entryFile)) })
                add("Compare With…" to { viewModel.openViewer(ActiveViewer.CompareTool(leftFile = entryFile)) })
            }
            add("Select / Multi-select" to { viewModel.toggleSelection(paneState.side, entry.id) })
            add("System Open" to {
                runCatching {
                    val intent = viewModel.fileRepo.buildShareIntent(entry).apply {
                        action = Intent.ACTION_VIEW
                    }
                    context.startActivity(Intent.createChooser(intent, "Open ${entry.name}"))
                }.onFailure { viewModel.showToast("No compatible app found.") }
            })
        }
        OpenWithChooserDialog(
            title = entry.name,
            options = options,
            onDismiss = { openWithEntry = null }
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

    addToApkRequest?.let { (targetApk, sources, destDir) ->
        com.niamo.nmanager.ui.components.MtAddToApkDialog(
            targetApk = targetApk,
            sources = sources,
            initialDestinationPath = destDir,
            onDismiss = { addToApkRequest = null },
            onCompleted = { outputApk ->
                viewModel.refreshPane(paneState.side)
                if (oppositePaneState.apkBrowse != null) {
                    viewModel.openApkInPane(oppositePaneState.side, outputApk)
                } else {
                    viewModel.refreshPane(oppositePaneState.side)
                }
            },
            onMessage = { viewModel.showToast(it) }
        )
    }
}

private fun handleEntryClick(
    paneState: PaneState,
    entry: FileEntry,
    viewModel: NManagerViewModel,
    onOpenApk: (File) -> Unit,
    onShowMultiDex: (apkFile: File, allDex: List<String>, tappedDex: String) -> Unit
) {
    val apkBrowse = paneState.apkBrowse
    if (apkBrowse != null) {
        viewModel.openApkZipEntry(apkBrowse.apkFile, entry) { allDex, tapped ->
            onShowMultiDex(apkBrowse.apkFile, allDex, tapped)
        }
        return
    }
    if (!entry.isDirectory && !entry.isSafDocument && entry.extension.equals("apk", ignoreCase = true)) {
        onOpenApk(File(entry.path))
        return
    }
    viewModel.openEntry(entry)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MtFileRowItem(
    entry: FileEntry,
    selected: Boolean,
    isInsideApk: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val isApk = !entry.isDirectory && !isInsideApk && entry.extension.equals("apk", ignoreCase = true)
    val apkIcon by produceState<Bitmap?>(initialValue = null, entry.path, entry.lastModifiedMillis, entry.sizeBytes, isApk) {
        if (isApk && !entry.isSafDocument) {
            value = withContext(Dispatchers.IO) {
                loadApkFileIcon(context, entry.path)
            }
        }
    }

    val dateStr = remember(entry.lastModifiedMillis) {
        runCatching {
            SimpleDateFormat("yy-MM-dd HH:mm", Locale.US).format(Date(entry.lastModifiedMillis))
        }.getOrDefault("")
    }
    val subText = if (entry.isDirectory) {
        dateStr
    } else {
        "$dateStr  ${formatCompactSize(entry.sizeBytes)}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (apkIcon != null) {
            Image(
                bitmap = apkIcon!!.asImageBitmap(),
                contentDescription = entry.name,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
        } else {
            MtEntryIcon(
                name = entry.name,
                isDirectory = entry.isDirectory,
                extension = entry.extension,
                size = 30.dp
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subText.isNotBlank()) {
                Text(
                    text = subText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatCompactSize(bytes: Long): String {
    if (bytes < 1024L) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.2fK", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2fM", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2fG", gb)
}

private fun loadApkFileIcon(context: android.content.Context, apkPath: String): Bitmap? {
    val file = File(apkPath)
    if (!file.exists()) return null
    com.niamo.nmanager.apk.ApkIconCache.get(file)?.let { return it }
    return runCatching {
        val resolved = com.niamo.nmanager.apk.ApkLauncherIconResolver.extractBestIconFromApk(
            context = context,
            apkFile = file,
            preferDirectRaster = true
        )
        resolved.bitmap?.also { bmp ->
            com.niamo.nmanager.apk.ApkIconCache.put(file, bmp)
        }
    }.getOrNull()
}

@Composable
private fun BookmarksTabContent(viewModel: NManagerViewModel) {
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    if (bookmarks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No bookmarks yet. Long-press any folder or file and tap Add Bookmark.", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(bookmarks, key = { it.id }) { bm ->
            Card(
                onClick = {
                    val f = File(bm.path)
                    if (bm.isSafUri || f.isDirectory) {
                        viewModel.navigateTo(viewModel.activePane.value, bm.path, bm.isSafUri)
                        viewModel.setFileSubTab(FileSubTab.BROWSE)
                    } else if (f.exists()) {
                        viewModel.routeFileToViewer(f)
                    }
                }
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    NEntryIcon(
                        name = bm.title,
                        isDirectory = bm.category == "folder",
                        extension = bm.category,
                        isHidden = false,
                        colorful = settings.colorfulFolderIcons,
                        iconStyle = settings.iconStyle
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(bm.title, style = MaterialTheme.typography.titleSmall)
                        Text(bm.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { viewModel.toggleBookmarkFavorite(bm) }) {
                        Icon(if (bm.isFavorite) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = "Toggle favorite", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { viewModel.deleteBookmark(bm) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove bookmark")
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentFilesTabContent(viewModel: NManagerViewModel) {
    val recents by viewModel.recentFiles.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val strings = LocalNStrings.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${strings.recentFiles} (${recents.size})", style = MaterialTheme.typography.titleSmall)
            if (recents.isNotEmpty()) {
                TextButton(onClick = { viewModel.clearRecentFiles() }) { Text(strings.clear) }
            }
        }
        if (recents.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(strings.noResults, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(recents, key = { it.path }) { item ->
                    Card(onClick = {
                        val f = File(item.path)
                        if (f.exists()) viewModel.routeFileToViewer(f) else viewModel.showToast("File no longer exists on disk")
                    }) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            NEntryIcon(
                                name = item.name,
                                isDirectory = false,
                                extension = item.name.substringAfterLast('.', ""),
                                isHidden = false,
                                colorful = settings.colorfulFolderIcons,
                                iconStyle = settings.iconStyle
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${FileManagerRepository.formatSize(item.sizeBytes)} • ${FileManagerRepository.formatDate(item.lastAccessedAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashTabContent(viewModel: NManagerViewModel) {
    val trash by viewModel.trashEntries.collectAsStateWithLifecycle()
    val strings = LocalNStrings.current
    var confirmEmpty by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${strings.recycleBin} (${trash.size})", style = MaterialTheme.typography.titleSmall)
            if (trash.isNotEmpty()) {
                OutlinedButton(onClick = { confirmEmpty = true }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.clear)
                }
            }
        }
        if (trash.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(strings.emptyFolder, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(trash, key = { it.id }) { item ->
                    Card {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Original: ${item.originalPath}\n${FileManagerRepository.formatSize(item.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.restoreTrashItem(item) }) {
                                Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore ${item.name}", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(strings.recycleBin) },
            text = { Text("Permanently remove all ${trash.size} trashed items from disk?") },
            confirmButton = {
                Button(onClick = { viewModel.emptyTrash(); confirmEmpty = false }) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun StorageAnalyzerTabContent(viewModel: NManagerViewModel, currentPath: String) {
    val report by viewModel.storageReport.collectAsStateWithLifecycle()
    val analyzing by viewModel.isAnalyzingStorage.collectAsStateWithLifecycle()
    val strings = LocalNStrings.current

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(strings.storageAnalyzer, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Button(
                onClick = { viewModel.runStorageAnalysis(currentPath) },
                enabled = !analyzing,
                modifier = Modifier.testTag("run_storage_analysis_btn")
            ) {
                Text(if (analyzing) strings.loading else strings.refresh)
            }
        }
        Text("Target: $currentPath", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
        if (analyzing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        report?.let { rep ->
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Volume: ${FileManagerRepository.formatSize(rep.usedBytes)} used / ${FileManagerRepository.formatSize(rep.totalBytes)} total", style = MaterialTheme.typography.titleSmall)
                            Text("Free: ${FileManagerRepository.formatSize(rep.freeBytes)} • ${rep.scannedFiles} files across ${rep.scannedFolders} folders", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                items(rep.categories) { cat ->
                    val ratio = if (rep.categories.sumOf { it.bytes } > 0) {
                        cat.bytes.toFloat() / rep.categories.sumOf { it.bytes }.toFloat()
                    } else 0f
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${cat.categoryName} (${cat.fileCount})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(FileManagerRepository.formatSize(cat.bytes), style = MaterialTheme.typography.labelMedium)
                        }
                        LinearProgressIndicator(progress = { ratio.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                }
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Largest Files", style = MaterialTheme.typography.titleSmall)
                }
                items(rep.largestFiles) { f ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(f.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(FileManagerRepository.formatSize(f.sizeBytes), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
