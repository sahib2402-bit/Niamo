package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.archive.ArchiveFormat
import com.niamo.nmanager.filesystem.BatchRenameConfig
import com.niamo.nmanager.filesystem.EncodingDetectionResult
import com.niamo.nmanager.filesystem.FileChecksums
import com.niamo.nmanager.filesystem.FileEntry
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.FileSignatureResult
import com.niamo.nmanager.filesystem.HashAndCryptoUtils
import com.niamo.nmanager.settings.LocalNStrings
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CreateEntryDialog(
    title: String,
    label: String,
    initialValue: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialValue) }
    val strings = LocalNStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_entry_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("create_entry_confirm")
            ) {
                Text(strings.ok)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun RenameDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    val strings = LocalNStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.rename) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(strings.rename) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("rename_confirm")
            ) { Text(strings.rename) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun ConfirmDeleteDialog(
    entries: List<FileEntry>,
    moveToTrashDefault: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (permanent: Boolean) -> Unit
) {
    var permanent by remember { mutableStateOf(!moveToTrashDefault) }
    val strings = LocalNStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Default.Warning,
                contentDescription = strings.warningTitle,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("${strings.delete} (${entries.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    entries.take(5).joinToString("\n") { "• ${it.name}" } +
                        if (entries.size > 5) "\n…and ${entries.size - 5} more" else "",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (moveToTrashDefault) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = permanent, onCheckedChange = { permanent = it })
                        Text("Delete permanently (skip Trash)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(permanent) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(strings.delete)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun BatchRenameDialog(
    entries: List<FileEntry>,
    onDismiss: () -> Unit,
    onConfirm: (BatchRenameConfig) -> Unit
) {
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var addNumbering by remember { mutableStateOf(false) }
    var newExt by remember { mutableStateOf("") }

    val previewSample = remember(entries, prefix, suffix, findText, replaceText, useRegex, addNumbering, newExt) {
        val first = entries.firstOrNull() ?: return@remember ""
        val base = if (first.isDirectory) first.name else first.name.substringBeforeLast('.', first.name)
        val ext = if (first.isDirectory) "" else first.name.substringAfterLast('.', "")
        var b = base
        if (findText.isNotEmpty()) {
            b = runCatching {
                if (useRegex) Regex(findText).replace(b, replaceText) else b.replace(findText, replaceText)
            }.getOrDefault(b)
        }
        b = prefix + b + suffix + if (addNumbering) "_01" else ""
        val finalExt = if (first.isDirectory) "" else newExt.ifBlank { ext }
        if (finalExt.isNotEmpty()) "$b.$finalExt" else b
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch Rename (${entries.size} items)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Prefix") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = suffix, onValueChange = { suffix = it }, label = { Text("Suffix") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text("Find") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace With") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useRegex, onCheckedChange = { useRegex = it })
                    Text("Use Regex", style = MaterialTheme.typography.bodySmall)
                    Checkbox(checked = addNumbering, onCheckedChange = { addNumbering = it })
                    Text("Add _01, _02", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(value = newExt, onValueChange = { newExt = it }, label = { Text("Override Extension (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (previewSample.isNotEmpty()) {
                    Text("Preview: $previewSample", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        BatchRenameConfig(
                            prefix = prefix,
                            suffix = suffix,
                            findText = findText,
                            replaceText = replaceText,
                            useRegex = useRegex,
                            addNumbering = addNumbering,
                            changeExtension = newExt
                        )
                    )
                },
                modifier = Modifier.testTag("batch_rename_confirm")
            ) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateArchiveDialog(
    selectedEntries: List<FileEntry>,
    defaultLevel: Int,
    onDismiss: () -> Unit,
    onConfirm: (fileName: String, format: ArchiveFormat, level: Int, password: String?) -> Unit
) {
    val creatableFormats = remember { ArchiveFormat.entries.filter { it.supportsCreate } }
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    val baseName = selectedEntries.firstOrNull()?.name?.substringBeforeLast('.') ?: "archive"
    var name by remember { mutableStateOf(baseName) }
    var level by remember { mutableIntStateOf(defaultLevel) }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Archive (${selectedEntries.size} items)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Archive Name (without extension)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Format", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    creatableFormats.forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.label) }
                        )
                    }
                }
                Text("Compression Level: $level", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = level.toFloat(),
                    onValueChange = { level = it.toInt() },
                    valueRange = 1f..9f,
                    steps = 7
                )
                if (format == ArchiveFormat.ZIP) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Optional AES-256 Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val ext = when (format) {
                        ArchiveFormat.ZIP -> "zip"
                        ArchiveFormat.SEVEN_Z -> "7z"
                        ArchiveFormat.TAR -> "tar"
                        ArchiveFormat.TAR_GZ -> "tar.gz"
                        ArchiveFormat.GZIP -> "gz"
                        ArchiveFormat.BZIP2 -> "bz2"
                        ArchiveFormat.XZ -> "xz"
                        ArchiveFormat.ZSTD -> "zst"
                        ArchiveFormat.LZ4 -> "lz4"
                        ArchiveFormat.RAR -> "rar"
                    }
                    onConfirm("${name.trim()}.$ext", format, level, password.ifBlank { null })
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("create_archive_confirm")
            ) { Text("Compress") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilePropertiesDialog(
    entry: FileEntry,
    onDismiss: () -> Unit,
    onOpenAsText: (File) -> Unit,
    onOpenAsHex: (File) -> Unit,
    onOpenAsApk: (File) -> Unit,
    onOpenAsArchive: (File) -> Unit,
    onOpenAsSqlite: (File) -> Unit,
    onOpenAsDex: (File) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var checksums by remember { mutableStateOf<FileChecksums?>(null) }
    var signature by remember { mutableStateOf<FileSignatureResult?>(null) }
    var encoding by remember { mutableStateOf<EncodingDetectionResult?>(null) }
    var loading by remember { mutableStateOf(!entry.isDirectory && !entry.isSafDocument) }
    var codecInput by remember { mutableStateOf(entry.name) }
    var codecOutput by remember { mutableStateOf("") }

    LaunchedEffect(entry.path) {
        if (!entry.isDirectory && !entry.isSafDocument) {
            withContext(Dispatchers.IO) {
                val f = File(entry.path)
                if (f.exists() && f.canRead()) {
                    val header = runCatching {
                        f.inputStream().use { inp ->
                            val buf = ByteArray(4096)
                            val r = inp.read(buf)
                            if (r > 0) buf.copyOf(r) else ByteArray(0)
                        }
                    }.getOrDefault(ByteArray(0))
                    signature = HashAndCryptoUtils.inspectSignature(header)
                    encoding = HashAndCryptoUtils.detectEncoding(header)
                    checksums = runCatching { HashAndCryptoUtils.computeChecksums(f) }.getOrNull()
                }
            }
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.name, maxLines = 2) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PropertyRow("Path", entry.path)
                PropertyRow("Type", if (entry.isDirectory) "Directory" else entry.mimeType)
                PropertyRow("Size", "${FileManagerRepository.formatSize(entry.sizeBytes)} (${entry.sizeBytes} B)")
                PropertyRow("Modified", FileManagerRepository.formatDate(entry.lastModifiedMillis))
                PropertyRow("Permissions", "${if (entry.canRead) "R" else "-"}${if (entry.canWrite) "W" else "-"}")

                signature?.let {
                    PropertyRow("Signature", it.detectedFormat)
                    PropertyRow("Magic Bytes", it.magicHex)
                }
                encoding?.let {
                    PropertyRow("Encoding", "${it.charsetName} (${it.confidence})")
                }

                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.padding(4.dp), strokeWidth = 2.dp)
                        Text("Computing MD5 / SHA-1 / SHA-256 / SHA-512…", style = MaterialTheme.typography.bodySmall)
                    }
                } else checksums?.let { sums ->
                    HorizontalDivider()
                    Text("Checksums", style = MaterialTheme.typography.titleSmall)
                    HashCopyRow("MD5", sums.md5) { clipboard.setText(AnnotatedString(sums.md5)) }
                    HashCopyRow("SHA-1", sums.sha1) { clipboard.setText(AnnotatedString(sums.sha1)) }
                    HashCopyRow("SHA-256", sums.sha256) { clipboard.setText(AnnotatedString(sums.sha256)) }
                    HashCopyRow("SHA-512", sums.sha512) { clipboard.setText(AnnotatedString(sums.sha512)) }
                }

                if (!entry.isDirectory && !entry.isSafDocument) {
                    HorizontalDivider()
                    Text("Open With Module", style = MaterialTheme.typography.titleSmall)
                    val file = File(entry.path)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(onClick = { onDismiss(); onOpenAsText(file) }, label = { Text("Text Editor") })
                        AssistChip(onClick = { onDismiss(); onOpenAsHex(file) }, label = { Text("Hex Editor") })
                        AssistChip(onClick = { onDismiss(); onOpenAsArchive(file) }, label = { Text("Archive") })
                        AssistChip(onClick = { onDismiss(); onOpenAsApk(file) }, label = { Text("APK Toolkit") })
                        AssistChip(onClick = { onDismiss(); onOpenAsDex(file) }, label = { Text("DEX / Smali") })
                        AssistChip(onClick = { onDismiss(); onOpenAsSqlite(file) }, label = { Text("SQLite") })
                    }
                }

                HorizontalDivider()
                Text("Quick Base64 / URL Codec", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = codecInput,
                    onValueChange = { codecInput = it },
                    label = { Text("Input") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { codecOutput = HashAndCryptoUtils.encodeBase64(codecInput) }) { Text("B64 Enc") }
                    OutlinedButton(onClick = { codecOutput = HashAndCryptoUtils.decodeBase64(codecInput).getOrElse { "Invalid Base64" } }) { Text("B64 Dec") }
                    OutlinedButton(onClick = { codecOutput = HashAndCryptoUtils.encodeUrl(codecInput) }) { Text("URL Enc") }
                    OutlinedButton(onClick = { codecOutput = HashAndCryptoUtils.decodeUrl(codecInput).getOrElse { "Invalid URL" } }) { Text("URL Dec") }
                }
                if (codecOutput.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            codecOutput,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
    }
}

@Composable
private fun HashCopyRow(label: String, hash: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text(hash, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, maxLines = 2)
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.padding(2.dp))
        }
    }
}
