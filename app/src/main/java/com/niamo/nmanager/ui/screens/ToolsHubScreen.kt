package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.navigation.ProtectionMode
import com.niamo.nmanager.settings.LocalNStrings
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.VipBadgeChip
import com.niamo.nmanager.ui.theme.NManagerMotion
import com.niamo.nmanager.vip.VipFeature
import com.niamo.nmanager.vip.VipManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class PickPurpose { APK, DEX, ENCRYPTED_DEX, SQLITE, ARCHIVE, CODE, HEX, MEDIA }

private enum class ToolCategory(val label: String) {
    ALL("All"),
    WEB_OCR("Web & OCR"),
    EDITORS("Editors & Modding"),
    STORAGE_APPS("Storage & Apps"),
    SECURITY("APK & Security"),
    UTILITIES("Utilities & Fun"),
}

private data class ToolCardSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: ToolCategory,
    val badge: String? = null,
    @DrawableRes val iconRes: Int? = null,
    val vectorIcon: ImageVector? = null,
    val supportsShortcut: Boolean = true,
    val vipFeature: VipFeature? = null,
    val onClick: () -> Unit,
)

@Composable
fun ToolsHubScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalNStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vipStatus by VipManager.status.collectAsStateWithLifecycle()
    val vipIsActive = remember(vipStatus) { VipManager.isVipActiveNow(vipStatus) }
    val reduced = NManagerMotion.isReduced()

    var pendingPick by remember { mutableStateOf<PickPurpose?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(ToolCategory.ALL) }
    var menuToolId by remember { mutableStateOf<String?>(null) }

    val favoriteIds = remember(settings.favoriteToolsCsv) {
        settings.favoriteToolsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun toggleFavorite(toolId: String, title: String) {
        val next = if (toolId in favoriteIds) favoriteIds - toolId else favoriteIds + toolId
        scope.launch {
            viewModel.settingsRepo.update { it.copy(favoriteToolsCsv = next.joinToString(",")) }
        }
        viewModel.showToast(if (toolId in favoriteIds) "Unpinned $title" else "Pinned $title to Favorites")
    }

    fun requestHomeShortcut(tool: ToolCardSpec) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            viewModel.showToast("Home screen shortcuts are not supported by this launcher.")
            return
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(MainActivity.EXTRA_SHORTCUT_TOOL, tool.id)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "tool_${tool.id}")
            .setShortLabel(tool.title.take(24))
            .setLongLabel(tool.title)
            .setIcon(IconCompat.createWithResource(context, tool.iconRes ?: R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
        val ok = runCatching {
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        }.getOrDefault(false)
        viewModel.showToast(if (ok) "Requested home shortcut for ${tool.title}." else "Could not pin shortcut on this launcher.")
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val purpose = pendingPick ?: return@rememberLauncherForActivityResult
        pendingPick = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "picked_file"
                val dir = File(context.cacheDir, "picked_tools").apply { mkdirs() }
                val out = File(dir, name)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    out.outputStream().use { dst -> inp.copyTo(dst) }
                }
                out
            }
            when (purpose) {
                PickPurpose.APK -> viewModel.openViewer(ActiveViewer.ApkActionWorkspace(file))
                PickPurpose.DEX -> viewModel.openViewer(ActiveViewer.DexAnalyzer(file))
                PickPurpose.ENCRYPTED_DEX -> viewModel.openViewer(ActiveViewer.EncryptedDexInspector(file))
                PickPurpose.SQLITE -> viewModel.openViewer(ActiveViewer.SqliteInspector(file))
                PickPurpose.ARCHIVE -> viewModel.openViewer(ActiveViewer.ArchiveViewer(file))
                PickPurpose.CODE -> viewModel.openInTextEditor(file)
                PickPurpose.HEX -> viewModel.openViewer(ActiveViewer.HexEditor(file))
                PickPurpose.MEDIA -> viewModel.openViewer(ActiveViewer.MediaViewer(file))
            }
        }
    }

    fun ToolCategory.localizedLabel(): String = when (this) {
        ToolCategory.ALL -> strings.catAll
        ToolCategory.WEB_OCR -> strings.catWebOcr
        ToolCategory.EDITORS -> strings.catEditors
        ToolCategory.STORAGE_APPS -> strings.catStorageApps
        ToolCategory.SECURITY -> strings.catSecurity
        ToolCategory.UTILITIES -> strings.catUtilities
    }

    val allTools = remember(strings) {
        listOf(
            // Web & OCR
            ToolCardSpec(
                id = "web_preview_studio",
                title = strings.toolWebPreview,
                subtitle = "HTML/CSS/JS live reload, multi-page projects, responsive inspector & JS console",
                category = ToolCategory.WEB_OCR,
                badge = "New",
                vectorIcon = Icons.Filled.Web,
                onClick = { viewModel.openViewer(ActiveViewer.WebPreviewStudio()) },
            ),
            ToolCardSpec(
                id = "offline_ocr",
                title = strings.toolOfflineOcr,
                subtitle = "Extract text from images offline (Latin, Chinese, Devanagari, Japanese, Korean)",
                category = ToolCategory.WEB_OCR,
                badge = "Offline",
                vectorIcon = Icons.Filled.DocumentScanner,
                onClick = { viewModel.openViewer(ActiveViewer.OfflineOcr()) },
            ),
            ToolCardSpec(
                id = "html_viewer",
                title = strings.toolHtmlViewer,
                subtitle = "Preview & edit local .html/.htm files with responsive width & full-screen mode",
                category = ToolCategory.WEB_OCR,
                badge = "New",
                vectorIcon = Icons.Filled.Language,
                onClick = { viewModel.openViewer(ActiveViewer.HtmlViewer()) },
            ),
            ToolCardSpec(
                id = "n_builder",
                title = strings.nBuilderLabel,
                subtitle = "HTML/CSS/JS to native Android project ZIP or template APK with icon & splash",
                category = ToolCategory.WEB_OCR,
                badge = "New",
                vectorIcon = Icons.Filled.Build,
                onClick = { viewModel.openViewer(ActiveViewer.NBuilder) },
            ),

            // Editors & Modding
            ToolCardSpec(
                id = "auto_smali_patcher",
                title = strings.autoSmaliPatcher,
                subtitle = strings.smaliSubtitle,
                category = ToolCategory.EDITORS,
                badge = "New",
                iconRes = R.drawable.ic_n_code,
                onClick = { viewModel.openViewer(ActiveViewer.AutoSmaliPatcher()) },
            ),
            ToolCardSpec(
                id = "n_apk_editor",
                title = strings.toolNApkEditor,
                subtitle = "Real binary app name, package ID, version & launcher icon patcher + verification",
                category = ToolCategory.EDITORS,
                badge = "Pro",
                iconRes = R.drawable.ic_n_apk,
                vipFeature = VipFeature.N_APK_EDITOR,
                onClick = { viewModel.openViewer(ActiveViewer.NApkEditor()) },
            ),
            ToolCardSpec(
                id = "dex_smali",
                title = strings.toolDexSmali,
                subtitle = "Multi-DEX Explorer, History, Search, Strings & protected display mask",
                category = ToolCategory.EDITORS,
                iconRes = R.drawable.ic_n_code,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.DEX
                    filePicker.launch(arrayOf("*/*"))
                },
            ),
            ToolCardSpec(
                id = "code_editor",
                title = strings.textEditor,
                subtitle = "15 languages, syntax highlighting, regex find/replace",
                category = ToolCategory.EDITORS,
                iconRes = R.drawable.ic_n_documents,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.CODE
                    filePicker.launch(arrayOf("text/*", "*/*"))
                },
            ),
            ToolCardSpec(
                id = "hex_editor",
                title = strings.hexEditor,
                subtitle = "4KB streaming binary view, byte search & patching",
                category = ToolCategory.EDITORS,
                iconRes = R.drawable.ic_n_hex,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.HEX
                    filePicker.launch(arrayOf("*/*"))
                },
            ),
            ToolCardSpec(
                id = "sqlite_editor",
                title = strings.sqliteEditor,
                subtitle = "Tables, schema, rows, parameterized queries & CSV export",
                category = ToolCategory.EDITORS,
                iconRes = R.drawable.ic_n_database,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.SQLITE
                    filePicker.launch(arrayOf("*/*"))
                },
            ),
            ToolCardSpec(
                id = "modding_keywords",
                title = strings.moddingKeywords,
                subtitle = "300+ numbered fictional (Fake) identifiers • Copy & manage",
                category = ToolCategory.EDITORS,
                iconRes = R.drawable.ic_n_code,
                onClick = { viewModel.openViewer(ActiveViewer.ModdingKeywords) },
            ),
            ToolCardSpec(
                id = "decompile_p4irip",
                title = "DeComPile P4IRiP",
                subtitle = "Simulation Edition • Read-only Smali viewer & walkthrough",
                category = ToolCategory.EDITORS,
                iconRes = R.drawable.ic_n_hex,
                onClick = { viewModel.openViewer(ActiveViewer.DecompileP4irip) },
            ),

            // Storage & Apps
            ToolCardSpec(
                id = "installed_apps",
                title = strings.installedApps,
                subtitle = "Extract APK, inspect splits, Manifest, DEX & certs",
                category = ToolCategory.STORAGE_APPS,
                iconRes = R.drawable.ic_n_android,
                onClick = { viewModel.openViewer(ActiveViewer.InstalledApps) },
            ),
            ToolCardSpec(
                id = "documents_providers",
                title = strings.toolDocProviders,
                subtitle = "Manage real Android SAF mounts & persisted URI permissions",
                category = ToolCategory.STORAGE_APPS,
                badge = "New",
                vectorIcon = Icons.Filled.FolderSpecial,
                onClick = { viewModel.openViewer(ActiveViewer.DocumentsProviders) },
            ),
            ToolCardSpec(
                id = "recycle_bin",
                title = strings.recycleBin,
                subtitle = "Restore deleted files or permanently empty trash storage",
                category = ToolCategory.STORAGE_APPS,
                badge = "New",
                vectorIcon = Icons.Filled.RestoreFromTrash,
                onClick = { viewModel.openViewer(ActiveViewer.RecycleBin) },
            ),
            ToolCardSpec(
                id = "n_cleaner",
                title = strings.nCleaner,
                subtitle = "Storage analyzer, duplicates, similar photos, junk & WhatsApp",
                category = ToolCategory.STORAGE_APPS,
                iconRes = R.drawable.ic_n_documents,
                onClick = { viewModel.openViewer(ActiveViewer.NCleaner) },
            ),
            ToolCardSpec(
                id = "archive_manager",
                title = strings.archives,
                subtitle = "ZIP, 7Z, TAR, GZ, BZ2, XZ, ZSTD, LZ4, RAR4",
                category = ToolCategory.STORAGE_APPS,
                iconRes = R.drawable.ic_n_archive,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.ARCHIVE
                    filePicker.launch(arrayOf("*/*"))
                },
            ),
            ToolCardSpec(
                id = "archive_password_vault",
                title = strings.toolArchiveVault,
                subtitle = "AES-256-GCM encrypted offline password store via Keystore",
                category = ToolCategory.STORAGE_APPS,
                badge = "New",
                vectorIcon = Icons.Filled.Key,
                onClick = { viewModel.openViewer(ActiveViewer.ArchivePasswordManager) },
            ),

            // APK & Security
            ToolCardSpec(
                id = "n_protection_engine",
                title = strings.toolProtectionEngine,
                subtitle = "9-module dashboard: R8, DEX2C, VMP, Strings, Resources, Integrity, ELF & Reports",
                category = ToolCategory.SECURITY,
                badge = "New",
                iconRes = R.drawable.ic_n_android,
                onClick = { viewModel.openViewer(ActiveViewer.NProtectionDashboard()) },
            ),
            ToolCardSpec(
                id = "n_protection",
                title = strings.nProtection,
                subtitle = "Real dexlib2 audit, tailored R8 rules, asset encryption & signing",
                category = ToolCategory.SECURITY,
                iconRes = R.drawable.ic_n_android,
                onClick = { viewModel.openViewer(ActiveViewer.AppProtectionStudio(ProtectionMode.N_ENCRYPTION)) },
            ),
            ToolCardSpec(
                id = "n_threat_scanner",
                title = strings.nThreatScanner,
                subtitle = "Local signature & heuristic APK/app scanner & quarantine",
                category = ToolCategory.SECURITY,
                iconRes = R.drawable.ic_n_apk,
                onClick = { viewModel.openViewer(ActiveViewer.NThreatScanner()) },
            ),
            ToolCardSpec(
                id = "apk_inspector",
                title = strings.apkFunctions,
                subtitle = "Manifest, ARSC, Certificates, Signing & Installer",
                category = ToolCategory.SECURITY,
                iconRes = R.drawable.ic_n_apk,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.APK
                    filePicker.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
                },
            ),
            ToolCardSpec(
                id = "apk_projects",
                title = strings.apkWorkspaces,
                subtitle = "Isolated backups, Manifest/Smali editing, rebuilds",
                category = ToolCategory.SECURITY,
                iconRes = R.drawable.ic_n_android,
                onClick = { viewModel.openViewer(ActiveViewer.ApkProjects()) },
            ),
            ToolCardSpec(
                id = "apk_signer",
                title = strings.signApk,
                subtitle = "v1/v2/v3 signing, PKCS12 creation & verification",
                category = ToolCategory.SECURITY,
                iconRes = R.drawable.ic_n_apk,
                onClick = { viewModel.openViewer(ActiveViewer.ApkSignerTool()) },
            ),
            ToolCardSpec(
                id = "signature_verification_manager",
                title = strings.toolSigVerifier,
                subtitle = "Inspect V1/V2/V3/V4 certs, compare original vs rebuilt APKs & diagnose conflicts",
                category = ToolCategory.SECURITY,
                badge = "New",
                vectorIcon = Icons.Filled.VerifiedUser,
                onClick = { viewModel.openViewer(ActiveViewer.SignatureVerificationManager()) },
            ),
            ToolCardSpec(
                id = "encrypted_dex",
                title = strings.toolEncryptedDex,
                subtitle = "Magic, Adler32, Shannon entropy & packer checks",
                category = ToolCategory.SECURITY,
                iconRes = R.drawable.ic_n_hex,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.ENCRYPTED_DEX
                    filePicker.launch(arrayOf("*/*"))
                },
            ),

            // Utilities & Fun
            ToolCardSpec(
                id = "file_compare",
                title = strings.toolCompare,
                subtitle = "Text, XML, JSON, Binary/Hex, APK & DEX diff",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_n_compare,
                onClick = { viewModel.openViewer(ActiveViewer.CompareTool()) },
            ),
            ToolCardSpec(
                id = "regex_toolkit",
                title = strings.toolRegex,
                subtitle = "Live match highlights, capture groups & presets",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_n_regex,
                onClick = { viewModel.openViewer(ActiveViewer.RegexToolkit) },
            ),
            ToolCardSpec(
                id = "local_terminal",
                title = strings.terminalSimulator,
                subtitle = "User-space shell, history & file commands",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_n_terminal,
                onClick = { viewModel.openViewer(ActiveViewer.LocalTerminal) },
            ),
            ToolCardSpec(
                id = "network_manager",
                title = strings.remoteManager,
                subtitle = "Optional FTP, FTPS, SFTP, SMB2/3 & WebDAV",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_n_network,
                onClick = { viewModel.openViewer(ActiveViewer.NetworkBrowser) },
            ),
            ToolCardSpec(
                id = "media_viewer",
                title = strings.toolMediaViewer,
                subtitle = "Images, SVG, GIF, EXIF, Audio & Video player",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_n_pictures,
                supportsShortcut = false,
                onClick = {
                    pendingPick = PickPurpose.MEDIA
                    filePicker.launch(arrayOf("image/*", "audio/*", "video/*", "*/*"))
                },
            ),
            ToolCardSpec(
                id = "n_games",
                title = strings.nGames,
                subtitle = "Tic Tac Toe, Snake, 2048, Minesweeper, Sudoku & more",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_n_compare,
                vipFeature = VipFeature.N_GAMES,
                onClick = { viewModel.openViewer(ActiveViewer.NGamesHub) },
            ),
            ToolCardSpec(
                id = "n_music",
                title = strings.nMusic,
                subtitle = "Offline playlist player with Media3 & notification controls",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_n_pictures,
                vipFeature = VipFeature.N_MUSIC,
                onClick = { viewModel.openViewer(ActiveViewer.NMusicSettings) },
            ),
            ToolCardSpec(
                id = "show_fps",
                title = strings.toolShowFps,
                subtitle = "Pixel-font RGB floating FPS overlay, live graph & screen-wise history",
                category = ToolCategory.UTILITIES,
                badge = "New",
                vectorIcon = Icons.Filled.Speed,
                onClick = { viewModel.openViewer(ActiveViewer.ShowFps) },
            ),
            ToolCardSpec(
                id = "performance_diagnostics",
                title = strings.toolPerfDiagnostics,
                subtitle = "Real FPS, frame timing, RAM, CPU, startup & memory warnings",
                category = ToolCategory.UTILITIES,
                badge = "New",
                vectorIcon = Icons.Filled.Speed,
                onClick = { viewModel.openViewer(ActiveViewer.PerformanceDiagnostics) },
            ),
            ToolCardSpec(
                id = "n_converter",
                title = strings.toolNConverter,
                subtitle = "Arbitrary-precision Decimal, Hex, Binary, Octal, 2's Complement, Bit Width & Smali hints",
                category = ToolCategory.UTILITIES,
                badge = "New",
                vectorIcon = Icons.Filled.Calculate,
                onClick = { viewModel.openViewer(ActiveViewer.NConverter) },
            ),
            ToolCardSpec(
                id = "n_sleep",
                title = strings.toolNSleep,
                subtitle = "Real UsageStats screen time, app timers, focus mode, bedtime reminders & CSV/JSON export",
                category = ToolCategory.UTILITIES,
                badge = "New",
                vectorIcon = Icons.Filled.Bedtime,
                onClick = { viewModel.openViewer(ActiveViewer.NSleep) },
            ),
        )
    }

    val filteredTools = remember(allTools, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        allTools.filter { tool ->
            val catOk = selectedCategory == ToolCategory.ALL || tool.category == selectedCategory
            val qOk = q.isEmpty() ||
                tool.title.lowercase().contains(q) ||
                tool.subtitle.lowercase().contains(q) ||
                tool.category.label.lowercase().contains(q)
            catOk && qOk
        }
    }

    val favoriteTools = remember(filteredTools, favoriteIds) {
        filteredTools.filter { it.id in favoriteIds }
    }

    val groupedTools = remember(filteredTools, selectedCategory) {
        val cats = if (selectedCategory == ToolCategory.ALL) {
            ToolCategory.entries.filter { it != ToolCategory.ALL }
        } else {
            listOf(selectedCategory)
        }
        cats.mapNotNull { cat ->
            val list = filteredTools.filter { it.category == cat }
            if (list.isEmpty()) null else cat to list
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.toolsHub, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        strings.toolsHubSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        "${filteredTools.size} ${strings.tools}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(strings.searchToolsHint) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = strings.clear)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tools_search_input"),
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToolCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.localizedLabel(), maxLines = 1) },
                        modifier = Modifier.testTag("tools_cat_${cat.name.lowercase()}"),
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 230.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (favoriteTools.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "header_favorites") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    ) {
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            strings.pinnedFavorites,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                items(favoriteTools, key = { "fav_${it.id}" }) { tool ->
                    HubToolCard(
                        tool = tool,
                        isFavorite = true,
                        isVipLocked = tool.vipFeature != null && !vipIsActive,
                        reducedMotion = reduced,
                        menuExpanded = menuToolId == "fav_${tool.id}",
                        onLongPress = { menuToolId = "fav_${tool.id}" },
                        onDismissMenu = { menuToolId = null },
                        onToggleFavorite = { toggleFavorite(tool.id, tool.title) },
                        onAddShortcut = { requestHomeShortcut(tool) },
                    )
                }
            }

            if (groupedTools.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            strings.noResults,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            searchQuery,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                groupedTools.forEach { (category, tools) ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "header_${category.name}") {
                        Text(
                            category.localizedLabel(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(tools, key = { it.id }) { tool ->
                        HubToolCard(
                            tool = tool,
                            isFavorite = tool.id in favoriteIds,
                            isVipLocked = tool.vipFeature != null && !vipIsActive,
                            reducedMotion = reduced,
                            menuExpanded = menuToolId == tool.id,
                            onLongPress = { menuToolId = tool.id },
                            onDismissMenu = { menuToolId = null },
                            onToggleFavorite = { toggleFavorite(tool.id, tool.title) },
                            onAddShortcut = { requestHomeShortcut(tool) },
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun HubToolCard(
    tool: ToolCardSpec,
    isFavorite: Boolean,
    isVipLocked: Boolean = false,
    reducedMotion: Boolean,
    menuExpanded: Boolean,
    onLongPress: () -> Unit,
    onDismissMenu: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddShortcut: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (menuExpanded && !reducedMotion) 0.97f else 1f,
        animationSpec = NManagerMotion.snappySpring(reducedMotion),
        label = "tool_card_scale",
    )

    Box(modifier = Modifier.fillMaxWidth().scale(scale)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(
                width = if (isFavorite) 1.25.dp else 1.dp,
                color = if (isFavorite) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = tool.onClick,
                    onLongClick = onLongPress,
                )
                .testTag("tool_card_${tool.id}"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (tool.vectorIcon != null) {
                            Icon(
                                imageVector = tool.vectorIcon,
                                contentDescription = tool.title,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                        } else if (tool.iconRes != null) {
                            Icon(
                                painter = painterResource(tool.iconRes),
                                contentDescription = tool.title,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            tool.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isVipLocked) {
                            VipBadgeChip(modifier = Modifier.testTag("tool_vip_badge_${tool.id}"))
                        } else {
                            AnimatedVisibility(visible = tool.badge != null || isFavorite) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        if (isFavorite) "Pinned" else tool.badge.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isFavorite) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tool.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            DropdownMenuItem(
                text = { Text("Open ${tool.title}") },
                leadingIcon = { Icon(Icons.Filled.OpenInNew, contentDescription = null) },
                onClick = {
                    onDismissMenu()
                    tool.onClick()
                },
            )
            DropdownMenuItem(
                text = { Text(if (isFavorite) "Unpin Favorite" else "Pin to Favorites") },
                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                onClick = {
                    onDismissMenu()
                    onToggleFavorite()
                },
            )
            if (tool.supportsShortcut) {
                DropdownMenuItem(
                    text = { Text("Add to Home Screen") },
                    leadingIcon = { Icon(Icons.Filled.AddToHomeScreen, contentDescription = null) },
                    onClick = {
                        onDismissMenu()
                        onAddShortcut()
                    },
                )
            }
        }
    }
}
