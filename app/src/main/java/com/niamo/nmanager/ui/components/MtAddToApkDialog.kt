package com.niamo.nmanager.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Dialog
import com.niamo.nmanager.apk.ApkAddProgress
import com.niamo.nmanager.apk.ApkAddReplaceEngine
import com.niamo.nmanager.apk.ApkUpdateMode
import kotlinx.coroutines.launch
import java.io.File
import java.util.zip.ZipFile

/**
 * Clean native-style APK Add / Replace dialog matching the MT Manager reference screenshot,
 * styled with N Manager's Material 3 White & Violet theme.
 */
@Composable
fun MtAddToApkDialog(
    targetApk: File,
    sources: List<File>,
    initialDestinationPath: String = "",
    onDismiss: () -> Unit,
    onCompleted: (File) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var destinationPath by remember { mutableStateOf(initialDestinationPath.trim('/')) }
    var selectedMode by remember { mutableStateOf(ApkUpdateMode.REPLACE_ALL) }
    var showModeDropdown by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var autoSign by remember { mutableStateOf(true) }
    var progress by remember { mutableStateOf<ApkAddProgress?>(null) }

    val recentPaths = remember { ApkAddReplaceEngine.loadRecentDestinations(context) }
    val apkFolders = remember(targetApk) {
        runCatching {
            val dirs = sortedSetOf<String>("")
            ZipFile(targetApk).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val norm = e.name.replace('\\', '/')
                    if (e.isDirectory) {
                        dirs += norm.trim('/')
                    } else {
                        val slash = norm.lastIndexOf('/')
                        if (slash > 0) dirs += norm.substring(0, slash)
                    }
                }
            }
            dirs.toList().take(60)
        }.getOrDefault(listOf("", "assets", "lib", "res"))
    }

    val isRunning = progress != null && progress?.isFinished == false
    val result = progress?.result

    Dialog(onDismissRequest = { if (!isRunning) onDismiss() }) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mt_add_to_apk_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Add",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Target: ${targetApk.name} • ${sources.size} item(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Destination path input + folder picker icon
                OutlinedTextField(
                    value = destinationPath,
                    onValueChange = { destinationPath = it },
                    label = { Text("Destination path inside APK") },
                    placeholder = { Text("e.g. assets/ or res/raw/ (empty = root)") },
                    singleLine = true,
                    enabled = !isRunning && result == null,
                    trailingIcon = {
                        Box {
                            IconButton(
                                onClick = { showFolderPicker = true },
                                enabled = !isRunning && result == null,
                                modifier = Modifier.testTag("mt_add_folder_picker_btn")
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = "Pick folder inside APK")
                            }
                            DropdownMenu(
                                expanded = showFolderPicker,
                                onDismissRequest = { showFolderPicker = false }
                            ) {
                                apkFolders.forEach { folder ->
                                    DropdownMenuItem(
                                        text = { Text(if (folder.isEmpty()) "/ (APK root)" else "$folder/") },
                                        onClick = {
                                            destinationPath = folder
                                            showFolderPicker = false
                                        }
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mt_add_destination_input")
                )

                if (recentPaths.isNotEmpty() && result == null) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recentPaths.forEach { recent ->
                            FilterChip(
                                selected = destinationPath.trim('/') == recent.trim('/'),
                                onClick = { destinationPath = recent.trim('/') },
                                label = { Text(if (recent.isBlank()) "/" else recent) }
                            )
                        }
                    }
                }

                // Update mode dropdown (matching screenshot 2)
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(enabled = !isRunning && result == null) { showModeDropdown = true }
                            .padding(vertical = 4.dp)
                            .testTag("mt_add_update_mode_selector"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Update mode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = selectedMode.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            Icons.Filled.ArrowDropDown,
                            contentDescription = "Select update mode",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    DropdownMenu(
                        expanded = showModeDropdown,
                        onDismissRequest = { showModeDropdown = false }
                    ) {
                        ApkUpdateMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(mode.displayName, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            mode.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                onClick = {
                                    selectedMode = mode
                                    showModeDropdown = false
                                }
                            )
                        }
                    }
                }

                // AUTO SIGN checkbox (matching screenshot 2)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(enabled = !isRunning && result == null) { autoSign = !autoSign }
                        .testTag("mt_add_auto_sign_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = autoSign,
                        onCheckedChange = if (!isRunning && result == null) { { autoSign = it } } else null,
                        modifier = Modifier.testTag("mt_add_auto_sign_checkbox")
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "AUTO SIGN",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Progress / Result summary
                progress?.let { prog ->
                    if (!prog.isFinished) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(prog.stage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (prog.error != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                prog.error,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (prog.result != null) {
                        val r = prog.result
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("mt_add_result_summary")
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(10.dp)
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    Text(
                                        "Saved: ${r.outputApk.name}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    "Added: ${r.addedCount} • Replaced: ${r.replacedCount} • Skipped: ${r.skippedCount} • Renamed: ${r.renamedCount} • Preserved: ${r.preservedEntryCount}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    "Signed: ${if (r.signedAndVerified) "YES (V1/V2/V3 verified)" else if (autoSign) "FAILED" else "NO (unsigned)"}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    r.nativeLibDiffSummary,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                                )
                                r.warnings.forEach { w ->
                                    Text("• $w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                // Bottom action buttons: CLOSE / OK (matching screenshot 2)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isRunning,
                        modifier = Modifier.testTag("mt_add_close_btn")
                    ) {
                        Text(if (result != null) "DONE" else "CLOSE", fontWeight = FontWeight.Bold)
                    }
                    if (result == null) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            enabled = !isRunning,
                            onClick = {
                                scope.launch {
                                    ApkAddReplaceEngine.addOrReplace(
                                        context = context,
                                        targetApk = targetApk,
                                        sources = sources,
                                        destinationPathInApk = destinationPath,
                                        updateMode = selectedMode,
                                        autoSign = autoSign,
                                    ).collect { prog ->
                                        progress = prog
                                        if (prog.isFinished && prog.result != null) {
                                            onMessage("Created ${prog.result.outputApk.name}")
                                            onCompleted(prog.result.outputApk)
                                        } else if (prog.isFinished && prog.error != null) {
                                            onMessage("Add failed: ${prog.error}")
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("mt_add_ok_btn")
                        ) {
                            Text("OK", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
