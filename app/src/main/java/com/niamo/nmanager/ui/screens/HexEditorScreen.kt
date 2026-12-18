package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.editor.HexEditorEngine
import com.niamo.nmanager.editor.HexPage
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun HexEditorScreen(file: File, viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var pageOffset by remember { mutableLongStateOf(0L) }
    var hexPage by remember { mutableStateOf<HexPage?>(null) }
    var readOnly by remember { mutableStateOf(!file.canWrite()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val stagedPatches = remember { mutableStateMapOf<Long, Byte>() }

    var selectedByteOffset by remember { mutableStateOf<Long?>(null) }
    var showGoToOffset by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }

    fun loadCurrentPage(offset: Long) {
        scope.launch {
            HexEditorEngine.readPage(file, offset)
                .onSuccess {
                    hexPage = it
                    pageOffset = it.offset
                    errorText = null
                }
                .onFailure { errorText = it.message }
        }
    }

    LaunchedEffect(file.absolutePath) {
        loadCurrentPage(0L)
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize().background(semantic.codeBackground)) {
        Surface(color = semantic.toolbarSurface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("HEX: ${file.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    val total = hexPage?.totalFileSize ?: file.length()
                    Text(
                        "Offset 0x${pageOffset.toString(16).uppercase()} • ${FileManagerRepository.formatSize(total)} • ${stagedPatches.size} pending",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
                IconButton(onClick = { showSearchDialog = true }) {
                    Icon(Icons.Default.Search, contentDescription = "Search bytes")
                }
                TextButton(onClick = { showGoToOffset = true }) {
                    Text("Goto", fontFamily = JetBrainsMonoFamily)
                }
                IconButton(onClick = { readOnly = !readOnly }) {
                    Icon(
                        if (readOnly) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Toggle read-only"
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            HexEditorEngine.applyEditsAtomically(file, stagedPatches.toMap())
                                .onSuccess {
                                    stagedPatches.clear()
                                    loadCurrentPage(pageOffset)
                                    viewModel.showToast("Saved binary edits atomically")
                                }
                                .onFailure { viewModel.showToast("Save failed: ${it.message}") }
                        }
                    },
                    enabled = !readOnly && stagedPatches.isNotEmpty(),
                    modifier = Modifier.testTag("hex_save_btn")
                ) {
                    Icon(Icons.Default.Save, contentDescription = "Save hex changes")
                }
            }
        }

        // Paging Controls
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { loadCurrentPage((pageOffset - HexEditorEngine.PAGE_SIZE).coerceAtLeast(0L)) },
                enabled = pageOffset > 0L
            ) {
                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = null)
                Text("Prev 4KB")
            }
            OutlinedButton(
                onClick = {
                    val total = hexPage?.totalFileSize ?: 0L
                    val next = pageOffset + HexEditorEngine.PAGE_SIZE
                    if (next < total) loadCurrentPage(next)
                },
                enabled = hexPage != null && pageOffset + HexEditorEngine.PAGE_SIZE < hexPage!!.totalFileSize
            ) {
                Text("Next 4KB")
                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null)
            }
        }

        HorizontalDivider()

        errorText?.let { err ->
            Text(err, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }

        hexPage?.let { page ->
            val rows = (page.bytes.size + 15) / 16
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(rows) { rowIdx ->
                    val rowOffset = page.offset + rowIdx * 16L
                    val start = rowIdx * 16
                    val end = minOf(start + 16, page.bytes.size)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "%08X  ".format(rowOffset),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        for (col in 0 until 16) {
                            val idx = start + col
                            if (idx < end) {
                                val absOff = page.offset + idx
                                val patched = stagedPatches[absOff]
                                val byteVal = patched ?: page.bytes[idx]
                                val isSel = selectedByteOffset == absOff
                                Text(
                                    text = "%02X".format(byteVal.toInt() and 0xFF),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    fontWeight = if (patched != null) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        isSel -> MaterialTheme.colorScheme.onPrimary
                                        patched != null -> semantic.warning
                                        else -> MaterialTheme.colorScheme.onBackground
                                    },
                                    modifier = Modifier
                                        .background(
                                            if (isSel) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .clickable { selectedByteOffset = absOff }
                                        .padding(horizontal = 3.dp, vertical = 2.dp)
                                )
                            } else {
                                Text("  ", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 3.dp))
                            }
                            if (col == 7) Spacer(Modifier.width(6.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        val ascii = buildString {
                            for (col in start until end) {
                                val absOff = page.offset + col
                                val v = (stagedPatches[absOff] ?: page.bytes[col]).toInt() and 0xFF
                                append(if (v in 32..126) v.toChar() else '.')
                            }
                        }
                        Text(
                            text = "|$ascii|",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = semantic.syntaxString
                        )
                    }
                }
            }
        }
    }

    // Edit Single Byte Dialog
    selectedByteOffset?.let { off ->
        val page = hexPage
        val idx = (off - (page?.offset ?: 0L)).toInt()
        val currentByte = stagedPatches[off] ?: page?.bytes?.getOrNull(idx) ?: 0
        var hexInput by remember(off) { mutableStateOf("%02X".format(currentByte.toInt() and 0xFF)) }
        AlertDialog(
            onDismissRequest = { selectedByteOffset = null },
            title = { Text("Offset 0x${off.toString(16).uppercase()}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Decimal: ${currentByte.toInt() and 0xFF} • Signed: $currentByte",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFamily
                    )
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { hexInput = it.take(2).uppercase() },
                        label = { Text("Hex Byte (00–FF)") },
                        enabled = !readOnly,
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                if (!readOnly) {
                    Button(onClick = {
                        val parsed = hexInput.toIntOrNull(16)
                        if (parsed != null && parsed in 0..255) {
                            stagedPatches[off] = parsed.toByte()
                            selectedByteOffset = null
                        } else {
                            viewModel.showToast("Enter valid 2-digit hex (00–FF)")
                        }
                    }) { Text("Patch Byte") }
                }
            },
            dismissButton = { TextButton(onClick = { selectedByteOffset = null }) { Text("Close") } }
        )
    }

    if (showGoToOffset) {
        var offsetStr by remember { mutableStateOf("0x" + pageOffset.toString(16)) }
        AlertDialog(
            onDismissRequest = { showGoToOffset = false },
            title = { Text("Go to Offset") },
            text = {
                OutlinedTextField(
                    value = offsetStr,
                    onValueChange = { offsetStr = it },
                    label = { Text("Hex (0x...) or Decimal offset") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = offsetStr.trim()
                    val parsed = if (clean.startsWith("0x", ignoreCase = true)) {
                        clean.drop(2).toLongOrNull(16)
                    } else clean.toLongOrNull()
                    if (parsed != null) {
                        loadCurrentPage(parsed)
                        showGoToOffset = false
                    } else viewModel.showToast("Invalid offset")
                }) { Text("Jump") }
            },
            dismissButton = { TextButton(onClick = { showGoToOffset = false }) { Text("Cancel") } }
        )
    }

    if (showSearchDialog) {
        var query by remember { mutableStateOf("") }
        var asAscii by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            title = { Text("Search Bytes") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(if (asAscii) "ASCII text" else "Hex bytes (e.g. 50 4B 03 04)") },
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = asAscii, onCheckedChange = { asAscii = it })
                        Text("Search as ASCII string")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val needleResult = if (asAscii) Result.success(query.toByteArray(Charsets.UTF_8))
                        else HexEditorEngine.parseHexPattern(query)
                        needleResult.onSuccess { needle ->
                            HexEditorEngine.searchBytes(file, needle, pageOffset + 1)
                                .onSuccess { hit ->
                                    if (hit != null) {
                                        loadCurrentPage(hit)
                                        selectedByteOffset = hit
                                        showSearchDialog = false
                                    } else viewModel.showToast("Pattern not found")
                                }
                        }.onFailure { viewModel.showToast(it.message ?: "Invalid search") }
                    }
                }) { Text("Find") }
            },
            dismissButton = { TextButton(onClick = { showSearchDialog = false }) { Text("Cancel") } }
        )
    }
}
