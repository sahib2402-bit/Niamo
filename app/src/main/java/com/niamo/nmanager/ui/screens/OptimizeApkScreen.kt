package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.apk.ApkOptimizationCompatibility
import com.niamo.nmanager.apk.ApkOptimizeOptions
import com.niamo.nmanager.apk.ApkOptimizeProgress
import com.niamo.nmanager.apk.ApkOptimizeResult
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.UnusedResourceCandidate
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private val OptimizeAccentTeal: Color
    @Composable get() = MaterialTheme.colorScheme.primary

@Composable
fun OptimizeApkScreen(apkFile: File, viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var report by remember(apkFile.absolutePath) { mutableStateOf<ApkInspectionReport?>(null) }
    var compatibility by remember(apkFile.absolutePath) { mutableStateOf<ApkOptimizationCompatibility?>(null) }
    var loadingInfo by remember(apkFile.absolutePath) { mutableStateOf(true) }

    // Defaults mirror Screenshot 2 (File size priority ON, Performance priority OFF, Ultra OFF, AUTO SIGN ON)
    var performancePriority by remember { mutableStateOf(false) }
    var fileSizePriority by remember { mutableStateOf(true) }
    var ultraRecompression by remember { mutableStateOf(false) }
    var autoSign by remember { mutableStateOf(true) }

    var scanningUnused by remember { mutableStateOf(false) }
    var unusedCandidates by remember { mutableStateOf<List<UnusedResourceCandidate>?>(null) }

    var isRunning by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<ApkOptimizeProgress?>(null) }
    var optimizeResult by remember { mutableStateOf<ApkOptimizeResult?>(null) }
    var optimizeError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(apkFile.absolutePath) {
        loadingInfo = true
        report = viewModel.apkEngine.inspectApk(apkFile).getOrNull()
        compatibility = ApkSigningEngine.inspectOptimizationCompatibility(apkFile).getOrNull()
        loadingInfo = false
    }

    val outDir = remember(context) {
        NManagerStorage.optimizedApkDir(context)
    }
    val outputApk = remember(outDir, apkFile.nameWithoutExtension) {
        File(outDir, "${apkFile.nameWithoutExtension}_optimized.apk")
    }

    BackHandler { if (!isRunning) viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = !isRunning,
                    onClick = { viewModel.closeViewer() },
                    modifier = Modifier.testTag("optimize_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Optimize APK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Alignment & safe compression • Separate output file",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (loadingInfo) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator()
                    Text("Analyzing APK structure & compatibility…", style = MaterialTheme.typography.bodySmall)
                }
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // APK Info Header
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val bmp = report?.appIcon
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = report?.appLabel ?: apkFile.name,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                report?.appLabel ?: apkFile.nameWithoutExtension,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Current size: ${FileManagerRepository.formatSize(apkFile.length())} • ${compatibility?.totalEntries ?: report?.allEntries?.size ?: 0} entries",
                                style = MaterialTheme.typography.bodySmall
                            )
                            compatibility?.let { c ->
                                Text(
                                    "Images: ${c.imageEntries} • Media: ${c.audioVideoEntries} • Native .so: ${c.nativeLibEntries} • Target SDK: ${c.targetSdk ?: "?"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Options Card (matching Screenshot 2)
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Optimize APK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = !isRunning) {
                                    performancePriority = !performancePriority
                                    if (performancePriority) fileSizePriority = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Performance priority", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Switch(
                                checked = performancePriority,
                                onCheckedChange = { checked ->
                                    performancePriority = checked
                                    if (checked) fileSizePriority = false
                                },
                                enabled = !isRunning,
                                modifier = Modifier.testTag("opt_perf_switch")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = !isRunning) {
                                    fileSizePriority = !fileSizePriority
                                    if (fileSizePriority) performancePriority = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("File size priority", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Switch(
                                checked = fileSizePriority,
                                onCheckedChange = { checked ->
                                    fileSizePriority = checked
                                    if (checked) performancePriority = false
                                },
                                enabled = !isRunning,
                                modifier = Modifier.testTag("opt_size_switch")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = !isRunning) { ultraRecompression = !ultraRecompression },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable ultra recompression", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Switch(
                                checked = ultraRecompression,
                                onCheckedChange = { ultraRecompression = it },
                                enabled = !isRunning,
                                modifier = Modifier.testTag("opt_ultra_switch")
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        Text(
                            "Performance priority: Resource files such as images and audio will be packaged in the store method and aligned in 4K.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "File size priority: Pack all compressible files with deflate level 9 to reduce size (resources.arsc stays uncompressed on Android 11+).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Ultra recompression: Recompresses compatible images losslessly (keeping changes only if strictly smaller) with maximum ZIP compression. Processing may take longer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = !isRunning) { autoSign = !autoSign },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = autoSign,
                                onCheckedChange = { autoSign = it },
                                enabled = !isRunning,
                                colors = CheckboxDefaults.colors(checkedColor = OptimizeAccentTeal),
                                modifier = Modifier.testTag("opt_auto_sign_checkbox")
                            )
                            Text("AUTO SIGN", fontWeight = FontWeight.Bold, color = OptimizeAccentTeal)
                        }

                        Text(
                            "Output: ${outputApk.absolutePath}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Compatibility Notes
            compatibility?.notes?.takeIf { it.isNotEmpty() }?.let { notes ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text("Compatibility Check", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            notes.forEach { note ->
                                Text("• $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // Safe Unused Resource Scanner (Read-only to preserve dynamic getIdentifier() calls)
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Unused Resource Audit (Safe)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Flags resources not referenced in ARSC/XML. Nothing is deleted automatically to protect dynamic Resources.getIdentifier() lookups.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                enabled = !scanningUnused && !isRunning,
                                onClick = {
                                    scanningUnused = true
                                    scope.launch {
                                        unusedCandidates = ApkSigningEngine.scanUnusedResourceCandidates(apkFile).getOrDefault(emptyList())
                                        scanningUnused = false
                                    }
                                }
                            ) {
                                if (scanningUnused) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Scan")
                                }
                            }
                        }
                        unusedCandidates?.let { list ->
                            if (list.isEmpty()) {
                                Text("No unreferenced resource candidates found.", style = MaterialTheme.typography.bodySmall, color = semantic.success)
                            } else {
                                val totalBytes = list.sumOf { it.sizeBytes }
                                Text(
                                    "${list.size} candidate(s) (${FileManagerRepository.formatSize(totalBytes)} total) — kept intact for runtime safety:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.warning
                                )
                                list.take(8).forEach { item ->
                                    Text(
                                        "• ${item.entryPath} (${FileManagerRepository.formatSize(item.sizeBytes)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (list.size > 8) {
                                    Text("…and ${list.size - 8} more.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // Progress bar
            progress?.takeIf { isRunning }?.let { p ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(p.stage, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            val frac = if (p.totalEntries > 0) (p.processedEntries.toFloat() / p.totalEntries).coerceIn(0f, 1f) else 0f
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            Text(
                                "${p.processedEntries} / ${p.totalEntries} entries",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily
                            )
                        }
                    }
                }
            }

            // Action Buttons (CANCEL / OK)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        enabled = !isRunning,
                        onClick = { viewModel.closeViewer() },
                        modifier = Modifier.weight(1f)
                    ) { Text("CANCEL") }
                    Button(
                        enabled = !isRunning && (performancePriority || fileSizePriority || ultraRecompression),
                        onClick = {
                            isRunning = true
                            optimizeError = null
                            optimizeResult = null
                            scope.launch {
                                val opts = ApkOptimizeOptions(
                                    performancePriority = performancePriority,
                                    fileSizePriority = fileSizePriority,
                                    ultraRecompression = ultraRecompression,
                                    autoSign = autoSign
                                )
                                ApkSigningEngine.optimizeApkWithOptions(
                                    context = context,
                                    inputApk = apkFile,
                                    outputApk = outputApk,
                                    options = opts
                                ).collect { p ->
                                    progress = p
                                    if (p.isFinished) {
                                        isRunning = false
                                        optimizeError = p.error
                                        optimizeResult = p.result
                                        if (p.result != null) {
                                            viewModel.refreshPane(PaneSide.LEFT)
                                            viewModel.refreshPane(PaneSide.RIGHT)
                                            viewModel.showToast("Optimized APK saved: ${p.result.outputApk.name}")
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("optimize_execute_btn")
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("OPTIMIZING…")
                        } else {
                            Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("OK / OPTIMIZE")
                        }
                    }
                }
            }

            // Error Card
            optimizeError?.let { err ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            // Result Card (Before/After comparison)
            optimizeResult?.let { res ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (res.signedAndVerified || !autoSign) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (res.signedAndVerified) semantic.success else semantic.warning
                                )
                                Text(
                                    if (res.signedAndVerified) "Optimized & Verified" else "Optimized (Unsigned)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            val pctFormatted = String.format(Locale.US, "%.1f%%", res.savedPercent)
                            val diffLabel = if (res.savedBytes >= 0) {
                                "Saved ${FileManagerRepository.formatSize(res.savedBytes)} ($pctFormatted smaller)"
                            } else {
                                "Increased by ${FileManagerRepository.formatSize(-res.savedBytes)} (stored alignment mode)"
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("Before", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(FileManagerRepository.formatSize(res.beforeBytes), fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("After", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(FileManagerRepository.formatSize(res.afterBytes), fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                diffLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (res.savedBytes >= 0) semantic.success else semantic.warning,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Stored/aligned: ${res.storedAlignedEntries} • Deflated: ${res.compressedEntries} • Recompressed images: ${res.recompressedImagesCount} (${FileManagerRepository.formatSize(res.imageBytesSaved)} saved)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text("Output: ${res.outputApk.absolutePath}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)

                            if (res.warnings.isNotEmpty()) {
                                HorizontalDivider()
                                res.warnings.forEach { w ->
                                    Text("• $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = res.signedAndVerified,
                                    onClick = {
                                        runCatching {
                                            context.startActivity(viewModel.apkEngine.buildInstallApkIntent(res.outputApk))
                                        }.onFailure { viewModel.showToast("Install failed: ${it.message}") }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Install")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.openViewer(ActiveViewer.SignatureViewer(res.outputApk)) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Verify") }
                                OutlinedButton(
                                    onClick = {
                                        val parent = res.outputApk.parentFile ?: viewModel.fileRepo.appWorkspaceDir
                                        viewModel.navigateTo(PaneSide.LEFT, parent.absolutePath, false)
                                        viewModel.closeViewer()
                                        viewModel.selectTopSection(TopSection.FILES)
                                    }
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = "Open folder", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
