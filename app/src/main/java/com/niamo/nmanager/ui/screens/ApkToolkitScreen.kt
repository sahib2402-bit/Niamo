package com.niamo.nmanager.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.SignatureStatus
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApkToolkitScreen(apkFile: File, viewModel: NManagerViewModel, initialTab: Int = 0) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var report by remember { mutableStateOf<ApkInspectionReport?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var decodedSubXml by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showNativeCloneDialog by remember { mutableStateOf(false) }

    LaunchedEffect(apkFile.absolutePath) {
        loading = true
        viewModel.apkEngine.inspectApk(apkFile)
            .onSuccess {
                report = it
                errorMsg = null
            }
            .onFailure { errorMsg = it.message ?: "Failed to parse APK" }
        loading = false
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(report?.appLabel ?: apkFile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(report?.manifest?.packageName ?: "APK Inspector", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                }
                IconButton(onClick = {
                    runCatching {
                        context.startActivity(viewModel.apkEngine.buildInstallApkIntent(apkFile))
                    }.onFailure { viewModel.showToast("Install launch failed: ${it.message}") }
                }) {
                    Icon(Icons.Default.InstallMobile, contentDescription = "Install APK")
                }
                IconButton(onClick = {
                    val entry = viewModel.fileRepo.fileToEntry(apkFile)
                    runCatching {
                        context.startActivity(Intent.createChooser(viewModel.fileRepo.buildShareIntent(entry), "Share APK"))
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share APK")
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.niamo.nmanager.ui.components.GlobalAnimationLoader(size = 42.dp)
                    Text("Parsing Manifest, ARSC, Certificates & DEX…", style = MaterialTheme.typography.bodySmall)
                }
            }
            return
        }

        errorMsg?.let { err ->
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(err, color = MaterialTheme.colorScheme.error)
            }
            return
        }

        val rep = report ?: return
        val tabTitles = listOf("Overview", "Manifest", "Resources", "Entries & DEX")
        TabRow(selectedTabIndex = selectedTab) {
            tabTitles.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("apk_tab_$idx")
                )
            }
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Card {
                            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (rep.appIcon != null) {
                                    Image(
                                        bitmap = rep.appIcon.asImageBitmap(),
                                        contentDescription = "App icon",
                                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(14.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("APK", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(rep.appLabel, style = MaterialTheme.typography.titleMedium)
                                    Text(rep.manifest.packageName, style = MaterialTheme.typography.labelMedium, fontFamily = JetBrainsMonoFamily)
                                    Text(
                                        "v${rep.manifest.versionName} (${rep.manifest.versionCode ?: "—"}) • Min SDK ${rep.manifest.minSdk ?: "?"} / Target ${rep.manifest.targetSdk ?: "?"}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text("Size: ${FileManagerRepository.formatSize(rep.fileSizeBytes)}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.openViewer(ActiveViewer.DexAnalyzer(apkFile)) },
                                modifier = Modifier.testTag("open_dex_analyzer_btn")
                            ) {
                                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Inspect DEX & Smali (${rep.dexFiles.size})")
                            }
                            OutlinedButton(
                                onClick = { viewModel.importApkProject(apkFile) },
                                modifier = Modifier.testTag("import_apk_project_btn")
                            ) {
                                Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open in Project Workspace")
                            }
                            OutlinedButton(
                                onClick = { viewModel.openViewer(ActiveViewer.ManifestEditor(apkFile)) },
                                modifier = Modifier.testTag("toolkit_manifest_editor_btn")
                            ) { Text("Manifest Editor") }
                            OutlinedButton(
                                onClick = { viewModel.openViewer(ActiveViewer.SignatureViewer(apkFile)) },
                                modifier = Modifier.testTag("toolkit_signature_btn")
                            ) { Text("Certificates & Sig") }
                            OutlinedButton(
                                onClick = { viewModel.openViewer(ActiveViewer.ApkSignerTool(apkFile)) },
                                modifier = Modifier.testTag("toolkit_signer_btn")
                            ) { Text("Sign APK") }
                            OutlinedButton(
                                onClick = { showNativeCloneDialog = true },
                                modifier = Modifier.testTag("toolkit_clone_btn")
                            ) { Text("Clone APK") }
                            OutlinedButton(
                                onClick = { viewModel.openViewer(ActiveViewer.OptimizeApkTool(apkFile)) },
                                modifier = Modifier.testTag("toolkit_optimize_btn")
                            ) { Text("Optimize APK") }
                            OutlinedButton(
                                onClick = { viewModel.openViewer(ActiveViewer.EncryptedDexInspector(apkFile)) },
                                modifier = Modifier.testTag("toolkit_encrypted_dex_btn")
                            ) { Text("Encrypted DEX") }
                            OutlinedButton(
                                onClick = { viewModel.openViewer(ActiveViewer.ApkActionWorkspace(apkFile)) },
                                modifier = Modifier.testTag("toolkit_action_menu_btn")
                            ) { Text("APK Action Menu") }
                        }
                    }

                    item {
                        Card {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Component Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AssistChip(onClick = { selectedTab = 1 }, label = { Text("Permissions: ${rep.manifest.permissions.size}") })
                                    AssistChip(onClick = { selectedTab = 1 }, label = { Text("Activities: ${rep.manifest.activities.size}") })
                                    AssistChip(onClick = { selectedTab = 1 }, label = { Text("Services: ${rep.manifest.services.size}") })
                                    AssistChip(onClick = { selectedTab = 1 }, label = { Text("Receivers: ${rep.manifest.receivers.size}") })
                                    AssistChip(onClick = { selectedTab = 1 }, label = { Text("Providers: ${rep.manifest.providers.size}") })
                                    AssistChip(onClick = { selectedTab = 3 }, label = { Text("DEX: ${rep.dexFiles.size}") })
                                }
                            }
                        }
                    }

                    item {
                        val sigStatus = ApkSigningEngine.classifySignatureStatus(rep.signature)
                        Card {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        if (sigStatus == SignatureStatus.VALID) Icons.Default.CheckCircle else Icons.Default.Error,
                                        contentDescription = sigStatus.label,
                                        tint = when (sigStatus) {
                                            SignatureStatus.VALID -> semantic.success
                                            SignatureStatus.INVALID -> MaterialTheme.colorScheme.error
                                            SignatureStatus.UNSUPPORTED -> semantic.warning
                                        }
                                    )
                                    Text(
                                        "Signature Status: ${sigStatus.label}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    "Schemes: v1=${rep.signature.v1Scheme}  v2=${rep.signature.v2Scheme}  v3=${rep.signature.v3Scheme}  v4=${rep.signature.v4Scheme}  •  Signers: ${rep.signature.certificates.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFamily
                                )
                                rep.signature.certificates.forEachIndexed { idx, cert ->
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Text("Signer #${idx + 1}: ${cert.subject}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("Issuer: ${cert.issuer}\nAlg: ${cert.algorithm}\nSHA-1: ${cert.sha1}\nSHA-256: ${cert.sha256}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                }
                            }
                        }
                    }

                    if (rep.nativeAbis.isNotEmpty()) {
                        item {
                            Card {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text("Native ABIs", style = MaterialTheme.typography.titleSmall)
                                    Spacer(Modifier.height(6.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        rep.nativeAbis.forEach { abi -> AssistChip(onClick = {}, label = { Text(abi) }) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                var manifestSubTab by remember { mutableIntStateOf(0) }
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Decoded XML",
                            "Permissions (${rep.manifest.permissions.size})",
                            "Activities (${rep.manifest.activities.size})",
                            "Services (${rep.manifest.services.size})",
                            "Receivers (${rep.manifest.receivers.size})",
                            "Providers (${rep.manifest.providers.size})"
                        ).forEachIndexed { idx, lbl ->
                            FilterChip(selected = manifestSubTab == idx, onClick = { manifestSubTab = idx }, label = { Text(lbl) })
                        }
                    }
                    when (manifestSubTab) {
                        0 -> {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .background(semantic.codeBackground)
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                Text(
                                    rep.manifest.xmlText,
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        else -> {
                            val list = when (manifestSubTab) {
                                1 -> rep.manifest.permissions
                                2 -> rep.manifest.activities
                                3 -> rep.manifest.services
                                4 -> rep.manifest.receivers
                                else -> rep.manifest.providers
                            }
                            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(list) { item ->
                                    Card {
                                        Text(
                                            item,
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                val arsc = rep.arscTable
                if (arsc == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No resources.arsc found in this APK.")
                    }
                } else {
                    var useHierarchy by remember { mutableStateOf(true) }
                    var resQuery by remember { mutableStateOf("") }
                    var selectedType by remember { mutableStateOf("All") }
                    val types = remember(arsc) { listOf("All") + arsc.entries.map { it.typeName }.distinct().sorted() }
                    val filtered = remember(arsc, resQuery, selectedType) {
                        arsc.entries.filter { e ->
                            (selectedType == "All" || e.typeName == selectedType) &&
                                (resQuery.isBlank() ||
                                    e.entryName.contains(resQuery, true) ||
                                    e.valueText.contains(resQuery, true) ||
                                    e.idHex.contains(resQuery, true))
                        }.take(500)
                    }
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = useHierarchy,
                                onClick = { useHierarchy = true },
                                label = { Text("ARSC Tree") },
                                modifier = Modifier.testTag("arsc_mode_tree")
                            )
                            FilterChip(
                                selected = !useHierarchy,
                                onClick = { useHierarchy = false },
                                label = { Text("Flat List") },
                                modifier = Modifier.testTag("arsc_mode_flat")
                            )
                        }
                        if (useHierarchy) {
                            com.niamo.nmanager.ui.components.ArscHierarchyBrowser(
                                arscTable = arsc,
                                onEntrySelected = { entry ->
                                    viewModel.showToast("${entry.idHex} ${entry.typeName}/${entry.entryName}")
                                },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = resQuery,
                                onValueChange = { resQuery = it },
                                label = { Text("Search IDs, names, strings…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                scope.launch {
                                    val exportFile = File(viewModel.fileRepo.appWorkspaceDir, "${rep.manifest.packageName}_resources.txt")
                                    withContext(Dispatchers.IO) {
                                        exportFile.writeText(
                                            arsc.entries.joinToString("\n") { "${it.idHex}\t${it.typeName}/${it.entryName}\t[${it.configQualifier}]\t${it.valueText}" }
                                        )
                                    }
                                    viewModel.showToast("Exported ${arsc.entries.size} resources to Workspace")
                                }
                            }) {
                                Icon(Icons.Default.Download, contentDescription = "Export resources")
                            }
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            types.forEach { t ->
                                FilterChip(selected = selectedType == t, onClick = { selectedType = t }, label = { Text(t) })
                            }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(filtered) { res ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (res.colorInt != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(Color(res.colorInt), RoundedCornerShape(4.dp))
                                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${res.typeName}/${res.entryName} (${res.idHex})", style = MaterialTheme.typography.labelMedium, fontFamily = JetBrainsMonoFamily)
                                        Text("[${res.configQualifier}] ${res.valueText}", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                        }
                    }
                }
            }

            3 -> {
                var entryFilter by remember { mutableStateOf("") }
                val filteredEntries = remember(rep.allEntries, entryFilter) {
                    rep.allEntries.filter { entryFilter.isBlank() || it.path.contains(entryFilter, true) }.take(500)
                }
                Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = entryFilter,
                        onValueChange = { entryFilter = it },
                        label = { Text("Filter ${rep.allEntries.size} APK entries…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filteredEntries, key = { it.path }) { e ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (e.path.endsWith(".dex")) {
                                            viewModel.openViewer(ActiveViewer.DexAnalyzer(apkFile))
                                        } else if (e.path.endsWith(".xml")) {
                                            scope.launch {
                                                val xml = withContext(Dispatchers.IO) {
                                                    ZipFile(apkFile).use { z ->
                                                        val entry = z.getEntry(e.path)
                                                        val bytes = z.getInputStream(entry).readBytes()
                                                        AxmlParser.decodeXml(bytes, rep.arscTable?.idToRefMap ?: emptyMap())
                                                            .getOrElse { "Unable to decode binary XML: ${it.message}" }
                                                    }
                                                }
                                                decodedSubXml = e.path to xml
                                            }
                                        }
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(e.path, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                                    Text(
                                        "${FileManagerRepository.formatSize(e.uncompressedSize)} (compressed ${FileManagerRepository.formatSize(e.compressedSize)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }
            }
        }
    }

    decodedSubXml?.let { (path, xml) ->
        AlertDialog(
            onDismissRequest = { decodedSubXml = null },
            title = { Text(path) },
            text = {
                Box(modifier = Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                    Text(xml, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { decodedSubXml = null }) { Text("Close") } }
        )
    }

    if (showNativeCloneDialog) {
        com.niamo.nmanager.ui.components.MtNativeCloneApkDialog(
            initialApkFile = apkFile,
            viewModel = viewModel,
            onDismiss = { showNativeCloneDialog = false },
            onOpenAdvanced = { viewModel.openViewer(ActiveViewer.CloneApkTool(apkFile)) }
        )
    }
}
