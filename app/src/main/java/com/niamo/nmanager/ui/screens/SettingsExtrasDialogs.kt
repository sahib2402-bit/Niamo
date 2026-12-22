package com.niamo.nmanager.ui.screens

import android.content.pm.PackageManager
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.niamo.nmanager.settings.DEFAULT_ACTION_MENU_ORDER
import com.niamo.nmanager.settings.LauncherIconBgStyle
import com.niamo.nmanager.settings.LauncherIconColorPreset
import com.niamo.nmanager.settings.ProgressbarAnimationStyle
import com.niamo.nmanager.settings.RegexSmaliSnippet
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.settings.StartupPathMode
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import java.util.UUID

private val ACTION_MENU_LABELS = mapOf(
    "copy" to "Copy",
    "move" to "Move",
    "link" to "Link",
    "rename" to "Rename",
    "delete" to "Delete",
    "compress" to "Compress",
    "properties" to "Properties",
    "share" to "Share",
    "extract_to" to "Extract to…",
    "sign_file" to "Sign file",
    "open_with" to "Open with…",
    "bookmark" to "Add to bookmarks"
)

@Composable
fun LauncherIconCustomizerDialog(
    initialBgStyle: String,
    initialColorId: String,
    initialFollowTheme: Boolean,
    onDismiss: () -> Unit,
    onOpenFullStudio: () -> Unit,
    onConfirm: (bgStyle: String, colorId: String, followTheme: Boolean) -> Unit
) {
    var followTheme by remember { mutableStateOf(initialFollowTheme) }
    var selectedBg by remember {
        mutableStateOf(
            runCatching { LauncherIconBgStyle.valueOf(initialBgStyle) }
                .getOrDefault(LauncherIconBgStyle.LIGHT)
        )
    }
    var selectedColorId by remember { mutableStateOf(initialColorId) }

    val previewTint = if (followTheme) {
        MaterialTheme.colorScheme.primary
    } else {
        Color(LauncherIconColorPreset.entries.firstOrNull { it.id == selectedColorId }?.hex ?: 0xFF7C3AED)
    }
    val previewBg = when (selectedBg) {
        LauncherIconBgStyle.LIGHT -> Color.White
        LauncherIconBgStyle.DARK -> Color(0xFF1A1625)
        LauncherIconBgStyle.NONE -> MaterialTheme.colorScheme.surfaceVariant
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().testTag("launcher_icon_customizer_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Launcher icon",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Live rounded icon preview
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = previewBg,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(84.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = "Launcher icon preview",
                                tint = previewTint,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                }

                // Follow app theme toggle
                Row(
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Follow app theme", fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                        Text(
                            "Match icon accent with active theme",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = followTheme, onCheckedChange = { followTheme = it })
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    "Background style",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                LauncherIconBgStyle.entries.forEach { style ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedBg = style }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedBg == style, onClick = { selectedBg = style })
                        Spacer(Modifier.width(6.dp))
                        Text(style.label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    "Icon color",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                val presets = LauncherIconColorPreset.entries.chunked(2)
                presets.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { preset ->
                            val isSelected = !followTheme && selectedColorId == preset.id
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable {
                                        followTheme = false
                                        selectedColorId = preset.id
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.hex))
                                    )
                                    Text(
                                        preset.label,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenFullStudio()
                    },
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text("Open full App Icon Studio (12+ designs)", fontSize = 12.5.sp)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { onConfirm(selectedBg.name, selectedColorId, followTheme) },
                        modifier = Modifier.testTag("launcher_icon_ok_btn")
                    ) {
                        Text("OK", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun ActionMenuLayoutDialog(
    initialOrderCsv: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val order = remember {
        mutableStateListOf<String>().apply {
            addAll(SettingsPreferencesRepository.parseActionMenuOrder(initialOrderCsv))
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("action_menu_layout_dialog")
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Action menu layout", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Reorder the 12 options shown in the 2-column long-press menu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    itemsIndexed(order, key = { _, id -> id }) { idx, id ->
                        Row(
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${idx + 1}. ${ACTION_MENU_LABELS[id] ?: id}",
                                modifier = Modifier.weight(1f),
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                enabled = idx > 0,
                                onClick = {
                                    val tmp = order[idx - 1]
                                    order[idx - 1] = order[idx]
                                    order[idx] = tmp
                                }
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                enabled = idx < order.lastIndex,
                                onClick = {
                                    val tmp = order[idx + 1]
                                    order[idx + 1] = order[idx]
                                    order[idx] = tmp
                                }
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Move down")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        order.clear()
                        order.addAll(DEFAULT_ACTION_MENU_ORDER)
                    }) { Text("RESET") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("CANCEL") }
                    TextButton(onClick = {
                        onSave(SettingsPreferencesRepository.serializeActionMenuOrder(order))
                    }) { Text("SAVE", fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartupPathsDialog(
    leftModeName: String,
    rightModeName: String,
    onDismiss: () -> Unit,
    onSave: (leftMode: String, rightMode: String) -> Unit
) {
    var leftMode by remember {
        mutableStateOf(runCatching { StartupPathMode.valueOf(leftModeName) }.getOrDefault(StartupPathMode.LAST_PATH))
    }
    var rightMode by remember {
        mutableStateOf(runCatching { StartupPathMode.valueOf(rightModeName) }.getOrDefault(StartupPathMode.LAST_PATH))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Startup paths window") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Startup path - left window", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StartupPathMode.entries.forEach { m ->
                        FilterChip(
                            selected = leftMode == m,
                            onClick = { leftMode = m },
                            label = { Text(m.label) }
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Startup path - right window", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StartupPathMode.entries.forEach { m ->
                        FilterChip(
                            selected = rightMode == m,
                            onClick = { rightMode = m },
                            label = { Text(m.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(leftMode.name, rightMode.name) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RegexSmaliMakerDialog(
    initialJson: String,
    onDismiss: () -> Unit,
    onSaveJson: (String) -> Unit
) {
    val snippets = remember {
        mutableStateListOf<RegexSmaliSnippet>().apply {
            addAll(SettingsPreferencesRepository.decodeRegexSnippets(initialJson))
        }
    }
    var name by remember { mutableStateOf("") }
    var pattern by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var sampleInput by remember { mutableStateOf("const-string v0, \"hello_world\"") }
    var testOutput by remember { mutableStateOf<String?>(null) }
    var regexError by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("regex_smali_maker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Regex Smali Maker", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Create and test custom regex replacement snippets for your Smali projects.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Snippet name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it; regexError = null },
                    label = { Text("Regex pattern") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = { Text("Replacement") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sampleInput,
                    onValueChange = { sampleInput = it },
                    label = { Text("Sample Smali line to test") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        runCatching {
                            val r = Regex(pattern)
                            testOutput = r.replace(sampleInput, replacement)
                            regexError = null
                        }.onFailure {
                            regexError = it.message ?: "Invalid regex"
                            testOutput = null
                        }
                    }) { Text("Test") }
                    Button(
                        enabled = name.isNotBlank() && pattern.isNotBlank(),
                        onClick = {
                            runCatching { Regex(pattern) }
                                .onSuccess {
                                    snippets.add(
                                        RegexSmaliSnippet(
                                            id = UUID.randomUUID().toString(),
                                            name = name.trim(),
                                            pattern = pattern,
                                            replacement = replacement
                                        )
                                    )
                                    name = ""; pattern = ""; replacement = ""
                                    regexError = null
                                }
                                .onFailure { regexError = it.message ?: "Invalid regex" }
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
                regexError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
                testOutput?.let {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "Output: $it",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.5.sp,
                            modifier = Modifier.fillMaxWidth().padding(8.dp)
                        )
                    }
                }

                if (snippets.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Saved Snippets (${snippets.size})", style = MaterialTheme.typography.labelLarge)
                    snippets.forEachIndexed { idx, snip ->
                        Row(
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(snip.name, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                                Text(
                                    "${snip.pattern} -> ${snip.replacement}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { snippets.removeAt(idx) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete snippet", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("CANCEL") }
                    TextButton(onClick = { onSaveJson(SettingsPreferencesRepository.encodeRegexSnippets(snippets)) }) {
                        Text("SAVE", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun CurrentActivityViewDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activityName = context.javaClass.name
    val activities = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_ACTIVITIES
            )
            info.activities?.map { "${it.name}${if (it.exported) " [exported]" else ""}" } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Current Activity View") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Active Host Activity", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Text("Package: ${context.packageName}", fontFamily = JetBrainsMonoFamily, fontSize = 11.5.sp)
                        Text("Class: $activityName", fontFamily = JetBrainsMonoFamily, fontSize = 11.5.sp)
                    }
                }
                Text(
                    "Note: Android restricts non-system apps from reading another foreground app's private Activity stack directly. Below are N Manager's registered activities.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Registered Activities (${activities.size})", style = MaterialTheme.typography.labelLarge)
                activities.forEach { act ->
                    Text(act, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressbarAnimationDialog(
    currentStyleName: String,
    currentSpeed: Float = 1.0f,
    currentIntensity: Float = 0.85f,
    currentColorHex: Long = 0xFF7C3AED,
    onDismiss: () -> Unit,
    onSelect: (styleName: String, speed: Float, intensity: Float, colorHex: Long) -> Unit
) {
    var selected by remember {
        mutableStateOf(
            runCatching { ProgressbarAnimationStyle.valueOf(currentStyleName) }
                .getOrDefault(ProgressbarAnimationStyle.PULSE)
        )
    }
    var speed by remember { mutableStateOf(currentSpeed.coerceIn(0.3f, 3.0f)) }
    var intensity by remember { mutableStateOf(currentIntensity.coerceIn(0.1f, 1.0f)) }
    var colorHex by remember { mutableStateOf(currentColorHex) }

    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "anim_bar_preview")
    val durationMs = (1400f / speed).toInt().coerceIn(320, 4000)
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMs, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "anim_bar_phase"
    )
    val previewColor = Color(colorHex)
    val presets = listOf(0xFF7C3AED, 0xFF00E5FF, 0xFF10B981, 0xFFF43F5E, 0xFFF59E0B, 0xFF3B82F6, 0xFFD946EF)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Animation Bar (${ProgressbarAnimationStyle.entries.size} Effects)") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.foundation.Canvas(
                        modifier = Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 16.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        val cy = h / 2f
                        when (selected) {
                            ProgressbarAnimationStyle.RAINBOW_SWEEP,
                            ProgressbarAnimationStyle.SPECTRUM,
                            ProgressbarAnimationStyle.AURORA -> {
                                val colors = listOf(
                                    Color(0xFF7C3AED), Color(0xFF06B6D4),
                                    Color(0xFF10B981), Color(0xFFF59E0B),
                                    Color(0xFFF43F5E), Color(0xFF7C3AED)
                                )
                                drawRoundRect(
                                    brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                        colors = colors,
                                        startX = -w * phase,
                                        endX = w * (2f - phase)
                                    ),
                                    size = androidx.compose.ui.geometry.Size(w, h * 0.55f),
                                    topLeft = androidx.compose.ui.geometry.Offset(0f, h * 0.225f),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(h, h),
                                    alpha = intensity
                                )
                            }
                            ProgressbarAnimationStyle.RIPPLE,
                            ProgressbarAnimationStyle.ENERGY_PULSE,
                            ProgressbarAnimationStyle.PULSE,
                            ProgressbarAnimationStyle.BREATHING_GLOW -> {
                                val pulse = 0.25f + 0.75f * kotlin.math.abs(kotlin.math.sin(phase * Math.PI.toFloat()))
                                drawCircle(
                                    color = previewColor.copy(alpha = (intensity * (1f - pulse * 0.5f)).coerceIn(0.1f, 1f)),
                                    radius = (h * 0.8f) * pulse,
                                    center = androidx.compose.ui.geometry.Offset(w / 2f, cy)
                                )
                                drawRoundRect(
                                    color = previewColor.copy(alpha = intensity * 0.65f),
                                    topLeft = androidx.compose.ui.geometry.Offset(w * (0.5f - pulse * 0.48f), cy - 3.dp.toPx()),
                                    size = androidx.compose.ui.geometry.Size(w * pulse * 0.96f, 6.dp.toPx()),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                                )
                            }
                            ProgressbarAnimationStyle.WAVE,
                            ProgressbarAnimationStyle.LIQUID_GLOW,
                            ProgressbarAnimationStyle.PLASMA -> {
                                val count = 14
                                for (i in 0 until count) {
                                    val t = (i.toFloat() / count)
                                    val amp = kotlin.math.sin(((t + phase) * 2f * Math.PI).toFloat())
                                    val barH = (h * 0.25f + h * 0.65f * ((amp + 1f) / 2f)) * intensity
                                    drawRoundRect(
                                        color = previewColor.copy(alpha = (0.4f + 0.6f * ((amp + 1f) / 2f)).coerceIn(0.2f, 1f)),
                                        topLeft = androidx.compose.ui.geometry.Offset(t * w, cy - barH / 2f),
                                        size = androidx.compose.ui.geometry.Size((w / count) * 0.72f, barH),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
                                    )
                                }
                            }
                            else -> {
                                val x = ((phase * 1.4f) - 0.2f) * w
                                drawRoundRect(
                                    color = previewColor.copy(alpha = 0.22f),
                                    topLeft = androidx.compose.ui.geometry.Offset(0f, cy - 3.dp.toPx()),
                                    size = androidx.compose.ui.geometry.Size(w, 6.dp.toPx()),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                                )
                                drawRoundRect(
                                    brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                        colors = listOf(Color.Transparent, previewColor.copy(alpha = intensity), Color.Transparent),
                                        startX = x - w * 0.25f,
                                        endX = x + w * 0.25f
                                    ),
                                    topLeft = androidx.compose.ui.geometry.Offset(0f, cy - 4.dp.toPx()),
                                    size = androidx.compose.ui.geometry.Size(w, 8.dp.toPx()),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                                )
                            }
                        }
                    }
                }

                Text("Speed: ${"%.1f".format(speed)}x", style = MaterialTheme.typography.labelSmall)
                androidx.compose.material3.Slider(
                    value = speed,
                    onValueChange = { speed = it },
                    valueRange = 0.3f..3.0f
                )
                Text("Glow Intensity: ${(intensity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                androidx.compose.material3.Slider(
                    value = intensity,
                    onValueChange = { intensity = it },
                    valueRange = 0.1f..1.0f
                )
                Text("Accent Color", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .clickable { colorHex = hex }
                                .then(
                                    if (colorHex == hex) Modifier.background(Color.White.copy(alpha = 0.22f))
                                    else Modifier
                                )
                        )
                    }
                }
                HorizontalDivider()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProgressbarAnimationStyle.entries.forEach { style ->
                        FilterChip(
                            selected = selected == style,
                            onClick = { selected = style },
                            label = { Text(style.label, fontSize = 12.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelect(selected.name, speed, intensity, colorHex) }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SimplePolicyInfoDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
