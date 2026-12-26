package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.settings.LocalNStrings
import com.niamo.nmanager.smali.NAutoSmaliPatcherEngine
import com.niamo.nmanager.smali.SmaliPatchPattern
import com.niamo.nmanager.smali.SmaliPatchPatternStore
import com.niamo.nmanager.smali.SmaliPatchPlan
import com.niamo.nmanager.smali.SmaliPatchProgress
import com.niamo.nmanager.smali.SmaliPatchResult
import com.niamo.nmanager.smali.SmaliPatchSafetyGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NAutoSmaliPatcherScreen(
    initialApkFile: File? = null,
    onBack: () -> Unit,
    onOpenApkWorkspace: (File) -> Unit = {},
    onMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalNStrings.current
    val patternStore = remember(context) { SmaliPatchPatternStore(context) }

    var patterns by remember { mutableStateOf<List<SmaliPatchPattern>>(emptyList()) }
    var selectedApk by remember { mutableStateOf(initialApkFile) }
    var scanPlan by remember { mutableStateOf<SmaliPatchPlan?>(null) }
    var patchResult by remember { mutableStateOf<SmaliPatchResult?>(null) }
    var progress by remember { mutableStateOf<SmaliPatchProgress?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var logs by remember { mutableStateOf<List<String>>(emptyList()) }
    var showLogs by remember { mutableStateOf(false) }

    var editingPattern by remember { mutableStateOf<SmaliPatchPattern?>(null) }
    var showPatternEditor by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }

    val isBusy = progress != null

    fun runScan(apk: File, currentPatterns: List<SmaliPatchPattern>) {
        if (isBusy) return
        errorMessage = null
        patchResult = null
        scanPlan = null
        scope.launch {
            val res = NAutoSmaliPatcherEngine.inspectAndScanApk(
                apkFile = apk,
                patterns = currentPatterns,
                onProgress = { progress = it }
            )
            progress = null
            res.onSuccess { plan ->
                scanPlan = plan
                logs = plan.logs
                onMessage("${plan.dexNames.size} ${strings.smaliDexFilesFound} • ${plan.totalMatchCount} ${strings.smaliMatchesFound}")
            }.onFailure { err ->
                errorMessage = err.message ?: strings.errorGeneric
                logs = logs + "[Error] ${err.message}"
                onMessage(errorMessage!!)
            }
        }
    }

    LaunchedEffect(Unit) {
        val loaded = patternStore.loadPatterns()
        patterns = loaded
        if (initialApkFile != null && initialApkFile.exists()) {
            selectedApk = initialApkFile
            runScan(initialApkFile, loaded)
        }
    }

    BackHandler(enabled = true) { onBack() }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            progress = SmaliPatchProgress(strings.loading, 0, 1)
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val name = DocumentFile.fromSingleUri(context, uri)?.name
                        ?.takeIf { it.isNotBlank() }
                        ?: "selected.apk"
                    val dir = File(context.cacheDir, "smali_patcher_inputs").apply { mkdirs() }
                    val dest = File(dir, name)
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        dest.outputStream().use { out -> inp.copyTo(out) }
                    } ?: throw IllegalStateException("Unable to read selected APK stream.")
                    dest
                }
            }
            progress = null
            copied.onSuccess { file ->
                selectedApk = file
                runScan(file, patterns)
            }.onFailure { err ->
                errorMessage = err.message ?: strings.errorGeneric
                onMessage(errorMessage!!)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            strings.autoSmaliPatcher,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            strings.smaliSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("smali_patcher_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Safety Guard notice banner
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            strings.smaliGuardNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // APK Selection & Scan Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    selectedApk?.name ?: strings.smaliNoApkSelected,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                selectedApk?.let { apk ->
                                    Text(
                                        "${apk.length() / 1024} KB • ${scanPlan?.packageName ?: "Ready"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
                                },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).testTag("smali_select_apk_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.smaliSelectApk, maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { selectedApk?.let { runScan(it, patterns) } },
                                enabled = selectedApk != null && !isBusy,
                                modifier = Modifier.weight(1f).testTag("smali_scan_now_btn")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.smaliScanNow, maxLines = 1)
                            }
                        }

                        progress?.let { p ->
                            Spacer(Modifier.height(4.dp))
                            Text(p.stage, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            if (p.total > 1) {
                                LinearProgressIndicator(
                                    progress = { p.fraction },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }

            // Error Card
            errorMessage?.let { err ->
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().testTag("smali_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            // Scan Summary Card
            scanPlan?.let { plan ->
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().testTag("smali_scan_summary_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SummaryStatChip(strings.smaliDexFilesFound, plan.dexNames.size.toString())
                                SummaryStatChip(strings.smaliClassesScanned, plan.totalClassesScanned.toString())
                                SummaryStatChip(strings.smaliMatchesFound, plan.eligibleMatchCount.toString())
                            }

                            if (plan.dexNames.isNotEmpty()) {
                                Text(
                                    plan.dexNames.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            if (plan.blockedPatternCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "${strings.smaliBlockedByGuard}: ${plan.blockedPatternCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = { showPreviewDialog = true },
                                enabled = plan.eligibleMatchCount > 0 && !isBusy,
                                modifier = Modifier.fillMaxWidth().testTag("smali_preview_apply_btn")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("${strings.smaliPreviewAndApply} (${plan.eligibleMatchCount})")
                            }
                        }
                    }
                }
            }

            // Output Result Card
            patchResult?.let { result ->
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth().testTag("smali_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(strings.successTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Text(result.validationSummary, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${strings.smaliSavedTo}: ${result.savedDisplayPath}",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                "${strings.smaliMatchesFound}: ${result.totalReplaced} • ${result.modifiedDexNames.joinToString()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                result.outputApkFile
                                            )
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/vnd.android.package-archive"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, strings.share))
                                        }.onFailure {
                                            onMessage(result.savedDisplayPath)
                                        }
                                    },
                                    modifier = Modifier.weight(1f).testTag("smali_share_output_btn")
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.share)
                                }
                                FilledTonalButton(
                                    onClick = { onOpenApkWorkspace(result.outputApkFile) },
                                    modifier = Modifier.weight(1f).testTag("smali_open_output_btn")
                                ) {
                                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.apkFunctions, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Custom Pattern Manager Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${strings.smaliPatternManager} (${patterns.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = {
                            editingPattern = null
                            showPatternEditor = true
                        },
                        modifier = Modifier.testTag("smali_add_pattern_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.smaliAddPattern, maxLines = 1)
                    }
                }
            }

            if (patterns.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            strings.smaliNoPatterns,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(patterns, key = { it.id }) { pattern ->
                    val safety = remember(pattern) { SmaliPatchSafetyGuard.evaluatePattern(pattern) }
                    val summary = scanPlan?.patternSummaries?.firstOrNull { it.patternId == pattern.id }
                    PatternItemCard(
                        pattern = pattern,
                        safetyAllowed = safety.allowed,
                        safetyReason = safety.reason,
                        matchCount = summary?.matchCount,
                        blockedLabel = strings.smaliBlockedByGuard,
                        matchesLabel = strings.smaliMatchesFound,
                        editLabel = strings.edit,
                        deleteLabel = strings.delete,
                        onToggle = { enabled ->
                            scope.launch {
                                patterns = patternStore.setEnabled(pattern.id, enabled)
                            }
                        },
                        onEdit = {
                            editingPattern = pattern
                            showPatternEditor = true
                        },
                        onDelete = {
                            scope.launch {
                                patterns = patternStore.delete(pattern.id)
                            }
                        }
                    )
                }
            }

            // Operation Logs Section
            if (logs.isNotEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "${strings.smaliOperationLogs} (${logs.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IconButton(
                                    onClick = { showLogs = !showLogs },
                                    modifier = Modifier.testTag("smali_toggle_logs_btn")
                                ) {
                                    Icon(
                                        if (showLogs) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = strings.smaliOperationLogs
                                    )
                                }
                            }
                            AnimatedVisibility(visible = showLogs) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                        .horizontalScroll(rememberScrollState())
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    logs.forEach { line ->
                                        Text(
                                            line,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showPatternEditor) {
        SmaliPatternEditorDialog(
            initial = editingPattern,
            onDismiss = { showPatternEditor = false },
            onSave = { updated ->
                showPatternEditor = false
                scope.launch {
                    patterns = patternStore.upsert(updated)
                }
            }
        )
    }

    if (showPreviewDialog && scanPlan != null) {
        val currentPlan = scanPlan!!
        SmaliReplacementPreviewDialog(
            plan = currentPlan,
            onDismiss = { showPreviewDialog = false },
            onConfirm = {
                showPreviewDialog = false
                scope.launch {
                    errorMessage = null
                    val res = NAutoSmaliPatcherEngine.applyPatchAndRebuild(
                        context = context,
                        plan = currentPlan,
                        patterns = patterns,
                        onProgress = { progress = it }
                    )
                    progress = null
                    res.onSuccess { out ->
                        patchResult = out
                        logs = out.logs
                        onMessage("${strings.successTitle}: ${out.savedDisplayPath}")
                    }.onFailure { err ->
                        errorMessage = err.message ?: strings.errorGeneric
                        logs = logs + "[Error] ${err.message}"
                        onMessage(errorMessage!!)
                    }
                }
            }
        )
    }
}

@Composable
private fun SummaryStatChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PatternItemCard(
    pattern: SmaliPatchPattern,
    safetyAllowed: Boolean,
    safetyReason: String?,
    matchCount: Int?,
    blockedLabel: String,
    matchesLabel: String,
    editLabel: String,
    deleteLabel: String,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (!safetyAllowed) MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth().testTag("smali_pattern_card_${pattern.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        pattern.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = pattern.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("smali_pattern_toggle_${pattern.id}")
                )
            }

            if (pattern.description.isNotBlank()) {
                Text(pattern.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "- ${pattern.originalPattern}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        "+ ${pattern.replacementPattern}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (!safetyAllowed && safetyReason != null) {
                Text(
                    "$blockedLabel: $safetyReason",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (matchCount != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            "$matchesLabel: $matchCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.testTag("smali_pattern_edit_${pattern.id}")) {
                        Icon(Icons.Default.Edit, contentDescription = editLabel, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.testTag("smali_pattern_delete_${pattern.id}")) {
                        Icon(Icons.Default.Delete, contentDescription = deleteLabel, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SmaliPatternEditorDialog(
    initial: SmaliPatchPattern?,
    onDismiss: () -> Unit,
    onSave: (SmaliPatchPattern) -> Unit
) {
    val strings = LocalNStrings.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var original by remember { mutableStateOf(initial?.originalPattern.orEmpty()) }
    var replacement by remember { mutableStateOf(initial?.replacementPattern.orEmpty()) }

    val candidate = SmaliPatchPattern(
        id = initial?.id ?: java.util.UUID.randomUUID().toString(),
        name = name.trim().ifBlank { "Custom Pattern" },
        originalPattern = original,
        replacementPattern = replacement,
        enabled = initial?.enabled ?: true,
        description = description.trim(),
        isBuiltInSample = false
    )
    val safety = remember(name, original, replacement) { SmaliPatchSafetyGuard.evaluatePattern(candidate) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) strings.smaliAddPattern else strings.smaliEditPattern) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.smaliPatternName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("smali_dialog_name")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(strings.smaliDescription) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("smali_dialog_desc")
                )
                OutlinedTextField(
                    value = original,
                    onValueChange = { original = it },
                    label = { Text(strings.smaliOriginalPattern) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("smali_dialog_original")
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = { Text(strings.smaliReplacementPattern) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("smali_dialog_replacement")
                )
                if (!safety.allowed && original.isNotBlank()) {
                    Text(
                        safety.reason.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                safety.warnings.forEach { w ->
                    Text(
                        "• $w",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(candidate) },
                enabled = original.isNotBlank() && safety.allowed,
                modifier = Modifier.testTag("smali_dialog_save_btn")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
private fun SmaliReplacementPreviewDialog(
    plan: SmaliPatchPlan,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val strings = LocalNStrings.current
    val eligible = remember(plan) { plan.matches.filter { it.eligible } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.smaliConfirmPatchTitle) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(strings.smaliConfirmPatchMsg, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                eligible.take(25).forEach { hit ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "${hit.dexName} • ${hit.readableClass}:${hit.firstLineNumber} (×${hit.matchCountInClass})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "- ${hit.beforePreview}",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "+ ${hit.afterPreview}",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (eligible.size > 25) {
                    Text(
                        "… +${eligible.size - 25} more class matches",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.testTag("smali_confirm_rebuild_btn")) {
                Text(strings.smaliRebuildAndSign)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
