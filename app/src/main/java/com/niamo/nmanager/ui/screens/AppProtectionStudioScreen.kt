package com.niamo.nmanager.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.apk.InstalledAppInfo
import com.niamo.nmanager.apk.InstalledAppsEngine
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.navigation.ProtectionMode
import com.niamo.nmanager.security.ApkProtectionAnalysis
import com.niamo.nmanager.security.AppProtectionEngine
import com.niamo.nmanager.security.DexAuditReport
import com.niamo.nmanager.security.DexProtectionAuditor
import com.niamo.nmanager.security.IntegrityCheckResult
import com.niamo.nmanager.security.ProtectionModulesHelper
import com.niamo.nmanager.security.ProtectionProgress
import com.niamo.nmanager.security.ProtectionReport
import com.niamo.nmanager.security.ProtectionTechModule
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppProtectionStudioScreen(
    mode: ProtectionMode,
    initialApkFile: File?,
    viewModel: NManagerViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var selectedApk by remember { mutableStateOf(initialApkFile) }
    var analysis by remember { mutableStateOf<ApkProtectionAnalysis?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisError by remember { mutableStateOf<String?>(null) }

    var selectedDexPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedAssetPaths by remember { mutableStateOf<Set<String>>(emptySet()) }

    var suiteEncryptAssets by remember { mutableStateOf(true) }
    var suiteVaultDex by remember { mutableStateOf(true) }
    var suiteOptimizeRes by remember { mutableStateOf(true) }
    var suiteAutoSign by remember { mutableStateOf(true) }

    var passphrase by remember { mutableStateOf(AppProtectionEngine.generateRandomPassphrase()) }
    var showPassphrase by remember { mutableStateOf(true) }

    var showAppPicker by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var appsLoading by remember { mutableStateOf(false) }

    var isRunning by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<ProtectionProgress?>(null) }
    var report by remember { mutableStateOf<ProtectionReport?>(null) }
    var runError by remember { mutableStateOf<String?>(null) }
    var integrityResult by remember { mutableStateOf<IntegrityCheckResult?>(null) }
    var dexAuditReport by remember { mutableStateOf<DexAuditReport?>(null) }
    var isAuditingDex by remember { mutableStateOf(false) }
    var showKeysDialog by remember { mutableStateOf(false) }

    BackHandler { viewModel.closeViewer() }

    LaunchedEffect(selectedApk) {
        val file = selectedApk ?: return@LaunchedEffect
        isAnalyzing = true
        analysisError = null
        report = null
        runError = null
        AppProtectionEngine.analyzeApk(file)
            .onSuccess { res ->
                analysis = res
                selectedDexPaths = res.dexFiles.map { it.path }.toSet()
                selectedAssetPaths = res.assetFiles.map { it.path }.toSet()
            }
            .onFailure { analysisError = it.message ?: "Failed to analyze APK." }
        isAnalyzing = false
    }

    val apkDocPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "selected.apk"
                val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val dir = File(context.cacheDir, "protection_inputs").apply { mkdirs() }
                val out = File(dir, safeName)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    out.outputStream().use { dst -> inp.copyTo(dst) }
                }
                out
            }
            selectedApk = copied
        }
    }

    fun startProtection() {
        val src = selectedApk ?: return
        val outDir = NManagerStorage.protectedApkDir(context)
        val base = src.nameWithoutExtension
        isRunning = true
        runError = null
        report = null
        scope.launch {
            val flow = when (mode) {
                ProtectionMode.DEX_ENCRYPTION -> AppProtectionEngine.encryptDexVault(
                    context = context,
                    sourceApk = src,
                    selectedDexPaths = selectedDexPaths,
                    passphrase = passphrase,
                    outputVaultFile = File(outDir, "${base}_dex_vault.ndexenc")
                )
                ProtectionMode.ASSETS_ENCRYPTION -> AppProtectionEngine.encryptApkAssets(
                    context = context,
                    sourceApk = src,
                    selectedAssetPaths = selectedAssetPaths,
                    passphrase = passphrase,
                    outputApk = File(outDir, "${base}_assets_protected.apk"),
                    autoSign = true
                )
                ProtectionMode.N_ENCRYPTION -> AppProtectionEngine.runNEncryptionSuite(
                    context = context,
                    sourceApk = src,
                    outputApk = File(outDir, "${base}_nprotected.apk"),
                    passphrase = passphrase,
                    encryptAssets = suiteEncryptAssets,
                    vaultDexFiles = suiteVaultDex,
                    optimizeResources = suiteOptimizeRes,
                    autoSign = suiteAutoSign
                )
            }
            flow.collect { p ->
                progress = p
                if (p.isFinished) {
                    isRunning = false
                    if (p.error != null) {
                        runError = p.error
                    } else {
                        report = p.report
                        viewModel.showToast("Protection task finished.")
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.closeViewer() },
                    modifier = Modifier.testTag("protection_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(mode.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        mode.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Policy & honest capabilities banner
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("AES-256-GCM • Play Policy Compliant", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text(
                                when (mode) {
                                    ProtectionMode.DEX_ENCRYPTION ->
                                        "Packages selected DEX entries into an authenticated .ndexenc vault archive with SHA-256 verification. Dynamic runtime DEX bytecode loader (DCL) injection is intentionally omitted for Google Play System Integrity compliance."
                                    ProtectionMode.ASSETS_ENCRYPTION ->
                                        "Encrypts selected assets/ files inside a separate rebuilt & signed APK and exports NAssetDecryptor.kt for apps you own and build from source."
                                    ProtectionMode.N_ENCRYPTION ->
                                        "Combines asset encryption, encrypted DEX vault backup, resource compression, integrity hashes, and legitimate apksig signing. Pre-compiled bytecode obfuscation and DCL injection are not performed."
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // Source picker
            item {
                Card {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Source Package", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    showAppPicker = true
                                    if (installedApps.isEmpty()) {
                                        appsLoading = true
                                        scope.launch {
                                            installedApps = InstalledAppsEngine.loadInstalledApps(context)
                                            appsLoading = false
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("protection_pick_app_btn")
                            ) {
                                Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Installed App", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { apkDocPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                                modifier = Modifier.weight(1f).testTag("protection_pick_apk_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("APK File", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (isAnalyzing) {
                            com.niamo.nmanager.ui.components.GlobalAnimationBar(modifier = Modifier.fillMaxWidth())
                            Text("Analyzing APK structure…", style = MaterialTheme.typography.bodySmall)
                        } else if (analysisError != null) {
                            Text(analysisError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        } else if (analysis != null) {
                            val a = analysis!!
                            HorizontalDivider()
                            Text(a.apkFile.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${a.packageName} • v${a.versionName} (${a.versionCode ?: "—"}) • ${FileManagerRepository.formatSize(a.totalSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                SummaryChip("DEX: ${a.dexFiles.size}")
                                SummaryChip("Assets: ${a.assetFiles.size}")
                                SummaryChip("Res: ${a.resourceCount}")
                                SummaryChip("Native .so: ${a.nativeLibs.size}")
                                SummaryChip("Manifest: ${if (a.hasManifest) "Yes" else "No"}")
                                SummaryChip("ARSC: ${if (a.hasResourcesArsc) "Yes" else "No"}")
                            }
                        }
                    }
                }
            }

            // Passphrase & key controls
            if (analysis != null) {
                item {
                    Card {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Encryption Passphrase (PBKDF2 + AES-256-GCM)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedTextField(
                                value = passphrase,
                                onValueChange = { passphrase = it },
                                label = { Text("Passphrase (min 6 chars)") },
                                singleLine = true,
                                visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                        Icon(
                                            if (showPassphrase) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase"
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("protection_passphrase_input")
                            )
                            OutlinedButton(
                                onClick = { passphrase = AppProtectionEngine.generateRandomPassphrase() },
                                modifier = Modifier.testTag("protection_gen_key_btn")
                            ) {
                                Icon(Icons.Default.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Generate Strong Passphrase")
                            }
                            Text(
                                "Save this passphrase securely. Only the non-secret salt and SHA-256 key fingerprint are recorded in the local key registry.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Mode-specific selection card
                when (mode) {
                    ProtectionMode.DEX_ENCRYPTION -> {
                        item {
                            val dexList = analysis!!.dexFiles
                            SelectionCard(
                                title = "DEX Files (${selectedDexPaths.size}/${dexList.size})",
                                emptyLabel = "No root classes*.dex entries found in this APK.",
                                items = dexList.map { it.path to FileManagerRepository.formatSize(it.sizeBytes) },
                                selected = selectedDexPaths,
                                onSelectAll = { selectedDexPaths = dexList.map { it.path }.toSet() },
                                onClear = { selectedDexPaths = emptySet() },
                                onToggle = { path ->
                                    selectedDexPaths = if (path in selectedDexPaths) selectedDexPaths - path else selectedDexPaths + path
                                }
                            )
                        }
                    }
                    ProtectionMode.ASSETS_ENCRYPTION -> {
                        item {
                            val assetList = analysis!!.assetFiles
                            SelectionCard(
                                title = "Assets (${selectedAssetPaths.size}/${assetList.size})",
                                emptyLabel = "No files found under assets/ in this APK.",
                                items = assetList.map { it.path to FileManagerRepository.formatSize(it.sizeBytes) },
                                selected = selectedAssetPaths,
                                onSelectAll = { selectedAssetPaths = assetList.map { it.path }.toSet() },
                                onClear = { selectedAssetPaths = emptySet() },
                                onToggle = { path ->
                                    selectedAssetPaths = if (path in selectedAssetPaths) selectedAssetPaths - path else selectedAssetPaths + path
                                }
                            )
                        }
                    }
                    ProtectionMode.N_ENCRYPTION -> {
                        item {
                            Card {
                                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("N Encryption Pipeline Options", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    ProtectionSwitchRow("Encrypt Assets inside APK (${analysis!!.assetFiles.size})", suiteEncryptAssets) { suiteEncryptAssets = it }
                                    ProtectionSwitchRow("Vault DEX Backup Archive (${analysis!!.dexFiles.size})", suiteVaultDex) { suiteVaultDex = it }
                                    ProtectionSwitchRow("Optimize & Align Resources", suiteOptimizeRes) { suiteOptimizeRes = it }
                                    ProtectionSwitchRow("Auto-Sign Output APK (v1+v2+v3)", suiteAutoSign) { suiteAutoSign = it }
                                }
                            }
                        }
                    }
                }

                // Action button
                item {
                    val canRun = !isRunning && passphrase.length >= 6 && when (mode) {
                        ProtectionMode.DEX_ENCRYPTION -> selectedDexPaths.isNotEmpty()
                        ProtectionMode.ASSETS_ENCRYPTION -> selectedAssetPaths.isNotEmpty()
                        ProtectionMode.N_ENCRYPTION -> true
                    }
                    Button(
                        onClick = { startProtection() },
                        enabled = canRun,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("protection_run_btn")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (mode) {
                                ProtectionMode.DEX_ENCRYPTION -> "Encrypt Selected DEX to Vault"
                                ProtectionMode.ASSETS_ENCRYPTION -> "Encrypt Assets & Rebuild APK"
                                ProtectionMode.N_ENCRYPTION -> "Run N Encryption Suite"
                            }
                        )
                    }
                }
            }

            // Progress & errors
            if (isRunning && progress != null) {
                item {
                    Card {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(progress!!.stage, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            val frac = if (progress!!.total > 0) progress!!.processed.toFloat() / progress!!.total else 0f
                            com.niamo.nmanager.ui.components.GlobalAnimationBar(progress = frac.coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            if (runError != null) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(runError!!, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Result report
            report?.let { r ->
                item {
                    ProtectionReportCard(report = r, successColor = semantic.success)
                }
                item {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val exported = withContext(Dispatchers.IO) {
                                    ProtectionModulesHelper.exportProtectionReportFile(context, r)
                                }
                                viewModel.showToast("Report saved: ${exported.name}")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Export Protection Report (.txt)")
                    }
                }
            }

            // Integrity Verification & Secure Key Management
            if (analysis != null) {
                item {
                    val a = analysis!!
                    Card {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Integrity Verification & Key Management", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            integrityResult = withContext(Dispatchers.IO) {
                                                ProtectionModulesHelper.runIntegrityCheck(a)
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Verify Integrity") }
                                OutlinedButton(
                                    onClick = { showKeysDialog = true },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Key Registry") }
                            }
                            integrityResult?.let { ic ->
                                HorizontalDivider()
                                Text("SHA-256: ${ic.apkSha256.take(32)}…", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                Text(
                                    "Signature: ${if (ic.signatureVerified) "VALID" else "INVALID/UNSIGNED"} (${ic.verifiedSchemes}) • DEX: ${ic.dexCount} • ABIs: ${ic.abiList.joinToString().ifBlank { "Pure DEX" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily
                                )
                            }
                        }
                    }
                }
                item {
                    val apk = selectedApk
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Real DEX Security Audit & R8 Rules", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Scans DEX bytecode via dexlib2 for hardcoded keys, URLs, SourceFile debug info, and obfuscation ratio — never claims DEX is encrypted when readable in Smali.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    val src = apk ?: return@Button
                                    isAuditingDex = true
                                    scope.launch {
                                        val res = withContext(Dispatchers.Default) {
                                            DexProtectionAuditor.auditApk(src, null, context.cacheDir)
                                        }
                                        isAuditingDex = false
                                        res.onSuccess { dexAuditReport = it }
                                            .onFailure { viewModel.showToast("Audit failed: ${it.message}") }
                                    }
                                },
                                enabled = apk != null && !isAuditingDex,
                                modifier = Modifier.fillMaxWidth().testTag("protection_run_dex_audit_btn")
                            ) {
                                Text(if (isAuditingDex) "Scanning DEX Bytecode…" else "Run DEX Security Audit")
                            }
                            dexAuditReport?.let { audit ->
                                HorizontalDivider()
                                Text(audit.honestSummary, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "DEX: ${audit.dexCount} • Classes: ${audit.classCount} • Methods: ${audit.methodCount} • SourceFile exposed: ${audit.classesWithSourceFile}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (audit.findings.isNotEmpty()) {
                                    Text(
                                        "Sensitive String Literals (${audit.findings.size}):",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    audit.findings.take(8).forEach { f ->
                                        Text(
                                            "• [${f.category}] ${f.preview}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val outFile = withContext(Dispatchers.IO) {
                                                val dir = NManagerStorage.protectedApkDir(context)
                                                val name = "${audit.apkName.substringBeforeLast('.')}_proguard-rules.pro"
                                                File(dir, name).also { it.writeText(audit.recommendedProguardRules) }
                                            }
                                            viewModel.showToast("Saved ${outFile.name}")
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Export Tailored proguard-rules.pro")
                                }
                            }
                        }
                    }
                }
            }

            // Protection Technologies (Honest compatibility & build-time modules)
            item {
                Card {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Protection Technologies & Compatibility", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ProtectionTechModule.entries.forEach { mod ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(mod.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            mod.supportStatus,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (mod.supportedLocally) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(mod.summary, style = MaterialTheme.typography.labelSmall)
                                    Text(mod.limitation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (mod == ProtectionTechModule.R8 && analysis != null) {
                                        TextButton(onClick = {
                                            scope.launch {
                                                val f = withContext(Dispatchers.IO) {
                                                    ProtectionModulesHelper.exportSuggestedProguardRules(context, analysis!!)
                                                }
                                                viewModel.showToast("Saved ${f.name} to Protected APK folder")
                                            }
                                        }) {
                                            Text("Export Suggested R8 Rules (.pro)")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showKeysDialog) {
        val records = remember { AppProtectionEngine.listKeyRegistry(context) }
        AlertDialog(
            onDismissRequest = { showKeysDialog = false },
            title = { Text("Secure Key Registry") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (records.isEmpty()) Text("No protection keys recorded yet.", style = MaterialTheme.typography.bodySmall)
                    else records.forEach { Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily) }
                }
            },
            confirmButton = { TextButton(onClick = { showKeysDialog = false }) { Text("Close") } }
        )
    }

    if (showAppPicker) {
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text("Select Installed App") },
            text = {
                Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                    if (appsLoading) {
                        com.niamo.nmanager.ui.components.GlobalAnimationLoader(modifier = Modifier.align(Alignment.Center), size = 40.dp)
                    } else if (installedApps.isEmpty()) {
                        Text("No readable installed APKs found.", modifier = Modifier.align(Alignment.Center))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(installedApps, key = { it.packageName }) { app ->
                                val iconBmp = remember(app.packageName) { InstalledAppsEngine.loadAppIconBitmap(context, app.packageName) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            selectedApk = app.baseApkFile
                                            showAppPicker = false
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (iconBmp != null) {
                                        Image(
                                            bitmap = iconBmp.asImageBitmap(),
                                            contentDescription = app.appName,
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(34.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.appName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(app.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SummaryChip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = JetBrainsMonoFamily,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ProtectionSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SelectionCard(
    title: String,
    emptyLabel: String,
    items: List<Pair<String, String>>,
    selected: Set<String>,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onToggle: (String) -> Unit
) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onSelectAll) { Text("All") }
                TextButton(onClick = onClear) { Text("None") }
            }
            if (items.isEmpty()) {
                Text(emptyLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                items.take(40).forEach { (path, size) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onToggle(path) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = path in selected, onCheckedChange = { onToggle(path) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(path, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(size, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (items.size > 40) {
                    Text("Showing first 40 of ${items.size} entries (All/None applies to all).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ProtectionReportCard(report: ProtectionReport, successColor: Color) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = successColor)
                Text(report.modeName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Text("Output: ${report.outputFile.absolutePath}", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
            report.secondaryVaultFile?.let {
                Text("DEX Vault: ${it.absolutePath}", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
            }
            report.helperSnippetFile?.let {
                Text("Helper: ${it.absolutePath}", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
            }
            Text("Key FP: ${report.keyFingerprintSha256.take(24)}…", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge("Integrity", if (report.integrityVerified) "VERIFIED" else "FAILED", report.integrityVerified, successColor)
                StatusBadge("Signature", if (report.signatureVerified) "VALID" else "N/A", report.signatureVerified, successColor)
            }
            HorizontalDivider()
            report.itemResults.take(25).forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.entryPath,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        item.status,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when (item.status) {
                            "VAULTED", "PROTECTED", "OPTIMIZED" -> successColor
                            "FAILED" -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            if (report.itemResults.size > 25) {
                Text("…and ${report.itemResults.size - 25} more entries.", style = MaterialTheme.typography.labelSmall)
            }
            HorizontalDivider()
            report.notes.forEach { n ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(n, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(label: String, value: String, ok: Boolean, okColor: Color) {
    Surface(
        color = (if (ok) okColor else MaterialTheme.colorScheme.surfaceVariant).copy(alpha = 0.2f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (ok) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = okColor, modifier = Modifier.size(14.dp))
            Text("$label: $value", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}
