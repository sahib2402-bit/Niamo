package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.niamo.nmanager.apk.ApkExtractProgress
import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.apk.InstalledAppInfo
import com.niamo.nmanager.apk.InstalledAppsEngine
import com.niamo.nmanager.filesystem.FileChecksums
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.HashAndCryptoUtils
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.PaneSide
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class ApkActionTile(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ApkActionWorkspaceScreen(
    apkFile: File,
    installedPackageName: String?,
    viewModel: NManagerViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var report by remember { mutableStateOf<ApkInspectionReport?>(null) }
    var installedInfo by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var showExtractDialog by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showHashDialog by remember { mutableStateOf(false) }
    var hashResult by remember { mutableStateOf<FileChecksums?>(null) }
    var showCloneDialog by remember { mutableStateOf(false) }
    var showNativeCloneDialog by remember { mutableStateOf(false) }
    var showFunctionsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(apkFile.absolutePath, installedPackageName) {
        loading = true
        installedInfo = installedPackageName?.let { InstalledAppsEngine.findByPackage(context, it) }
        viewModel.apkEngine.inspectApk(apkFile)
            .onSuccess {
                report = it
                errorMsg = null
            }
            .onFailure { errorMsg = it.message ?: "Unable to parse APK" }
        loading = false
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (installedPackageName != null) {
                        viewModel.openViewer(ActiveViewer.InstalledApps)
                    } else {
                        viewModel.closeViewer()
                    }
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        installedInfo?.appName ?: report?.appLabel ?: apkFile.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        installedInfo?.packageName ?: report?.manifest?.packageName ?: apkFile.name,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { showMoreSheet = true },
                    modifier = Modifier.testTag("apk_more_menu_btn")
                ) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = "More APK Tools")
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.niamo.nmanager.ui.components.GlobalAnimationLoader(size = 42.dp)
                    Text("Inspecting APK metadata, manifest, resources & signature…", style = MaterialTheme.typography.bodySmall)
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
        val splitCount = installedInfo?.splitApks?.size ?: 0

        val actions = remember(rep, installedInfo) {
            listOf(
                ApkActionTile("extract", "Extract APK", if (splitCount > 0) "Base + $splitCount split(s)" else "Export base APK", Icons.Default.Download) {
                    showExtractDialog = true
                },
                ApkActionTile("open", "Open APK", "Entries & archive tree", Icons.Default.FolderOpen) {
                    viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 3))
                },
                ApkActionTile("info", "APK Information", "Metadata, SDKs & ABIs", Icons.Default.Info) {
                    viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 0))
                },
                ApkActionTile("manifest", "Manifest Viewer", "Decode, edit & validate XML", Icons.Default.Description) {
                    viewModel.openViewer(ActiveViewer.ManifestEditor(apkFile))
                },
                ApkActionTile("dex", "DEX Browser", "${rep.dexFiles.size} DEX file(s) & Smali", Icons.Default.Code) {
                    viewModel.openViewer(ActiveViewer.DexAnalyzer(apkFile))
                },
                ApkActionTile("resources", "Resources Browser", "${rep.arscTable?.entries?.size ?: 0} ARSC entries", Icons.Default.Layers) {
                    viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 2))
                },
                ApkActionTile("cert", "Certificate Info", if (rep.signature.isVerified) "Verified signature" else "Signature report", Icons.Default.VerifiedUser) {
                    viewModel.openViewer(ActiveViewer.SignatureViewer(apkFile))
                },
                ApkActionTile("compare", "APK Comparison", "Compare against another APK", Icons.AutoMirrored.Filled.CompareArrows) {
                    viewModel.openViewer(ActiveViewer.CompareTool(leftFile = apkFile))
                },
                ApkActionTile("share", "Share APK", "Export via Android share", Icons.Default.Share) {
                    scope.launch {
                        runCatching {
                            val shareFile = InstalledAppsEngine.prepareShareableApkCopy(
                                context,
                                apkFile,
                                "${rep.manifest.packageName}_v${rep.manifest.versionName}"
                            )
                            val uri = FileProvider.getUriForFile(context, "com.niamo.nmanager.fileprovider", shareFile)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/vnd.android.package-archive"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share APK"))
                        }.onFailure { viewModel.showToast("Share failed: ${it.message}") }
                    }
                },
                ApkActionTile("more", "More Tools", "Sign, Clone, Encrypted DEX…", Icons.Default.MoreHoriz) {
                    showMoreSheet = true
                }
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // MT-Style Header Summary Card
            Card(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (rep.appIcon != null) {
                        Image(
                            bitmap = rep.appIcon.asImageBitmap(),
                            contentDescription = rep.appLabel,
                            modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(58.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(installedInfo?.appName ?: rep.appLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(rep.manifest.packageName, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        Text(
                            "v${rep.manifest.versionName} (${rep.manifest.versionCode ?: installedInfo?.versionCode ?: "—"}) • Base ${FileManagerRepository.formatSize(rep.fileSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                            Surface(
                                color = if (rep.signature.isVerified) semantic.success.copy(alpha = 0.2f) else MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    if (rep.signature.isVerified) "Signed & Verified" else "Unverified",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (splitCount > 0) {
                                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(4.dp)) {
                                    Text(
                                        "Split App (+$splitCount)",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Edit Workspace + Install bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.importApkProject(apkFile) },
                    modifier = Modifier.weight(1f).testTag("apk_action_open_project_btn")
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Project")
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(viewModel.apkEngine.buildInstallApkIntent(apkFile))
                        }.onFailure { viewModel.showToast("Install failed: ${it.message}") }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Install")
                }
            }

            Spacer(Modifier.height(8.dp))

            // Primary Action Grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 165.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(actions, key = { it.id }) { tile ->
                    Card(
                        onClick = tile.onClick,
                        modifier = Modifier.fillMaxWidth().testTag("apk_action_${tile.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(tile.icon, contentDescription = tile.title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tile.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tile.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExtractDialog) {
        ExtractApkDialog(
            apkFile = apkFile,
            report = report,
            installedInfo = installedInfo,
            viewModel = viewModel,
            onDismiss = { showExtractDialog = false }
        )
    }

    if (showFunctionsDialog) {
        com.niamo.nmanager.ui.components.ApkFunctionsMenuDialog(
            apkName = apkFile.name,
            onAction = { action ->
                when (action) {
                    com.niamo.nmanager.ui.components.ApkFunctionAction.SIGN_APK ->
                        viewModel.openViewer(ActiveViewer.ApkSignerTool(apkFile))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.CLONE_APK ->
                        showNativeCloneDialog = true
                    com.niamo.nmanager.ui.components.ApkFunctionAction.OPTIMIZE_APK ->
                        viewModel.openViewer(ActiveViewer.OptimizeApkTool(apkFile))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.AUTO_SMALI_PATCHER ->
                        viewModel.openViewer(ActiveViewer.AutoSmaliPatcher(apkFile))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.DEX_REDIVISION ->
                        viewModel.openViewer(ActiveViewer.MultiDexActions(apkFile, report?.dexFiles?.map { it.path } ?: emptyList()))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.DEX_ANTI_CONFUSION,
                    com.niamo.nmanager.ui.components.ApkFunctionAction.DECRYPT_DEX_STRINGS ->
                        viewModel.openViewer(ActiveViewer.EncryptedDexInspector(apkFile))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.RESOURCES_CONFUSION,
                    com.niamo.nmanager.ui.components.ApkFunctionAction.RESOURCES_ANTI_CONFUSION,
                    com.niamo.nmanager.ui.components.ApkFunctionAction.RESOURCES_MINIFICATION,
                    com.niamo.nmanager.ui.components.ApkFunctionAction.XML_TRANSLATION_MODE ->
                        viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 2))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.XML_BATCH_REPLACEMENT ->
                        viewModel.openViewer(ActiveViewer.ManifestEditor(apkFile))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.SIGNATURE_VERIFICATION_AUDIT ->
                        viewModel.openViewer(ActiveViewer.SignatureVerificationManager(apkFile))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.APK_DATA_MULTIPLEXING ->
                        viewModel.openViewer(ActiveViewer.ArchiveViewer(apkFile))
                    com.niamo.nmanager.ui.components.ApkFunctionAction.INJECT_DOCUMENTS_PROVIDER ->
                        viewModel.openViewer(ActiveViewer.DocumentsProviders)
                    com.niamo.nmanager.ui.components.ApkFunctionAction.INJECT_LOGGING ->
                        viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 0))
                }
            },
            onDismiss = { showFunctionsDialog = false }
        )
    }

    if (showMoreSheet) {
        ModalBottomSheet(onDismissRequest = { showMoreSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("More APK Tools", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("N Manager Professional Engineering Menu", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                val moreItems: List<Triple<String, androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>> = listOf(
                    Triple("APK Functions Menu", Icons.Default.Build, {
                        showMoreSheet = false; showFunctionsDialog = true
                    }),
                    Triple("Certificate Information", Icons.Default.VerifiedUser, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.SignatureViewer(apkFile))
                    }),
                    Triple("Signature Verification", Icons.Default.VerifiedUser, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.SignatureViewer(apkFile))
                    }),
                    Triple("Sign APK", Icons.Default.Fingerprint, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.ApkSignerTool(apkFile))
                    }),
                    Triple("Clone APK", Icons.Default.ContentCopy, {
                        showMoreSheet = false; showNativeCloneDialog = true
                    }),
                    Triple("Optimize APK", Icons.Default.Build, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.OptimizeApkTool(apkFile))
                    }),
                    Triple("Clone APK Project Workspace", Icons.Default.ContentCopy, {
                        showMoreSheet = false; showCloneDialog = true
                    }),
                    Triple("APK Information", Icons.Default.Info, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 0))
                    }),
                    Triple("APK Comparison", Icons.AutoMirrored.Filled.CompareArrows, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.CompareTool(leftFile = apkFile))
                    }),
                    Triple("Resource Analysis", Icons.Default.Layers, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 2))
                    }),
                    Triple("DEX Analysis", Icons.Default.Code, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.DexAnalyzer(apkFile))
                    }),
                    Triple("Encrypted DEX Inspection", Icons.Default.EnhancedEncryption, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.EncryptedDexInspector(apkFile))
                    }),
                    Triple("Archive Tools", Icons.Default.Archive, {
                        showMoreSheet = false; viewModel.openViewer(ActiveViewer.ArchiveViewer(apkFile))
                    }),
                    Triple("File Hash (MD5 / SHA-1 / SHA-256 / SHA-512)", Icons.Default.Fingerprint, {
                        showMoreSheet = false
                        showHashDialog = true
                        scope.launch {
                            hashResult = HashAndCryptoUtils.computeChecksums(apkFile)
                        }
                        Unit
                    }),
                    Triple("Export Project", Icons.Default.Download, {
                        showMoreSheet = false
                        scope.launch {
                            viewModel.apkEngine.importAuthorizedProject(apkFile)
                                .onSuccess { proj ->
                                    viewModel.apkEngine.exportProjectZip(
                                        proj,
                                        File(viewModel.fileRepo.appWorkspaceDir, "${proj.packageName}_project.zip")
                                    ).onSuccess { zip ->
                                        viewModel.showToast("Exported project archive: ${zip.name}")
                                    }.onFailure { viewModel.showToast("Export failed: ${it.message}") }
                                }
                                .onFailure { viewModel.showToast("Project setup failed: ${it.message}") }
                        }
                        Unit
                    })
                )
                LazyColumn(modifier = Modifier.height(380.dp)) {
                    items(moreItems.size) { i ->
                        val (label, icon, action) = moreItems[i]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = action)
                                .padding(vertical = 12.dp, horizontal = 4.dp)
                                .testTag("more_menu_item_$i"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showHashDialog) {
        AlertDialog(
            onDismissRequest = { showHashDialog = false },
            title = { Text("File Hashes: ${apkFile.name}") },
            text = {
                val res = hashResult
                if (res == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        com.niamo.nmanager.ui.components.GlobalAnimationLoader(size = 24.dp)
                        Text("Streaming checksum calculation…")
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
            confirmButton = { TextButton(onClick = { showHashDialog = false }) { Text("Close") } }
        )
    }

    if (showCloneDialog) {
        CloneApkDialog(
            apkFile = apkFile,
            defaultName = "${installedInfo?.appName ?: report?.appLabel ?: apkFile.nameWithoutExtension} Copy",
            packageName = report?.manifest?.packageName ?: apkFile.nameWithoutExtension,
            viewModel = viewModel,
            onDismiss = { showCloneDialog = false }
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

@Composable
private fun ExtractApkDialog(
    apkFile: File,
    report: ApkInspectionReport?,
    installedInfo: InstalledAppInfo?,
    viewModel: NManagerViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val baseLabel = "${installedInfo?.appName ?: report?.appLabel ?: apkFile.nameWithoutExtension}_v${report?.manifest?.versionName ?: "1.0"}"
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
                    if (splitParts.isEmpty()) "Single APK package detected."
                    else "Split APK bundle detected (${1 + splitParts.size} files). Split APKs are NOT combined into one standalone APK; each file is extracted cleanly.",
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
                    com.niamo.nmanager.ui.components.GlobalAnimationBar(progress = frac, modifier = Modifier.fillMaxWidth())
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
                    viewModel.selectTopSection(TopSection.FILES)
                    onDismiss()
                }) { Text("Open Output Folder") }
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

@Composable
private fun CloneApkDialog(
    apkFile: File,
    defaultName: String,
    packageName: String,
    viewModel: NManagerViewModel,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf(defaultName) }
    var working by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Clone Authorized APK Workspace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Duplicates this APK into an isolated editable project workspace with full resources, decoded manifest, and original backup. Package: $packageName",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New Project Name") },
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
                                viewModel.showToast("Cloned project workspace: ${proj.name}")
                                onDismiss()
                                viewModel.openViewer(ActiveViewer.ApkProjects(proj.id, initialTab = 0))
                            }
                            .onFailure {
                                viewModel.showToast("Clone failed: ${it.message}")
                                working = false
                            }
                    }
                }
            ) { Text(if (working) "Cloning…" else "Create Project Copy") }
        },
        dismissButton = {
            TextButton(enabled = !working, onClick = onDismiss) { Text("Cancel") }
        }
    )
}
