package com.niamo.nmanager.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.niamo.nmanager.apk.ApkCloneEngine
import com.niamo.nmanager.apk.ApkCloneOptions
import com.niamo.nmanager.apk.ApkCloneProgress
import com.niamo.nmanager.apk.ApkCloneResult
import com.niamo.nmanager.apk.ApkLauncherIconResolver
import com.niamo.nmanager.apk.CloneCheckStatus
import com.niamo.nmanager.apk.CloneCompatibilityReport
import com.niamo.nmanager.apk.SigningSchemePreset
import com.niamo.nmanager.filesystem.FileManagerRepository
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
import java.io.FileOutputStream

/**
 * Native MT Manager-style Clone APK dialog consistent with N Manager's White & Violet M3 design.
 *
 * Saves every cloned APK directly into `/storage/emulated/0/N Manager/APK/` (via
 * [ApkCloneEngine.buildCloneOutputFile]) with no extra public Cloned APK folder.
 */
@Composable
fun MtNativeCloneApkDialog(
    initialApkFile: File,
    viewModel: NManagerViewModel,
    onDismiss: () -> Unit,
    onOpenAdvanced: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var selectedApk by remember(initialApkFile.absolutePath) { mutableStateOf(initialApkFile) }
    var tempPickedApk by remember { mutableStateOf<File?>(null) }
    var loading by remember { mutableStateOf(true) }
    var compat by remember { mutableStateOf<CloneCompatibilityReport?>(null) }
    var appIcon by remember { mutableStateOf<Bitmap?>(null) }
    var resolvedLabel by remember { mutableStateOf(initialApkFile.nameWithoutExtension) }

    var newPackageName by remember { mutableStateOf("") }
    var useOldMethod by remember { mutableStateOf(false) }
    var autoSign by remember { mutableStateOf(true) }

    var isRunning by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<ApkCloneProgress?>(null) }
    var cloneResult by remember { mutableStateOf<ApkCloneResult?>(null) }
    var cloneError by remember { mutableStateOf<String?>(null) }
    var showAllWarnings by remember { mutableStateOf(false) }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            loading = true
            cloneResult = null
            cloneError = null
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "clone_picker").apply { mkdirs() }
                    var displayName = "selected.apk"
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c ->
                            if (c.moveToFirst()) {
                                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (idx >= 0) displayName = c.getString(idx) ?: displayName
                            }
                        }
                    val safe = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        .let { if (it.lowercase().endsWith(".apk")) it else "$it.apk" }
                    val out = File(dir, safe)
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        FileOutputStream(out).use { fos -> inp.copyTo(fos) }
                    } ?: error("Unable to open selected APK stream.")
                    out
                }.getOrNull()
            }
            if (copied != null && copied.exists()) {
                tempPickedApk?.takeIf { it.absolutePath != copied.absolutePath }?.delete()
                tempPickedApk = copied
                selectedApk = copied
            } else {
                loading = false
                viewModel.showToast("Could not read selected APK file.")
            }
        }
    }

    LaunchedEffect(selectedApk.absolutePath, selectedApk.lastModified(), selectedApk.length()) {
        loading = true
        val rep = withContext(Dispatchers.IO) {
            ApkCloneEngine.analyzeCloneCompatibilityDetailed(selectedApk)
        }
        val inspect = viewModel.apkEngine.inspectApk(selectedApk).getOrNull()
        val bmp = inspect?.appIcon ?: withContext(Dispatchers.IO) {
            ApkLauncherIconResolver.extractBestIconFromApk(
                context = context,
                apkFile = selectedApk,
                preferDirectRaster = true
            ).bitmap
        }
        compat = rep
        appIcon = bmp
        val label = inspect?.appLabel?.takeIf { it.isNotBlank() && it != rep.packageName }
            ?: rep.appLabel.takeIf { it.isNotBlank() && it != rep.packageName }
            ?: selectedApk.nameWithoutExtension
        resolvedLabel = label
        newPackageName = ApkCloneEngine.suggestClonedPackageName(rep.packageName)
        loading = false
    }

    val originalPkg = compat?.packageName?.takeIf { it.isNotBlank() && it != "unknown.package" }
    val pkgError = remember(newPackageName, originalPkg) {
        if (newPackageName.isEmpty()) "Enter a new package name."
        else ApkCloneEngine.validatePackageName(newPackageName, originalPkg)
    }
    val outputPreview = remember(selectedApk.absolutePath, resolvedLabel, cloneResult) {
        cloneResult?.outputApk ?: ApkCloneEngine.buildCloneOutputFile(context, selectedApk, resolvedLabel)
    }

    fun cleanupAndDismiss() {
        tempPickedApk?.delete()
        onDismiss()
    }

    Dialog(
        onDismissRequest = { if (!isRunning) cleanupAndDismiss() },
        properties = DialogProperties(dismissOnBackPress = !isRunning, dismissOnClickOutside = !isRunning, usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp)
                .testTag("mt_native_clone_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Clone APK",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Native Package Identity Engine",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (onOpenAdvanced != null && !isRunning) {
                        IconButton(
                            onClick = {
                                tempPickedApk?.delete()
                                onDismiss()
                                onOpenAdvanced()
                            },
                            modifier = Modifier.testTag("clone_dialog_advanced_btn")
                        ) {
                            Icon(
                                Icons.Default.Tune,
                                contentDescription = "Open advanced cloning options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Select APK Card
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (appIcon != null) {
                                Image(
                                    bitmap = appIcon!!.asImageBitmap(),
                                    contentDescription = resolvedLabel,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Android,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    resolvedLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (loading) "Detecting package…" else (originalPkg ?: "Unknown package"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("clone_dialog_original_pkg")
                                )
                                Text(
                                    "${selectedApk.name} • ${FileManagerRepository.formatSize(selectedApk.length())}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                enabled = !isRunning && !loading,
                                onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
                                modifier = Modifier.testTag("clone_dialog_select_apk_btn")
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("APK")
                            }
                        }
                    }

                    // Result or Input Body
                    val finalRes = cloneResult
                    if (finalRes != null) {
                        CloneDialogSuccessContent(
                            res = finalRes,
                            autoSign = autoSign,
                            onInstall = {
                                runCatching {
                                    context.startActivity(viewModel.apkEngine.buildInstallApkIntent(finalRes.outputApk))
                                }.onFailure { viewModel.showToast("Install failed: ${it.message}") }
                            },
                            onSignManual = {
                                cleanupAndDismiss()
                                viewModel.openViewer(ActiveViewer.ApkSignerTool(finalRes.outputApk))
                            },
                            onVerify = {
                                cleanupAndDismiss()
                                viewModel.openViewer(ActiveViewer.SignatureViewer(finalRes.outputApk))
                            },
                            onOpenFolder = {
                                val parent = finalRes.outputApk.parentFile ?: viewModel.fileRepo.appWorkspaceDir
                                viewModel.navigateTo(PaneSide.LEFT, parent.absolutePath, false)
                                cleanupAndDismiss()
                                viewModel.selectTopSection(TopSection.FILES)
                            }
                        )
                    } else {
                        // Quick Compatibility Indicators
                        compat?.let { rep ->
                            val badges = buildList {
                                add("${rep.dexCount} DEX")
                                if (rep.isSplitApk) add("Split APK")
                                if (rep.sharedUserId != null) add("SharedUID")
                                if (rep.providerAuthorities.isNotEmpty()) add("${rep.providerAuthorities.size} Auth")
                                if (rep.customPermissions.isNotEmpty()) add("${rep.customPermissions.size} Perm")
                            }
                            if (badges.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    badges.take(4).forEach { badge ->
                                        val isRisk = badge == "Split APK" || badge == "SharedUID"
                                        Surface(
                                            color = if (isRisk) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isRisk) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. New Package Name Input
                        OutlinedTextField(
                            value = newPackageName,
                            onValueChange = {
                                newPackageName = it.replace(" ", "")
                                cloneError = null
                            },
                            enabled = !isRunning && !loading,
                            label = { Text("New Package Name") },
                            placeholder = { Text("com.example.clone") },
                            singleLine = true,
                            isError = !loading && pkgError != null,
                            trailingIcon = {
                                IconButton(
                                    enabled = !isRunning && !loading && originalPkg != null,
                                    onClick = {
                                        newPackageName = ApkCloneEngine.suggestClonedPackageName(originalPkg.orEmpty())
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Reset suggested package name",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            supportingText = {
                                Text(
                                    if (loading) "Inspecting original manifest…"
                                    else pkgError ?: "Real manifest, authority, permission & DEX string rewrite.",
                                    color = if (!loading && pkgError != null) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clone_dialog_new_pkg_input")
                        )

                        // 3. Use Old Cloning Method Toggle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isRunning) { useOldMethod = !useOldMethod }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Use Old Cloning Method",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (useOldMethod) "Legacy manifest-only rewrite (skips DEX & authority remapping)"
                                    else "Modern engine active (manifest + DEX + authorities + validation)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = useOldMethod,
                                onCheckedChange = { useOldMethod = it },
                                enabled = !isRunning,
                                modifier = Modifier.testTag("clone_dialog_old_method_toggle")
                            )
                        }

                        // 4. Auto Sign Checkbox
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isRunning) { autoSign = !autoSign },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = autoSign,
                                onCheckedChange = { autoSign = it },
                                enabled = !isRunning,
                                modifier = Modifier.testTag("clone_dialog_auto_sign_checkbox")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Auto Sign",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    if (autoSign) "Sign (V1+V2+V3) & verify automatically"
                                    else "Save unsigned for manual signing in Sign APK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Output Directory Preview
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    "Output APK Path",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    outputPreview.absolutePath,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Collapsible Compatibility Warnings
                        val warnings = compat?.warnings.orEmpty()
                        if (warnings.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { showAllWarnings = !showAllWarnings }
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = semantic.warning,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "${warnings.size} compatibility note(s) — tap to ${if (showAllWarnings) "hide" else "view"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    AnimatedVisibility(visible = showAllWarnings) {
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            warnings.forEach { w ->
                                                Text(
                                                    "• $w",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Progress Bar
                        if (isRunning) {
                            progress?.let { p ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(p.stage, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                                    val frac = if (p.totalEntries > 0) (p.processedEntries.toFloat() / p.totalEntries).coerceIn(0f, 1f) else 0f
                                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }

                        // Error Banner
                        cloneError?.let { err ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Footer Buttons: Cancel & OK
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (cloneResult != null) {
                        Button(
                            onClick = { cleanupAndDismiss() },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("Done") }
                    } else {
                        TextButton(
                            enabled = !isRunning,
                            onClick = { cleanupAndDismiss() },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("clone_dialog_cancel_btn")
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            enabled = !isRunning && !loading && pkgError == null && compat?.blockingIssue == null,
                            onClick = {
                                isRunning = true
                                cloneError = null
                                cloneResult = null
                                scope.launch {
                                    val destFile = ApkCloneEngine.buildCloneOutputFile(context, selectedApk, resolvedLabel)
                                    val opts = ApkCloneOptions(
                                        newPackageName = newPackageName.trim(),
                                        newAppName = "",
                                        useLegacyMethod = useOldMethod,
                                        renameProviderAuthorities = !useOldMethod,
                                        renameCustomPermissions = !useOldMethod,
                                        rewriteDexReferences = !useOldMethod,
                                        rewriteResourceXmlReferences = !useOldMethod,
                                        autoSign = autoSign,
                                        schemePreset = SigningSchemePreset.V1_V2_V3
                                    )
                                    ApkCloneEngine.cloneApk(
                                        context = context,
                                        sourceApk = selectedApk,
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
                                                viewModel.showToast("Saved ${p.result.outputApk.name} to APK folder")
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("clone_dialog_ok_btn")
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Cloning…")
                            } else {
                                Text("OK")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloneDialogSuccessContent(
    res: ApkCloneResult,
    autoSign: Boolean,
    onInstall: () -> Unit,
    onSignManual: () -> Unit,
    onVerify: () -> Unit,
    onOpenFolder: () -> Unit
) {
    val semantic = LocalNManagerColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (res.signedAndVerified || !autoSign) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (res.signedAndVerified) semantic.success else semantic.warning
                    )
                    Text(
                        if (res.signedAndVerified) "Cloned, Signed & Verified" else "Cloned APK Ready (Unsigned)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "${res.originalPackage} → ${res.newPackage}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily
                )
                Text(
                    res.outputApk.absolutePath,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Method: ${res.methodLabel} • Size: ${FileManagerRepository.formatSize(res.outputApk.length())}\n" +
                        "Expanded: ${res.expandedComponentsCount} • Authorities: ${res.renamedAuthoritiesCount} • Perms: ${res.renamedPermissionsCount}" +
                        (res.dexStats?.let { " • DEX strings: ${it.stringsRewritten}" } ?: ""),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // Validation Report Checks
        res.validationReport?.let { valRep ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        "Validation • ${valRep.summary}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    valRep.checks.forEach { chk ->
                        val tint = when (chk.status) {
                            CloneCheckStatus.PASS -> semantic.success
                            CloneCheckStatus.WARN -> semantic.warning
                            CloneCheckStatus.FAIL -> MaterialTheme.colorScheme.error
                            CloneCheckStatus.INFO -> MaterialTheme.colorScheme.primary
                        }
                        val icon = when (chk.status) {
                            CloneCheckStatus.PASS -> Icons.Default.CheckCircle
                            CloneCheckStatus.WARN -> Icons.Default.Warning
                            CloneCheckStatus.FAIL -> Icons.Default.Error
                            CloneCheckStatus.INFO -> Icons.Default.Info
                        }
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(icon, contentDescription = chk.status.badge, tint = tint, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                            Column {
                                Text(chk.title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                Text(chk.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (res.signedAndVerified) {
                Button(onClick = onInstall, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                    Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Install")
                }
            } else {
                Button(onClick = onSignManual, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sign APK")
                }
            }
            OutlinedButton(onClick = onVerify, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Verify")
            }
        }
        OutlinedButton(onClick = onOpenFolder, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Open APK Folder")
        }
    }
}
