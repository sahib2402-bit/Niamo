package com.niamo.nmanager.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.example.R
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.ui.NManagerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class PickPurpose { APK, DEX, ENCRYPTED_DEX, SQLITE, ARCHIVE, CODE, HEX, MEDIA }

private data class ToolCardSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int,
    val onClick: () -> Unit
)

@Composable
fun ToolsHubScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPick by remember { mutableStateOf<PickPurpose?>(null) }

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

    val tools = remember {
        listOf(
            ToolCardSpec(
                "n_cleaner",
                "N Cleaner",
                "Storage analyzer, duplicates, similar photos, junk & WhatsApp",
                R.drawable.ic_n_documents
            ) { viewModel.openViewer(ActiveViewer.NCleaner) },
            ToolCardSpec(
                "n_threat_scanner",
                "N Threat Scanner",
                "Local signature & heuristic APK/app scanner & quarantine",
                R.drawable.ic_n_apk
            ) { viewModel.openViewer(ActiveViewer.NThreatScanner()) },
            ToolCardSpec(
                "n_protection",
                "N Protection Studio",
                "APK analysis, asset encryption, DEX vault, R8 & signing",
                R.drawable.ic_n_android
            ) { viewModel.openViewer(ActiveViewer.AppProtectionStudio(com.niamo.nmanager.navigation.ProtectionMode.N_ENCRYPTION)) },
            ToolCardSpec(
                "n_games",
                "N Games (10 Offline)",
                "Tic Tac Toe, Snake, 2048, Minesweeper, Sudoku & more",
                R.drawable.ic_n_compare
            ) { viewModel.openViewer(ActiveViewer.NGamesHub) },
            ToolCardSpec(
                "n_music",
                "N Music & Dynamic Island",
                "Offline playlist player with Media3 & notification controls",
                R.drawable.ic_n_pictures
            ) { viewModel.openViewer(ActiveViewer.NMusicSettings) },
            ToolCardSpec(
                "installed_apps",
                "Installed Apps",
                "Extract APK, inspect splits, Manifest, DEX & certs",
                R.drawable.ic_n_android
            ) { viewModel.openViewer(ActiveViewer.InstalledApps) },
            ToolCardSpec(
                "apk_inspector",
                "APK Action & Inspector",
                "Manifest, ARSC, Certificates, Signing & Installer",
                R.drawable.ic_n_apk
            ) {
                pendingPick = PickPurpose.APK
                filePicker.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
            },
            ToolCardSpec(
                "apk_projects",
                "APK Workspaces (7-Tab)",
                "Isolated backups, Manifest/Smali editing, rebuilds",
                R.drawable.ic_n_android
            ) { viewModel.openViewer(ActiveViewer.ApkProjects()) },
            ToolCardSpec(
                "apk_signer",
                "Sign APK & Keystores",
                "v1/v2/v3 signing, PKCS12 creation & verification",
                R.drawable.ic_n_apk
            ) { viewModel.openViewer(ActiveViewer.ApkSignerTool()) },
            ToolCardSpec(
                "dex_smali",
                "DEX & Smali Analyzer",
                "Multi-DEX, classes, packages, refs & Smali edit",
                R.drawable.ic_n_code
            ) {
                pendingPick = PickPurpose.DEX
                filePicker.launch(arrayOf("*/*"))
            },
            ToolCardSpec(
                "encrypted_dex",
                "Encrypted DEX Inspector",
                "Magic, Adler32, Shannon entropy & packer checks",
                R.drawable.ic_n_hex
            ) {
                pendingPick = PickPurpose.ENCRYPTED_DEX
                filePicker.launch(arrayOf("*/*"))
            },
            ToolCardSpec(
                "sqlite_editor",
                "SQLite Editor",
                "Tables, schema, rows, transactions & CSV export",
                R.drawable.ic_n_database
            ) {
                pendingPick = PickPurpose.SQLITE
                filePicker.launch(arrayOf("*/*"))
            },
            ToolCardSpec(
                "archive_manager",
                "Archive Manager",
                "ZIP, 7Z, TAR, GZ, BZ2, XZ, ZSTD, LZ4, RAR4",
                R.drawable.ic_n_archive
            ) {
                pendingPick = PickPurpose.ARCHIVE
                filePicker.launch(arrayOf("*/*"))
            },
            ToolCardSpec(
                "code_editor",
                "Text & Code Editor",
                "15 languages, syntax highlighting, regex find/replace",
                R.drawable.ic_n_documents
            ) {
                pendingPick = PickPurpose.CODE
                filePicker.launch(arrayOf("text/*", "*/*"))
            },
            ToolCardSpec(
                "hex_editor",
                "Hex Editor",
                "4KB streaming binary view, byte search & patching",
                R.drawable.ic_n_hex
            ) {
                pendingPick = PickPurpose.HEX
                filePicker.launch(arrayOf("*/*"))
            },
            ToolCardSpec(
                "file_compare",
                "Compare Toolkit",
                "Text, XML, JSON, Binary/Hex, APK & DEX diff",
                R.drawable.ic_n_compare
            ) { viewModel.openViewer(ActiveViewer.CompareTool()) },
            ToolCardSpec(
                "regex_toolkit",
                "Regex Toolkit",
                "Live match highlights, capture groups & presets",
                R.drawable.ic_n_regex
            ) { viewModel.openViewer(ActiveViewer.RegexToolkit) },
            ToolCardSpec(
                "local_terminal",
                "Local Terminal",
                "User-space shell, history & file commands",
                R.drawable.ic_n_terminal
            ) { viewModel.openViewer(ActiveViewer.LocalTerminal) },
            ToolCardSpec(
                "network_manager",
                "Network Manager",
                "Optional FTP, FTPS, SFTP, SMB2/3 & WebDAV",
                R.drawable.ic_n_network
            ) { viewModel.openViewer(ActiveViewer.NetworkBrowser) },
            ToolCardSpec(
                "media_viewer",
                "Media & EXIF Viewer",
                "Images, SVG, GIF, EXIF, Audio & Video player",
                R.drawable.ic_n_pictures
            ) {
                pendingPick = PickPurpose.MEDIA
                filePicker.launch(arrayOf("image/*", "audio/*", "video/*", "*/*"))
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("N Manager Toolkit", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Offline-first native engineering suite • Developed by Niamo",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 220.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(tools, key = { it.id }) { tool ->
                Card(
                    onClick = tool.onClick,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().testTag("tool_card_${tool.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(tool.iconRes),
                            contentDescription = tool.title,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tool.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
