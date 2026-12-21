package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.apk.ApkCloneEngine
import com.niamo.nmanager.apk.ApkCloneOptions
import com.niamo.nmanager.apk.ApkCloneProgress
import com.niamo.nmanager.apk.ApkCloneResult
import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.apk.SigningSchemePreset
import com.niamo.nmanager.filesystem.FileManagerRepository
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

private val CloneAccentBlue: Color
    @Composable get() = MaterialTheme.colorScheme.primary

@Composable
fun CloneApkScreen(apkFile: File, viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var report by remember(apkFile.absolutePath) { mutableStateOf<ApkInspectionReport?>(null) }
    var loadingInfo by remember(apkFile.absolutePath) { mutableStateOf(true) }
    var compatibilityNotes by remember(apkFile.absolutePath) { mutableStateOf<List<String>>(emptyList()) }

    var newAppName by remember(apkFile.absolutePath) { mutableStateOf("") }
    var newPackageName by remember(apkFile.absolutePath) { mutableStateOf("") }
    var useLegacyMethod by remember { mutableStateOf(false) }
    var renameProviderAuthorities by remember { mutableStateOf(true) }
    var renameCustomPermissions by remember { mutableStateOf(true) }
    var autoSign by remember { mutableStateOf(true) }
    var selectedScheme by remember { mutableStateOf(SigningSchemePreset.V1_V2_V3) }
    var showSchemeDropdown by remember { mutableStateOf(false) }

    var isRunning by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<ApkCloneProgress?>(null) }
    var cloneResult by remember { mutableStateOf<ApkCloneResult?>(null) }
    var cloneError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(apkFile.absolutePath) {
        loadingInfo = true
        val rep = viewModel.apkEngine.inspectApk(apkFile).getOrNull()
        report = rep
        val notes = withContext(Dispatchers.IO) {
            ApkCloneEngine.analyzeCloneCompatibility(apkFile)
        }
        compatibilityNotes = notes
        val baseLabel = rep?.appLabel?.takeIf { it.isNotBlank() && it != rep.manifest.packageName }
            ?: apkFile.nameWithoutExtension
        newAppName = "$baseLabel Clone"
        newPackageName = ApkCloneEngine.suggestClonedPackageName(rep?.manifest?.packageName ?: "")
        loadingInfo = false
    }

    val originalPkg = report?.manifest?.packageName
    val pkgValidationError = remember(newPackageName, originalPkg) {
        if (newPackageName.isEmpty()) "Enter a new package ID."
        else ApkCloneEngine.validatePackageName(newPackageName, originalPkg)
    }

    val resolvedLabelForFile = remember(report, apkFile.nameWithoutExtension) {
        report?.appLabel?.takeIf { it.isNotBlank() && it != report?.manifest?.packageName }
            ?: apkFile.nameWithoutExtension
    }
    val previewOutputApk = remember(context, apkFile.absolutePath, resolvedLabelForFile) {
        ApkCloneEngine.buildCloneOutputFile(context, apkFile, resolvedLabelForFile)
    }

    BackHandler { if (!isRunning) viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = !isRunning,
                    onClick = { viewModel.closeViewer() },
                    modifier = Modifier.testTag("clone_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Clone APK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Side-by-side copy • Original APK preserved",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (loadingInfo) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator()
                    Text("Inspecting source APK…", style = MaterialTheme.typography.bodySmall)
                }
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Selected APK summary header
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconBmp = report?.appIcon
                        if (iconBmp != null) {
                            Image(
                                bitmap = iconBmp.asImageBitmap(),
                                contentDescription = report?.appLabel ?: apkFile.name,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                report?.appLabel ?: apkFile.nameWithoutExtension,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                originalPkg ?: "unknown.package",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "v${report?.manifest?.versionName ?: "—"} (${report?.manifest?.versionCode ?: "—"}) • ${FileManagerRepository.formatSize(apkFile.length())}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Clone identity inputs
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Clone Identity", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = newAppName,
                            onValueChange = { newAppName = it },
                            enabled = !isRunning,
                            label = { Text("New app name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clone_app_name_input")
                        )
                        OutlinedTextField(
                            value = newPackageName,
                            onValueChange = { newPackageName = it },
                            enabled = !isRunning,
                            label = { Text("New package name") },
                            singleLine = true,
                            isError = pkgValidationError != null,
                            supportingText = {
                                Text(
                                    pkgValidationError ?: "Valid Android package ID. Relative components (.Activity) will be expanded automatically.",
                                    color = if (pkgValidationError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clone_package_name_input")
                        )
                        Text(
                            "Output file: ${previewOutputApk.absolutePath}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Cloning options (aligned with Screenshot 5)
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Cloning Options", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = !isRunning) { useLegacyMethod = !useLegacyMethod },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Use old cloning method", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Skips provider authority and custom permission renaming (legacy manifest-only rewrite).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = useLegacyMethod,
                                onCheckedChange = { useLegacyMethod = it },
                                enabled = !isRunning,
                                modifier = Modifier.testTag("clone_legacy_switch")
                            )
                        }

                        if (!useLegacyMethod) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(enabled = !isRunning) { renameProviderAuthorities = !renameProviderAuthorities },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Rename provider authorities", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Prevents INSTALL_FAILED_CONFLICTING_PROVIDER when both apps are installed.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = renameProviderAuthorities,
                                    onCheckedChange = { renameProviderAuthorities = it },
                                    enabled = !isRunning
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(enabled = !isRunning) { renameCustomPermissions = !renameCustomPermissions },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Rename custom permissions", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Remaps app-scoped <permission> declarations to avoid duplicate permission conflicts.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = renameCustomPermissions,
                                    onCheckedChange = { renameCustomPermissions = it },
                                    enabled = !isRunning
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(enabled = !isRunning) { autoSign = !autoSign },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = autoSign,
                                onCheckedChange = { autoSign = it },
                                enabled = !isRunning,
                                colors = CheckboxDefaults.colors(checkedColor = CloneAccentBlue),
                                modifier = Modifier.testTag("clone_auto_sign_checkbox")
                            )
                            Text("AUTO SIGN", fontWeight = FontWeight.SemiBold, color = CloneAccentBlue)
                        }

                        if (autoSign) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable(enabled = !isRunning) { showSchemeDropdown = true }
                                        .padding(horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Scheme", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(12.dp))
                                    Text(selectedScheme.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Select signing scheme")
                                }
                                DropdownMenu(
                                    expanded = showSchemeDropdown,
                                    onDismissRequest = { showSchemeDropdown = false }
                                ) {
                                    SigningSchemePreset.entries.forEach { preset ->
                                        DropdownMenuItem(
                                            text = { Text(preset.displayName) },
                                            onClick = {
                                                selectedScheme = preset
                                                showSchemeDropdown = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Progress bar when running
            progress?.takeIf { isRunning }?.let { p ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(p.stage, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            val frac = if (p.totalEntries > 0) (p.processedEntries.toFloat() / p.totalEntries).coerceIn(0f, 1f) else 0f
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            Text(
                                "${p.processedEntries} / ${p.totalEntries} entries",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily
                            )
                        }
                    }
                }
            }

            // Primary action buttons
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        enabled = !isRunning,
                        onClick = { viewModel.closeViewer() },
                        modifier = Modifier.weight(1f)
                    ) { Text("CANCEL") }
                    Button(
                        enabled = !isRunning && pkgValidationError == null,
                        onClick = {
                            isRunning = true
                            cloneError = null
                            cloneResult = null
                            scope.launch {
                                val destFile = ApkCloneEngine.buildCloneOutputFile(context, apkFile, resolvedLabelForFile)
                                val opts = ApkCloneOptions(
                                    newPackageName = newPackageName.trim(),
                                    newAppName = newAppName.trim(),
                                    useLegacyMethod = useLegacyMethod,
                                    renameProviderAuthorities = renameProviderAuthorities,
                                    renameCustomPermissions = renameCustomPermissions,
                                    rewriteDexReferences = !useLegacyMethod,
                                    rewriteResourceXmlReferences = !useLegacyMethod,
                                    autoSign = autoSign,
                                    schemePreset = selectedScheme
                                )
                                ApkCloneEngine.cloneApk(
                                    context = context,
                                    sourceApk = apkFile,
                                    outputApk = destFile,
                                    options = opts
                                ).collect { p ->
                                    progress = p
                                    if (p.isFinished) {
                                        isRunning = false
                                        cloneError = p.error
                                        cloneResult = p.result
                                        if (p.result != null) {
                                            viewModel.refreshPane(PaneSide.LEFT)
                                            viewModel.refreshPane(PaneSide.RIGHT)
                                            viewModel.showToast("Cloned APK saved: ${p.result.outputApk.name}")
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("clone_execute_btn")
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("CLONING…")
                        } else {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("OK / CLONE")
                        }
                    }
                }
            }

            // Error output
            cloneError?.let { err ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Clone Failed", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }
                }
            }

            // Success result output
            cloneResult?.let { res ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (res.signedAndVerified || !autoSign) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (res.signedAndVerified) semantic.success else semantic.warning
                                )
                                Text(
                                    if (res.signedAndVerified) "Cloned & Verified Successfully" else "Cloned APK Created (Unsigned)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text("Output: ${res.outputApk.absolutePath}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                            Text(
                                "Method: ${res.methodLabel} • Package: ${res.originalPackage} → ${res.newPackage}\n" +
                                    "Size: ${FileManagerRepository.formatSize(res.outputApk.length())}\n" +
                                    "Expanded components: ${res.expandedComponentsCount} • Authorities: ${res.renamedAuthoritiesCount} • Permissions: ${res.renamedPermissionsCount}" +
                                    (res.dexStats?.let { "\nDEX: ${it.dexFilesScanned} scanned, ${it.dexFilesModified} updated, ${it.stringsRewritten} strings rewritten, ${it.preservedClassReferences} class refs kept" } ?: "") +
                                    (if (res.resourceXmlPatchedCount > 0) "\nResource XML patched: ${res.resourceXmlPatchedCount}" else ""),
                                style = MaterialTheme.typography.bodySmall
                            )
                            res.validationReport?.let { valRep ->
                                HorizontalDivider()
                                Text("Validation • ${valRep.summary}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                valRep.checks.forEach { chk ->
                                    val badgeColor = when (chk.status) {
                                        com.niamo.nmanager.apk.CloneCheckStatus.PASS -> semantic.success
                                        com.niamo.nmanager.apk.CloneCheckStatus.WARN -> semantic.warning
                                        com.niamo.nmanager.apk.CloneCheckStatus.FAIL -> MaterialTheme.colorScheme.error
                                        com.niamo.nmanager.apk.CloneCheckStatus.INFO -> MaterialTheme.colorScheme.primary
                                    }
                                    Text(
                                        "[${chk.status.badge}] ${chk.title}: ${chk.detail}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor
                                    )
                                }
                            }
                            if (res.warnings.isNotEmpty()) {
                                HorizontalDivider()
                                Text("Notes & Warnings", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                res.warnings.forEach { w ->
                                    Text("• $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (res.signedAndVerified) {
                                    Button(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(viewModel.apkEngine.buildInstallApkIntent(res.outputApk))
                                            }.onFailure { viewModel.showToast("Install failed: ${it.message}") }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Install")
                                    }
                                } else {
                                    Button(
                                        onClick = { viewModel.openViewer(ActiveViewer.ApkSignerTool(res.outputApk)) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Sign APK")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { viewModel.openViewer(ActiveViewer.SignatureViewer(res.outputApk)) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Verify")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { viewModel.openViewer(ActiveViewer.ApkInspector(res.outputApk, initialTab = 0)) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("APK Info")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val parent = res.outputApk.parentFile ?: viewModel.fileRepo.appWorkspaceDir
                                        viewModel.navigateTo(PaneSide.LEFT, parent.absolutePath, false)
                                        viewModel.closeViewer()
                                        viewModel.selectTopSection(TopSection.FILES)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Folder")
                                }
                            }
                        }
                    }
                }
            }

            // Honest Android limitations card
            if (compatibilityNotes.isNotEmpty() || true) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                                Text("Android Cloning Limitations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            if (compatibilityNotes.isEmpty()) {
                                Text(
                                    "• Apps with server-side signature validation, Google/Firebase OAuth, or hardcoded package names inside DEX/native code may not function correctly when cloned.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                compatibilityNotes.forEach { note ->
                                    Text(
                                        "• $note",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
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
