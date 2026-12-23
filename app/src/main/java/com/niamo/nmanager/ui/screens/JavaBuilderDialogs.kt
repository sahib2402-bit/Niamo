package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.builder.JavaBuilderProjectConfig
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily

@Composable
fun JavaProjectConfigDialog(
    initial: JavaBuilderProjectConfig,
    onDismiss: () -> Unit,
    onSave: (JavaBuilderProjectConfig) -> Unit
) {
    var appName by remember { mutableStateOf(initial.appName) }
    var packageName by remember { mutableStateOf(initial.packageName) }
    var versionName by remember { mutableStateOf(initial.versionName) }
    var versionCode by remember { mutableStateOf(initial.versionCode.toString()) }
    var minSdk by remember { mutableStateOf(initial.minSdk.toString()) }
    var targetSdk by remember { mutableStateOf(initial.targetSdk.toString()) }
    var orientation by remember { mutableStateOf(initial.orientation) }
    var statusBarHex by remember { mutableStateOf(initial.statusBarColorHex) }
    var navBarHex by remember { mutableStateOf(initial.navBarColorHex) }
    var splashBgHex by remember { mutableStateOf(initial.splashBgColorHex) }
    var splashDur by remember { mutableStateOf(initial.splashDurationMs.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App Configuration") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(appName, { appName = it }, label = { Text("App Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(packageName, { packageName = it }, label = { Text("Package Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(versionName, { versionName = it }, label = { Text("Version") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(versionCode, { versionCode = it.filter(Char::isDigit) }, label = { Text("Code") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(minSdk, { minSdk = it.filter(Char::isDigit) }, label = { Text("Min SDK") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(targetSdk, { targetSdk = it.filter(Char::isDigit) }, label = { Text("Target SDK") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Orientation", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("unspecified" to "Auto", "portrait" to "Portrait", "landscape" to "Landscape").forEach { (v, lbl) ->
                        FilterChip(selected = orientation == v, onClick = { orientation = v }, label = { Text(lbl) })
                    }
                }
                OutlinedTextField(statusBarHex, { statusBarHex = it }, label = { Text("Status Bar Color (#RRGGBB)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(navBarHex, { navBarHex = it }, label = { Text("Navigation Bar Color (#RRGGBB)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(splashBgHex, { splashBgHex = it }, label = { Text("Splash Color") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(splashDur, { splashDur = it.filter(Char::isDigit) }, label = { Text("Splash ms") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            appName = appName.trim().ifBlank { initial.appName },
                            packageName = packageName.trim().ifBlank { initial.packageName },
                            versionName = versionName.trim().ifBlank { "1.0.0" },
                            versionCode = versionCode.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            minSdk = minSdk.toIntOrNull()?.coerceIn(21, 36) ?: 24,
                            targetSdk = targetSdk.toIntOrNull()?.coerceIn(24, 37) ?: 35,
                            orientation = orientation,
                            statusBarColorHex = statusBarHex.trim().ifBlank { "#7C3AED" },
                            navBarColorHex = navBarHex.trim().ifBlank { "#FFFFFF" },
                            splashBgColorHex = splashBgHex.trim().ifBlank { "#7C3AED" },
                            splashDurationMs = splashDur.toIntOrNull()?.coerceIn(0, 5000) ?: 1200
                        )
                    )
                },
                modifier = Modifier.testTag("java_cfg_save_btn")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun JavaNewFileDialog(
    packageName: String,
    onDismiss: () -> Unit,
    onCreate: (relativePath: String, content: String) -> Unit
) {
    var fileName by remember { mutableStateOf("SecondActivity.java") }
    var fileType by remember { mutableStateOf(0) } // 0=Java, 1=XML Layout

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = fileType == 0, onClick = { fileType = 0; fileName = "Helper.java" }, label = { Text("Java Class") })
                    FilterChip(selected = fileType == 1, onClick = { fileType = 1; fileName = "layout_extra.xml" }, label = { Text("XML Layout") })
                }
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = fileName.isNotBlank(),
                onClick = {
                    val clean = fileName.trim().replace(" ", "")
                    if (fileType == 0) {
                        val ensured = if (clean.endsWith(".java")) clean else "$clean.java"
                        val cls = ensured.removeSuffix(".java")
                        val pkgPath = packageName.replace('.', '/')
                        onCreate(
                            "app/src/main/java/$pkgPath/$ensured",
                            "package $packageName;\n\npublic class $cls {\n    public String greet() {\n        return \"Hello from $cls\";\n    }\n}\n"
                        )
                    } else {
                        val ensured = if (clean.endsWith(".xml")) clean else "$clean.xml"
                        onCreate(
                            "app/src/main/res/layout/$ensured",
                            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\"\n    android:layout_width=\"match_parent\"\n    android:layout_height=\"match_parent\"\n    android:orientation=\"vertical\"\n    android:padding=\"16dp\">\n\n    <TextView\n        android:layout_width=\"wrap_content\"\n        android:layout_height=\"wrap_content\"\n        android:text=\"New Layout\" />\n</LinearLayout>\n"
                        )
                    }
                }
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun JavaBuildResultDialog(
    title: String,
    reportText: String,
    outputPath: String?,
    onDismiss: () -> Unit,
    onOpenFolder: () -> Unit,
    onCopyPath: (String) -> Unit,
    onShare: (String) -> Unit,
    onBuildAgain: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(reportText, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                if (!outputPath.isNullOrBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { onCopyPath(outputPath) }, modifier = Modifier.weight(1f)) {
                            Text("Copy Path")
                        }
                        OutlinedButton(onClick = { onShare(outputPath) }, modifier = Modifier.weight(1f)) {
                            Text("Share")
                        }
                    }
                    OutlinedButton(onClick = onOpenFolder, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Output Folder")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onBuildAgain) { Text("Build Again") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
