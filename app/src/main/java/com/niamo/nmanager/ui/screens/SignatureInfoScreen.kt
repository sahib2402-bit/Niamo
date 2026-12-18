package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.apk.ApkSignatureReport
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.SignatureStatus
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SignatureInfoScreen(apkFile: File, viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val semantic = LocalNManagerColors.current

    var report by remember(apkFile.absolutePath) { mutableStateOf<ApkSignatureReport?>(null) }
    var loading by remember(apkFile.absolutePath) { mutableStateOf(true) }

    LaunchedEffect(apkFile.absolutePath) {
        loading = true
        report = withContext(Dispatchers.IO) {
            ApkSigningEngine.verifyApkDetailed(apkFile)
        }
        loading = false
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("sig_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Signature Verification", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(apkFile.name, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        val sig = report ?: return
        val status = ApkSigningEngine.classifySignatureStatus(sig)
        val badgeColor = when (status) {
            SignatureStatus.VALID -> semantic.success
            SignatureStatus.INVALID -> MaterialTheme.colorScheme.error
            SignatureStatus.UNSUPPORTED -> semantic.warning
        }
        val statusTitle = when (status) {
            SignatureStatus.VALID -> "Signature Verified — VALID"
            SignatureStatus.INVALID -> "Signature Verification — INVALID"
            SignatureStatus.UNSUPPORTED -> "Signature Format — UNSUPPORTED"
        }
        val statusIcon = when (status) {
            SignatureStatus.VALID -> Icons.Default.VerifiedUser
            SignatureStatus.INVALID -> Icons.Default.Error
            SignatureStatus.UNSUPPORTED -> Icons.Default.HelpOutline
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when (status) {
                            SignatureStatus.VALID -> MaterialTheme.colorScheme.secondaryContainer
                            SignatureStatus.INVALID -> MaterialTheme.colorScheme.errorContainer
                            SignatureStatus.UNSUPPORTED -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            statusIcon,
                            contentDescription = status.label,
                            tint = badgeColor,
                            modifier = Modifier.size(34.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    statusTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                "Signers: ${sig.certificates.size} • Verified by Android apksig ApkVerifier",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeColor.copy(alpha = 0.2f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("sig_status_badge")
                        ) {
                            Text(
                                status.label,
                                color = badgeColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Signature Schemes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "V1 (JAR)" to sig.v1Scheme,
                                "V2 (APK v2)" to sig.v2Scheme,
                                "V3 (APK v3)" to sig.v3Scheme,
                                "V4 (Incremental)" to sig.v4Scheme
                            ).forEach { (label, active) ->
                                AssistChip(
                                    onClick = {},
                                    label = { Text("$label: ${if (active) "Verified" else "Absent"}") },
                                    leadingIcon = {
                                        Icon(
                                            if (active) Icons.Default.CheckCircle else Icons.Default.Error,
                                            contentDescription = null,
                                            tint = if (active) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            itemsIndexed(sig.certificates) { idx, cert ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Signer Certificate #${idx + 1}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        HorizontalDivider()
                        CertFieldRow("Subject", cert.subject)
                        CertFieldRow("Issuer", cert.issuer)
                        CertFieldRow("Serial", cert.serialNumber)
                        CertFieldRow("Algorithm", cert.algorithm)
                        CertFieldRow("Valid From", DateFormat.getDateTimeInstance().format(cert.validFrom))
                        CertFieldRow("Valid Until", DateFormat.getDateTimeInstance().format(cert.validUntil))
                        HorizontalDivider()
                        CopyableFingerprintRow("SHA-256", cert.sha256, context, viewModel)
                        CopyableFingerprintRow("SHA-1", cert.sha1, context, viewModel)
                    }
                }
            }

            if (sig.errors.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Verification Errors (${sig.errors.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            sig.errors.forEach { err ->
                                Text("• $err", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                            }
                        }
                    }
                }
            }

            if (sig.warnings.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                                Text("Warnings (${sig.warnings.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            sig.warnings.forEach { w ->
                                Text("• $w", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.openViewer(ActiveViewer.ApkSignerTool(apkFile)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sig_open_signer_btn")
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign APK")
                    }
                    OutlinedButton(
                        onClick = { viewModel.openViewer(ActiveViewer.ApkInspector(apkFile, initialTab = 0)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Full APK Info")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun CertFieldRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
    }
}

@Composable
private fun CopyableFingerprintRow(
    label: String,
    fingerprint: String,
    context: Context,
    viewModel: NManagerViewModel
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(fingerprint, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
        }
        IconButton(
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(label, fingerprint))
                viewModel.showToast("Copied $label fingerprint")
            }
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
        }
    }
}
