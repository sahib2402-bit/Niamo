package com.niamo.nmanager.ui.components

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.niamo.nmanager.apk.ApkExtractProgress
import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.InstalledAppInfo
import com.niamo.nmanager.apk.InstalledAppsEngine
import com.niamo.nmanager.dex.EncryptedDexAnalyzer
import com.niamo.nmanager.filesystem.FileChecksums
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.HashAndCryptoUtils
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MtDialogSurface: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
private val MtMenuSurface: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
private val MtActionBlue: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val MtLabelGray: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val MtValueText: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface

@Composable
fun MtApkMetadataDialog(
    apkFile: File,
    installedApp: InstalledAppInfo?,
    isInstalledMode: Boolean,
    viewModel: NManagerViewModel,
    onDismiss: () -> Unit,
    onViewInPane: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current

    var report by remember { mutableStateOf<ApkInspectionReport?>(null) }
    var deviceInstalled by remember { mutableStateOf(installedApp) }
    var protectionSummary by remember { mutableStateOf("Scanning…") }
    var appIconBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showFunctionMenu by remember { mutableStateOf(false) }
    var showExtractDialog by remember { mutableStateOf(false) }

    LaunchedEffect(apkFile.absolutePath, apkFile.lastModified(), apkFile.length(), installedApp?.packageName, isInstalledMode) {
        val rep = viewModel.apkEngine.inspectApk(apkFile).getOrNull()
        report = rep
        appIconBitmap = if (isInstalledMode && installedApp != null) {
            withContext(Dispatchers.IO) { InstalledAppsEngine.loadAppIconBitmap(context, installedApp.packageName) }
                ?: rep?.appIcon
        } else {
            rep?.appIcon ?: withContext(Dispatchers.IO) {
                com.niamo.nmanager.apk.ApkLauncherIconResolver.extractBestIconFromApk(
                    context = context,
                    apkFile = apkFile,
                    preferDirectRaster = true
                ).bitmap
            }
        }
        val pkg = installedApp?.packageName ?: rep?.manifest?.packageName
        if (deviceInstalled == null && pkg != null && pkg != "unknown.package") {
            deviceInstalled = InstalledAppsEngine.findByPackage(context, pkg)
        }
        val dexCheck = EncryptedDexAnalyzer.inspectTarget(apkFile).getOrNull()
        protectionSummary = when {
            dexCheck == null -> "Unavailable"
            dexCheck.detectedIndicators.isEmpty() -> "No Detected"
            else -> dexCheck.detectedIndicators.first()
        }
    }

    val manifest = report?.manifest
    val resolvedPkg = if (isInstalledMode) {
        deviceInstalled?.packageName ?: manifest?.packageName ?: "—"
    } else {
        manifest?.packageName ?: deviceInstalled?.packageName ?: "—"
    }
    val resolvedTitle = if (isInstalledMode) {
        deviceInstalled?.appName ?: report?.appLabel ?: apkFile.nameWithoutExtension
    } else {
        report?.appLabel ?: deviceInstalled?.appName ?: apkFile.nameWithoutExtension
    }
    val resolvedVersionName = if (isInstalledMode) {
        deviceInstalled?.versionName ?: manifest?.versionName ?: "—"
    } else {
        manifest?.versionName ?: deviceInstalled?.versionName ?: "—"
    }
    val resolvedVersionCode = (manifest?.versionCode ?: deviceInstalled?.versionCode)?.toString() ?: "—"
    val resolvedSize = FileManagerRepository.formatSize(apkFile.length())
    val sigSummary = report?.signature?.let { sig ->
        val schemes = buildList {
            if (sig.v1Scheme) add("V1")
            if (sig.v2Scheme) add("V2")
            if (sig.v3Scheme) add("V3")
            if (sig.v4Scheme) add("V4")
        }
        when {
            schemes.isNotEmpty() -> schemes.joinToString(" + ")
            sig.isVerified -> "Verified"
            else -> "Unverified / Unsigned"
        }
    } ?: "Inspecting…"

    val targetSdk = (manifest?.targetSdk ?: deviceInstalled?.targetSdk)?.let(::formatAndroidSdk) ?: "—"
    val minSdk = (manifest?.minSdk ?: deviceInstalled?.minSdk)?.let(::formatAndroidSdk) ?: "—"
    val installedText = deviceInstalled?.let { "${it.versionName} (${it.versionCode})" } ?: "Not Installed"
    val dataDir1 = if (resolvedPkg != "—") "/data/user/0/$resolvedPkg" else "—"
    val dataDir2 = if (resolvedPkg != "—") "/storage/emulated/0/Android/data/$resolvedPkg" else "—"
    val apkPathText = deviceInstalled?.baseApkFile?.absolutePath ?: apkFile.absolutePath
    val firstInstallText = deviceInstalled?.firstInstallTime?.takeIf { it > 0 }?.let(::formatFullTimestamp) ?: "—"
    val lastUpdateText = deviceInstalled?.lastUpdateTime?.takeIf { it > 0 }?.let(::formatFullTimestamp) ?: "—"
    val uidText = deviceInstalled?.uid?.toString() ?: "—"

    val rows = listOf(
        "Package name" to resolvedPkg,
        "Version code" to resolvedVersionCode,
        "File size" to resolvedSize,
        "Signature" to sigSummary,
        "Protection" to protectionSummary,
        "Target SDK" to targetSdk,
        "Minimum SDK" to minSdk,
        "Installed" to installedText,
        "Data directory 1" to dataDir1,
        "Data directory 2" to dataDir2,
        "APK path" to apkPathText,
        "First install" to firstInstallText,
        "Last update" to lastUpdateText,
        "UID" to uidText
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MtDialogSurface,
            shape = RoundedCornerShape(8.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mt_apk_metadata_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (appIconBitmap != null) {
                        Image(
                            bitmap = appIconBitmap!!.asImageBitmap(),
                            contentDescription = resolvedTitle,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Android, contentDescription = resolvedTitle, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            resolvedTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            resolvedVersionName,
                            color = MtLabelGray,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    rows.forEach { (label, value) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboardManager.setText(AnnotatedString(value))
                                    viewModel.showToast("Copied $label")
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = label,
                                color = MtLabelGray,
                                fontSize = 13.sp,
                                modifier = Modifier.width(122.dp)
                            )
                            Text(
                                text = value,
                                color = MtValueText,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showFunctionMenu = true },
                        modifier = Modifier.testTag("mt_apk_function_btn")
                    ) {
                        Text(
                            text = if (isInstalledMode) "MORE" else "FUNCTION",
                            color = MtActionBlue,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (isInstalledMode) {
                        TextButton(
                            onClick = { showExtractDialog = true },
                            modifier = Modifier.testTag("mt_apk_extract_btn")
                        ) {
                            Text("EXTRACT APK", color = MtActionBlue, fontWeight = FontWeight.Medium)
                        }
                    } else {
                        if (onViewInPane != null) {
                            TextButton(
                                onClick = {
                                    onDismiss()
                                    onViewInPane()
                                },
                                modifier = Modifier.testTag("mt_apk_view_btn")
                            ) {
                                Text("VIEW", color = MtActionBlue, fontWeight = FontWeight.Medium)
                            }
                        }
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(viewModel.apkEngine.buildInstallApkIntent(apkFile))
                                }.onFailure { viewModel.showToast("Install failed: ${it.message}") }
                            },
                            modifier = Modifier.testTag("mt_apk_install_btn")
                        ) {
                            Text("INSTALL", color = MtActionBlue, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }

    if (showFunctionMenu) {
        MtFunctionMenuDialog(
            apkFile = apkFile,
            report = report,
            installedApp = deviceInstalled,
            viewModel = viewModel,
            onDismiss = { showFunctionMenu = false },
            onCloseParent = onDismiss
        )
    }

    if (showExtractDialog) {
        MtExtractApkDialog(
            apkFile = apkFile,
            report = report,
            installedInfo = deviceInstalled,
            viewModel = viewModel,
            onDismiss = { showExtractDialog = false }
        )
    }
}

@Composable
fun MtFunctionMenuDialog(
    apkFile: File,
    report: ApkInspectionReport?,
    installedApp: InstalledAppInfo?,
    viewModel: NManagerViewModel,
    onDismiss: () -> Unit,
    onCloseParent: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showCloneDialog by remember { mutableStateOf(false) }
    var showNativeCloneDialog by remember { mutableStateOf(false) }
    var showHashDialog by remember { mutableStateOf(false) }
    var showNApkEditorChooser by remember { mutableStateOf(false) }
    var showCompatReport by remember { mutableStateOf(false) }
    var compatReportText by remember { mutableStateOf<String?>(null) }
    var showExtractApkDialog by remember { mutableStateOf(false) }
    var hashResult by remember { mutableStateOf<FileChecksums?>(null) }
    var optimizing by remember { mutableStateOf(false) }

    val items = listOf(
        "N APK Editor" to {
            showNApkEditorChooser = true
            Unit
        },
        "Sign APK" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.ApkSignerTool(apkFile))
        },
        "Clone APK" to {
            showNativeCloneDialog = true
            Unit
        },
        "Optimize APK" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.OptimizeApkTool(apkFile))
        },
        "APK Analyzer" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 0))
        },
        "Signature Manager" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.SignatureVerificationManager(apkFile))
        },
        "Extract APK" to {
            showExtractApkDialog = true
            Unit
        },
        "APK Compatibility Checker" to {
            showCompatReport = true
            compatReportText = null
            scope.launch {
                val summary = withContext(Dispatchers.IO) {
                    val startup = com.niamo.nmanager.apk.ApkStartupValidator.validate(apkFile)
                    val abi = com.niamo.nmanager.apk.AbiCompatibilityAnalyzer.analyzeApk(apkFile)
                    buildString {
                        appendLine("Startup Integrity: ${startup.summaryLine()}")
                        startup.checks.forEach { c ->
                            appendLine("  [${c.severity}] ${c.title}: ${c.detail}")
                        }
                        appendLine()
                        appendLine("ABI / Native Libs: ${abi.summaryLine()}")
                        if (abi.apkAbis.isNotEmpty()) appendLine("  APK ABIs: ${abi.apkAbis.joinToString()}")
                        if (abi.matchingAbis.isNotEmpty()) appendLine("  Matching Device ABIs: ${abi.matchingAbis.joinToString()}")
                        appendLine("  resources.arsc aligned: ${if (startup.arscAligned) "Yes" else "No"}")
                    }
                }
                compatReportText = summary
            }
            Unit
        },
        "Signature Information" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.SignatureViewer(apkFile))
        },
        "Signature Verification" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.SignatureViewer(apkFile))
        },
        "APK Information" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 0))
        },
        "Manifest Editor" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.ManifestEditor(apkFile))
        },
        "DEX Analysis" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.DexAnalyzer(apkFile))
        },
        "Encrypted DEX Inspection" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.EncryptedDexInspector(apkFile))
        },
        "Resources Analysis" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 2))
        },
        "APK Comparison" to {
            onDismiss(); onCloseParent()
            viewModel.openViewer(ActiveViewer.CompareTool(leftFile = apkFile))
        },
        "Share APK" to {
            scope.launch {
                runCatching {
                    val pkg = report?.manifest?.packageName ?: apkFile.nameWithoutExtension
                    val ver = report?.manifest?.versionName ?: "1.0"
                    val shareFile = InstalledAppsEngine.prepareShareableApkCopy(context, apkFile, "${pkg}_v$ver")
                    val uri = FileProvider.getUriForFile(context, "com.niamo.nmanager.fileprovider", shareFile)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share APK"))
                }.onFailure { viewModel.showToast("Share failed: ${it.message}") }
            }
            onDismiss()
        },
        "File Hash & Checksums" to {
            showHashDialog = true
            scope.launch { hashResult = HashAndCryptoUtils.computeChecksums(apkFile) }
            Unit
        },
        "Edit Full Project Workspace" to {
            onDismiss(); onCloseParent()
            viewModel.importApkProject(apkFile)
        },
        "Export Project ZIP" to {
            scope.launch {
                viewModel.apkEngine.importAuthorizedProject(apkFile)
                    .onSuccess { proj ->
                        val dest = File(viewModel.fileRepo.appWorkspaceDir, "${proj.packageName}_project.zip")
                        viewModel.apkEngine.exportProjectZip(proj, dest)
                            .onSuccess { zip -> viewModel.showToast("Exported: ${zip.name}") }
                            .onFailure { viewModel.showToast("Export failed: ${it.message}") }
                    }
                    .onFailure { viewModel.showToast("Project setup failed: ${it.message}") }
            }
            onDismiss(); onCloseParent()
        }
    )

    Dialog(onDismissRequest = { if (!optimizing) onDismiss() }) {
        Surface(
            color = MtMenuSurface,
            shape = RoundedCornerShape(4.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mt_function_menu_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (optimizing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .padding(vertical = 8.dp)
                ) {
                    items(items.size) { idx ->
                        val (label, action) = items[idx]
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = !optimizing, onClick = action)
                                .padding(horizontal = 22.dp, vertical = 12.dp)
                                .testTag("mt_func_item_$idx"),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = label,
                                color = MtValueText,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNativeCloneDialog) {
        MtNativeCloneApkDialog(
            initialApkFile = apkFile,
            viewModel = viewModel,
            onDismiss = {
                showNativeCloneDialog = false
                onDismiss()
            },
            onOpenAdvanced = {
                showNativeCloneDialog = false
                onDismiss(); onCloseParent()
                viewModel.openViewer(ActiveViewer.CloneApkTool(apkFile))
            }
        )
    }

    if (showCloneDialog) {
        var newName by remember {
            mutableStateOf("${installedApp?.appName ?: report?.appLabel ?: apkFile.nameWithoutExtension} Copy")
        }
        var working by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!working) showCloneDialog = false },
            title = { Text("Clone APK Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Create an editable workspace copy with full decoded manifest, resources, DEX, and original backup.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Workspace Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newName.isNotBlank() && !working,
                    onClick = {
                        working = true
                        scope.launch {
                            viewModel.apkEngine.importAuthorizedProject(apkFile, customProjectName = newName.trim())
                                .onSuccess { proj ->
                                    viewModel.showToast("Cloned workspace: ${proj.name}")
                                    showCloneDialog = false
                                    onDismiss(); onCloseParent()
                                    viewModel.openViewer(ActiveViewer.ApkProjects(proj.id, initialTab = 0))
                                }
                                .onFailure {
                                    viewModel.showToast("Clone failed: ${it.message}")
                                    working = false
                                }
                        }
                    }
                ) { Text(if (working) "Cloning…" else "Clone") }
            },
            dismissButton = {
                TextButton(enabled = !working, onClick = { showCloneDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showHashDialog) {
        AlertDialog(
            onDismissRequest = { showHashDialog = false },
            title = { Text("File Checksums: ${apkFile.name}") },
            text = {
                val res = hashResult
                if (res == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                        Text("Calculating checksums…")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Size: ${FileManagerRepository.formatSize(apkFile.length())}", style = MaterialTheme.typography.labelMedium)
                        Text("MD5:\n${res.md5}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                        Text("SHA-1:\n${res.sha1}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                        Text("SHA-256:\n${res.sha256}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                        Text("SHA-512:\n${res.sha512}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHashDialog = false }) { Text("Close") }
            }
        )
    }

    if (showNApkEditorChooser) {
        AlertDialog(
            onDismissRequest = { showNApkEditorChooser = false },
            title = { Text("N APK Editor") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose how to open N APK Editor:", style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            showNApkEditorChooser = false; onDismiss(); onCloseParent()
                            viewModel.openViewer(ActiveViewer.NApkEditor(apkFile))
                        },
                        modifier = Modifier.fillMaxWidth().testTag("n_apk_editor_modify_this")
                    ) { Text("Modify This App") }
                    OutlinedButton(
                        onClick = {
                            showNApkEditorChooser = false; onDismiss(); onCloseParent()
                            viewModel.openViewer(ActiveViewer.InstalledApps)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("n_apk_editor_choose_installed")
                    ) { Text("Choose From Installed Apps") }
                    OutlinedButton(
                        onClick = {
                            showNApkEditorChooser = false; onDismiss(); onCloseParent()
                            viewModel.openViewer(ActiveViewer.NApkEditor())
                        },
                        modifier = Modifier.fillMaxWidth().testTag("n_apk_editor_choose_file")
                    ) { Text("Choose APK From File") }
                }
            },
            confirmButton = { TextButton(onClick = { showNApkEditorChooser = false }) { Text("Cancel") } }
        )
    }

    if (showCompatReport) {
        AlertDialog(
            onDismissRequest = { showCompatReport = false },
            title = { Text("APK Compatibility Report") },
            text = {
                val txt = compatReportText
                if (txt == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Checking startup components, DEX, ARSC & native ABIs...")
                    }
                } else {
                    Text(txt, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                }
            },
            confirmButton = { TextButton(onClick = { showCompatReport = false }) { Text("Close") } }
        )
    }

    if (showExtractApkDialog) {
        MtExtractApkDialog(
            apkFile = apkFile,
            report = report,
            installedInfo = installedApp,
            viewModel = viewModel,
            onDismiss = { showExtractApkDialog = false }
        )
    }
}

@Composable
fun MtMultiDexDialog(
    dexEntries: List<String>,
    initialSelectedDex: String,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    val selected = remember(dexEntries, initialSelectedDex) {
        mutableStateListOf<String>().apply {
            if (initialSelectedDex in dexEntries) add(initialSelectedDex)
            else dexEntries.firstOrNull()?.let(::add)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MtDialogSurface,
            shape = RoundedCornerShape(6.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mt_multidex_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "MultiDex",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 22.dp)
                )
                Spacer(Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(dexEntries) { dexName ->
                        val checked = dexName in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    if (checked) selected.remove(dexName) else selected.add(dexName)
                                }
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) {
                                        if (dexName !in selected) selected.add(dexName)
                                    } else {
                                        selected.remove(dexName)
                                    }
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MtActionBlue,
                                    uncheckedColor = MtLabelGray
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(dexName, color = MtValueText, fontSize = 15.sp)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            selected.clear()
                            selected.addAll(dexEntries)
                        },
                        modifier = Modifier.testTag("mt_multidex_select_all")
                    ) {
                        Text("SELECT ALL", color = MtActionBlue, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = MtActionBlue, fontWeight = FontWeight.Medium)
                    }
                    TextButton(
                        enabled = selected.isNotEmpty(),
                        onClick = { onConfirm(selected.toList()) },
                        modifier = Modifier.testTag("mt_multidex_ok")
                    ) {
                        Text("OK", color = MtActionBlue, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
fun MtExtractApkDialog(
    apkFile: File,
    report: ApkInspectionReport?,
    installedInfo: InstalledAppInfo?,
    viewModel: NManagerViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val baseLabel = "${installedInfo?.appName ?: report?.appLabel ?: apkFile.nameWithoutExtension}_v${installedInfo?.versionName ?: report?.manifest?.versionName ?: "1.0"}"
        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val splitParts = installedInfo?.splitApks ?: emptyList()

    val selectedSplits = remember { mutableStateListOf<Int>().apply { addAll(splitParts.indices) } }
    var includeBase by remember { mutableStateOf(true) }
    var targetOption by remember { mutableStateOf(0) } // 0 = Workspace, 1 = Downloads, 2 = Custom SAF
    var customSafUri by remember { mutableStateOf<Uri?>(null) }
    var progress by remember { mutableStateOf<ApkExtractProgress?>(null) }
    var extractError by remember { mutableStateOf<String?>(null) }
    var resultPath by remember { mutableStateOf<String?>(null) }

    val safDirPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            customSafUri = uri
            targetOption = 2
        }
    }

    AlertDialog(
        onDismissRequest = { if (progress == null || progress?.isFinished == true) onDismiss() },
        title = { Text("Extract APK") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (splitParts.isEmpty()) "Single APK package."
                    else "Split APK bundle (${1 + splitParts.size} files). Split APKs are extracted individually so they remain valid.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeBase, onCheckedChange = { includeBase = it })
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Base APK (${apkFile.name})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(FileManagerRepository.formatSize(apkFile.length()), style = MaterialTheme.typography.labelSmall)
                    }
                }

                splitParts.forEachIndexed { idx, part ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = idx in selectedSplits,
                            onCheckedChange = { checked ->
                                if (checked) selectedSplits.add(idx) else selectedSplits.remove(idx)
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Split: ${part.splitName}", style = MaterialTheme.typography.bodySmall)
                            Text(FileManagerRepository.formatSize(part.sizeBytes), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                HorizontalDivider()
                Text("Output Location", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = targetOption == 0, onClick = { targetOption = 0 }, label = { Text("Workspace") })
                    FilterChip(selected = targetOption == 1, onClick = { targetOption = 1 }, label = { Text("Downloads") })
                    FilterChip(selected = targetOption == 2, onClick = { safDirPicker.launch(null) }, label = { Text("Custom SAF") })
                }

                progress?.let { p ->
                    val frac = if (p.totalBytes > 0) (p.bytesCopied.toFloat() / p.totalBytes).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    Text("${p.currentFileName} (${p.completedFiles}/${p.totalFiles})", style = MaterialTheme.typography.labelSmall)
                }

                extractError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                resultPath?.let { out ->
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                            Text("Extracted Successfully!", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text(out, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (resultPath != null && targetOption != 2) {
                Button(onClick = {
                    val f = File(resultPath!!)
                    val dir = if (f.isDirectory) f else (f.parentFile ?: viewModel.fileRepo.appWorkspaceDir)
                    viewModel.navigateTo(PaneSide.LEFT, dir.absolutePath, false)
                    viewModel.closeViewer()
                    viewModel.selectTopSection(TopSection.FILES)
                    onDismiss()
                }) { Text("Open Folder") }
            } else {
                Button(
                    enabled = (includeBase || selectedSplits.isNotEmpty()) && (progress == null || progress?.isFinished == true),
                    onClick = {
                        extractError = null
                        resultPath = null
                        val items = mutableListOf<Pair<String, File>>()
                        if (includeBase) {
                            val name = if (selectedSplits.isEmpty()) "$baseLabel.apk" else "base.apk"
                            items += name to apkFile
                        }
                        selectedSplits.sorted().forEach { idx ->
                            val part = splitParts[idx]
                            items += "${part.splitName}.apk" to part.file
                        }

                        scope.launch {
                            runCatching {
                                if (targetOption == 2 && customSafUri != null) {
                                    InstalledAppsEngine.extractApksToSafDir(context, items, customSafUri!!).collect { p ->
                                        progress = p
                                        if (p.isFinished) resultPath = p.outputSummaryPath
                                    }
                                } else {
                                    val baseOutDir = if (targetOption == 1) {
                                        @Suppress("DEPRECATION")
                                        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "NManager_APKs")
                                    } else {
                                        NManagerStorage.extractedApkDir(context)
                                    }
                                    val finalDir = if (items.size > 1) File(baseOutDir, baseLabel) else baseOutDir
                                    InstalledAppsEngine.extractApksToLocalDir(items, finalDir).collect { p ->
                                        progress = p
                                        if (p.isFinished) resultPath = p.outputSummaryPath
                                    }
                                }
                            }.onFailure { err ->
                                progress = null
                                extractError = err.message ?: "Extraction failed"
                            }
                        }
                    }
                ) { Text("Extract") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun formatAndroidSdk(api: Int): String {
    val ver = when (api) {
        21 -> "5.0"
        22 -> "5.1"
        23 -> "6"
        24 -> "7"
        25 -> "7.1"
        26 -> "8.0"
        27 -> "8.1"
        28 -> "9"
        29 -> "10"
        30 -> "11"
        31 -> "12"
        32 -> "12L"
        33 -> "13"
        34 -> "14"
        35 -> "15"
        36 -> "16"
        else -> null
    }
    return if (ver != null) "Android $ver (API $api)" else "API $api"
}

private fun formatFullTimestamp(ms: Long): String {
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))
    }.getOrDefault("—")
}
