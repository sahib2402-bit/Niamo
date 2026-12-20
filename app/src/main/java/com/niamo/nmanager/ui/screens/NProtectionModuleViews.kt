package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.protection.NDex2CEngine
import com.niamo.nmanager.protection.NProtectionHistoryRecord
import com.niamo.nmanager.protection.NProtectionHistoryStore
import com.niamo.nmanager.protection.NProtectionModuleId
import com.niamo.nmanager.protection.NStringProtectionEngine
import com.niamo.nmanager.protection.NVmpEngineRegistry
import com.niamo.nmanager.protection.R8MappingSummary
import com.niamo.nmanager.protection.R8ObfuscatorConfig
import com.niamo.nmanager.protection.R8ObfuscatorEngine
import com.niamo.nmanager.protection.UnifiedProtectionAnalysis
import com.niamo.nmanager.protection.verifiedSchemesLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NProtectionModuleDetailScreen(
    module: NProtectionModuleId,
    selectedApk: File?,
    analysis: UnifiedProtectionAnalysis?,
    isAnalyzing: Boolean,
    r8Config: R8ObfuscatorConfig,
    onUpdateR8Config: (R8ObfuscatorConfig) -> Unit,
    history: List<NProtectionHistoryRecord>,
    onPickApk: () -> Unit,
    onRefreshAnalysis: () -> Unit,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (badgeBg, badgeFg) = statusColors(module.status)

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        onMessage("Copied $label")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(module.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(module.status.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (selectedApk != null) {
                        IconButton(onClick = onRefreshAnalysis) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh analysis")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = badgeBg, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Status: ${module.status.label}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = badgeFg)
                        Text(module.statusDetail, style = MaterialTheme.typography.bodySmall, color = badgeFg)
                    }
                }
            }

            if (isAnalyzing) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            when (module) {
                NProtectionModuleId.OBFUSCATOR -> {
                    item {
                        ObfuscatorModuleSection(
                            config = r8Config,
                            analysis = analysis,
                            onUpdateConfig = onUpdateR8Config,
                            onCopy = ::copyText,
                            onMessage = onMessage,
                        )
                    }
                }

                NProtectionModuleId.DEX2C -> {
                    item {
                        val elig = analysis?.dex2cEligibility
                        val scaffold = remember(analysis?.packageName) {
                            NDex2CEngine.generateScaffold(analysis?.packageName?.takeIf { it != "unknown" } ?: "com.example.app")
                        }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("DEX2C Native Eligibility (dexlib2)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(NDex2CEngine.TOOLCHAIN_STATUS_MESSAGE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (elig != null) {
                                    MonoInfoRow("Total methods", elig.totalMethods.toString())
                                    MonoInfoRow("Candidate pure-primitive", elig.eligibleCandidateMethods.toString())
                                    MonoInfoRow("Framework/Reflection (unsupported)", elig.reflectionOrFrameworkMethods.toString())
                                    MonoInfoRow("Try/Catch (unsupported)", elig.exceptionHandlerMethods.toString())
                                    MonoInfoRow("Synchronized (unsupported)", elig.synchronizedMethods.toString())
                                    MonoInfoRow("Already native", elig.nativeAlreadyMethods.toString())
                                } else {
                                    OutlinedButton(onClick = onPickApk) { Text("Select APK to Scan Eligibility") }
                                }
                                HorizontalDivider()
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val dir = withContext(Dispatchers.IO) {
                                                val out = File(NManagerStorage.protectedApkDir(context), "dex2c_scaffold").apply { mkdirs() }
                                                File(out, "CMakeLists.txt").writeText(scaffold.cmakeLists)
                                                File(out, "n_dex2c_bridge.cpp").writeText(scaffold.cppBridge)
                                                File(out, "NDex2CBridge.kt").writeText(scaffold.kotlinBridge)
                                                File(out, "build_ndk_snippet.gradle.kts").writeText(scaffold.gradleNdkSnippet)
                                                out
                                            }
                                            onMessage("Exported CMake/JNI scaffold to ${dir.name}/")
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Export CMake + JNI C++17 Scaffold")
                                }
                                OutlinedButton(onClick = { copyText("CMakeLists.txt", scaffold.cmakeLists) }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy CMakeLists.txt")
                                }
                            }
                        }
                    }
                }

                NProtectionModuleId.VMP -> {
                    item {
                        val vmp = remember(selectedApk) { NVmpEngineRegistry.inspectCompatibility(selectedApk) }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(vmp.statusMessage, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                vmp.checklist.forEach { line ->
                                    Text("• $line", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                NProtectionModuleId.STRING_PROTECTION -> {
                    item {
                        StringProtectionModuleSection(
                            analysis = analysis,
                            onCopy = ::copyText,
                            onMessage = onMessage,
                        )
                    }
                }

                NProtectionModuleId.RESOURCE_PROTECTION -> {
                    item {
                        val res = analysis?.resourceAnalysis
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Resource & Asset Protection", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (res == null) {
                                    OutlinedButton(onClick = onPickApk) { Text("Select APK to Analyze Resources") }
                                } else {
                                    MonoInfoRow("res/ entries", "${res.totalResCount} (${FileManagerRepository.formatSize(res.totalResBytes)})")
                                    MonoInfoRow("assets/ entries", "${res.totalAssetCount} (${FileManagerRepository.formatSize(res.totalAssetBytes)})")
                                    MonoInfoRow("Sensitive assets", res.sensitiveAssets.size.toString())
                                    MonoInfoRow("Duplicate groups", res.duplicateGroups.size.toString())
                                    MonoInfoRow("No direct XML/DEX match", res.potentiallyUnusedResNames.size.toString())
                                    res.sensitiveAssets.take(8).forEach { a ->
                                        Text("• ${a.path} (${a.sha256.take(12)}…)", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                                    }
                                    res.warnings.forEach { w ->
                                        Text("⚠ $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val out = withContext(Dispatchers.IO) {
                                                    val dir = File(NManagerStorage.protectedApkDir(context), "manifests").apply { mkdirs() }
                                                    File(dir, "${analysis.apkName.substringBeforeLast('.')}_asset_integrity.json").also {
                                                        it.writeText(res.integrityManifestJson)
                                                    }
                                                }
                                                onMessage("Saved ${out.name}")
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Export asset_integrity.json") }
                                }
                            }
                        }
                    }
                }

                NProtectionModuleId.APP_INTEGRITY -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Signature & Integrity Verification", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (analysis == null) {
                                    OutlinedButton(onClick = onPickApk) { Text("Select APK to Verify") }
                                } else {
                                    MonoInfoRow("Package", analysis.packageName)
                                    MonoInfoRow("Version", "${analysis.versionName} (${analysis.versionCode ?: "—"})")
                                    MonoInfoRow("SDK", "min ${analysis.minSdk ?: "—"} / target ${analysis.targetSdk ?: "—"}")
                                    MonoInfoRow("Debuggable", if (analysis.debuggable) "YES (Warning!)" else "No")
                                    MonoInfoRow("Signature", if (analysis.signatureReport.isVerified) "VALID" else "INVALID / UNSIGNED")
                                    MonoInfoRow("Schemes", analysis.signatureReport.verifiedSchemesLabel())
                                    MonoInfoRow("APK SHA-256", "${analysis.apkSha256.take(32)}…")
                                    OutlinedButton(onClick = { copyText("APK SHA-256", analysis.apkSha256) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Copy Full SHA-256")
                                    }
                                }
                            }
                        }
                    }
                }

                NProtectionModuleId.NATIVE_LIBRARY_MANAGER -> {
                    val libs = analysis?.nativeLibraries.orEmpty()
                    if (analysis == null) {
                        item { OutlinedButton(onClick = onPickApk) { Text("Select APK to Inspect .so Libraries") } }
                    } else if (libs.isEmpty()) {
                        item { Text("No native .so libraries found in this APK (pure DEX).", style = MaterialTheme.typography.bodyMedium) }
                    } else {
                        items(libs, key = { it.entryPath }) { lib ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, if (lib.warning != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(lib.entryPath, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                    MonoInfoRow("Arch / Bits", "${lib.detectedArch} (${lib.elfBits}-bit)")
                                    MonoInfoRow("16KB Align", if (lib.pageAligned16Kb) "OK (${lib.minLoadAlignBytes}B)" else "LOW (${lib.minLoadAlignBytes}B)")
                                    MonoInfoRow("Size / SHA", "${FileManagerRepository.formatSize(lib.sizeBytes)} • ${lib.sha256.take(12)}…")
                                    lib.warning?.let { w -> Text("⚠ $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }

                NProtectionModuleId.PROTECTION_ANALYZER -> {
                    item {
                        if (analysis == null) {
                            OutlinedButton(onClick = onPickApk) { Text("Select APK to Run Full Analysis") }
                        } else {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Unified Audit Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    MonoInfoRow("DEX / Classes / Methods", "${analysis.dexCount} / ${analysis.classCount} / ${analysis.methodCount}")
                                    MonoInfoRow("Obfuscated-like names", "~${analysis.obfuscatedLikeClassPercent}%")
                                    MonoInfoRow("SourceFile exposed", "${analysis.sourceFileExposedCount} classes")
                                    MonoInfoRow("Native .so / ABIs", "${analysis.nativeLibraries.size} (${analysis.nativeLibraries.map { it.declaredAbi }.distinct().joinToString().ifBlank { "none" }})")
                                    MonoInfoRow("Signature", "${if (analysis.signatureReport.isVerified) "VALID" else "INVALID"} (${analysis.signatureReport.verifiedSchemesLabel()})")
                                    HorizontalDivider()
                                    Text("Applied / Verified:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    if (analysis.appliedFeatures.isEmpty()) Text("• None detected", style = MaterialTheme.typography.bodySmall)
                                    else analysis.appliedFeatures.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                    Text("Skipped / External Required:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                                    analysis.skippedOrExternalFeatures.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                    if (analysis.compatibilityWarnings.isNotEmpty()) {
                                        Text("Warnings (${analysis.compatibilityWarnings.size}):", style = MaterialTheme.typography.labelLarge)
                                        analysis.compatibilityWarnings.forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                        }
                    }
                }

                NProtectionModuleId.PROTECTION_REPORT -> {
                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                    if (history.isEmpty()) {
                        item { Text("No protection builds recorded yet. Run a Protection Build from the dashboard.", style = MaterialTheme.typography.bodyMedium) }
                    } else {
                        items(history, key = { it.id }) { rec ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(
                                        "${rec.modeName} • ${if (rec.overallSuccess) "VERIFIED" else "FAILED"}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (rec.overallSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    )
                                    Text("${rec.sourceApkName} → ${rec.outputApkName}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    MonoInfoRow("Size", "${FileManagerRepository.formatSize(rec.originalSizeBytes)} → ${FileManagerRepository.formatSize(rec.protectedSizeBytes)}")
                                    MonoInfoRow("Debug classes", "${rec.originalDebugClasses} → ${rec.protectedDebugClasses}")
                                    MonoInfoRow("Time", fmt.format(Date(rec.timestampMillis)))
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            val (txt, _) = withContext(Dispatchers.IO) { NProtectionHistoryStore.exportReportFiles(context, rec) }
                                            onMessage("Re-exported ${txt.name}")
                                        }
                                    }) { Text("Re-export Report (.txt/.json)") }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ObfuscatorModuleSection(
    config: R8ObfuscatorConfig,
    analysis: UnifiedProtectionAnalysis?,
    onUpdateConfig: (R8ObfuscatorConfig) -> Unit,
    onCopy: (String, String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mappingSummary by remember { mutableStateOf<R8MappingSummary?>(null) }

    val mappingPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val temp = File(context.cacheDir, "imported_mapping.txt")
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        temp.outputStream().use { dst -> inp.copyTo(dst) }
                    } ?: error("Cannot read mapping.txt")
                    val summary = R8ObfuscatorEngine.parseMappingFile(temp).getOrThrow()
                    val backup = R8ObfuscatorEngine.backupMappingFile(context, temp, analysis?.packageName ?: "app").getOrThrow()
                    temp.delete()
                    summary to backup
                }
            }
            res.onSuccess { (summary, backup) ->
                mappingSummary = summary
                onMessage("Backed up ${backup.name}")
            }.onFailure { onMessage("Mapping parse failed: ${it.message}") }
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Android R8 Profile", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Basic", "Advanced", "Custom").forEach { profile ->
                    FilterChip(
                        selected = config.profileName == profile,
                        onClick = { onUpdateConfig(R8ObfuscatorEngine.presetConfig(profile)) },
                        label = { Text(profile) },
                    )
                }
            }
            ToggleLine("Class/Method/Field Obfuscation", config.obfuscateClasses) { onUpdateConfig(config.copy(obfuscateClasses = it)) }
            ToggleLine("Code & Resource Shrinking", config.shrinkResources) { onUpdateConfig(config.copy(shrinkResources = it, minifyEnabled = it)) }
            ToggleLine("Preserve JNI Native Methods", config.preserveJni) { onUpdateConfig(config.copy(preserveJni = it)) }
            ToggleLine("Preserve Reflection & Serializers", config.preserveReflection) { onUpdateConfig(config.copy(preserveReflection = it, preserveSerialization = it)) }
            ToggleLine("Strip android.util.Log Calls", config.removeAndroidLog) { onUpdateConfig(config.copy(removeAndroidLog = it)) }
            OutlinedTextField(
                value = config.customKeepRules,
                onValueChange = { onUpdateConfig(config.copy(customKeepRules = it, profileName = "Custom")) },
                label = { Text("Custom ProGuard/R8 Keep Rules") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            val rulesText = analysis?.generatedProguardRules
                ?: R8ObfuscatorEngine.generateProguardRules(config, null)
            Button(onClick = { onCopy("proguard-rules.pro", rulesText) }, modifier = Modifier.fillMaxWidth()) {
                Text("Copy Tailored proguard-rules.pro")
            }
            OutlinedButton(onClick = { mappingPicker.launch(arrayOf("text/plain", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Import, Verify & Backup mapping.txt")
            }
            mappingSummary?.let { m ->
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Verified ${m.mappingFileName}: ${m.obfuscatedClasses}/${m.totalClasses} classes (~${m.classObfuscationPercent}%), ${m.obfuscatedMembers}/${m.totalMembers} members renamed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StringProtectionModuleSection(
    analysis: UnifiedProtectionAnalysis?,
    onCopy: (String, String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var keyInput by remember { mutableStateOf("API_ENDPOINT") }
    var valueInput by remember { mutableStateOf("https://example.invalid/v1") }
    var verifiedStatus by remember { mutableStateOf<String?>(null) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("AES-256-GCM Protected Config Vault", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "Uses authenticated AES-256-GCM via Android Keystore (never Base64) and validates SHA-256 round-trip decryption.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(value = keyInput, onValueChange = { keyInput = it }, label = { Text("Config Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = valueInput, onValueChange = { valueInput = it }, label = { Text("Secret Value") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = keyInput.isNotBlank() && valueInput.isNotEmpty(),
                onClick = {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val out = NStringProtectionEngine.defaultConfigFile(context, keyInput.trim())
                            NStringProtectionEngine().encryptAndVerify(out, mapOf(keyInput.trim() to valueInput))
                        }
                        res.onSuccess { r ->
                            verifiedStatus = "Encrypted & verified (${r.outputFile.name}) • SHA-256: ${r.plaintextSha256.take(16)}…"
                            onMessage("Saved authenticated config vault.")
                        }.onFailure { onMessage("Encryption failed: ${it.message}") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Encrypt & Verify (.nscfg)") }
            verifiedStatus?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            OutlinedButton(
                onClick = { onCopy("ProtectedConfigReader.kt", NStringProtectionEngine.generateKotlinDecryptHelper()) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Copy Kotlin Decryption Helper") }

            if (analysis != null && analysis.sensitiveFindings.isNotEmpty()) {
                HorizontalDivider()
                Text("Detected Hardcoded Strings (${analysis.sensitiveFindings.size}):", style = MaterialTheme.typography.labelLarge)
                analysis.sensitiveFindings.take(10).forEach { f ->
                    Text("• [${f.category}] ${f.preview}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun MonoInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
