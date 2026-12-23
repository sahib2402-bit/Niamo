package com.niamo.nmanager.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.protection.NProtectionAnalyzer
import com.niamo.nmanager.protection.NProtectionBuildEngine
import com.niamo.nmanager.protection.NProtectionBuildRequest
import com.niamo.nmanager.protection.NProtectionBuildState
import com.niamo.nmanager.protection.NProtectionHistoryRecord
import com.niamo.nmanager.protection.NProtectionHistoryStore
import com.niamo.nmanager.protection.NProtectionMode
import com.niamo.nmanager.protection.NProtectionModuleId
import com.niamo.nmanager.protection.ProtectionFeatureStatus
import com.niamo.nmanager.protection.R8ObfuscatorEngine
import com.niamo.nmanager.protection.UnifiedProtectionAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NProtectionDashboardScreen(
    initialApkFile: File? = null,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit = {},
    onOpenInNManager: (File) -> Unit = {},
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeModule by remember { mutableStateOf<NProtectionModuleId?>(null) }
    var selectedApk by remember { mutableStateOf(initialApkFile) }
    var selectedMode by remember { mutableStateOf(NProtectionMode.BASIC) }
    var r8Config by remember { mutableStateOf(R8ObfuscatorEngine.presetConfig("Basic")) }
    var analysis by remember { mutableStateOf<UnifiedProtectionAnalysis?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisError by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf<List<NProtectionHistoryRecord>>(emptyList()) }
    var buildState by remember { mutableStateOf<NProtectionBuildState?>(null) }
    var buildJob by remember { mutableStateOf<Job?>(null) }
    var resultRecord by remember { mutableStateOf<NProtectionHistoryRecord?>(null) }

    BackHandler {
        when {
            resultRecord != null -> resultRecord = null
            activeModule != null -> activeModule = null
            else -> onBack()
        }
    }

    LaunchedEffect(Unit) {
        history = withContext(Dispatchers.IO) { NProtectionHistoryStore.loadHistory(context) }
    }

    LaunchedEffect(selectedApk, r8Config) {
        val apk = selectedApk ?: return@LaunchedEffect
        isAnalyzing = true
        analysisError = null
        val res = withContext(Dispatchers.Default) {
            NProtectionAnalyzer.analyzeApk(apk, context.cacheDir, r8Config)
        }
        isAnalyzing = false
        res.onSuccess { analysis = it }
            .onFailure { analysisError = it.message ?: "APK analysis failed." }
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "target.apk"
                    val safe = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val dir = File(context.cacheDir, "nprot_inputs").apply { mkdirs() }
                    val out = File(dir, safe)
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        out.outputStream().use { dst -> inp.copyTo(dst) }
                    } ?: error("Cannot read selected APK.")
                    out
                }
            }
            copied.onSuccess {
                selectedApk = it
                buildState = null
            }.onFailure { onMessage("APK load failed: ${it.message}") }
        }
    }

    fun startBuild() {
        val apk = selectedApk ?: return
        buildJob?.cancel()
        buildJob = scope.launch {
            val req = NProtectionBuildRequest(
                sourceApk = apk,
                mode = selectedMode,
                r8Config = r8Config,
            )
            NProtectionBuildEngine.runPipeline(context, req) { st ->
                buildState = st
            }.onSuccess { rec ->
                history = withContext(Dispatchers.IO) { NProtectionHistoryStore.loadHistory(context) }
                onMessage(
                    if (rec.overallSuccess) "Protected & verified: ${rec.outputApkName}"
                    else "Completed with verification warnings.",
                )
                val prefs = context.getSharedPreferences("nprot_prefs", android.content.Context.MODE_PRIVATE)
                val afterPref = prefs.getString("post_protection_action", PostProtectionActionPref.STAY_ON_RESULT.key)
                when (afterPref) {
                    PostProtectionActionPref.OPEN_FOLDER.key -> {
                        val folder = rec.outputFolderPath.ifBlank { File(rec.outputApkPath).parent.orEmpty() }
                        if (folder.isNotBlank()) onOpenFolder(folder) else resultRecord = rec
                    }
                    PostProtectionActionPref.OPEN_IN_N_MANAGER.key -> {
                        val f = File(rec.outputApkPath)
                        if (f.isFile) onOpenInNManager(f) else resultRecord = rec
                    }
                    else -> resultRecord = rec
                }
            }.onFailure { err ->
                onMessage("Build failed: ${err.message}")
            }
        }
    }

    val finishedRecord = resultRecord
    if (finishedRecord != null) {
        NProtectionResultScreen(
            record = finishedRecord,
            onBack = { resultRecord = null },
            onOpenFolder = onOpenFolder,
            onOpenInNManager = onOpenInNManager,
            onMessage = onMessage,
        )
        return
    }

    val module = activeModule
    if (module != null) {
        NProtectionModuleDetailScreen(
            module = module,
            selectedApk = selectedApk,
            analysis = analysis,
            isAnalyzing = isAnalyzing,
            r8Config = r8Config,
            onUpdateR8Config = { r8Config = it },
            history = history,
            onPickApk = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
            onRefreshAnalysis = {
                val apk = selectedApk ?: return@NProtectionModuleDetailScreen
                scope.launch {
                    isAnalyzing = true
                    val res = withContext(Dispatchers.Default) {
                        NProtectionAnalyzer.analyzeApk(apk, context.cacheDir, r8Config)
                    }
                    isAnalyzing = false
                    res.onSuccess { analysis = it }
                        .onFailure { onMessage("Analysis error: ${it.message}") }
                }
            },
            onBack = { activeModule = null },
            onMessage = onMessage,
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "N Protection Engine",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            "Modular, verifiable & honest security suite",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("nprot_dashboard_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                        modifier = Modifier.testTag("nprot_pick_apk_icon"),
                    ) {
                        Icon(Icons.Filled.FileOpen, contentDescription = "Select APK")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Target APK & Honesty Notice
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                selectedApk?.name ?: "Select an Authorized APK",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (analysis != null) {
                            val a = analysis!!
                            Text(
                                "${a.packageName} v${a.versionName} • ${FileManagerRepository.formatSize(a.apkSizeBytes)} • DEX ${a.dexCount} • SO ${a.nativeLibraries.size} • Sig ${if (a.signatureReport.isVerified) "VALID" else "INVALID"}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else if (isAnalyzing) {
                            com.niamo.nmanager.ui.components.GlobalAnimationBar(modifier = Modifier.fillMaxWidth())
                            Text("Analyzing DEX, Manifest, ELF & resources…", style = MaterialTheme.typography.labelSmall)
                        } else if (analysisError != null) {
                            Text(analysisError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text(
                                "Only protect apps you own or are authorized to modify. External compilers/SDKs (R8 Gradle, NDK/CMake, VMP) are reported honestly.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        OutlinedButton(
                            onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                            modifier = Modifier.testTag("nprot_select_apk_btn"),
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (selectedApk == null) "Select Authorized APK" else "Change APK")
                        }
                    }
                }
            }

            // Protection Mode Selector
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Build & Export Mode",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            NProtectionMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedMode == mode,
                                    onClick = { selectedMode = mode },
                                    label = { Text(mode.title.removeSuffix(" Protection")) },
                                    modifier = Modifier.testTag("nprot_mode_${mode.name.lowercase()}"),
                                )
                            }
                        }
                        Text(
                            selectedMode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { startBuild() },
                                enabled = selectedApk != null && buildState?.isRunning != true,
                                modifier = Modifier.weight(1f).testTag("nprot_run_build_btn"),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Run Protection Build", maxLines = 1)
                            }
                            if (buildState?.isRunning == true) {
                                OutlinedButton(
                                    onClick = { buildJob?.cancel() },
                                    modifier = Modifier.testTag("nprot_cancel_build_btn"),
                                ) {
                                    Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }

            // Live Build Console
            buildState?.let { st ->
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(st.currentStep, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("${st.progressPercent}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            if (st.isRunning) {
                                com.niamo.nmanager.ui.components.GlobalAnimationBar(progress = st.progressPercent / 100f, modifier = Modifier.fillMaxWidth())
                            }
                            st.error?.let { err ->
                                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            st.logs.takeLast(8).forEach { line ->
                                Text(
                                    line,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            st.record?.let { rec ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (rec.overallSuccess) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            "${if (rec.overallSuccess) "VERIFIED" else "CHECK FAILED"} • ${rec.outputApkName} • Sig=${rec.signatureSchemes}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (rec.overallSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = { resultRecord = rec },
                                                modifier = Modifier.testTag("nprot_view_result_btn"),
                                            ) {
                                                Text("View Result & Actions")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "Protection Modules (9)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            items(NProtectionModuleId.entries, key = { it.name }) { mod ->
                ModuleDashboardCard(
                    module = mod,
                    onClick = { activeModule = mod },
                )
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ModuleDashboardCard(
    module: NProtectionModuleId,
    onClick: () -> Unit,
) {
    val icon: ImageVector = when (module) {
        NProtectionModuleId.OBFUSCATOR -> Icons.Filled.AutoFixHigh
        NProtectionModuleId.DEX2C -> Icons.Filled.Code
        NProtectionModuleId.VMP -> Icons.Filled.DeveloperBoard
        NProtectionModuleId.STRING_PROTECTION -> Icons.Filled.Password
        NProtectionModuleId.RESOURCE_PROTECTION -> Icons.Filled.FolderZip
        NProtectionModuleId.APP_INTEGRITY -> Icons.Filled.VerifiedUser
        NProtectionModuleId.NATIVE_LIBRARY_MANAGER -> Icons.Filled.Memory
        NProtectionModuleId.PROTECTION_ANALYZER -> Icons.Filled.Analytics
        NProtectionModuleId.PROTECTION_REPORT -> Icons.Filled.Assessment
    }
    val (badgeBg, badgeFg) = statusColors(module.status)

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nprot_module_${module.name.lowercase()}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = module.title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "${module.number}. ${module.title}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                ) {
                    Text(
                        module.status.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(
                    module.shortDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun statusColors(status: ProtectionFeatureStatus): Pair<Color, Color> = when (status) {
    ProtectionFeatureStatus.WORKING -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    ProtectionFeatureStatus.PARTIALLY_SUPPORTED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    ProtectionFeatureStatus.REQUIRES_EXTERNAL_TOOLCHAIN -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ProtectionFeatureStatus.EXPERIMENTAL -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ProtectionFeatureStatus.NOT_AVAILABLE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
}
