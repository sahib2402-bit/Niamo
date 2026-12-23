package com.niamo.nmanager.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.cleaner.AppStorageEntry
import com.niamo.nmanager.cleaner.CleanerFileCategory
import com.niamo.nmanager.cleaner.CleanerScanSnapshot
import com.niamo.nmanager.cleaner.CleanupHistoryEntry
import com.niamo.nmanager.cleaner.MessengerAnalysis
import com.niamo.nmanager.cleaner.NCleanerEngine
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val CLEANER_TABS = listOf(
    "Overview", "Junk", "Duplicates", "Similar", "Large", "Apps", "Apps Media", "History"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NCleanerScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf<CleanerScanSnapshot?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var scanStage by remember { mutableStateOf("Idle") }
    var scanProgress by remember { mutableIntStateOf(0) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scanJob by remember { mutableStateOf<Job?>(null) }

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var backupBeforeDelete by remember { mutableStateOf(true) }
    var pendingDeleteLabel by remember { mutableStateOf<String?>(null) }
    var lastUndoBackupDir by remember { mutableStateOf<String?>(null) }

    var largeThresholdMb by remember { mutableLongStateOf(100L) }
    var customMbText by remember { mutableStateOf("") }

    var appUsageGranted by remember { mutableStateOf(false) }
    var appEntries by remember { mutableStateOf<List<AppStorageEntry>>(emptyList()) }
    var appsLoading by remember { mutableStateOf(false) }
    var showOnlyUnused by remember { mutableStateOf(false) }

    val history = remember(settings.cleanerHistoryJson) {
        NCleanerEngine.decodeHistory(settings.cleanerHistoryJson).sortedByDescending { it.timestampMs }
    }

    fun startScan() {
        scanJob?.cancel()
        isScanning = true
        scanError = null
        scanStage = "Starting scan…"
        scanProgress = 5
        selectedPaths = emptySet()
        scanJob = scope.launch {
            runCatching {
                NCleanerEngine.runFullScan(context) { stage, pct ->
                    scanStage = stage
                    scanProgress = pct
                }
            }.onSuccess { res ->
                snapshot = res
                isScanning = false
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    scanError = err.message ?: "Scan failed"
                }
                isScanning = false
            }
        }
    }

    fun loadApps() {
        appsLoading = true
        scope.launch {
            val (granted, list) = NCleanerEngine.loadAppStorageEntries(context)
            appUsageGranted = granted
            appEntries = list
            appsLoading = false
        }
    }

    LaunchedEffect(Unit) {
        startScan()
    }
    LaunchedEffect(selectedTab) {
        if (selectedTab == 5 && appEntries.isEmpty()) loadApps()
    }

    BackHandler {
        scanJob?.cancel()
        viewModel.closeViewer()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        scanJob?.cancel()
                        viewModel.closeViewer()
                    },
                    modifier = Modifier.testTag("cleaner_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("N Cleaner", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        snapshot?.let { "${it.scannedFilesCount} files analyzed • Safe Scoped Storage" }
                            ?: scanStage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isScanning) {
                    TextButton(onClick = { scanJob?.cancel(); isScanning = false }) { Text("Cancel") }
                } else {
                    IconButton(onClick = { startScan() }, modifier = Modifier.testTag("cleaner_rescan_btn")) {
                        Icon(Icons.Default.Refresh, contentDescription = "Rescan storage")
                    }
                }
            }
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 8.dp,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            CLEANER_TABS.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label, fontSize = 13.sp, maxLines = 1) }
                )
            }
        }

        if (isScanning) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LinearProgressIndicator(
                    progress = { (scanProgress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(scanStage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        scanError?.let { err ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.padding(14.dp)
            ) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (selectedPaths.isNotEmpty() && selectedTab in setOf(1, 2, 3, 4)) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${selectedPaths.size} selected",
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { selectedPaths = emptySet() }) { Text("Clear") }
                    Button(
                        onClick = { pendingDeleteLabel = "Delete ${selectedPaths.size} selected item(s)" },
                        modifier = Modifier.testTag("cleaner_delete_selected_btn")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
            }
        }

        lastUndoBackupDir?.let { backupPath ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Undo backup saved: ${File(backupPath).name}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        viewModel.navigateTo(PaneSide.LEFT, backupPath, isSaf = false)
                        viewModel.closeViewer()
                    }) { Text("Open") }
                }
            }
        }

        val snap = snapshot
        if (snap == null && !isScanning) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Button(onClick = { startScan() }) { Text("Start Storage Scan") }
            }
        } else if (snap != null) {
            when (selectedTab) {
                0 -> OverviewTab(
                    snap = snap,
                    onSmartCleanup = {
                        val junk = (snap.tempFiles + snap.cacheLeftovers).map { it.path } + snap.emptyFolders
                        if (junk.isEmpty()) {
                            viewModel.showToast("No safe junk items found to clean.")
                        } else {
                            selectedPaths = junk.toSet()
                            selectedTab = 1
                            pendingDeleteLabel = "Smart Cleanup (${junk.size} temp/cache/empty items)"
                        }
                    },
                    onJumpTab = { selectedTab = it }
                )
                1 -> JunkTab(
                    snap = snap,
                    selectedPaths = selectedPaths,
                    onToggle = { p -> selectedPaths = if (p in selectedPaths) selectedPaths - p else selectedPaths + p },
                    onSelectAll = {
                        selectedPaths = ((snap.tempFiles + snap.oldApks + snap.cacheLeftovers).map { it.path } + snap.emptyFolders).toSet()
                    }
                )
                2 -> DuplicatesTab(
                    snap = snap,
                    selectedPaths = selectedPaths,
                    onToggle = { p -> selectedPaths = if (p in selectedPaths) selectedPaths - p else selectedPaths + p },
                    onAutoSelectCopies = {
                        val copies = snap.duplicateGroups.flatMap { g -> g.files.drop(1).map { it.path } }
                        selectedPaths = copies.toSet()
                    }
                )
                3 -> SimilarPhotosTab(
                    snap = snap,
                    selectedPaths = selectedPaths,
                    onToggle = { p -> selectedPaths = if (p in selectedPaths) selectedPaths - p else selectedPaths + p }
                )
                4 -> LargeFilesTab(
                    snap = snap,
                    thresholdMb = largeThresholdMb,
                    customText = customMbText,
                    onThresholdChange = { largeThresholdMb = it },
                    onCustomTextChange = { customMbText = it },
                    selectedPaths = selectedPaths,
                    onToggle = { p -> selectedPaths = if (p in selectedPaths) selectedPaths - p else selectedPaths + p }
                )
                5 -> AppStorageTab(
                    usageGranted = appUsageGranted,
                    loading = appsLoading,
                    entries = appEntries,
                    onlyUnused = showOnlyUnused,
                    onToggleOnlyUnused = { showOnlyUnused = it },
                    onOpenUsageAccess = { NCleanerEngine.openUsageAccessSettings(context) },
                    onRefresh = { loadApps() },
                    onAppInfo = { NCleanerEngine.openAppInfo(context, it) },
                    onUninstall = { NCleanerEngine.promptUninstall(context, it) }
                )
                6 -> MessengerTab(snap.whatsappStats, snap.telegramStats)
                7 -> HistoryTab(history)
            }
        }
    }

    pendingDeleteLabel?.let { label ->
        AlertDialog(
            onDismissRequest = { pendingDeleteLabel = null },
            title = { Text("Confirm Safe Cleanup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$label. N Manager never deletes files silently.")
                    Row(
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Backup small files for Undo", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = backupBeforeDelete, onCheckedChange = { backupBeforeDelete = it })
                    }
                    Text(
                        "Files larger than 50 MB and empty folders are removed directly without duplicating them into the undo folder.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val toDelete = selectedPaths.toList()
                    pendingDeleteLabel = null
                    scope.launch {
                        val res = NCleanerEngine.deletePathsSafely(context, toDelete, backupBeforeDelete)
                        lastUndoBackupDir = res.backupDirPath
                        val entry = CleanupHistoryEntry(
                            timestampMs = System.currentTimeMillis(),
                            actionTitle = label,
                            deletedCount = res.deletedPaths.size,
                            failedCount = res.failedPaths.size,
                            freedBytes = res.freedBytes,
                            backedUp = res.backupDirPath != null
                        )
                        val updatedHistory = listOf(entry) + history
                        viewModel.settingsRepo.update { it.copy(cleanerHistoryJson = NCleanerEngine.encodeHistory(updatedHistory)) }
                        selectedPaths = emptySet()
                        viewModel.showToast("Removed ${res.deletedPaths.size} item(s), freed ${FileManagerRepository.formatSize(res.freedBytes)}")
                        startScan()
                    }
                }) { Text("Delete Confirmed") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteLabel = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewTab(
    snap: CleanerScanSnapshot,
    onSmartCleanup: () -> Unit,
    onJumpTab: (Int) -> Unit
) {
    val usedRatio = if (snap.totalStorageBytes > 0) snap.usedStorageBytes.toFloat() / snap.totalStorageBytes else 0f
    val junkBytes = (snap.tempFiles + snap.cacheLeftovers).sumOf { it.sizeBytes }
    val dupWaste = snap.duplicateGroups.sumOf { it.sizeBytes * (it.files.size - 1) }

    val categoryColors = mapOf(
        CleanerFileCategory.IMAGES to MaterialTheme.colorScheme.primary,
        CleanerFileCategory.VIDEOS to MaterialTheme.colorScheme.secondary,
        CleanerFileCategory.AUDIO to MaterialTheme.colorScheme.tertiary,
        CleanerFileCategory.DOCUMENTS to MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
        CleanerFileCategory.APKS to MaterialTheme.colorScheme.error,
        CleanerFileCategory.ARCHIVES to MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
        CleanerFileCategory.OTHER to MaterialTheme.colorScheme.outline
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Internal Storage", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${(usedRatio * 100).toInt()}% used", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    LinearProgressIndicator(
                        progress = { usedRatio.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                    )
                    Text(
                        "Used: ${FileManagerRepository.formatSize(snap.usedStorageBytes)} • Free: ${FileManagerRepository.formatSize(snap.availableStorageBytes)} • Total: ${FileManagerRepository.formatSize(snap.totalStorageBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(snap.accessNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Button(
                onClick = onSmartCleanup,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("cleaner_smart_cleanup_btn")
            ) {
                Icon(Icons.Default.CleaningServices, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Smart Cleanup (${FileManagerRepository.formatSize(junkBytes)} junk • ${snap.emptyFolders.size} empty dirs)")
            }
        }

        // Visual Storage Breakdown
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Storage Breakdown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val totalCategorized = snap.categoryBytes.values.sum().coerceAtLeast(1L)
                    Row(
                        modifier = Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))
                    ) {
                        CleanerFileCategory.entries.forEach { cat ->
                            val b = snap.categoryBytes[cat] ?: 0L
                            val weight = (b.toFloat() / totalCategorized).coerceAtLeast(0f)
                            if (weight > 0.01f) {
                                Box(Modifier.weight(weight).height(14.dp).background(categoryColors[cat] ?: MaterialTheme.colorScheme.primary))
                            }
                        }
                    }
                    CleanerFileCategory.entries.forEach { cat ->
                        val b = snap.categoryBytes[cat] ?: 0L
                        val count = snap.categoryCounts[cat] ?: 0
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(categoryColors[cat] ?: MaterialTheme.colorScheme.primary))
                            Spacer(Modifier.width(8.dp))
                            Text(cat.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text("$count files • ${FileManagerRepository.formatSize(b)}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        }
                    }
                }
            }
        }

        // Quick jump metrics
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = false, onClick = { onJumpTab(2) }, label = { Text("${snap.duplicateGroups.size} duplicate groups (${FileManagerRepository.formatSize(dupWaste)})") })
                FilterChip(selected = false, onClick = { onJumpTab(3) }, label = { Text("${snap.similarPhotoGroups.size} similar photo groups") })
                FilterChip(selected = false, onClick = { onJumpTab(4) }, label = { Text("Large files (>100 MB)") })
                FilterChip(selected = false, onClick = { onJumpTab(5) }, label = { Text("App storage") })
            }
        }

        // Storage Heatmap
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Storage Heatmap (Top Folders)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val maxFolder = (snap.topFolders.maxOfOrNull { it.sizeBytes } ?: 1L).coerceAtLeast(1L)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        snap.topFolders.take(12).forEach { folder ->
                            val intensity = (folder.sizeBytes.toFloat() / maxFolder).coerceIn(0.15f, 1f)
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = intensity * 0.85f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(
                                        folder.name.take(14),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (intensity > 0.5f) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        FileManagerRepository.formatSize(folder.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = if (intensity > 0.5f) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun JunkTab(
    snap: CleanerScanSnapshot,
    selectedPaths: Set<String>,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Review before deleting", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = onSelectAll) { Text("Select All") }
            }
        }
        item { Text("Temp Files (${snap.tempFiles.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        items(snap.tempFiles.take(80), key = { "tmp_${it.path}" }) { f ->
            SelectableFileRow(f.name, "${f.path}\n${FileManagerRepository.formatSize(f.sizeBytes)}", f.path in selectedPaths) { onToggle(f.path) }
        }
        item { Text("Accessible Cache Leftovers (${snap.cacheLeftovers.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        items(snap.cacheLeftovers.take(80), key = { "cache_${it.path}" }) { f ->
            SelectableFileRow(f.name, "${f.path}\n${FileManagerRepository.formatSize(f.sizeBytes)}", f.path in selectedPaths) { onToggle(f.path) }
        }
        item { Text("Old APK Installers >7d (${snap.oldApks.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        items(snap.oldApks.take(60), key = { "apk_${it.path}" }) { f ->
            SelectableFileRow(f.name, "${f.path}\n${FileManagerRepository.formatSize(f.sizeBytes)}", f.path in selectedPaths) { onToggle(f.path) }
        }
        item { Text("Empty Folders (${snap.emptyFolders.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        items(snap.emptyFolders.take(80), key = { "emp_$it" }) { path ->
            SelectableFileRow(File(path).name.ifBlank { path }, path, path in selectedPaths) { onToggle(path) }
        }
    }
}

@Composable
private fun DuplicatesTab(
    snap: CleanerScanSnapshot,
    selectedPaths: Set<String>,
    onToggle: (String) -> Unit,
    onAutoSelectCopies: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Exact Duplicates (SHA-256)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onAutoSelectCopies, enabled = snap.duplicateGroups.isNotEmpty()) {
                    Text("Select Copies")
                }
            }
        }
        if (snap.duplicateGroups.isEmpty()) {
            item { Text("No exact duplicate files found in accessible storage.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(snap.duplicateGroups, key = { "${it.sha256}_${it.sizeBytes}" }) { group ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${group.files.size} identical copies • ${FileManagerRepository.formatSize(group.sizeBytes)} each",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("SHA-256: ${group.sha256.take(20)}…", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                    group.files.forEachIndexed { idx, file ->
                        SelectableFileRow(
                            title = if (idx == 0) "${file.name} (Original)" else file.name,
                            subtitle = file.path,
                            checked = file.path in selectedPaths,
                            onToggle = { onToggle(file.path) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimilarPhotosTab(
    snap: CleanerScanSnapshot,
    selectedPaths: Set<String>,
    onToggle: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Visually Similar Photos (8×8 perceptual hash)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        if (snap.similarPhotoGroups.isEmpty()) {
            item { Text("No visually similar photo groups detected in sampled photos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(snap.similarPhotoGroups, key = { it.id }) { group ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${group.files.size} similar photos", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    group.files.forEach { file ->
                        val thumb by produceState<android.graphics.Bitmap?>(null, file.path) {
                            value = withContext(Dispatchers.IO) {
                                val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                                runCatching { BitmapFactory.decodeFile(file.path, opts) }.getOrNull()
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clickable { onToggle(file.path) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(checked = file.path in selectedPaths, onCheckedChange = { onToggle(file.path) })
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb!!.asImageBitmap(),
                                    contentDescription = file.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(FileManagerRepository.formatSize(file.sizeBytes), style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LargeFilesTab(
    snap: CleanerScanSnapshot,
    thresholdMb: Long,
    customText: String,
    onThresholdChange: (Long) -> Unit,
    onCustomTextChange: (String) -> Unit,
    selectedPaths: Set<String>,
    onToggle: (String) -> Unit
) {
    val thresholdBytes = thresholdMb * 1024L * 1024L
    val filtered = remember(snap.allFiles, thresholdBytes) {
        snap.allFiles.filter { it.sizeBytes >= thresholdBytes }.sortedByDescending { it.sizeBytes }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(100L to ">100 MB", 500L to ">500 MB", 1024L to ">1 GB").forEach { (mb, label) ->
                    FilterChip(selected = thresholdMb == mb, onClick = { onThresholdChange(mb) }, label = { Text(label) })
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customText,
                    onValueChange = { onCustomTextChange(it.filter(Char::isDigit).take(6)) },
                    label = { Text("Custom min (MB)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { customText.toLongOrNull()?.takeIf { it > 0 }?.let(onThresholdChange) }) { Text("Apply") }
            }
        }
        item {
            Text("${filtered.size} files ≥ $thresholdMb MB", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        items(filtered.take(120), key = { it.path }) { f ->
            SelectableFileRow(f.name, "${f.path}\n${FileManagerRepository.formatSize(f.sizeBytes)} • ${f.category.label}", f.path in selectedPaths) { onToggle(f.path) }
        }
    }
}

@Composable
private fun AppStorageTab(
    usageGranted: Boolean,
    loading: Boolean,
    entries: List<AppStorageEntry>,
    onlyUnused: Boolean,
    onToggleOnlyUnused: (Boolean) -> Unit,
    onOpenUsageAccess: () -> Unit,
    onRefresh: () -> Unit,
    onAppInfo: (String) -> Unit,
    onUninstall: (String) -> Unit
) {
    val shown = if (onlyUnused) entries.filter { it.isPotentiallyUnused } else entries
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!usageGranted) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Usage Access Optional", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Grant Usage Access in Android Settings to read cache/data sizes and detect unused apps (30+ days inactive).",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onOpenUsageAccess) { Text("Grant Usage Access") }
                            OutlinedButton(onClick = onRefresh) { Text("Recheck") }
                        }
                    }
                }
            }
        } else {
            item {
                FilterChip(selected = onlyUnused, onClick = { onToggleOnlyUnused(!onlyUnused) }, label = { Text("Potentially Unused Only (30d+)") })
            }
        }
        if (loading) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { com.niamo.nmanager.ui.components.GlobalAnimationLoader(size = 40.dp) } }
        } else {
            items(shown.take(150), key = { it.packageName }) { app ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(app.appName, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(FileManagerRepository.formatSize(app.totalEstimatedBytes), fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append("APK: ${FileManagerRepository.formatSize(app.apkSizeBytes)}")
                                app.appDataBytes?.let { append(" • Data: ${FileManagerRepository.formatSize(it)}") }
                                app.cacheBytes?.let { append(" • Cache: ${FileManagerRepository.formatSize(it)}") }
                                if (app.isPotentiallyUnused) append(" • Potentially unused")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onAppInfo(app.packageName) }) {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("App Info")
                            }
                            if (!app.isSystemApp) {
                                TextButton(onClick = { onUninstall(app.packageName) }) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Uninstall", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessengerTab(wa: MessengerAnalysis, tg: MessengerAnalysis) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(listOf(wa, tg), key = { it.appName }) { stats ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("${stats.appName} Analyzer", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(FileManagerRepository.formatSize(stats.totalBytes), fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(stats.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    stats.breakdown.entries.take(10).forEach { (cat, bytes) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(6.dp))
                                Text(cat, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(FileManagerRepository.formatSize(bytes), style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTab(history: List<CleanupHistoryEntry>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (history.isEmpty()) {
            item { Text("No cleanup history recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(history, key = { "${it.timestampMs}_${it.actionTitle}" }) { entry ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry.actionTitle, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${entry.formattedDate()} • Removed ${entry.deletedCount} • Failed ${entry.failedCount} • Freed ${FileManagerRepository.formatSize(entry.freedBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (entry.backedUp) {
                        Text("Undo backup created", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableFileRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
