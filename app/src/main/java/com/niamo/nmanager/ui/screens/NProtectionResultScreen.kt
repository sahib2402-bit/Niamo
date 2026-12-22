package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.niamo.nmanager.apk.ApkValidationAndDiagnosticsEngine
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.protection.BuildStepStatus
import com.niamo.nmanager.protection.NProtectionHistoryRecord
import java.io.File

enum class PostProtectionActionPref(val key: String, val label: String) {
    STAY_ON_RESULT("stay", "Stay on Result"),
    OPEN_FOLDER("folder", "Open Folder"),
    OPEN_IN_N_MANAGER("nmanager", "Open in N Manager"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NProtectionResultScreen(
    record: NProtectionHistoryRecord,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenInNManager: (File) -> Unit,
    onMessage: (String) -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val outputFile = remember(record.outputApkPath) { File(record.outputApkPath) }
    val outputFolder = remember(record) {
        record.outputFolderPath.ifBlank { outputFile.parent.orEmpty() }
    }
    var showReportDialog by remember { mutableStateOf(false) }
    var installStatusText by remember { mutableStateOf<String?>(null) }

    val prefs = remember { context.getSharedPreferences("nprot_prefs", Context.MODE_PRIVATE) }
    var postActionPref by remember {
        val saved = prefs.getString("post_protection_action", PostProtectionActionPref.STAY_ON_RESULT.key)
        mutableStateOf(PostProtectionActionPref.entries.firstOrNull { it.key == saved } ?: PostProtectionActionPref.STAY_ON_RESULT)
    }

    val reportText = remember(record) {
        val f = File(record.reportFilePath)
        if (record.reportFilePath.isNotBlank() && f.isFile) {
            runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
        } else null
    } ?: remember(record) { buildFallbackReportText(record) }

    fun copyReport() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("N Protection Report", reportText))
        onMessage("Protection report copied.")
    }

    fun shareApk() {
        if (!outputFile.isFile) {
            onMessage("Protected APK file not found on disk.")
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "com.niamo.nmanager.fileprovider", outputFile)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share ${outputFile.name}"))
        }.onFailure { err ->
            onMessage("Share failed: ${err.message}")
        }
    }

    fun installApk() {
        if (!outputFile.isFile) {
            onMessage("Protected APK file not found on disk.")
            return
        }
        installStatusText = "Opening Android Package Installer…"
        ApkValidationAndDiagnosticsEngine.installViaPackageInstaller(context, outputFile) { result ->
            val detail = listOfNotNull(result.message, result.solution).joinToString(" — ")
            installStatusText = "${if (result.success) "INSTALLED" else "INSTALL FAILED"} (${result.androidErrorCode}): $detail"
            onMessage(result.message)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Protection Result",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            record.modeName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("nprot_result_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Outcome hero card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (record.overallSuccess) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth().testTag("nprot_result_hero_card"),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            if (record.overallSuccess) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (record.overallSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            if (record.overallSuccess) "Verified & Exported" else "Verification Reported Issues",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (record.overallSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    Text(
                        record.outputApkName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (record.overallSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        "Saved to: $outputFolder",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (record.overallSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Primary action buttons (INSTALL, OPEN FOLDER, OPEN IN N MANAGER, SHARE, COPY REPORT, VIEW REPORT)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quick Actions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { installApk() },
                            enabled = outputFile.isFile,
                            modifier = Modifier.weight(1f).testTag("nprot_result_install_btn"),
                        ) {
                            Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("INSTALL", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onOpenFolder(outputFolder) },
                            modifier = Modifier.weight(1f).testTag("nprot_result_open_folder_btn"),
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("OPEN FOLDER", maxLines = 1)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onOpenInNManager(outputFile) },
                            enabled = outputFile.isFile,
                            modifier = Modifier.weight(1f).testTag("nprot_result_open_nmanager_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("OPEN IN N MANAGER", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { shareApk() },
                            enabled = outputFile.isFile,
                            modifier = Modifier.weight(1f).testTag("nprot_result_share_btn"),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SHARE APK", maxLines = 1)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { copyReport() },
                            modifier = Modifier.weight(1f).testTag("nprot_result_copy_report_btn"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("COPY REPORT", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showReportDialog = true },
                            modifier = Modifier.weight(1f).testTag("nprot_result_view_report_btn"),
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("VIEW REPORT", maxLines = 1)
                        }
                    }
                    installStatusText?.let { msg ->
                        Text(
                            msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Metrics card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Before / After Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    MetricRow("Original APK", "${record.sourceApkName} (${FileManagerRepository.formatSize(record.originalSizeBytes)})")
                    MetricRow("Protected APK", "${record.outputApkName} (${FileManagerRepository.formatSize(record.protectedSizeBytes)})")
                    MetricRow("Signing", "${if (record.signatureVerified) "VERIFIED" else "FAILED"} (${record.signatureSchemes})")
                    MetricRow("DEX Count", "${record.originalDexCount} → ${record.protectedDexCount}")
                    MetricRow("Debug Classes", "${record.originalDebugClasses} → ${record.protectedDebugClasses}")
                    MetricRow("Native Libs", "${record.nativeLibCount} .so • ${record.nativeLibVerificationSummary.ifBlank { "checked" }}")
                    if (record.buildDurationMs > 0L) {
                        MetricRow("Build Duration", "${record.buildDurationMs / 1000.0}s")
                    }
                    MetricRow("Full Output Path", record.outputApkPath)
                }
            }

            // Step breakdown (Applied / Skipped / External / Failed)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Module Execution Breakdown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    record.steps.forEachIndexed { idx, step ->
                        if (idx > 0) HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                when (step.status) {
                                    BuildStepStatus.PASS -> Icons.Filled.CheckCircle
                                    BuildStepStatus.FAIL -> Icons.Filled.ErrorOutline
                                    else -> Icons.Filled.Warning
                                },
                                contentDescription = null,
                                tint = when (step.status) {
                                    BuildStepStatus.PASS -> MaterialTheme.colorScheme.primary
                                    BuildStepStatus.FAIL -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.tertiary
                                },
                                modifier = Modifier.size(18.dp).padding(top = 2.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(step.stepName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(
                                        step.status.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = when (step.status) {
                                            BuildStepStatus.PASS -> MaterialTheme.colorScheme.primary
                                            BuildStepStatus.FAIL -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.tertiary
                                        },
                                    )
                                }
                                Text(step.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // Optional post-protection behavior preference (never auto-installs!)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("After Future Protection Runs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PostProtectionActionPref.entries.forEach { pref ->
                            FilterChip(
                                selected = postActionPref == pref,
                                onClick = {
                                    postActionPref = pref
                                    prefs.edit().putString("post_protection_action", pref.key).apply()
                                    onMessage("Default after protection: ${pref.label}")
                                },
                                label = { Text(pref.label) },
                                modifier = Modifier.testTag("nprot_after_pref_${pref.key}"),
                            )
                        }
                    }
                    Text(
                        "Android always requires manual user confirmation to install an APK.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showReportDialog) {
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Protection Report") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        reportText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { copyReport() }) { Text("Copy") }
            },
            confirmButton = {
                TextButton(onClick = { showReportDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

private fun buildFallbackReportText(record: NProtectionHistoryRecord): String = buildString {
    appendLine("N Protection Report — ${record.modeName}")
    appendLine("Source: ${record.sourceApkName} (${record.originalSizeBytes} bytes)")
    appendLine("Output: ${record.outputApkName} (${record.protectedSizeBytes} bytes)")
    appendLine("Path: ${record.outputApkPath}")
    appendLine("Signature: ${if (record.signatureVerified) "VERIFIED" else "INVALID"} (${record.signatureSchemes})")
    appendLine("DEX: ${record.originalDexCount} -> ${record.protectedDexCount}")
    appendLine("Debug Classes: ${record.originalDebugClasses} -> ${record.protectedDebugClasses}")
    appendLine("Native Libs: ${record.nativeLibCount} (${record.nativeLibVerificationSummary})")
    appendLine()
    record.steps.forEach {
        appendLine("[${it.status.label}] ${it.stepName}: ${it.detail}")
    }
}
