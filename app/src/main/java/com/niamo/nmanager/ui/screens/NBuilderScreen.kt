package com.niamo.nmanager.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.builder.NBuilderBuildRecord
import com.niamo.nmanager.builder.NBuilderEngine
import com.niamo.nmanager.builder.NBuilderOutputKind
import com.niamo.nmanager.builder.NBuilderProject
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NBuilderScreen(
    onBack: () -> Unit,
    onOpenApkLocation: ((String) -> Unit)? = null,
    onOpenJavaBuilder: (() -> Unit)? = null,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var projects by remember { mutableStateOf<List<NBuilderProject>>(emptyList()) }
    var history by remember { mutableStateOf<List<NBuilderBuildRecord>>(emptyList()) }
    var activeProject by remember { mutableStateOf<NBuilderProject?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showNewDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<NBuilderProject?>(null) }
    var templateApkFile by remember { mutableStateOf<File?>(null) }

    var newName by remember { mutableStateOf("") }
    var newPkg by remember { mutableStateOf("com.nbuilder.myapp") }
    var newVersion by remember { mutableStateOf("1.0.0") }

    suspend fun reload() {
        projects = NBuilderEngine.loadProjects(context)
        history = NBuilderEngine.loadBuildHistory(context)
    }

    LaunchedEffect(Unit) { reload() }

    BackHandler(enabled = activeProject == null) { onBack() }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = NBuilderEngine.importZipProject(context, uri)
            res.onSuccess { proj ->
                reload()
                activeProject = proj
                onMessage("Imported '${proj.appName}' safely.")
            }.onFailure { err ->
                onMessage(err.message ?: "Failed to import ZIP project.")
            }
        }
    }

    val templateApkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "template.apk"
                val out = File(File(context.filesDir, "nbuilder_templates").apply { mkdirs() }, name)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    out.outputStream().use { dst -> inp.copyTo(dst) }
                }
                out
            }
            templateApkFile = file
            onMessage("Template APK set: ${file.name}")
        }
    }

    val opened = activeProject
    if (opened != null) {
        NBuilderProjectScreen(
            initialProject = opened,
            templateApkFile = templateApkFile,
            onPickTemplateApk = { templateApkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
            onProjectUpdated = { updated ->
                activeProject = updated
                scope.launch { reload() }
            },
            onOpenApkLocation = onOpenApkLocation,
            onBack = {
                activeProject = null
                scope.launch { reload() }
            },
            onMessage = onMessage
        )
        return
    }

    val dateFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("nbuilder_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("N Builder", fontWeight = FontWeight.Bold)
                        Text(
                            "HTML/CSS/JS to Android Project & APK",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showNewDialog = true },
                    modifier = Modifier.weight(1f).testTag("nbuilder_new_project_btn")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Project")
                }
                OutlinedButton(
                    onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                    modifier = Modifier.weight(1f).testTag("nbuilder_import_zip_btn")
                ) {
                    Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import ZIP")
                }
            }

            if (onOpenJavaBuilder != null) {
                val vipStatus by com.niamo.nmanager.vip.VipManager.status.collectAsStateWithLifecycle()
                val javaBuilderLocked = !com.niamo.nmanager.vip.VipManager.isVipActiveNow(vipStatus)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp)
                        .clickable { onOpenJavaBuilder() }
                        .testTag("nbuilder_open_java_builder_btn")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Java Android Builder", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (javaBuilderLocked) {
                                    com.niamo.nmanager.ui.components.VipBadgeChip()
                                }
                            }
                            Text(
                                "Native Java + XML Layout Preview + Gradle project studio (export ZIP)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        TextButton(onClick = { onOpenJavaBuilder() }) {
                            Text(if (javaBuilderLocked) "Unlock" else "Open")
                        }
                    }
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Projects (${projects.size})") },
                    modifier = Modifier.testTag("nbuilder_tab_projects")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("History (${history.size})") },
                    modifier = Modifier.testTag("nbuilder_tab_history")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Settings") },
                    modifier = Modifier.testTag("nbuilder_tab_settings")
                )
            }

            when (selectedTab) {
                0 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (projects.isEmpty()) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Web,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Text("No N Builder projects yet", fontWeight = FontWeight.Bold)
                                        Text(
                                            "Create a starter offline HTML/CSS/JS project or import a ZIP archive preserving relative folders and assets.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            items(projects, key = { it.id }) { proj ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { activeProject = proj }
                                        .testTag("nbuilder_project_${proj.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.size(46.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Web,
                                                contentDescription = proj.appName,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(11.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                proj.appName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${proj.packageName} • v${proj.versionName} (${proj.versionCode})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "Entry: ${proj.entryHtml} • ${dateFmt.format(Date(proj.updatedAtMs))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(
                                            onClick = { pendingDelete = proj },
                                            modifier = Modifier.testTag("nbuilder_delete_${proj.id}")
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete project")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (history.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text("No build history yet", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Completed project ZIP exports and signed template APKs appear here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(history, key = { it.id }) { rec ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(
                                                if (rec.outputKind == NBuilderOutputKind.SIGNED_APK) Icons.Filled.CheckCircle else Icons.Filled.Archive,
                                                contentDescription = null,
                                                tint = if (rec.verified) semantic.success else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                "${rec.appName} v${rec.versionName}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    if (rec.outputKind == NBuilderOutputKind.SIGNED_APK) "APK" else "GRADLE ZIP",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(rec.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            "${FileManagerRepository.formatSize(rec.outputSizeBytes)} • ${dateFmt.format(Date(rec.timestampMs))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(rec.message, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text("On-Device HTML-to-APK Engine", fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        "N Builder compiles HTML/CSS/JS projects directly on-device into real signed Android APKs (binary AndroidManifest.xml, UTF-8 resources.arsc, multi-density launcher icons, Dalvik classes.dex WebView engine, Zip-aligned & V1/V2/V3 signed) saved to N Manager/APK/. You can also export a Gradle project ZIP anytime.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Optional WebView Template APK", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        templateApkFile?.let { "Selected: ${it.name}" }
                                            ?: "None selected. Pick a real WebView wrapper APK to enable on-device repackaging, Zip-alignment, V1/V2/V3 signing & verification.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { templateApkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                                            modifier = Modifier.testTag("nbuilder_pick_template_btn")
                                        ) {
                                            Text("Select Template APK")
                                        }
                                        if (templateApkFile != null) {
                                            TextButton(onClick = { templateApkFile = null }) {
                                                Text("Clear")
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
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text("New N Builder Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("App Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("nbuilder_new_name_input")
                    )
                    OutlinedTextField(
                        value = newPkg,
                        onValueChange = { newPkg = it },
                        label = { Text("Package Name") },
                        placeholder = { Text("com.example.myapp") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("nbuilder_new_pkg_input")
                    )
                    OutlinedTextField(
                        value = newVersion,
                        onValueChange = { newVersion = it },
                        label = { Text("Version Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("nbuilder_new_version_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val res = NBuilderEngine.createNewProject(
                                context = context,
                                appName = newName.ifBlank { "My Web App" },
                                packageName = newPkg.trim(),
                                versionName = newVersion.trim().ifBlank { "1.0.0" }
                            )
                            res.onSuccess { proj ->
                                showNewDialog = false
                                newName = ""
                                reload()
                                activeProject = proj
                            }.onFailure { err ->
                                onMessage(err.message ?: "Could not create project.")
                            }
                        }
                    },
                    modifier = Modifier.testTag("nbuilder_create_confirm_btn")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingDelete?.let { proj ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete '${proj.appName}'?") },
            text = { Text("This deletes the local project folder and generated output files.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        NBuilderEngine.deleteProject(proj)
                        pendingDelete = null
                        reload()
                        onMessage("Deleted '${proj.appName}'.")
                    }
                }) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}
