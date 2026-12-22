package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.dex.DexComparisonSummary
import com.niamo.nmanager.dex.DexFileHeaderInfo
import com.niamo.nmanager.dex.DexRepairAndInfoEngine
import com.niamo.nmanager.dex.DexRepairReport
import com.niamo.nmanager.dex.MultiDexSearchHit
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

private data class MultiDexMenuItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiDexActionScreen(
    apkFile: File,
    selectedDexNames: List<String>,
    viewModel: NManagerViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showDexInfo by remember { mutableStateOf(false) }
    var dexInfoList by remember { mutableStateOf<List<DexFileHeaderInfo>>(emptyList()) }
    var loadingInfo by remember { mutableStateOf(false) }

    var showRepairDialog by remember { mutableStateOf(false) }
    var repairReports by remember { mutableStateOf<List<DexRepairReport>>(emptyList()) }
    var repairedOutputPath by remember { mutableStateOf<String?>(null) }
    var runningRepair by remember { mutableStateOf(false) }

    var showDexToJarDialog by remember { mutableStateOf(false) }

    var showSearchDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchHits by remember { mutableStateOf<List<MultiDexSearchHit>>(emptyList()) }

    var showCompareDialog by remember { mutableStateOf(false) }
    var compareResult by remember { mutableStateOf<DexComparisonSummary?>(null) }
    var compareError by remember { mutableStateOf<String?>(null) }

    BackHandler { viewModel.closeViewer() }

    val actions = listOf(
        MultiDexMenuItem(
            id = "dex_editor_plus",
            title = "DEX Editor Plus",
            subtitle = "Multi-DEX Smali browser, class tree & advanced bytecode inspector",
            icon = Icons.Default.Code,
            onClick = { viewModel.openViewer(ActiveViewer.DexAnalyzer(apkFile, initialDexNames = selectedDexNames)) }
        ),
        MultiDexMenuItem(
            id = "dex_editor",
            title = "DEX Editor",
            subtitle = "Direct DEX viewer starting with ${selectedDexNames.firstOrNull() ?: "classes.dex"}",
            icon = Icons.Default.Description,
            onClick = { viewModel.openViewer(ActiveViewer.DexAnalyzer(apkFile, initialDexNames = listOfNotNull(selectedDexNames.firstOrNull()))) }
        ),
        MultiDexMenuItem(
            id = "arsc_editor",
            title = "ARSC Editor",
            subtitle = "Browse compiled resources.arsc entries, IDs & strings",
            icon = Icons.Default.DataObject,
            onClick = { viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 2)) }
        ),
        MultiDexMenuItem(
            id = "arsc_editor_plus",
            title = "ARSC Editor Plus",
            subtitle = "Full APK resource table, layout references & manifest inspector",
            icon = Icons.Default.Layers,
            onClick = { viewModel.openViewer(ActiveViewer.ManifestEditor(apkFile)) }
        ),
        MultiDexMenuItem(
            id = "translation_mode",
            title = "Translation Mode",
            subtitle = "Inspect & edit app resource strings across locales",
            icon = Icons.Default.Translate,
            onClick = { viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 2)) }
        ),
        MultiDexMenuItem(
            id = "dex_repair",
            title = "DEX Repair",
            subtitle = "Validate & repair file_size, SHA-1 signature & Adler32 checksum",
            icon = Icons.Default.Build,
            onClick = {
                showRepairDialog = true
                runningRepair = true
                repairReports = emptyList()
                repairedOutputPath = null
                scope.launch {
                    val (reports, savedPath) = withContext(Dispatchers.IO) {
                        val list = mutableListOf<DexRepairReport>()
                        val outDir = File(NManagerStorage.apkDir(context), "repaired_dex").apply { mkdirs() }
                        ZipFile(apkFile).use { zip ->
                            selectedDexNames.forEach { dexName ->
                                val entry = zip.getEntry(dexName) ?: return@forEach
                                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                                val rep = DexRepairAndInfoEngine.repairDexBytes(dexName, bytes)
                                list += rep
                                if (rep.repairedBytes != null && !rep.wasAlreadyHealthy) {
                                    File(outDir, "${apkFile.nameWithoutExtension}_$dexName").writeBytes(rep.repairedBytes)
                                }
                            }
                        }
                        list to if (list.any { !it.wasAlreadyHealthy && it.repairedBytes != null }) outDir.absolutePath else null
                    }
                    repairReports = reports
                    repairedOutputPath = savedPath
                    runningRepair = false
                }
            }
        ),
        MultiDexMenuItem(
            id = "dex_to_jar",
            title = "DEX to JAR",
            subtitle = "Toolchain check & export selected DEX files for conversion",
            icon = Icons.Default.Layers,
            onClick = { showDexToJarDialog = true }
        ),
        MultiDexMenuItem(
            id = "dex_info",
            title = "DEX Information",
            subtitle = "Header magic, sizes, Adler32/SHA-1 validity & class/method/string counts",
            icon = Icons.Default.Info,
            onClick = {
                showDexInfo = true
                loadingInfo = true
                scope.launch {
                    dexInfoList = withContext(Dispatchers.IO) {
                        DexRepairAndInfoEngine.inspectDexFiles(apkFile, selectedDexNames)
                    }
                    loadingInfo = false
                }
            }
        ),
        MultiDexMenuItem(
            id = "search_selected_dex",
            title = "Search Across Selected DEX",
            subtitle = "Search classes, methods & strings across ${selectedDexNames.size} DEX file(s)",
            icon = Icons.Default.Search,
            onClick = {
                searchHits = emptyList()
                showSearchDialog = true
            }
        ),
        MultiDexMenuItem(
            id = "compare_dex_files",
            title = "Compare DEX Files",
            subtitle = "Diff classes between two selected DEX files",
            icon = Icons.AutoMirrored.Filled.CompareArrows,
            onClick = {
                showCompareDialog = true
                compareResult = null
                compareError = null
                if (selectedDexNames.size >= 2) {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            DexRepairAndInfoEngine.compareDexPair(apkFile, selectedDexNames[0], selectedDexNames[1])
                        }
                        res.onSuccess { compareResult = it }
                            .onFailure { compareError = it.message ?: "Comparison failed" }
                    }
                } else {
                    compareError = "Select at least 2 DEX files in MultiDex to compare them."
                }
            }
        )
    )

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.closeViewer() },
                        modifier = Modifier.testTag("multidex_actions_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Multi-DEX Actions", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${apkFile.name} • ${selectedDexNames.size} selected",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Selected DEX Files", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(
                            selectedDexNames.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            items(actions, key = { it.id }) { item ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp)
                        .clickable { item.onClick() }
                        .testTag("multidex_action_${item.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(9.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDexInfo) {
        AlertDialog(
            onDismissRequest = { showDexInfo = false },
            title = { Text("DEX Information") },
            text = {
                if (loadingInfo) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Inspecting DEX headers...")
                    }
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(dexInfoList) { info ->
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(info.dexName, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                    Text("Magic: ${info.magicVersion} • Size: ${info.sizeBytes} B", style = MaterialTheme.typography.labelSmall)
                                    Text("Classes: ${info.classCount} • Methods: ${info.methodCount} • Fields: ${info.fieldCount} • Strings: ${info.stringCount}", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        "FileSize: ${if (info.fileSizeValid) "OK" else "MISMATCH"} • SHA-1: ${if (info.signatureValid) "OK" else "BAD"} • Adler32: ${if (info.checksumValid) "OK" else "BAD"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (info.isHealthy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                    info.parseError?.let {
                                        Text("Parse error: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDexInfo = false }) { Text("Close") } }
        )
    }

    if (showRepairDialog) {
        AlertDialog(
            onDismissRequest = { if (!runningRepair) showRepairDialog = false },
            title = { Text("DEX Repair") },
            text = {
                if (runningRepair) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Validating & repairing selected DEX headers...")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        repairReports.forEach { rep ->
                            Text("• ${rep.message}", style = MaterialTheme.typography.bodySmall)
                        }
                        repairedOutputPath?.let {
                            HorizontalDivider()
                            Text("Repaired files saved to:\n$it", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = !runningRepair, onClick = { showRepairDialog = false }) { Text("Close") } }
        )
    }

    if (showDexToJarDialog) {
        AlertDialog(
            onDismissRequest = { showDexToJarDialog = false },
            title = { Text("DEX to JAR") },
            text = { Text(DexRepairAndInfoEngine.dexToJarStatusMessage(), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val outDir = withContext(Dispatchers.IO) {
                            val dir = File(NManagerStorage.exportsDir(context), "dex_export_${apkFile.nameWithoutExtension}").apply { mkdirs() }
                            ZipFile(apkFile).use { zip ->
                                selectedDexNames.forEach { name ->
                                    val entry = zip.getEntry(name) ?: return@forEach
                                    File(dir, name).writeBytes(zip.getInputStream(entry).use { it.readBytes() })
                                }
                            }
                            dir
                        }
                        viewModel.showToast("Exported ${selectedDexNames.size} DEX file(s) to ${outDir.name}")
                        showDexToJarDialog = false
                    }
                }) { Text("Export DEX Files") }
            },
            dismissButton = { TextButton(onClick = { showDexToJarDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSearchDialog) {
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            title = { Text("Search Selected DEX") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Class, method, or string") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("multidex_search_input")
                    )
                    Button(
                        enabled = searchQuery.isNotBlank() && !searching,
                        onClick = {
                            searching = true
                            scope.launch {
                                searchHits = withContext(Dispatchers.IO) {
                                    DexRepairAndInfoEngine.searchAcrossDex(apkFile, selectedDexNames, searchQuery)
                                }
                                searching = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (searching) "Searching..." else "Search ${selectedDexNames.size} DEX file(s)") }
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(searchHits) { hit ->
                            Text(
                                "[${hit.dexName}] ${hit.kind}: ${hit.value}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSearchDialog = false }) { Text("Close") } }
        )
    }

    if (showCompareDialog) {
        AlertDialog(
            onDismissRequest = { showCompareDialog = false },
            title = { Text("Compare DEX Files") },
            text = {
                val res = compareResult
                val err = compareError
                when {
                    err != null -> Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    res == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Comparing classes...")
                    }
                    else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${res.leftDex} (${res.leftClassCount} classes) vs ${res.rightDex} (${res.rightClassCount} classes)", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                        Text("Common: ${res.commonClassCount} • Only in ${res.leftDex}: ${res.onlyInLeft.size} • Only in ${res.rightDex}: ${res.onlyInRight.size}", style = MaterialTheme.typography.labelSmall)
                        if (res.onlyInLeft.isNotEmpty()) {
                            Text("Sample only in ${res.leftDex}:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(res.onlyInLeft.take(6).joinToString("\n"), style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        }
                        if (res.onlyInRight.isNotEmpty()) {
                            Text("Sample only in ${res.rightDex}:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(res.onlyInRight.take(6).joinToString("\n"), style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCompareDialog = false }) { Text("Close") } }
        )
    }
}
