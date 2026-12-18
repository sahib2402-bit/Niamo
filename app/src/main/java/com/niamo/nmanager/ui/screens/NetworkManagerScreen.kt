package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.database.NetworkProfileEntity
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.network.NetworkClientEngine
import com.niamo.nmanager.network.RemoteEntry
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun NetworkManagerScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles by viewModel.networkProfiles.collectAsStateWithLifecycle()

    var showAddProfile by remember { mutableStateOf(false) }
    var activeProfile by remember { mutableStateOf<NetworkProfileEntity?>(null) }
    var currentRemotePath by remember { mutableStateOf("/") }
    var remoteEntries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    var deleteRemoteTarget by remember { mutableStateOf<RemoteEntry?>(null) }

    fun loadRemoteDir(profile: NetworkProfileEntity, path: String) {
        scope.launch {
            isBusy = true
            NetworkClientEngine.listDirectory(profile, path)
                .onSuccess {
                    remoteEntries = it
                    currentRemotePath = path
                }
                .onFailure { viewModel.showToast("Network error: ${it.message}") }
            isBusy = false
        }
    }

    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val prof = activeProfile ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                isBusy = true
                val name = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)?.name ?: "upload_file"
                val tmp = File(context.cacheDir, name)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    tmp.outputStream().use { out -> inp.copyTo(out) }
                }
                NetworkClientEngine.uploadFile(prof, tmp, currentRemotePath)
                    .onSuccess {
                        viewModel.showToast("Uploaded $name")
                        loadRemoteDir(prof, currentRemotePath)
                    }
                    .onFailure { viewModel.showToast("Upload failed: ${it.message}") }
                isBusy = false
            }
        }
    }

    BackHandler {
        if (activeProfile != null) activeProfile = null else viewModel.closeViewer()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (activeProfile != null) activeProfile = null else viewModel.closeViewer()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(activeProfile?.name ?: "Network File Manager (Optional)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        activeProfile?.let { "${it.protocol}://${it.host}$currentRemotePath" } ?: "FTP, FTPS, SFTP, SMB2/3, WebDAV",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
                if (activeProfile == null) {
                    IconButton(onClick = { showAddProfile = true }, modifier = Modifier.testTag("add_network_profile_btn")) {
                        Icon(Icons.Default.Add, contentDescription = "Add connection")
                    }
                } else {
                    IconButton(onClick = { uploadPicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Default.CloudUpload, contentDescription = "Upload file")
                    }
                }
            }
        }

        if (isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        val prof = activeProfile
        if (prof == null) {
            if (profiles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Lan, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("No Network Profiles", style = MaterialTheme.typography.titleMedium)
                        Text("N Manager works completely offline. Add an optional FTP, SFTP, SMB, or WebDAV profile when needed.", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { showAddProfile = true }) { Text("Add Connection") }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(profiles, key = { it.id }) { item ->
                        Card {
                            Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${item.name} (${item.protocol})", style = MaterialTheme.typography.titleSmall)
                                    Text("${item.username}@${item.host}:${item.port}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        isBusy = true
                                        NetworkClientEngine.testConnection(item)
                                            .onSuccess { viewModel.showToast(it) }
                                            .onFailure { viewModel.showToast("Test failed: ${it.message}") }
                                        isBusy = false
                                    }
                                }) { Text("Test") }
                                Spacer(Modifier.width(6.dp))
                                Button(onClick = {
                                    activeProfile = item
                                    loadRemoteDir(item, item.remoteBasePath.ifBlank { "/" })
                                }) { Text("Browse") }
                                IconButton(onClick = { scope.launch { viewModel.db.networkProfileDao().delete(item) } }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete profile")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(
                    onClick = {
                        val parent = currentRemotePath.trimEnd('/').substringBeforeLast('/', "").ifBlank { "/" }
                        loadRemoteDir(prof, parent)
                    },
                    enabled = currentRemotePath != "/"
                ) { Text("Up Directory") }
                Text("${remoteEntries.size} item(s)", style = MaterialTheme.typography.labelMedium)
            }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(remoteEntries, key = { it.fullPath }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.isDirectory) loadRemoteDir(prof, entry.fullPath)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (entry.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                            contentDescription = null,
                            tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.name, style = MaterialTheme.typography.bodyMedium)
                            if (!entry.isDirectory) {
                                Text(FileManagerRepository.formatSize(entry.sizeBytes), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (!entry.isDirectory) {
                            IconButton(onClick = {
                                scope.launch {
                                    isBusy = true
                                    val dest = File(viewModel.fileRepo.appWorkspaceDir, entry.name)
                                    NetworkClientEngine.downloadFile(prof, entry.fullPath, dest)
                                        .onSuccess { viewModel.showToast("Downloaded to Workspace: ${it.name}") }
                                        .onFailure { viewModel.showToast("Download failed: ${it.message}") }
                                    isBusy = false
                                }
                            }) {
                                Icon(Icons.Default.CloudDownload, contentDescription = "Download ${entry.name}")
                            }
                        }
                        IconButton(onClick = { deleteRemoteTarget = entry }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete remote", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }

    if (showAddProfile) {
        AddNetworkProfileDialog(
            onDismiss = { showAddProfile = false },
            onSave = { entity ->
                scope.launch {
                    viewModel.db.networkProfileDao().insert(entity)
                    showAddProfile = false
                    viewModel.showToast("Saved connection profile")
                }
            }
        )
    }

    deleteRemoteTarget?.let { target ->
        val prof = activeProfile
        AlertDialog(
            onDismissRequest = { deleteRemoteTarget = null },
            title = { Text("Delete Remote Item?") },
            text = { Text("Permanently delete ${target.fullPath} on ${prof?.host}?") },
            confirmButton = {
                Button(onClick = {
                    deleteRemoteTarget = null
                    if (prof != null) {
                        scope.launch {
                            NetworkClientEngine.deleteRemote(prof, target.fullPath, target.isDirectory)
                                .onSuccess { loadRemoteDir(prof, currentRemotePath) }
                                .onFailure { viewModel.showToast("Delete failed: ${it.message}") }
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteRemoteTarget = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddNetworkProfileDialog(
    onDismiss: () -> Unit,
    onSave: (NetworkProfileEntity) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf("SFTP") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("22") }
    var username by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var basePath by remember { mutableStateOf("/") }
    var smbShare by remember { mutableStateOf("") }
    var useHttps by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Network Connection") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("FTP" to "21", "FTPS" to "21", "SFTP" to "22", "SMB" to "445", "WEBDAV" to "80").forEach { (p, defPort) ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p; port = defPort },
                            label = { Text(p) }
                        )
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host / IP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (protocol == "SMB") {
                    OutlinedTextField(value = smbShare, onValueChange = { smbShare = it }, label = { Text("SMB Share Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (protocol == "WEBDAV") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useHttps, onCheckedChange = { useHttps = it; if (it) port = "443" })
                        Text("Use HTTPS")
                    }
                }
                OutlinedTextField(value = basePath, onValueChange = { basePath = it }, label = { Text("Remote Base Path") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        NetworkProfileEntity(
                            name = name.ifBlank { "$protocol @ $host" },
                            protocol = protocol,
                            host = host.trim(),
                            port = port.toIntOrNull() ?: 22,
                            username = username.trim(),
                            secret = secret,
                            remoteBasePath = basePath.ifBlank { "/" },
                            smbShare = smbShare.trim(),
                            useHttps = useHttps
                        )
                    )
                },
                enabled = host.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
