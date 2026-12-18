package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.dex.AuthorizedXorPreviewResult
import com.niamo.nmanager.dex.EncryptedDexAnalyzer
import com.niamo.nmanager.dex.EncryptedDexContainerReport
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun EncryptedDexScreen(targetFile: File, viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var report by remember(targetFile.absolutePath) { mutableStateOf<EncryptedDexContainerReport?>(null) }
    var loading by remember(targetFile.absolutePath) { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var selectedEntryForKey by remember { mutableStateOf<String?>(null) }
    var showEntryPicker by remember { mutableStateOf(false) }
    var xorHexKey by remember { mutableStateOf("") }
    var xorPreview by remember { mutableStateOf<AuthorizedXorPreviewResult?>(null) }

    LaunchedEffect(targetFile.absolutePath) {
        loading = true
        EncryptedDexAnalyzer.inspectTarget(targetFile)
            .onSuccess { rep ->
                report = rep
                selectedEntryForKey = rep.dexReports.firstOrNull()?.entryName
                    ?: rep.suspiciousBlobs.firstOrNull()?.first
                errorMsg = null
            }
            .onFailure { errorMsg = it.message ?: "Inspection failed" }
        loading = false
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("encrypted_dex_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Encrypted DEX Inspector", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(targetFile.name, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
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
        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (rep.detectedIndicators.isEmpty()) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            if (rep.detectedIndicators.isEmpty()) Icons.Default.CheckCircle else Icons.Default.EnhancedEncryption,
                            contentDescription = null,
                            tint = if (rep.detectedIndicators.isEmpty()) semantic.success else MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Forensic Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(rep.summaryNote, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (rep.detectedIndicators.isNotEmpty()) {
                item {
                    Card {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                                Text("Protection / Anomaly Indicators", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            rep.detectedIndicators.forEach { ind ->
                                Text("• $ind", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                            }
                        }
                    }
                }
            }

            items(rep.dexReports, key = { it.entryName }) { dex ->
                Card {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(dex.entryName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                if (dex.isStandardDex && dex.checksumValid) "VALID v${dex.dexVersion}" else "ANOMALY",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (dex.isStandardDex && dex.checksumValid) semantic.success else MaterialTheme.colorScheme.error
                            )
                        }
                        Text(
                            "Size: ${FileManagerRepository.formatSize(dex.sizeBytes)} • Entropy: ${String.format("%.3f", dex.entropyBitsPerByte)} bits/byte",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text("Magic: ${dex.magicHeader}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        Text(
                            "Adler32: header=0x${dex.headerAdler32Hex} computed=0x${dex.computedAdler32Hex} (match=${dex.checksumValid})",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily
                        )
                        Text("SHA-1 Header Check: ${if (dex.sha1SignatureValid) "Matched" else "Mismatch / N/A"}", style = MaterialTheme.typography.labelSmall)
                        Text("MD5: ${dex.md5}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        Text("SHA-256: ${dex.sha256}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                        if (dex.protectionNotes.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            dex.protectionNotes.forEach { n ->
                                Text("Note: $n", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            if (rep.suspiciousBlobs.isNotEmpty()) {
                item {
                    Card {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Potential Encrypted/Data Blobs (${rep.suspiciousBlobs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            rep.suspiciousBlobs.forEach { (path, sz) ->
                                Text("$path (${FileManagerRepository.formatSize(sz)})", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                            }
                        }
                    }
                }
            }

            item {
                Card {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text("Authorized XOR-Wrapped DEX Verification", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "For user-owned XOR-wrapped DEX containers, supply the hex key to validate DEX magic and checksum in memory. Proprietary commercial packers are flagged clearly as unsupported.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (rep.isApkContainer) {
                            val candidates = rep.dexReports.map { it.entryName } + rep.suspiciousBlobs.map { it.first }
                            if (candidates.isNotEmpty()) {
                                Box {
                                    OutlinedButton(onClick = { showEntryPicker = true }) {
                                        Text("Entry: ${selectedEntryForKey ?: "Select"}")
                                    }
                                    DropdownMenu(expanded = showEntryPicker, onDismissRequest = { showEntryPicker = false }) {
                                        candidates.forEach { item ->
                                            DropdownMenuItem(
                                                text = { Text(item) },
                                                onClick = { selectedEntryForKey = item; showEntryPicker = false }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = xorHexKey,
                            onValueChange = { xorHexKey = it },
                            label = { Text("Hex Key (e.g. 5A or 1F2E)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("encrypted_dex_xor_key_input")
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    EncryptedDexAnalyzer.inspectWithUserXorKey(targetFile, selectedEntryForKey, xorHexKey)
                                        .onSuccess { xorPreview = it }
                                        .onFailure { viewModel.showToast(it.message ?: "Inspection error") }
                                }
                            },
                            modifier = Modifier.testTag("encrypted_dex_verify_key_btn")
                        ) { Text("Verify Header in Memory") }

                        xorPreview?.let { res ->
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(res.message, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Entry: ${res.entryName} • Magic: ${res.decryptedMagic} • Size: ${FileManagerRepository.formatSize(res.sizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
