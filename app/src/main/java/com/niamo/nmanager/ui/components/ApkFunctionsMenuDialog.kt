package com.niamo.nmanager.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.niamo.nmanager.settings.LocalNStrings

enum class ApkFunctionAction(val label: String, val subtitle: String, val icon: ImageVector) {
    SIGN_APK("Sign APK", "Apply v1/v2/v3 APK signature", Icons.Default.VerifiedUser),
    CLONE_APK("Clone APK", "Change package name & rebuild APK", Icons.Default.ContentCopy),
    OPTIMIZE_APK("Optimize APK", "Zipalign & strip unused metadata", Icons.Default.Speed),
    AUTO_SMALI_PATCHER("N Auto Smali Patcher", "Multi-DEX exact search, validate & rebuild", Icons.Default.Code),
    DEX_REDIVISION("Dex Redivision", "Inspect & organize multi-DEX splits", Icons.Default.Code),
    DEX_ANTI_CONFUSION("Dex Anti-Confusion", "Analyze obfuscated classes & names", Icons.Default.EnhancedEncryption),
    DECRYPT_DEX_STRINGS("Decrypt Dex Strings", "Inspect encoded DEX string pool", Icons.Default.Description),
    RESOURCES_CONFUSION("Resources Confusion", "Inspect obfuscated resource table", Icons.Default.Layers),
    RESOURCES_ANTI_CONFUSION("Resources Anti-Confusion", "Normalize readable resource aliases", Icons.Default.Layers),
    RESOURCES_MINIFICATION("Resources Minification", "Audit unused/heavy APK resources", Icons.Default.Speed),
    XML_BATCH_REPLACEMENT("Xml Batch Replacement", "Inspect & batch-edit XML attributes", Icons.Default.Description),
    XML_TRANSLATION_MODE("Xml Translation Mode", "Review localizable ARSC/XML strings", Icons.Default.Translate),
    // Security policy: NEVER provide "Kill Signature Verification" or bypass Android signing checks.
    SIGNATURE_VERIFICATION_AUDIT("Signature Verification Audit", "Inspect certificate chain & digest safely", Icons.Default.VerifiedUser),
    APK_DATA_MULTIPLEXING("APK Data Multiplexing", "View duplicate entry compression report", Icons.Default.Info),
    INJECT_DOCUMENTS_PROVIDER("Documents Provider Info", "SAF integration guide & manifest check", Icons.Default.FolderOpen),
    INJECT_LOGGING("Logging Audit", "Inspect debuggable & logcat tags safely", Icons.Default.Build)
}

@Composable
fun ApkFunctionsMenuDialog(
    apkName: String,
    onAction: (ApkFunctionAction) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalNStrings.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().testTag("apk_functions_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    Text(
                        text = strings.apkFunctions,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = apkName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    ApkFunctionAction.entries.forEach { action ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable {
                                    onDismiss()
                                    onAction(action)
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                                .testTag("apk_fn_${action.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            val localizedLabel = when (action) {
                                ApkFunctionAction.SIGN_APK -> strings.signApk
                                ApkFunctionAction.CLONE_APK -> strings.cloneApk
                                ApkFunctionAction.OPTIMIZE_APK -> strings.optimizeApk
                                ApkFunctionAction.AUTO_SMALI_PATCHER -> strings.autoSmaliPatcher
                                else -> action.label
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(localizedLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(action.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(strings.close.uppercase(), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
