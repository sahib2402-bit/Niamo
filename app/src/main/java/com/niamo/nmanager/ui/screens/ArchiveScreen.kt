package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.archive.ArchiveEngine
import com.niamo.nmanager.archive.ArchiveEntryItem
import com.niamo.nmanager.archive.ArchiveFormat
import com.niamo.nmanager.archive.ArchiveInfo
import com.niamo.nmanager.archive.ArchiveProgress
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ArchiveScreen(archiveFile: File, viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<ArchiveInfo?>(null) }
    var entries by remember { mutableStateOf<List<ArchiveEntryItem>>(emptyList()) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var password by remember { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<ArchiveProgress?>(null) }
    var extractJob by remember { mutableStateOf<Job?>(null) }
    var renameEntryTarget by remember { mutableStateOf<ArchiveEntryItem?>(null) }

    fun reload(pwd: String? = password) {
        scope.launch {
            ArchiveEngine.inspectArchive(archiveFile, pwd)
                .onSuccess { (i, list) ->
                    info = i
                    entries = list
                    errorMessage = null
                }
                .onFailure { err ->
                    errorMessage = err.message ?: "Failed to read archive"
                }
        }
    }

    val addFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val tmp = File(context.cacheDir, "zip_add_${System.currentTimeMillis()}").apply { mkdirs() }
                val name = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)?.name ?: "added_file"
                val copy = File(tmp, name)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    copy.outputStream().use { out -> input.copyTo(out) }
                }
                ArchiveEngine.addFilesToZip(archiveFile, listOf(copy), password)
                    .onSuccess {
                        viewModel.showToast("Added $name to archive")
                        reload()
                    }
                    .onFailure { viewModel.showToast(it.message ?: "Failed to add file") }
            }
        }
    }

    LaunchedEffect(archiveFile.absolutePath) { reload() }
    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(archiveFile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    info?.let { i ->
                        Text(
                            "${i.format.label} • ${i.entryCount} entries • ${FileManagerRepository.formatSize(i.totalCompressedBytes)}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                IconButton(onClick = { showPasswordDialog = true }) {
                    Icon(Icons.Default.Key, contentDescription = "Set archive password")
                }
                if (info?.format == ArchiveFormat.ZIP) {
                    IconButton(onClick = { addFileLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Default.Add, contentDescription = "Add file to ZIP")
                    }
                }
            }
        }

        progress?.let { p ->
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${p.taskLabel}: ${p.currentEntry}", style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(
                            progress = { if (p.totalEntries > 0) p.processedEntries.toFloat() / p.totalEntries else 0f },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        )
                    }
                    TextButton(onClick = {
                        extractJob?.cancel()
                        progress = null
                    }) { Text("Cancel") }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val dest = File(archiveFile.parentFile ?: viewModel.fileRepo.appWorkspaceDir, archiveFile.nameWithoutExtension)
                    extractJob = scope.launch {
                        runCatching {
                            ArchiveEngine.extractArchive(archiveFile, dest, null, password).collect { p ->
                                progress = if (p.isFinished) null else p
                            }
                            viewModel.showToast("Extracted to ${dest.name}")
                            viewModel.refreshPane(viewModel.activePane.value)
                        }.onFailure {
                            progress = null
                            viewModel.showToast("Extraction error: ${it.message}")
                        }
                    }
                },
                modifier = Modifier.weight(1f).testTag("extract_all_btn")
            ) {
                Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Extract All")
            }

            if (selectedPaths.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        val dest = File(archiveFile.parentFile ?: viewModel.fileRepo.appWorkspaceDir, archiveFile.nameWithoutExtension)
                        extractJob = scope.launch {
                            runCatching {
                                ArchiveEngine.extractArchive(archiveFile, dest, selectedPaths, password).collect { p ->
                                    progress = if (p.isFinished) null else p
                                }
                                viewModel.showToast("Extracted ${selectedPaths.size} entry(s)")
                                viewModel.refreshPane(viewModel.activePane.value)
                            }.onFailure {
                                progress = null
                                viewModel.showToast("Extraction error: ${it.message}")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Extract Selected (${selectedPaths.size})")
                }
            }
        }

        errorMessage?.let { err ->
            Card(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Archive Notice", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                    Text(err, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { showPasswordDialog = true }) { Text("Enter Password / Retry") }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(entries, key = { it.path }) { entry ->
                val checked = entry.path in selectedPaths
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            selectedPaths = if (checked) selectedPaths - entry.path else selectedPaths + entry.path
                        }
                    )
                    Icon(
                        Icons.Default.FolderZip,
                        contentDescription = null,
                        tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.path, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, fontWeight = if (entry.isDirectory) FontWeight.Bold else FontWeight.Normal)
                        val sz = if (entry.sizeBytes >= 0) FileManagerRepository.formatSize(entry.sizeBytes) else "Stream"
                        Text("$sz${if (entry.isEncrypted) " • Encrypted" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (info?.format == ArchiveFormat.ZIP && !entry.isDirectory) {
                        IconButton(onClick = { renameEntryTarget = entry }) {
                            Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename archive entry")
                        }
                        IconButton(onClick = {
                            scope.launch {
                                ArchiveEngine.removeZipEntry(archiveFile, entry.path, password)
                                    .onSuccess { viewModel.showToast("Removed ${entry.name}"); reload() }
                                    .onFailure { viewModel.showToast(it.message ?: "Remove failed") }
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete archive entry")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }

    if (showPasswordDialog) {
        var pwdInput by remember { mutableStateOf(password ?: "") }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("Archive Password") },
            text = {
                OutlinedTextField(
                    value = pwdInput,
                    onValueChange = { pwdInput = it },
                    label = { Text("Password") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    password = pwdInput.ifBlank { null }
                    showPasswordDialog = false
                    reload(password)
                }) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { showPasswordDialog = false }) { Text("Cancel") } }
        )
    }

    renameEntryTarget?.let { entry ->
        RenameDialog(
            currentName = entry.path,
            onDismiss = { renameEntryTarget = null },
            onConfirm = { newPath ->
                scope.launch {
                    ArchiveEngine.renameZipEntry(archiveFile, entry.path, newPath, password)
                        .onSuccess { viewModel.showToast("Renamed entry"); reload() }
                        .onFailure { viewModel.showToast(it.message ?: "Rename failed") }
                }
                renameEntryTarget = null
            }
        )
    }
}
