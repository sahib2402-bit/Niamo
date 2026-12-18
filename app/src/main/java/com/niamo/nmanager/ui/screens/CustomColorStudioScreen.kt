package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.settings.CustomColorTheme
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.settings.colorToHexLong
import com.niamo.nmanager.settings.colorToHexString
import com.niamo.nmanager.settings.colorToHsl
import com.niamo.nmanager.settings.hslToColor
import com.niamo.nmanager.settings.parseHexColor
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import java.util.UUID

private enum class ColorSlot(val label: String) {
    ACCENT("Accent"),
    BACKGROUND("Background"),
    TEXT("Text"),
    TOOLBAR("Toolbar"),
    DIALOG("Dialog")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomColorStudioScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val baseTheme = remember(settings.selectedThemeId, settings.customThemes) {
        ThemeCatalog.resolveTheme(settings.selectedThemeId, settings.themeMode, settings.customThemes)
    }

    var activeSlot by remember { mutableStateOf(ColorSlot.ACCENT) }
    var bgHex by remember(baseTheme.id) { mutableStateOf(baseTheme.background) }
    var accentHex by remember(baseTheme.id) { mutableStateOf(settings.customAccentHex ?: baseTheme.primary) }
    var textHex by remember(baseTheme.id) { mutableStateOf(baseTheme.textPrimary) }
    var toolbarHex by remember(baseTheme.id) { mutableStateOf(baseTheme.toolbar) }
    var dialogHex by remember(baseTheme.id) { mutableStateOf(baseTheme.dialog) }
    var themeIsDark by remember(baseTheme.id) { mutableStateOf(baseTheme.isDark) }
    var customThemeName by remember { mutableStateOf("My Custom Theme") }

    val currentHex = when (activeSlot) {
        ColorSlot.ACCENT -> accentHex
        ColorSlot.BACKGROUND -> bgHex
        ColorSlot.TEXT -> textHex
        ColorSlot.TOOLBAR -> toolbarHex
        ColorSlot.DIALOG -> dialogHex
    }
    val currentColor = Color(currentHex)
    val hexString = colorToHexString(currentColor)
    var hexInputText by remember(activeSlot, hexString) { mutableStateOf(hexString) }

    fun setActiveSlotColor(c: Color) {
        val h = colorToHexLong(c)
        when (activeSlot) {
            ColorSlot.ACCENT -> accentHex = h
            ColorSlot.BACKGROUND -> bgHex = h
            ColorSlot.TEXT -> textHex = h
            ColorSlot.TOOLBAR -> toolbarHex = h
            ColorSlot.DIALOG -> dialogHex = h
        }
        scope.launch {
            viewModel.settingsRepo.update { s ->
                val updatedRecent = (listOf(h) + s.recentColors.filter { it != h }).take(14)
                s.copy(recentColors = updatedRecent)
            }
        }
    }

    val (hue, sat, lig) = colorToHsl(currentColor)
    val rInt = (currentColor.red * 255f).toInt().coerceIn(0, 255)
    val gInt = (currentColor.green * 255f).toInt().coerceIn(0, 255)
    val bInt = (currentColor.blue * 255f).toInt().coerceIn(0, 255)
    val isFav = currentHex in settings.favoriteColors

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("color_studio_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Custom Color Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("HEX • RGB • HSL • Save custom themes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Slot selector
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ColorSlot.entries.forEach { slot ->
                        val slotHex = when (slot) {
                            ColorSlot.ACCENT -> accentHex
                            ColorSlot.BACKGROUND -> bgHex
                            ColorSlot.TEXT -> textHex
                            ColorSlot.TOOLBAR -> toolbarHex
                            ColorSlot.DIALOG -> dialogHex
                        }
                        FilterChip(
                            selected = activeSlot == slot,
                            onClick = { activeSlot = slot },
                            label = { Text(slot.label) },
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(slotHex))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            }
                        )
                    }
                }
            }

            // Live Color Preview + HEX/RGB/HSL readout
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(currentColor)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                                    .testTag("color_live_preview")
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(hexString, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                Text("RGB($rInt, $gInt, $bInt)", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                                Text(
                                    "HSL(${hue.toInt()}°, ${(sat * 100).toInt()}%, ${(lig * 100).toInt()}%)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = JetBrainsMonoFamily
                                )
                            }
                            Column {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("HEX", hexString))
                                        viewModel.showToast("Copied $hexString")
                                    },
                                    modifier = Modifier.testTag("copy_hex_btn")
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy HEX code")
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            viewModel.settingsRepo.update { s ->
                                                val favs = if (currentHex in s.favoriteColors) {
                                                    s.favoriteColors - currentHex
                                                } else {
                                                    (listOf(currentHex) + s.favoriteColors).take(24)
                                                }
                                                s.copy(favoriteColors = favs)
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Favorite color",
                                        tint = if (isFav) Color(0xFFF5C451) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = hexInputText,
                            onValueChange = { raw ->
                                hexInputText = raw.take(9)
                                parseHexColor(raw)?.let { setActiveSlotColor(it) }
                            },
                            label = { Text("HEX Code (e.g. #FFF000)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("hex_color_input")
                        )

                        // Hue rainbow bar preview
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                                    )
                                )
                        )
                        Text("Hue: ${hue.toInt()}°", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = hue,
                            onValueChange = { setActiveSlotColor(hslToColor(it, sat.coerceAtLeast(0.05f), lig)) },
                            valueRange = 0f..360f
                        )
                        Text("Saturation: ${(sat * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = sat,
                            onValueChange = { setActiveSlotColor(hslToColor(hue, it, lig)) },
                            valueRange = 0f..1f
                        )
                        Text("Lightness: ${(lig * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = lig,
                            onValueChange = { setActiveSlotColor(hslToColor(hue, sat, it)) },
                            valueRange = 0f..1f
                        )

                        HorizontalDivider()
                        Text("RGB Channels", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Slider(
                            value = rInt.toFloat(),
                            onValueChange = { setActiveSlotColor(Color(it.toInt(), gInt, bInt)) },
                            valueRange = 0f..255f
                        )
                        Slider(
                            value = gInt.toFloat(),
                            onValueChange = { setActiveSlotColor(Color(rInt, it.toInt(), bInt)) },
                            valueRange = 0f..255f
                        )
                        Slider(
                            value = bInt.toFloat(),
                            onValueChange = { setActiveSlotColor(Color(rInt, gInt, it.toInt())) },
                            valueRange = 0f..255f
                        )
                    }
                }
            }

            // Recent & Favorite Colors
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Favorite Colors", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            settings.favoriteColors.forEach { hex ->
                                ColorSwatchDot(hex = hex, selected = currentHex == hex) {
                                    setActiveSlotColor(Color(hex))
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Recent Colors", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            settings.recentColors.forEach { hex ->
                                ColorSwatchDot(hex = hex, selected = currentHex == hex) {
                                    setActiveSlotColor(Color(hex))
                                }
                            }
                        }
                    }
                }
            }

            // Live Custom Theme Preview & Save
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(dialogHex))) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(toolbarHex))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(accentHex)))
                            Spacer(Modifier.width(8.dp))
                            Text("Toolbar & Dialog Preview", color = Color(textHex), fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(bgHex))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Sample file row text", color = Color(textHex), modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(accentHex))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Button", color = Color(bgHex), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Save & Apply Custom Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = customThemeName,
                            onValueChange = { customThemeName = it },
                            label = { Text("Theme name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("custom_theme_name_input")
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Dark theme contrast", modifier = Modifier.weight(1f))
                            Switch(checked = themeIsDark, onCheckedChange = { themeIsDark = it })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        viewModel.settingsRepo.update { it.copy(customAccentHex = accentHex) }
                                        viewModel.showToast("Applied custom accent ${colorToHexString(Color(accentHex))}")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Accent Only") }
                            Button(
                                onClick = {
                                    val newTheme = CustomColorTheme(
                                        id = UUID.randomUUID().toString().take(8),
                                        name = customThemeName.ifBlank { "Custom Theme" },
                                        isDark = themeIsDark,
                                        backgroundHex = bgHex,
                                        accentHex = accentHex,
                                        textHex = textHex,
                                        toolbarHex = toolbarHex,
                                        dialogHex = dialogHex
                                    )
                                    scope.launch {
                                        viewModel.settingsRepo.update { s ->
                                            s.copy(
                                                customThemes = listOf(newTheme) + s.customThemes,
                                                selectedThemeId = "custom:${newTheme.id}",
                                                customAccentHex = null
                                            )
                                        }
                                        viewModel.showToast("Saved & applied '${newTheme.name}'")
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("save_custom_theme_btn")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save Theme")
                            }
                        }
                    }
                }
            }

            if (settings.customThemes.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Saved Custom Themes (${settings.customThemes.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            settings.customThemes.forEach { t ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            scope.launch {
                                                viewModel.settingsRepo.update {
                                                    it.copy(selectedThemeId = "custom:${t.id}", customAccentHex = null)
                                                }
                                                viewModel.showToast("Applied '${t.name}'")
                                            }
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(18.dp).clip(CircleShape).background(Color(t.accentHex)))
                                    Spacer(Modifier.width(10.dp))
                                    Text(t.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                viewModel.settingsRepo.update { s ->
                                                    val remaining = s.customThemes.filterNot { it.id == t.id }
                                                    val nextId = if (s.selectedThemeId == "custom:${t.id}") ThemeCatalog.DEFAULT_THEME_ID else s.selectedThemeId
                                                    s.copy(customThemes = remaining, selectedThemeId = nextId)
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete ${t.name}", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ColorSwatchDot(hex: Long, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(hex))
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = CircleShape
                )
        )
    }
}
