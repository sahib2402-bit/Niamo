package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import com.niamo.nmanager.utilities.BinaryCompareSummary
import com.niamo.nmanager.utilities.ComparisonEngine
import com.niamo.nmanager.utilities.DiffLine
import com.niamo.nmanager.utilities.DiffLineType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class CompareMode(val label: String) {
    TEXT("Text / XML / JSON"),
    BINARY("Binary / Hex"),
    METADATA("Metadata"),
    APK("APK & Resources"),
    DEX("DEX Metadata")
}

@Composable
fun CompareScreen(initialLeft: File?, initialRight: File?, viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var leftFile by remember { mutableStateOf(initialLeft) }
    var rightFile by remember { mutableStateOf(initialRight) }
    var mode by remember { mutableStateOf(CompareMode.TEXT) }

    var textDiff by remember { mutableStateOf<List<DiffLine>>(emptyList()) }
    var binarySummary by remember { mutableStateOf<BinaryCompareSummary?>(null) }
    var tableRows by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }
    var statusMsg by remember { mutableStateOf("Pick two files to compare") }

    suspend fun copyUriToCache(uri: android.net.Uri, tag: String): File? {
        return runCatching {
            val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "${tag}_file"
            val dir = File(context.cacheDir, "compare").apply { mkdirs() }
            val out = File(dir, "${tag}_$name")
            context.contentResolver.openInputStream(uri)?.use { inp ->
                out.outputStream().use { it.write(inp.readBytes()) }
            }
            out
        }.getOrNull()
    }

    val leftPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { leftFile = copyUriToCache(uri, "left") }
    }
    val rightPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { rightFile = copyUriToCache(uri, "right") }
    }

    fun runCompare() {
        val l = leftFile ?: return
        val r = rightFile ?: return
        scope.launch {
            statusMsg = "Comparing…"
            when (mode) {
                CompareMode.TEXT -> {
                    val (lt, rt) = withContext(Dispatchers.IO) {
                        val lStr = if (l.extension.equals("xml", true)) {
                            val b = l.readBytes()
                            AxmlParser.decodeXml(b).getOrElse { b.decodeToString() }
                        } else l.readText()
                        val rStr = if (r.extension.equals("xml", true)) {
                            val b = r.readBytes()
                            AxmlParser.decodeXml(b).getOrElse { b.decodeToString() }
                        } else r.readText()
                        lStr to rStr
                    }
                    textDiff = ComparisonEngine.diffLines(lt, rt)
                    statusMsg = "Diff complete: ${textDiff.count { it.type != DiffLineType.SAME }} changed line(s)"
                }

                CompareMode.BINARY -> {
                    ComparisonEngine.compareBinaryFiles(l, r)
                        .onSuccess {
                            binarySummary = it
                            statusMsg = "${it.totalDifferingBytes} differing byte(s)"
                        }
                        .onFailure { statusMsg = "Error: ${it.message}" }
                }

                CompareMode.METADATA -> {
                    val le = viewModel.fileRepo.fileToEntry(l)
                    val re = viewModel.fileRepo.fileToEntry(r)
                    tableRows = ComparisonEngine.compareMetadata(le, re)
                    statusMsg = "Metadata compared"
                }

                CompareMode.APK -> {
                    val lr = viewModel.apkEngine.inspectApk(l)
                    val rr = viewModel.apkEngine.inspectApk(r)
                    if (lr.isSuccess && rr.isSuccess) {
                        tableRows = ComparisonEngine.compareApkReports(lr.getOrThrow(), rr.getOrThrow())
                        statusMsg = "APK & Resource comparison complete"
                    } else {
                        statusMsg = "Both files must be valid APKs"
                    }
                }

                CompareMode.DEX -> {
                    val ld = DexSmaliEngine.loadFromApkOrDex(l)
                    val rd = DexSmaliEngine.loadFromApkOrDex(r)
                    if (ld.isSuccess && rd.isSuccess) {
                        tableRows = ComparisonEngine.compareDexSummaries(ld.getOrThrow().summaries, rd.getOrThrow().summaries)
                        statusMsg = "DEX metadata compared"
                    } else {
                        statusMsg = "Both files must be valid DEX or APK files"
                    }
                }
            }
        }
    }

    LaunchedEffect(leftFile, rightFile, mode) {
        if (leftFile != null && rightFile != null) runCompare()
    }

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
                Text("File Comparison Toolkit", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Button(
                    onClick = { runCompare() },
                    enabled = leftFile != null && rightFile != null,
                    modifier = Modifier.testTag("run_compare_btn")
                ) {
                    Icon(Icons.Default.Compare, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Compare")
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { leftPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                Text(leftFile?.name ?: "Pick Left File", maxLines = 1)
            }
            OutlinedButton(onClick = { rightPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
                Text(rightFile?.name ?: "Pick Right File", maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompareMode.entries.forEach { m ->
                FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
            }
        }

        Text(statusMsg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        HorizontalDivider()

        when (mode) {
            CompareMode.TEXT -> {
                LazyColumn(
                    modifier = Modifier.weight(1f).background(semantic.codeBackground).horizontalScroll(rememberScrollState()),
                    contentPadding = PaddingValues(8.dp)
                ) {
                    items(textDiff) { line ->
                        val bg = when (line.type) {
                            DiffLineType.ADDED -> semantic.diffAddedBg
                            DiffLineType.REMOVED -> semantic.diffRemovedBg
                            DiffLineType.SAME -> Color.Transparent
                        }
                        val prefix = when (line.type) {
                            DiffLineType.ADDED -> "+"
                            DiffLineType.REMOVED -> "-"
                            DiffLineType.SAME -> " "
                        }
                        Text(
                            text = "${(line.leftLineNum?.toString() ?: "").padStart(4)} ${(line.rightLineNum?.toString() ?: "").padStart(4)} $prefix ${line.text}",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            CompareMode.BINARY -> {
                val sum = binarySummary
                if (sum != null) {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item {
                            Card {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("Left: ${sum.leftSize} B • Right: ${sum.rightSize} B", style = MaterialTheme.typography.bodySmall)
                                    Text("Differing Bytes: ${sum.totalDifferingBytes} • First Diff: ${sum.firstDiffOffset?.let { "0x${it.toString(16).uppercase()}" } ?: "Identical"}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        items(sum.sampleRows) { row ->
                            val lHex = row.leftByte?.let { "%02X".format(it.toInt() and 0xFF) } ?: "--"
                            val rHex = row.rightByte?.let { "%02X".format(it.toInt() and 0xFF) } ?: "--"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (row.differs) semantic.diffChangedBg else Color.Transparent)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("0x%08X".format(row.offset), fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                Text("L: $lHex", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                Text("R: $rHex", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            CompareMode.METADATA, CompareMode.APK, CompareMode.DEX -> {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(tableRows) { (field, leftVal, rightVal) ->
                        val differs = leftVal != rightVal
                        Card {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (differs) semantic.diffChangedBg else Color.Transparent)
                                    .padding(10.dp)
                            ) {
                                Text(field, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                Text("L: $leftVal", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                Text("R: $rightVal", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
