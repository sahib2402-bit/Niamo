package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.apk.InstalledAppInfo
import com.niamo.nmanager.apk.InstalledAppsEngine
import com.niamo.nmanager.apk.NApkEditOptions
import com.niamo.nmanager.apk.NApkEditProgress
import com.niamo.nmanager.apk.NApkEditResult
import com.niamo.nmanager.apk.NApkEditorEngine
import com.niamo.nmanager.apk.NApkMetadata
import com.niamo.nmanager.apk.VerificationStatus
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NApkEditorScreen(
    initialApkFile: File?,
    viewModel: NManagerViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    BackHandler { viewModel.closeViewer() }

    var metadata by remember { mutableStateOf<NApkMetadata?>(null) }
    var isLoadingApk by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var editedLabel by remember { mutableStateOf("") }
    var editedPackage by remember { mutableStateOf("") }
    var editedVersionName by remember { mutableStateOf("") }
    var editedVersionCode by remember { mutableStateOf("1") }
    var customIconFile by remember { mutableStateOf<File?>(null) }
    var autoSign by remember { mutableStateOf(true) }
    var renameAuthorities by remember { mutableStateOf(true) }
    var renamePermissions by remember { mutableStateOf(true) }

    var showInstalledDialog by remember { mutableStateOf(false) }
    var showStorageApksDialog by remember { mutableStateOf(false) }
    var showIconSourceDialog by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }

    var buildProgress by remember { mutableStateOf<NApkEditProgress?>(null) }
    var isBuilding by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<NApkEditResult?>(null) }
    var buildError by remember { mutableStateOf<String?>(null) }
    var installedVerifyItem by remember { mutableStateOf<com.niamo.nmanager.apk.NApkVerificationItem?>(null) }

    fun loadApkFile(file: File) {
        isLoadingApk = true
        loadError = null
        lastResult = null
        buildError = null
        buildProgress = null
        installedVerifyItem = null
        scope.launch {
            NApkEditorEngine.inspectApk(context, file)
                .onSuccess { meta ->
                    metadata = meta
                    editedLabel = meta.appName
                    editedPackage = meta.packageName
                    editedVersionName = meta.versionName
                    editedVersionCode = meta.versionCode.toString()
                    customIconFile = null
                }
                .onFailure { err ->
                    loadError = err.message ?: "Failed to inspect APK."
                }
            isLoadingApk = false
        }
    }

    LaunchedEffect(initialApkFile) {
        if (initialApkFile != null && initialApkFile.exists()) {
            loadApkFile(initialApkFile)
        }
    }

    val apkDocPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isLoadingApk = true
            loadError = null
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "selected.apk"
                    val dir = File(context.cacheDir, "n_apk_editor_inputs").apply { mkdirs() }
                    val out = File(dir, name)
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        out.outputStream().use { dst -> inp.copyTo(dst) }
                    } ?: error("Unable to open selected APK.")
                    out
                }
            }
            isLoadingApk = false
            copied.onSuccess { loadApkFile(it) }.onFailure { loadError = it.message ?: "Could not copy APK." }
        }
    }

    val galleryIconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { NApkEditorEngine.copyPickedIconToCache(context, uri) }
            res.onSuccess {
                customIconFile = it
                viewModel.showToast("Custom icon ready for preview")
            }.onFailure {
                viewModel.showToast(it.message ?: "Unsupported image")
            }
        }
    }

    val fileIconPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { NApkEditorEngine.copyPickedIconToCache(context, uri) }
            res.onSuccess {
                customIconFile = it
                viewModel.showToast("Custom icon ready for preview")
            }.onFailure {
                viewModel.showToast(it.message ?: "Unsupported image")
            }
        }
    }

    val customIconBmp by produceState<Bitmap?>(initialValue = null, customIconFile) {
        value = withContext(Dispatchers.IO) {
            customIconFile?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) }
        }
    }

    fun startRebuild(signOutput: Boolean) {
        val meta = metadata ?: return
        val outDir = NManagerStorage.editedApkDir(context)
        val safeName = editedLabel.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "edited" }
        val suffix = if (signOutput) "edited_signed" else "edited_unsigned"
        val outFile = File(outDir, "${safeName}_v${editedVersionName.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")}_$suffix.apk")
        val opts = NApkEditOptions(
            newAppName = editedLabel.trim(),
            newPackageName = editedPackage.trim(),
            newVersionName = editedVersionName.trim(),
            newVersionCode = editedVersionCode.trim().toLongOrNull() ?: meta.versionCode,
            customIconFile = customIconFile,
            autoSign = signOutput,
            renameProviderAuthorities = renameAuthorities,
            renameCustomPermissions = renamePermissions
        )
        isBuilding = true
        buildError = null
        lastResult = null
        installedVerifyItem = null
        showPreviewDialog = false
        scope.launch {
            NApkEditorEngine.rebuildApk(context, meta, outFile, opts).collect { prog ->
                buildProgress = prog
                if (prog.isFinished) {
                    isBuilding = false
                    if (prog.error != null) {
                        buildError = prog.error
                    } else if (prog.result != null) {
                        val r = prog.result
                        lastResult = r
                        viewModel.showToast(
                            when {
                                !r.allEditsVerified -> "Warning: some edits failed verification"
                                signOutput && !r.signedAndVerified -> "Edits verified, signature failed"
                                r.signedAndVerified -> "All edits verified & APK signed!"
                                else -> "All edits verified (unsigned)"
                            }
                        )
                    }
                }
            }
        }
    }

    val editedDirDisplay = remember { NManagerStorage.displayPath(context, NManagerStorage.Subfolder.EDITED_APK) }

    val validationError = metadata?.let { meta ->
        NApkEditorEngine.validateEdits(meta.packageName, editedLabel, editedPackage, editedVersionName, editedVersionCode)
    }

    val changeSummary = remember(metadata, editedLabel, editedPackage, editedVersionName, editedVersionCode, customIconFile) {
        val meta = metadata ?: return@remember emptyList()
        buildList {
            if (editedLabel.trim() != meta.appName) add("App Name: ${meta.appName} → ${editedLabel.trim()}")
            if (editedPackage.trim() != meta.packageName) add("Package ID: ${meta.packageName} → ${editedPackage.trim()}")
            if (editedVersionName.trim() != meta.versionName) add("Version Name: ${meta.versionName} → ${editedVersionName.trim()}")
            if (editedVersionCode.trim() != meta.versionCode.toString()) add("Version Code: ${meta.versionCode} → ${editedVersionCode.trim()}")
            if (customIconFile != null) {
                val targetDesc = if (meta.iconResourceCount > 0) {
                    "${meta.iconResourceCount} ARSC icon ID(s) + ${meta.iconEntryPaths.size} raster entries"
                } else {
                    "${meta.iconEntryPaths.size} raster entries"
                }
                add("App Icon: Custom PNG ($targetDesc)")
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header bar
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("n_apk_editor_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("N APK Editor", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Output: $editedDirDisplay",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = {
                    val dir = NManagerStorage.editedApkDir(context)
                    viewModel.navigateTo(PaneSide.LEFT, dir.absolutePath, isSaf = false)
                    viewModel.closeViewer()
                }) {
                    Icon(Icons.Default.FolderOpen, contentDescription = "Open output folder", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Source APK Selection Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("1. Select APK Source", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showInstalledDialog = true },
                                modifier = Modifier.testTag("n_apk_editor_pick_installed")
                            ) {
                                Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Installed App")
                            }
                            OutlinedButton(
                                onClick = { showStorageApksDialog = true },
                                modifier = Modifier.testTag("n_apk_editor_pick_storage")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Internal Storage")
                            }
                            OutlinedButton(
                                onClick = { apkDocPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                                modifier = Modifier.testTag("n_apk_editor_pick_file")
                            ) {
                                Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("File Picker")
                            }
                        }

                        if (isLoadingApk) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Inspecting APK metadata…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        loadError?.let { err ->
                            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // 2. Loaded APK Info & Edit Form
            metadata?.let { meta ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ApkIconPreview(meta.iconBitmap, "Original APK icon", Modifier.size(54.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(meta.appName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(meta.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("v${meta.versionName} (${meta.versionCode}) • ${meta.dexCount} DEX${if (meta.isSplitApk) " • Split APK" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            val abiReport by androidx.compose.runtime.produceState<com.niamo.nmanager.apk.AbiCompatibilityReport?>(
                                initialValue = null,
                                key1 = meta.sourceFile.absolutePath
                            ) {
                                value = withContext(Dispatchers.IO) {
                                    runCatching {
                                        com.niamo.nmanager.apk.AbiCompatibilityAnalyzer.analyzeApk(meta.sourceFile)
                                    }.getOrNull()
                                }
                            }
                            abiReport?.let { abi ->
                                Surface(
                                    color = if (abi.isCompatibleWithDevice && !abi.isSplitBaseWarning)
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("n_apk_editor_abi_card")
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            "ABI & Native Libraries: ${abi.summaryLine()}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (abi.isCompatibleWithDevice && !abi.isSplitBaseWarning)
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            else MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            "Device: ${abi.deviceAbis.joinToString()} • APK: ${abi.apkAbis.ifEmpty { listOf("None") }.joinToString()}" +
                                                if (abi.hasLibMain) " • libmain.so: ${abi.libMainAbis.joinToString()}" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        abi.warnings.forEach { w ->
                                            Text("• $w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                            if (meta.compatibilityNotes.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                            Text("Compatibility & Limitations", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }
                                        meta.compatibilityNotes.forEach { note ->
                                            Text("• $note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Edit fields
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("2. Edit App Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            OutlinedTextField(
                                value = editedLabel,
                                onValueChange = { editedLabel = it },
                                label = { Text("Application Name / Label") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("n_apk_editor_label")
                            )
                            OutlinedTextField(
                                value = editedPackage,
                                onValueChange = { editedPackage = it },
                                label = { Text("Package Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("n_apk_editor_pkg")
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = editedVersionName,
                                    onValueChange = { editedVersionName = it },
                                    label = { Text("Version Name") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("n_apk_editor_ver_name")
                                )
                                OutlinedTextField(
                                    value = editedVersionCode,
                                    onValueChange = { editedVersionCode = it.filter(Char::isDigit) },
                                    label = { Text("Version Code") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f).testTag("n_apk_editor_ver_code")
                                )
                            }
                            if (editedPackage.trim() != meta.packageName) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Rename provider authorities safely", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    Switch(checked = renameAuthorities, onCheckedChange = { renameAuthorities = it })
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Rename custom permissions safely", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    Switch(checked = renamePermissions, onCheckedChange = { renamePermissions = it })
                                }
                            }
                            validationError?.let { err ->
                                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Icon Studio
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("3. Icon Studio", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    ApkIconPreview(meta.iconBitmap, "Original icon", Modifier.size(56.dp))
                                    Text("Original", style = MaterialTheme.typography.labelSmall)
                                }
                                Text("→", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    ApkIconPreview(customIconBmp ?: meta.iconBitmap, "New icon preview", Modifier.size(56.dp))
                                    Text(if (customIconBmp != null) "New Icon" else "Unchanged", style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(Modifier.weight(1f))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(onClick = { showIconSourceDialog = true }, modifier = Modifier.testTag("n_apk_editor_change_icon")) {
                                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (customIconFile != null) "Change" else "Select Icon")
                                    }
                                    if (customIconFile != null) {
                                        OutlinedButton(onClick = { customIconFile = null }) {
                                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Reset")
                                        }
                                    }
                                }
                            }
                            Text(
                                "Icon targets detected: ${meta.iconResourceCount} ARSC resource ID(s) • ${meta.iconEntryPaths.size} raster entries. Adaptive XML & roundIcon are replaced with density-scaled PNGs.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 4. Preview & Export
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("4. Preview & Export", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Auto-sign rebuilt APK (V1/V2/V3)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Switch(checked = autoSign, onCheckedChange = { autoSign = it })
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { showPreviewDialog = true },
                                    enabled = validationError == null && !isBuilding,
                                    modifier = Modifier.testTag("n_apk_editor_preview_export")
                                ) {
                                    Text("Preview & Rebuild APK")
                                }
                                OutlinedButton(
                                    onClick = { startRebuild(signOutput = false) },
                                    enabled = validationError == null && !isBuilding
                                ) {
                                    Text("Export Unsigned")
                                }
                            }
                            buildProgress?.takeIf { isBuilding }?.let { prog ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(prog.stage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    LinearProgressIndicator(
                                        progress = { (prog.current.toFloat() / prog.total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            buildError?.let { err ->
                                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Result Card
            lastResult?.let { res ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val overallOk = res.allEditsVerified && (!autoSign || res.signedAndVerified)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    when {
                                        !res.allEditsVerified -> Icons.Default.Error
                                        res.signedAndVerified -> Icons.Default.CheckCircle
                                        else -> Icons.Default.Warning
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        !res.allEditsVerified -> MaterialTheme.colorScheme.error
                                        res.signedAndVerified -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.tertiary
                                    }
                                )
                                Text(
                                    when {
                                        !res.allEditsVerified -> "Verification Failed — Check Report"
                                        res.signedAndVerified -> "All Changes Verified & Signed"
                                        overallOk -> "All Changes Verified (Unsigned)"
                                        else -> "Edits Verified — Signature Failed"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!res.allEditsVerified) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    ApkIconPreview(res.verifiedIconBitmap, "Verified icon from exported APK", Modifier.size(56.dp))
                                    Text("Exported Icon", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Output: ${res.outputApk.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(res.outputApk.absolutePath, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("ARSC patched: ${res.arscIconIdsPatched} icon ID(s), ${res.arscLabelIdsPatched} label ID(s) • ${res.replacedIconEntries} PNG entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    res.iconSimilarityPercent?.let { sim ->
                                        Text(
                                            "Icon pixel match: ${String.format(java.util.Locale.US, "%.1f%%", sim)}${res.extractedIconSource?.let { " • from $it" }.orEmpty()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (res.adaptiveXmlEntriesFound.isNotEmpty()) {
                                        Text(
                                            "Adaptive XML replaced: ${res.adaptiveXmlEntriesFound.size} file(s)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (res.verificationChecks.isNotEmpty()) {
                                HorizontalDivider()
                                Text("Post-Export Verification (read from output APK)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                res.verificationChecks.forEach { item ->
                                    val badgeColor = when (item.status) {
                                        VerificationStatus.PASS -> MaterialTheme.colorScheme.primary
                                        VerificationStatus.WARN -> MaterialTheme.colorScheme.tertiary
                                        VerificationStatus.FAIL -> MaterialTheme.colorScheme.error
                                    }
                                    val badgeBg = badgeColor.copy(alpha = 0.12f)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                                            Text(
                                                item.status.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text("${item.field}: ${item.actual}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                            if (item.status == VerificationStatus.FAIL) {
                                                Text("Expected: ${item.expected}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                            }
                                            item.detail?.let { d ->
                                                Text(d, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                            if (res.warnings.isNotEmpty()) {
                                HorizontalDivider()
                                res.warnings.take(4).forEach { w ->
                                    Text("• $w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            installedVerifyItem?.let { iv ->
                                val ivColor = when (iv.status) {
                                    VerificationStatus.PASS -> MaterialTheme.colorScheme.primary
                                    VerificationStatus.WARN -> MaterialTheme.colorScheme.tertiary
                                    VerificationStatus.FAIL -> MaterialTheme.colorScheme.error
                                }
                                Surface(color = ivColor.copy(alpha = 0.1f), shape = RoundedCornerShape(10.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("${iv.field}: ${iv.actual}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ivColor)
                                        iv.detail?.let { d ->
                                            Text(d, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { loadApkFile(res.outputApk) },
                                    modifier = Modifier.testTag("n_apk_editor_inspect_exported")
                                ) {
                                    Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Inspect Exported")
                                }
                                if (customIconFile != null) {
                                    OutlinedButton(
                                        onClick = {
                                            val expected = customIconFile ?: return@OutlinedButton
                                            scope.launch {
                                                installedVerifyItem = withContext(Dispatchers.IO) {
                                                    NApkEditorEngine.verifyInstalledAppIcon(context, res.newPackage, expected)
                                                }
                                            }
                                        },
                                        modifier = Modifier.testTag("n_apk_editor_verify_installed_icon")
                                    ) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Verify Installed Icon")
                                    }
                                }
                                OutlinedButton(onClick = {
                                    viewModel.openViewer(ActiveViewer.ApkSignerTool(res.outputApk))
                                }) {
                                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Sign APK")
                                }
                                OutlinedButton(onClick = {
                                    res.outputApk.parentFile?.let { dir ->
                                        viewModel.navigateTo(PaneSide.LEFT, dir.absolutePath, isSaf = false)
                                        viewModel.closeViewer()
                                    }
                                }) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open Folder")
                                }
                                OutlinedButton(onClick = {
                                    runCatching {
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", res.outputApk)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/vnd.android.package-archive"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Share Edited APK"))
                                    }.onFailure { viewModel.showToast("Share failed: ${it.message}") }
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share APK")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showIconSourceDialog) {
        AlertDialog(
            onDismissRequest = { showIconSourceDialog = false },
            title = { Text("Select App Icon") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose a replacement icon image (PNG, JPEG, or WEBP).", style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            showIconSourceDialog = false
                            galleryIconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Select from Gallery") }
                    OutlinedButton(
                        onClick = {
                            showIconSourceDialog = false
                            fileIconPicker.launch(arrayOf("image/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Select from File Manager") }
                }
            },
            confirmButton = { TextButton(onClick = { showIconSourceDialog = false }) { Text("Cancel") } }
        )
    }

    if (showPreviewDialog && metadata != null) {
        val meta = metadata!!
        AlertDialog(
            onDismissRequest = { showPreviewDialog = false },
            title = { Text("Confirm Rebuild & Export") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ApkIconPreview(meta.iconBitmap, "Old icon", Modifier.size(40.dp))
                        Text("→", color = MaterialTheme.colorScheme.primary)
                        ApkIconPreview(customIconBmp ?: meta.iconBitmap, "New icon", Modifier.size(40.dp))
                    }
                    HorizontalDivider()
                    Text("Original: ${meta.appName} (${meta.packageName}) v${meta.versionName} [${meta.versionCode}]", style = MaterialTheme.typography.labelSmall)
                    Text("Modified: ${editedLabel.trim()} (${editedPackage.trim()}) v${editedVersionName.trim()} [${editedVersionCode.trim()}]", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    HorizontalDivider()
                    if (changeSummary.isEmpty()) {
                        Text("No metadata/icon changes selected; APK will be repacked & re-signed.", style = MaterialTheme.typography.labelSmall)
                    } else {
                        changeSummary.forEach { line -> Text("• $line", style = MaterialTheme.typography.labelSmall) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Note: Re-signing changes the APK signature, so Android will not update the original installed app in place.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = { startRebuild(signOutput = autoSign) }) { Text(if (autoSign) "Rebuild & Sign" else "Rebuild Unsigned") }
            },
            dismissButton = { TextButton(onClick = { showPreviewDialog = false }) { Text("Cancel") } }
        )
    }

    if (showInstalledDialog) {
        InstalledApkPickerDialog(
            onDismiss = { showInstalledDialog = false },
            onPick = { app ->
                showInstalledDialog = false
                loadApkFile(app.baseApkFile)
            }
        )
    }

    if (showStorageApksDialog) {
        StorageApkPickerDialog(
            onDismiss = { showStorageApksDialog = false },
            onPick = { file ->
                showStorageApksDialog = false
                loadApkFile(file)
            }
        )
    }
}

@Composable
private fun ApkIconPreview(bitmap: Bitmap?, contentDescription: String, modifier: Modifier) {
    val framed = modifier
        .clip(RoundedCornerShape(12.dp))
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = contentDescription, contentScale = ContentScale.Fit, modifier = framed)
    } else {
        Box(framed, contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Android, contentDescription = contentDescription, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun InstalledApkPickerDialog(
    onDismiss: () -> Unit,
    onPick: (InstalledAppInfo) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<InstalledAppInfo>?>(initialValue = null) {
        value = InstalledAppsEngine.loadInstalledApps(context)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Installed App") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val list = apps
                if (list == null) {
                    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    val filtered = list.filter { query.isBlank() || it.appName.contains(query, true) || it.packageName.contains(query, true) }.take(80)
                    LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { onPick(app) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.appName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${app.packageName} • v${app.versionName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                if (app.splitApks.isNotEmpty()) {
                                    AssistChip(onClick = { onPick(app) }, label = { Text("Split") })
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun StorageApkPickerDialog(
    onDismiss: () -> Unit,
    onPick: (File) -> Unit
) {
    val context = LocalContext.current
    val apks by produceState<List<File>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            val roots = listOfNotNull(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                NManagerStorage.rootDir(context),
                runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            )
            val found = linkedSetOf<File>()
            fun walk(dir: File, depth: Int) {
                if (depth > 3 || found.size >= 100) return
                dir.listFiles()?.forEach { f ->
                    if (f.isDirectory && f.canRead() && f.name != "Android") walk(f, depth + 1)
                    else if (f.isFile && f.extension.equals("apk", true)) found += f
                }
            }
            roots.filter { it.exists() && it.canRead() }.forEach { walk(it, 0) }
            found.sortedByDescending { it.lastModified() }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("APKs in Internal Storage") },
        text = {
            val list = apks
            if (list == null) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (list.isEmpty()) {
                Text("No .apk files found in accessible Downloads or N Manager folders. Use File Picker for other locations.", style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
                    items(list, key = { it.absolutePath }) { f ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(f) }.padding(vertical = 8.dp)) {
                            Text(f.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${f.parentFile?.name ?: ""} • ${f.length() / 1024} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
