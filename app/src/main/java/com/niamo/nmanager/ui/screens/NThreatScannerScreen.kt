package com.niamo.nmanager.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.cleaner.NCleanerEngine
import com.niamo.nmanager.security.NThreatScannerEngine
import com.niamo.nmanager.security.QuarantineItem
import com.niamo.nmanager.security.ScanHistoryRecord
import com.niamo.nmanager.security.ThreatFinding
import com.niamo.nmanager.security.ThreatRiskLevel
import com.niamo.nmanager.security.ThreatScanMode
import com.niamo.nmanager.security.ThreatScanReport
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val SCANNER_TABS = listOf("Scan", "Report", "Quarantine", "Hash DB", "History")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NThreatScannerScreen(
    initialTargetFile: File? = null,
    viewModel: NManagerViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var isScanning by remember { mutableStateOf(false) }
    var scanStage by remember { mutableStateOf("Ready") }
    var scanProgress by remember { mutableIntStateOf(0) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var latestReport by remember { mutableStateOf<ThreatScanReport?>(null) }
    var quarantineItems by remember { mutableStateOf(NThreatScannerEngine.listQuarantine(context)) }
    var pendingQuarantine by remember { mutableStateOf<ThreatFinding?>(null) }
    var newHashInput by remember { mutableStateOf("") }

    val customHashes = remember(settings.customMalwareHashesJson) {
        NThreatScannerEngine.decodeStringList(settings.customMalwareHashesJson)
    }
    val trustedHashes = remember(settings.trustedFileHashesJson) {
        NThreatScannerEngine.decodeStringList(settings.trustedFileHashesJson)
    }
    val history = remember(settings.scannerHistoryJson) {
        NThreatScannerEngine.decodeHistory(settings.scannerHistoryJson).sortedByDescending { it.timestampMs }
    }

    fun launchScan(mode: ThreatScanMode, target: File? = null) {
        scanJob?.cancel()
        isScanning = true
        scanStage = "Starting ${mode.label}…"
        scanProgress = 5
        scanJob = scope.launch {
            runCatching {
                NThreatScannerEngine.runScan(
                    context = context,
                    mode = mode,
                    customTarget = target,
                    customMalwareHashes = customHashes.toSet(),
                    trustedHashes = trustedHashes.toSet()
                ) { stage, pct ->
                    scanStage = stage
                    scanProgress = pct
                }
            }.onSuccess { report ->
                latestReport = report
                isScanning = false
                selectedTab = 1
                val rec = ScanHistoryRecord(
                    timestampMs = report.timestampMs,
                    modeLabel = mode.label,
                    filesScanned = report.filesScanned,
                    appsScanned = report.appsScanned,
                    suspiciousCount = report.suspiciousCount,
                    maxRiskScore = report.overallRiskScore
                )
                viewModel.settingsRepo.update {
                    it.copy(scannerHistoryJson = NThreatScannerEngine.encodeHistory(listOf(rec) + history))
                }
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    viewModel.showToast("Scan error: ${err.message}")
                }
                isScanning = false
            }
        }
    }

    LaunchedEffect(initialTargetFile) {
        if (initialTargetFile != null && initialTargetFile.exists()) {
            launchScan(ThreatScanMode.APK_FILE, initialTargetFile)
        }
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "scan_target.apk"
                val out = File(context.cacheDir, "scanner_picks/$name").apply { parentFile?.mkdirs() }
                context.contentResolver.openInputStream(uri)?.use { inp -> out.outputStream().use { inp.copyTo(it) } }
                out
            }
            launchScan(ThreatScanMode.APK_FILE, copied)
        }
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { scanJob?.cancel(); viewModel.closeViewer() }, modifier = Modifier.testTag("scanner_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text("N Threat Scanner", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        NThreatScannerEngine.ENGINE_VERSION,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isScanning) {
                    TextButton(onClick = { scanJob?.cancel(); isScanning = false }) { Text("Cancel") }
                }
            }
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 8.dp,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            SCANNER_TABS.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label, fontSize = 13.sp, maxLines = 1) }
                )
            }
        }

        if (isScanning) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.niamo.nmanager.ui.components.GlobalAnimationBar(progress = (scanProgress / 100f).coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth())
                Text(scanStage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        when (selectedTab) {
            0 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                "Honest offline scanner: analyzes permissions, APK signatures, certificates, structure, file magic bytes, and local SHA-256 hash indicators. Local heuristics cannot detect every malware family.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                items(
                    listOf(
                        ThreatScanMode.QUICK,
                        ThreatScanMode.FULL,
                        ThreatScanMode.INSTALLED_APPS
                    )
                ) { mode ->
                    Card(
                        onClick = { launchScan(mode) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth().testTag("scanner_mode_${mode.name.lowercase()}")
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(mode.label, fontWeight = FontWeight.Bold)
                                Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    Card(
                        onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth().testTag("scanner_pick_apk_btn")
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text("APK / File Scan", fontWeight = FontWeight.Bold)
                                Text("Pick an APK or supported file to inspect deeply", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    Card(
                        onClick = {
                            val activePath = viewModel.leftPane.value.currentPath
                            launchScan(ThreatScanMode.CUSTOM_FOLDER, File(activePath))
                        },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text("Scan Current Folder", fontWeight = FontWeight.Bold)
                                Text(
                                    viewModel.leftPane.value.currentPath,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            1 -> ReportTab(
                report = latestReport,
                onQuarantine = { pendingQuarantine = it },
                onMarkFalsePositive = { finding ->
                    scope.launch {
                        val exported = withContext(Dispatchers.IO) {
                            NThreatScannerEngine.exportFalsePositiveReport(context, finding)
                        }
                        if (finding.sha256.isNotBlank()) {
                            val updated = (trustedHashes + finding.sha256.lowercase()).distinct()
                            viewModel.settingsRepo.update {
                                it.copy(trustedFileHashesJson = NThreatScannerEngine.encodeStringList(updated))
                            }
                        }
                        viewModel.showToast("Report saved to ${exported.name} & SHA-256 trusted locally.")
                    }
                },
                onAppInfo = { pkg -> NCleanerEngine.openAppInfo(context, pkg) }
            )
            2 -> QuarantineTab(
                items = quarantineItems,
                onRestore = { q ->
                    NThreatScannerEngine.restoreQuarantineItem(context, q)
                        .onSuccess {
                            quarantineItems = NThreatScannerEngine.listQuarantine(context)
                            viewModel.showToast("Restored ${q.originalName}")
                        }
                        .onFailure { viewModel.showToast("Restore failed: ${it.message}") }
                },
                onDelete = { q ->
                    NThreatScannerEngine.deleteQuarantineItem(context, q)
                    quarantineItems = NThreatScannerEngine.listQuarantine(context)
                    viewModel.showToast("Removed ${q.originalName} from quarantine")
                }
            )
            3 -> HashDatabaseTab(
                customHashes = customHashes,
                trustedHashes = trustedHashes,
                newHashInput = newHashInput,
                onInputChange = { newHashInput = it },
                onAddHash = {
                    val clean = newHashInput.trim().lowercase()
                    if (clean.length == 64 && clean.all { it in "0123456789abcdef" }) {
                        scope.launch {
                            viewModel.settingsRepo.update {
                                it.copy(customMalwareHashesJson = NThreatScannerEngine.encodeStringList(customHashes + clean))
                            }
                            newHashInput = ""
                            viewModel.showToast("Added custom SHA-256 indicator")
                        }
                    } else {
                        viewModel.showToast("Enter a valid 64-character SHA-256 hex string.")
                    }
                },
                onRemoveCustom = { hash ->
                    scope.launch {
                        viewModel.settingsRepo.update {
                            it.copy(customMalwareHashesJson = NThreatScannerEngine.encodeStringList(customHashes - hash))
                        }
                    }
                },
                onRemoveTrusted = { hash ->
                    scope.launch {
                        viewModel.settingsRepo.update {
                            it.copy(trustedFileHashesJson = NThreatScannerEngine.encodeStringList(trustedHashes - hash))
                        }
                    }
                }
            )
            4 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (history.isEmpty()) {
                    item { Text("No scan history recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(history, key = { "${it.timestampMs}_${it.modeLabel}" }) { rec ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${rec.modeLabel} — ${rec.formattedDate()}", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Files: ${rec.filesScanned} • Apps: ${rec.appsScanned} • Findings: ${rec.suspiciousCount} • Max Risk: ${rec.maxRiskScore}/100",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    pendingQuarantine?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingQuarantine = null },
            title = { Text("Quarantine File?") },
            text = {
                Text("Move ${target.displayName} into N Manager's isolated quarantine vault? You can restore or delete it later.")
            },
            confirmButton = {
                Button(onClick = {
                    pendingQuarantine = null
                    NThreatScannerEngine.quarantineFile(context, target)
                        .onSuccess {
                            quarantineItems = NThreatScannerEngine.listQuarantine(context)
                            viewModel.showToast("Quarantined ${target.displayName}")
                        }
                        .onFailure { viewModel.showToast("Quarantine failed: ${it.message}") }
                }) { Text("Quarantine") }
            },
            dismissButton = { TextButton(onClick = { pendingQuarantine = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ReportTab(
    report: ThreatScanReport?,
    onQuarantine: (ThreatFinding) -> Unit,
    onMarkFalsePositive: (ThreatFinding) -> Unit,
    onAppInfo: (String) -> Unit
) {
    if (report == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Run a scan from the Scan tab to view findings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (report.suspiciousCount == 0) Icons.Default.VerifiedUser else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (report.suspiciousCount == 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                        )
                        Text("${report.mode.label} Report", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Files: ${report.filesScanned} • Apps: ${report.appsScanned} • Findings: ${report.suspiciousCount} • Max Risk Score: ${report.overallRiskScore}/100",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily
                    )
                    Text(report.summaryNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (report.findings.isEmpty()) {
            item {
                Text("No risk indicators detected by local signatures or heuristics.", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Medium)
            }
        }
        items(report.findings, key = { it.id }) { finding ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(finding.displayName, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Surface(
                            color = when (finding.riskLevel) {
                                ThreatRiskLevel.CRITICAL, ThreatRiskLevel.HIGH -> MaterialTheme.colorScheme.errorContainer
                                ThreatRiskLevel.MEDIUM -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.primaryContainer
                            },
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                "${finding.riskLevel.label} (${finding.riskScore})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(finding.targetPath, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    finding.certificateInfo?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                    }
                    finding.reasons.forEach { r ->
                        Text("• $r", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (finding.isQuarantinable) {
                            OutlinedButton(onClick = { onQuarantine(finding) }) { Text("Quarantine") }
                        }
                        if (finding.isInstalledApp && finding.packageName != null) {
                            OutlinedButton(onClick = { onAppInfo(finding.packageName) }) { Text("App Info") }
                        }
                        TextButton(onClick = { onMarkFalsePositive(finding) }) { Text("False Positive") }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuarantineTab(
    items: List<QuarantineItem>,
    onRestore: (QuarantineItem) -> Unit,
    onDelete: (QuarantineItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (items.isEmpty()) {
            item { Text("Quarantine vault is empty.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(items, key = { it.id }) { q ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(q.originalName, fontWeight = FontWeight.Bold)
                    Text(q.originalPath, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Reason: ${q.reason}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onRestore(q) }) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restore")
                        }
                        TextButton(onClick = { onDelete(q) }) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HashDatabaseTab(
    customHashes: List<String>,
    trustedHashes: List<String>,
    newHashInput: String,
    onInputChange: (String) -> Unit,
    onAddHash: () -> Unit,
    onRemoveCustom: (String) -> Unit,
    onRemoveTrusted: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Add Custom Malware SHA-256 Indicator", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newHashInput,
                            onValueChange = onInputChange,
                            label = { Text("64-char hex SHA-256") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = onAddHash) {
                            Icon(Icons.Default.Add, contentDescription = "Add hash")
                        }
                    }
                }
            }
        }
        item { Text("Built-in Signatures (${NThreatScannerEngine.BUILT_IN_MALWARE_HASHES.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        items(NThreatScannerEngine.BUILT_IN_MALWARE_HASHES.entries.toList(), key = { it.key }) { (hash, desc) ->
            Column {
                Text(desc, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text(hash, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.padding(top = 6.dp))
            }
        }
        item { Text("Custom Indicators (${customHashes.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        items(customHashes, key = { "c_$it" }) { h ->
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(h, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { onRemoveCustom(h) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove hash", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
        item { Text("Trusted False Positives (${trustedHashes.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        items(trustedHashes, key = { "t_$it" }) { h ->
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(h, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { onRemoveTrusted(h) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove trusted hash")
                }
            }
        }
    }
}
