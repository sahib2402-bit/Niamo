package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.apk.ApkValidationAndDiagnosticsEngine
import com.niamo.nmanager.apk.ApkValidationReport
import com.niamo.nmanager.apk.CertificateComparisonReport
import com.niamo.nmanager.apk.DiagSeverity
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat

/**
 * Dedicated Signature Verification Manager under APK Tools.
 * Inspects V1/V2/V3/V4 signatures, SHA-256/SHA-1 fingerprints, installation compatibility
 * conflicts, and side-by-side certificate comparison between original and rebuilt APKs.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SignatureVerificationManagerScreen(
    initialPrimaryApk: File? = null,
    onBack: () -> Unit,
    onMessage: (String) -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    var primaryApk by remember(initialPrimaryApk?.absolutePath) { mutableStateOf(initialPrimaryApk) }
    var compareApk by remember { mutableStateOf<File?>(null) }
    var primaryReport by remember { mutableStateOf<ApkValidationReport?>(null) }
    var comparison by remember { mutableStateOf<CertificateComparisonReport?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }

    suspend fun copyPickedApk(uri: Uri, prefix: String): File = withContext(Dispatchers.IO) {
        val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "${prefix}.apk"
        val dir = File(context.cacheDir, "sig_verify_picks").apply { mkdirs() }
        val out = File(dir, "${prefix}_$name")
        context.contentResolver.openInputStream(uri)?.use { inp ->
            out.outputStream().use { dst -> inp.copyTo(dst) }
        }
        out
    }

    LaunchedEffect(primaryApk?.absolutePath) {
        val apk = primaryApk ?: return@LaunchedEffect
        if (!apk.exists()) return@LaunchedEffect
        isAnalyzing = true
        primaryReport = ApkValidationAndDiagnosticsEngine.validateAndDiagnose(context, apk)
        val other = compareApk
        comparison = if (other != null && other.exists()) {
            ApkValidationAndDiagnosticsEngine.compareCertificates(apk, other)
        } else null
        isAnalyzing = false
    }

    LaunchedEffect(compareApk?.absolutePath) {
        val a = primaryApk ?: return@LaunchedEffect
        val b = compareApk ?: run { comparison = null; return@LaunchedEffect }
        if (!a.exists() || !b.exists()) return@LaunchedEffect
        isAnalyzing = true
        comparison = ApkValidationAndDiagnosticsEngine.compareCertificates(a, b)
        isAnalyzing = false
    }

    val pickPrimary = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            primaryApk = copyPickedApk(uri, "primary")
        }
    }

    val pickCompare = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            compareApk = copyPickedApk(uri, "compare")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Signature Verification Manager", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Certificates • V1/V2/V3 • Conflict Diagnostics", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("sig_mgr_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Select APKs to Inspect & Compare", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { pickPrimary.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                                modifier = Modifier.weight(1f).testTag("sig_mgr_pick_primary_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (primaryApk == null) "Select APK" else "Change APK", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { pickCompare.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                                enabled = primaryApk != null,
                                modifier = Modifier.weight(1f).testTag("sig_mgr_pick_compare_btn")
                            ) {
                                Icon(Icons.Default.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (compareApk == null) "Compare APK" else "Change #2", maxLines = 1)
                            }
                        }
                        primaryApk?.let {
                            Text("Primary: ${it.name}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        compareApk?.let {
                            Text("Compare: ${it.name}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            "Note: Signature checks inspect legitimate APK certificates only and never bypass Android verification.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (isAnalyzing) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            comparison?.let { cmp ->
                item {
                    val color = if (cmp.matchingFingerprints) semantic.success else MaterialTheme.colorScheme.error
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (cmp.matchingFingerprints) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (cmp.matchingFingerprints) Icons.Default.VerifiedUser else Icons.Default.Error,
                                    contentDescription = cmp.summary,
                                    tint = color
                                )
                                Text(cmp.summary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            cmp.details.forEach { d ->
                                Text("• ${d.title}: ${d.detail}", style = MaterialTheme.typography.bodySmall)
                                d.solution?.let { sol ->
                                    Text("  Solution: $sol", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            primaryReport?.let { rep ->
                val sig = rep.signatureReport
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (sig.isVerified) Icons.Default.CheckCircle else Icons.Default.Error,
                                    contentDescription = null,
                                    tint = if (sig.isVerified) semantic.success else MaterialTheme.colorScheme.error
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(if (sig.isVerified) "Signature Valid" else "Signature Invalid / Missing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${rep.packageName} • v${rep.versionName} (${rep.versionCode ?: "—"})", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("V1" to sig.v1Scheme, "V2" to sig.v2Scheme, "V3" to sig.v3Scheme, "V4" to sig.v4Scheme).forEach { (label, active) ->
                                    AssistChip(
                                        onClick = {},
                                        label = { Text("$label: ${if (active) "OK" else "No"}") }
                                    )
                                }
                            }
                            if (rep.sha256FileHash.isNotBlank()) {
                                HorizontalDivider()
                                FingerprintCopyLine("APK File SHA-256", rep.sha256FileHash, context, onMessage)
                            }
                            sig.certificates.forEachIndexed { idx, cert ->
                                HorizontalDivider()
                                Text("Certificate #${idx + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Text("Subject: ${cert.subject}", style = MaterialTheme.typography.bodySmall)
                                Text("Issuer: ${cert.issuer}", style = MaterialTheme.typography.bodySmall)
                                Text("Algorithm: ${cert.algorithm} • Serial: ${cert.serialNumber}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                Text(
                                    "Valid: ${DateFormat.getDateInstance().format(cert.validFrom)} → ${DateFormat.getDateInstance().format(cert.validUntil)}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                FingerprintCopyLine("Cert SHA-256", cert.sha256, context, onMessage)
                                FingerprintCopyLine("Cert SHA-1", cert.sha1, context, onMessage)
                            }
                        }
                    }
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Installation Compatibility Diagnostics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            rep.diagnostics.forEach { d ->
                                val tint = when (d.severity) {
                                    DiagSeverity.PASS -> semantic.success
                                    DiagSeverity.ERROR -> MaterialTheme.colorScheme.error
                                    DiagSeverity.WARN -> semantic.warning
                                    DiagSeverity.INFO -> MaterialTheme.colorScheme.primary
                                }
                                val icon = when (d.severity) {
                                    DiagSeverity.PASS -> Icons.Default.CheckCircle
                                    DiagSeverity.ERROR -> Icons.Default.Error
                                    DiagSeverity.WARN -> Icons.Default.Warning
                                    DiagSeverity.INFO -> Icons.Default.Info
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                                        Text("${d.title} (${d.code})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = tint)
                                    }
                                    Text(d.detail, style = MaterialTheme.typography.bodySmall)
                                    d.solution?.let { sol ->
                                        Text("Solution: $sol", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (primaryApk == null && !isAnalyzing) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
                            Text("No APK Selected", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "Pick an APK above to verify signatures, inspect SHA-256 fingerprints, diagnose 'App not installed' conflicts, or compare original vs rebuilt certificates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun FingerprintCopyLine(
    label: String,
    value: String,
    context: Context,
    onMessage: (String) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
        }
        IconButton(
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(label, value))
                onMessage("Copied $label")
            }
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
        }
    }
}
