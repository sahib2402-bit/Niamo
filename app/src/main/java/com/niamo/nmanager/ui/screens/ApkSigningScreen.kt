package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.apk.ApkInspectionReport
import com.niamo.nmanager.apk.ApkSignResult
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.ApkValidationAndDiagnosticsEngine
import com.niamo.nmanager.apk.ApkValidationReport
import com.niamo.nmanager.apk.DiagSeverity
import com.niamo.nmanager.apk.InstallSessionResult
import com.niamo.nmanager.apk.SignatureStatus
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

private val SignAccentTeal: Color
    @Composable get() = MaterialTheme.colorScheme.primary

@Composable
fun ApkSigningScreen(initialApkFile: File?, viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var selectedApk by remember(initialApkFile?.absolutePath) { mutableStateOf(initialApkFile) }
    var apkReport by remember(initialApkFile?.absolutePath) { mutableStateOf<ApkInspectionReport?>(null) }
    var outputFileName by remember(initialApkFile?.absolutePath) {
        val base = initialApkFile?.nameWithoutExtension ?: "app"
        mutableStateOf("${base}_signed.apk")
    }
    var saveToWorkspace by remember { mutableStateOf(true) }

    var savedKeystores by remember { mutableStateOf<List<File>>(emptyList()) }
    var useBuiltInDevKeystore by remember { mutableStateOf(true) }
    var keystoreFile by remember { mutableStateOf<File?>(ApkSigningEngine.defaultDevKeystoreFile(context)) }
    var storePassword by remember { mutableStateOf("android") }
    var keyAlias by remember { mutableStateOf("nmanager_dev") }
    var keyPassword by remember { mutableStateOf("android") }
    var availableAliases by remember { mutableStateOf<List<String>>(emptyList()) }

    var selectedScheme by remember { mutableStateOf(SigningSchemePreset.V1_V2_V3) }
    var showKeyDropdown by remember { mutableStateOf(false) }
    var showSchemeDropdown by remember { mutableStateOf(false) }
    var showAliasMenu by remember { mutableStateOf(false) }
    var showMoreOptions by remember { mutableStateOf(false) }

    var isSigning by remember { mutableStateOf(false) }
    var signingStage by remember { mutableStateOf("") }
    var signResult by remember { mutableStateOf<ApkSignResult?>(null) }
    var validationReport by remember { mutableStateOf<ApkValidationReport?>(null) }
    var installResult by remember { mutableStateOf<InstallSessionResult?>(null) }
    var isInstalling by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showCreateKeystoreDialog by remember { mutableStateOf(false) }

    val customKeysDir = remember { ApkSigningEngine.customKeysDir(viewModel.fileRepo.appWorkspaceDir) }

    LaunchedEffect(Unit) {
        savedKeystores = withContext(Dispatchers.IO) {
            ApkSigningEngine.listSavedKeystores(viewModel.fileRepo.appWorkspaceDir)
        }
        ApkSigningEngine.ensureDevKeystore(context).onSuccess { devKs ->
            if (useBuiltInDevKeystore) {
                keystoreFile = devKs
                ApkSigningEngine.inspectKeystoreAliases(devKs, storePassword).onSuccess {
                    availableAliases = it.aliases
                    if (it.aliases.isNotEmpty() && keyAlias !in it.aliases) {
                        keyAlias = it.aliases.first()
                    }
                }
            }
        }
    }

    LaunchedEffect(selectedApk?.absolutePath) {
        val apk = selectedApk
        apkReport = if (apk != null && apk.exists()) {
            viewModel.apkEngine.inspectApk(apk).getOrNull()
        } else null
    }

    val pickApkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "selected.apk"
                val dir = File(context.cacheDir, "signer_inputs").apply { mkdirs() }
                val out = File(dir, name)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    out.outputStream().use { dst -> inp.copyTo(dst) }
                }
                out
            }
            selectedApk = copied
            outputFileName = "${copied.nameWithoutExtension}_signed.apk"
            signResult = null
            errorMsg = null
        }
    }

    val pickKeystoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val copied = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "keystore.p12"
                val out = File(customKeysDir, name)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    out.outputStream().use { dst -> inp.copyTo(dst) }
                }
                out
            }
            savedKeystores = withContext(Dispatchers.IO) {
                ApkSigningEngine.listSavedKeystores(viewModel.fileRepo.appWorkspaceDir)
            }
            useBuiltInDevKeystore = false
            keystoreFile = copied
            storePassword = ""
            keyAlias = ""
            keyPassword = ""
            availableAliases = emptyList()
            showMoreOptions = true
            viewModel.showToast("Loaded keystore: ${copied.name}. Enter credentials below.")
        }
    }

    BackHandler { if (!isSigning) viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = !isSigning,
                    onClick = { viewModel.closeViewer() },
                    modifier = Modifier.testTag("signer_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sign APK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "V1 / V2 / V3 signing • Auto-verified output",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Selected APK summary header
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val apk = selectedApk
                        if (apk != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val bmp = apkReport?.appIcon
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = apkReport?.appLabel ?: apk.name,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        apkReport?.appLabel ?: apk.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        apkReport?.manifest?.packageName ?: apk.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "v${apkReport?.manifest?.versionName ?: "—"} • ${FileManagerRepository.formatSize(apk.length())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            Text("No APK selected yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(
                            enabled = !isSigning,
                            onClick = { pickApkLauncher.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                            modifier = Modifier.testTag("signer_pick_apk_btn")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (apk == null) "Select APK File" else "Change Input APK")
                        }
                    }
                }
            }

            // Primary Sign APK card matching Screenshot 3
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Sign APK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                        // Signature Key dropdown row
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(enabled = !isSigning) { showKeyDropdown = true },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Signature Key",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(120.dp)
                                )
                                Text(
                                    if (useBuiltInDevKeystore) "Default" else (keystoreFile?.name ?: "Select Key"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose signature key")
                            }
                            DropdownMenu(
                                expanded = showKeyDropdown,
                                onDismissRequest = { showKeyDropdown = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Default (Built-in Dev Key)") },
                                    onClick = {
                                        useBuiltInDevKeystore = true
                                        keystoreFile = ApkSigningEngine.defaultDevKeystoreFile(context)
                                        storePassword = "android"
                                        keyAlias = "nmanager_dev"
                                        keyPassword = "android"
                                        showKeyDropdown = false
                                    }
                                )
                                savedKeystores.forEach { ks ->
                                    DropdownMenuItem(
                                        text = { Text(ks.name) },
                                        onClick = {
                                            useBuiltInDevKeystore = false
                                            keystoreFile = ks
                                            availableAliases = emptyList()
                                            showMoreOptions = true
                                            showKeyDropdown = false
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Import Keystore File…") },
                                    onClick = {
                                        showKeyDropdown = false
                                        pickKeystoreLauncher.launch(arrayOf("*/*"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Create New Keystore (.p12)…") },
                                    onClick = {
                                        showKeyDropdown = false
                                        showCreateKeystoreDialog = true
                                    }
                                )
                            }
                        }

                        // Scheme dropdown row (all 7 combinations from screenshot)
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(enabled = !isSigning) { showSchemeDropdown = true }
                                    .testTag("signer_scheme_dropdown"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Scheme",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(120.dp)
                                )
                                Text(
                                    selectedScheme.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose signing scheme")
                            }
                            DropdownMenu(
                                expanded = showSchemeDropdown,
                                onDismissRequest = { showSchemeDropdown = false }
                            ) {
                                SigningSchemePreset.entries.forEach { preset ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(preset.displayName, fontWeight = FontWeight.Medium)
                                                Text(
                                                    preset.minApiNote,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        onClick = {
                                            selectedScheme = preset
                                            showSchemeDropdown = false
                                        }
                                    )
                                }
                            }
                        }

                        Text(
                            "Place your custom key file in \"${customKeysDir.absolutePath}\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Bottom action row matching Screenshot 3: MORE | CANCEL | OK
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                enabled = !isSigning,
                                onClick = { showMoreOptions = !showMoreOptions },
                                modifier = Modifier.testTag("signer_more_toggle_btn")
                            ) {
                                Text(
                                    if (showMoreOptions) "LESS" else "MORE",
                                    color = SignAccentTeal,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                enabled = !isSigning,
                                onClick = { viewModel.closeViewer() }
                            ) {
                                Text("CANCEL", color = SignAccentTeal, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                enabled = !isSigning && selectedApk != null,
                                onClick = {
                                    val apk = selectedApk ?: return@TextButton
                                    val ks = keystoreFile
                                    if (ks == null || !ks.exists()) {
                                        viewModel.showToast("Select or create a keystore first")
                                        return@TextButton
                                    }
                                    val cleanName = outputFileName.trim().let {
                                        if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk"
                                    }
                                    val outDir = if (saveToWorkspace || apk.parentFile?.canWrite() != true) {
                                        NManagerStorage.signedApkDir(context)
                                    } else {
                                        apk.parentFile!!
                                    }
                                    val outApk = File(outDir, cleanName)
                                    isSigning = true
                                    signingStage = "Aligning & signing with ${selectedScheme.displayName}…"
                                    errorMsg = null
                                    signResult = null
                                    validationReport = null
                                    installResult = null
                                    scope.launch {
                                        ApkSigningEngine.signApk(
                                            inputApk = apk,
                                            outputApk = outApk,
                                            keystoreFile = ks,
                                            storePassword = storePassword,
                                            alias = keyAlias,
                                            keyPassword = keyPassword,
                                            v1Enabled = selectedScheme.v1,
                                            v2Enabled = selectedScheme.v2,
                                            v3Enabled = selectedScheme.v3
                                        ).onSuccess { res ->
                                            signingStage = "Validating structure & install compatibility…"
                                            val diag = ApkValidationAndDiagnosticsEngine.validateAndDiagnose(context, res.outputApk)
                                            validationReport = diag
                                            signResult = res
                                            viewModel.refreshPane(PaneSide.LEFT)
                                            viewModel.refreshPane(PaneSide.RIGHT)
                                            if (res.verification.isVerified && !diag.hasBlockingErrors) {
                                                signingStage = "Verified & Install-Ready"
                                                viewModel.showToast("Signed & verified: ${res.outputApk.name}")
                                            } else if (!res.verification.isVerified) {
                                                signingStage = "Signature Verification Failed"
                                                errorMsg = "Signing finished, but ApkVerifier reported errors. Do not install this APK."
                                            } else {
                                                signingStage = "Signed with Compatibility Issues"
                                                errorMsg = "Signature verified, but installation diagnostics found blocking issue(s) below."
                                            }
                                        }.onFailure { err ->
                                            errorMsg = err.message ?: "Signing failed"
                                        }
                                        isSigning = false
                                    }
                                },
                                modifier = Modifier.testTag("execute_sign_apk_btn")
                            ) {
                                Text(if (isSigning) "SIGNING…" else "OK", color = SignAccentTeal, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Expandable MORE options (Keystore credentials, create/import, output location)
            item {
                AnimatedVisibility(visible = showMoreOptions || !useBuiltInDevKeystore) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Keystore & Credentials", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { pickKeystoreLauncher.launch(arrayOf("*/*")) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("signer_pick_keystore_btn")
                                    ) {
                                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Import Key")
                                    }
                                    OutlinedButton(
                                        onClick = { showCreateKeystoreDialog = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("signer_create_keystore_btn")
                                    ) {
                                        Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Create .p12")
                                    }
                                }
                                Text(
                                    "Active keystore: ${keystoreFile?.name ?: "None"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = storePassword,
                                        onValueChange = { storePassword = it },
                                        label = { Text("Store Password") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            val ks = keystoreFile ?: return@OutlinedButton
                                            scope.launch {
                                                ApkSigningEngine.inspectKeystoreAliases(ks, storePassword)
                                                    .onSuccess { res ->
                                                        availableAliases = res.aliases
                                                        keyAlias = res.aliases.first()
                                                        viewModel.showToast("Loaded ${res.aliases.size} alias(es) (${res.storeType})")
                                                    }
                                                    .onFailure { viewModel.showToast(it.message ?: "Failed to inspect keystore") }
                                            }
                                        },
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .testTag("signer_load_aliases_btn")
                                    ) {
                                        Text("Aliases")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = keyAlias,
                                        onValueChange = { keyAlias = it },
                                        label = { Text("Key Alias") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (availableAliases.isNotEmpty()) {
                                        Box {
                                            OutlinedButton(onClick = { showAliasMenu = true }) { Text("Pick (${availableAliases.size})") }
                                            DropdownMenu(expanded = showAliasMenu, onDismissRequest = { showAliasMenu = false }) {
                                                availableAliases.forEach { aliasItem ->
                                                    DropdownMenuItem(
                                                        text = { Text(aliasItem) },
                                                        onClick = { keyAlias = aliasItem; showAliasMenu = false }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = keyPassword,
                                    onValueChange = { keyPassword = it },
                                    label = { Text("Key Password") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Output Location (Original Preserved)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = outputFileName,
                                    onValueChange = { outputFileName = it },
                                    label = { Text("Signed APK filename") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("signer_output_name_input")
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = saveToWorkspace,
                                        onClick = { saveToWorkspace = true },
                                        label = { Text("N Manager Workspace") }
                                    )
                                    val canSaveAlongside = selectedApk?.parentFile?.canWrite() == true
                                    FilterChip(
                                        selected = !saveToWorkspace,
                                        onClick = {
                                            if (canSaveAlongside) saveToWorkspace = false
                                            else viewModel.showToast("Source folder is read-only; saving to Workspace")
                                        },
                                        label = { Text("Same Folder") }
                                    )
                                }
                                val previewOutDir = if (saveToWorkspace || selectedApk?.parentFile?.canWrite() != true) {
                                    NManagerStorage.signedApkDir(context)
                                } else {
                                    selectedApk!!.parentFile!!
                                }
                                Text(
                                    "Output path: ${File(previewOutDir, outputFileName.ifBlank { "app_signed.apk" }).absolutePath}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (isSigning) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(signingStage, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            errorMsg?.let { err ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            signResult?.let { res ->
                item {
                    val status = ApkSigningEngine.classifySignatureStatus(res.verification)
                    val diag = validationReport
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (status == SignatureStatus.VALID) Icons.Default.CheckCircle else Icons.Default.Error,
                                    contentDescription = null,
                                    tint = if (status == SignatureStatus.VALID) semantic.success else MaterialTheme.colorScheme.error
                                )
                                Text(
                                    if (status == SignatureStatus.VALID) "Signed APK Verified (VALID)" else "Verification Failed (${status.label})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text("Output: ${res.outputApk.absolutePath}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                            Text(
                                "Verified schemes: v1=${res.verification.v1Scheme}  v2=${res.verification.v2Scheme}  v3=${res.verification.v3Scheme}",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFamily
                            )
                            res.verification.certificates.firstOrNull()?.let { cert ->
                                HorizontalDivider()
                                Text("Signer: ${cert.subject}", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("SHA-256: ${cert.sha256}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                            }
                            if (diag != null) {
                                HorizontalDivider()
                                Text(
                                    "Validation & Install Compatibility (${diag.diagnostics.size} checks)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                diag.diagnostics.forEach { d ->
                                    val tint = when (d.severity) {
                                        DiagSeverity.PASS -> semantic.success
                                        DiagSeverity.ERROR -> MaterialTheme.colorScheme.error
                                        DiagSeverity.WARN -> semantic.warning
                                        DiagSeverity.INFO -> MaterialTheme.colorScheme.primary
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            "[${d.severity.name}] ${d.title} (${d.code})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = tint
                                        )
                                        Text(d.detail, style = MaterialTheme.typography.bodySmall)
                                        d.solution?.let { sol ->
                                            Text(
                                                "Fix: $sol",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                            installResult?.let { ir ->
                                HorizontalDivider()
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (ir.success) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            if (ir.success) "Android Confirmed Install (${ir.androidErrorCode})"
                                            else "Install Failed (${ir.androidErrorCode})",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (ir.success) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            ir.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (ir.success) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        ir.solution?.let {
                                            Text("Solution: $it", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                Button(
                                    enabled = status == SignatureStatus.VALID && !isInstalling,
                                    onClick = {
                                        isInstalling = true
                                        installResult = null
                                        ApkValidationAndDiagnosticsEngine.installViaPackageInstaller(
                                            context = context,
                                            apkFile = res.outputApk
                                        ) { outcome ->
                                            isInstalling = false
                                            installResult = outcome
                                            viewModel.showToast(
                                                if (outcome.success) "Installed successfully!"
                                                else "Install failed: ${outcome.androidErrorCode}"
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f).testTag("signer_install_apk_btn")
                                ) {
                                    Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isInstalling) "Installing…" else "Install")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.openViewer(ActiveViewer.SignatureViewer(res.outputApk)) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Cert Report") }
                                OutlinedButton(
                                    onClick = {
                                        val entry = viewModel.fileRepo.fileToEntry(res.outputApk)
                                        runCatching {
                                            context.startActivity(Intent.createChooser(viewModel.fileRepo.buildShareIntent(entry), "Share Signed APK"))
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Share signed APK", modifier = Modifier.size(18.dp))
                                }
                            }
                            TextButton(
                                onClick = {
                                    val parent = res.outputApk.parentFile ?: viewModel.fileRepo.appWorkspaceDir
                                    viewModel.navigateTo(PaneSide.LEFT, parent.absolutePath, false)
                                    viewModel.closeViewer()
                                    viewModel.selectTopSection(TopSection.FILES)
                                }
                            ) {
                                Text("Open Output Folder")
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCreateKeystoreDialog) {
        var ksFileName by remember { mutableStateOf("release_key.p12") }
        var newStorePass by remember { mutableStateOf("") }
        var newAlias by remember { mutableStateOf("release") }
        var newKeyPass by remember { mutableStateOf("") }
        var cn by remember { mutableStateOf("N Manager Developer") }
        var org by remember { mutableStateOf("Niamo Studio") }

        AlertDialog(
            onDismissRequest = { showCreateKeystoreDialog = false },
            title = { Text("Create PKCS12 Keystore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = ksFileName, onValueChange = { ksFileName = it }, label = { Text("Filename (.p12)") }, singleLine = true)
                    OutlinedTextField(value = newAlias, onValueChange = { newAlias = it }, label = { Text("Key Alias") }, singleLine = true)
                    OutlinedTextField(
                        value = newStorePass,
                        onValueChange = { newStorePass = it },
                        label = { Text("Store Password (min 6 chars)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    OutlinedTextField(
                        value = newKeyPass,
                        onValueChange = { newKeyPass = it },
                        label = { Text("Key Password (min 6 chars)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    OutlinedTextField(value = cn, onValueChange = { cn = it }, label = { Text("Common Name (CN)") }, singleLine = true)
                    OutlinedTextField(value = org, onValueChange = { org = it }, label = { Text("Organization (O)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanKsName = ksFileName.trim().let { if (it.endsWith(".p12", true)) it else "$it.p12" }
                        val outKs = File(customKeysDir, cleanKsName)
                        scope.launch {
                            ApkSigningEngine.createPkcs12Keystore(
                                outputFile = outKs,
                                storePassword = newStorePass,
                                alias = newAlias,
                                keyPassword = newKeyPass,
                                commonName = cn,
                                organization = org
                            ).onSuccess { created ->
                                savedKeystores = withContext(Dispatchers.IO) {
                                    ApkSigningEngine.listSavedKeystores(viewModel.fileRepo.appWorkspaceDir)
                                }
                                useBuiltInDevKeystore = false
                                keystoreFile = created
                                storePassword = newStorePass
                                keyAlias = newAlias.trim()
                                keyPassword = newKeyPass
                                availableAliases = listOf(newAlias.trim())
                                showCreateKeystoreDialog = false
                                viewModel.showToast("Created keystore: ${created.name}")
                            }.onFailure { err ->
                                viewModel.showToast(err.message ?: "Keystore creation failed")
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_keystore_btn")
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateKeystoreDialog = false }) { Text("Cancel") }
            }
        )
    }
}
