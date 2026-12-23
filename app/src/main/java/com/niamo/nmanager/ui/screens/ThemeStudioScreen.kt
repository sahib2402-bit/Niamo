package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.settings.NManagerThemeDefinition
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.VipBadgeChip
import com.niamo.nmanager.vip.VipFeature
import com.niamo.nmanager.vip.VipManager
import kotlinx.coroutines.launch

@Composable
fun ThemeStudioScreen(viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vipStatus by VipManager.status.collectAsStateWithLifecycle()

    val combinedThemes = remember(settings.customThemes) {
        settings.customThemes.map { it.toThemeDefinition() } + ThemeCatalog.allThemes
    }
    val categories = remember(settings.customThemes) {
        buildList {
            add("All")
            if (settings.customThemes.isNotEmpty()) add("Custom")
            addAll(ThemeCatalog.allThemes.map { it.category }.distinct())
        }
    }
    var selectedCategory by remember { mutableStateOf("All") }
    var previewThemeId by remember(settings.selectedThemeId) { mutableStateOf(settings.selectedThemeId) }

    val filteredThemes = remember(combinedThemes, selectedCategory) {
        if (selectedCategory == "All") combinedThemes
        else combinedThemes.filter { it.category == selectedCategory }
    }
    val previewTheme = remember(combinedThemes, previewThemeId) {
        combinedThemes.firstOrNull { it.id == previewThemeId } ?: ThemeCatalog.allThemes.first()
    }

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("theme_studio_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Theme Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${ThemeCatalog.allThemes.size} built-in themes + ${settings.customThemes.size} custom", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(
                    onClick = {
                        viewModel.openViewer(ActiveViewer.CustomColorStudio)
                    },
                    modifier = Modifier.testTag("theme_studio_open_color_btn")
                ) {
                    Icon(Icons.Default.Palette, contentDescription = "Custom Color Studio")
                }
                IconButton(
                    onClick = {
                        previewThemeId = ThemeCatalog.DEFAULT_THEME_ID
                        scope.launch {
                            viewModel.settingsRepo.update {
                                it.copy(selectedThemeId = ThemeCatalog.DEFAULT_THEME_ID, customAccentHex = null)
                            }
                            viewModel.showToast("Theme reset to Dark Carbon")
                        }
                    },
                    modifier = Modifier.testTag("theme_studio_reset_btn")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Reset Theme")
                }
            }
        }

        // Category chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat) }
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Live Theme Preview Header
            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(previewTheme.surface)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.border(1.5.dp, Color(previewTheme.primary).copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Mini app mockup
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(previewTheme.toolbar))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(previewTheme.primary)))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${previewTheme.name} Preview",
                                color = Color(previewTheme.textPrimary),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                previewTheme.category,
                                color = Color(previewTheme.primary),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(previewTheme.background))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.fillMaxWidth(0.75f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(previewTheme.textPrimary).copy(alpha = 0.85f)))
                                Box(Modifier.fillMaxWidth(0.55f).height(6.dp).clip(RoundedCornerShape(4.dp)).background(Color(previewTheme.textSecondary).copy(alpha = 0.65f)))
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(previewTheme.dialog))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Dialog", color = Color(previewTheme.textPrimary), style = MaterialTheme.typography.labelSmall)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(previewTheme.primary))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Accent", color = Color(previewTheme.background), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    previewThemeId = ThemeCatalog.DEFAULT_THEME_ID
                                    scope.launch {
                                        viewModel.settingsRepo.update {
                                            it.copy(selectedThemeId = ThemeCatalog.DEFAULT_THEME_ID, customAccentHex = null)
                                        }
                                        viewModel.showToast("Reset to default Dark Carbon theme")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Reset") }
                            Button(
                                onClick = {
                                    if (VipManager.isThemeLocked(previewTheme.id)) {
                                        viewModel.openVipGate(VipFeature.PREMIUM_THEMES)
                                        return@Button
                                    }
                                    scope.launch {
                                        viewModel.settingsRepo.update {
                                            it.copy(selectedThemeId = previewTheme.id, customAccentHex = null)
                                        }
                                        viewModel.showToast("Applied theme: ${previewTheme.name}")
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("theme_studio_apply_btn")
                            ) {
                                Text(
                                    when {
                                        VipManager.isThemeLocked(previewTheme.id) -> "Unlock VIP"
                                        previewTheme.id == settings.selectedThemeId -> "Active"
                                        else -> "Apply Theme"
                                    }
                                )
                            }
                        }
                    }
                }
            }

            items(filteredThemes, key = { it.id }) { theme: NManagerThemeDefinition ->
                val isSelected = previewThemeId == theme.id
                val isActive = settings.selectedThemeId == theme.id
                val isLocked = remember(theme.id, vipStatus) { VipManager.isThemeLocked(theme.id) }
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(theme.surface)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) Color(theme.primary) else Color(theme.outline),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            if (isLocked) {
                                viewModel.openVipGate(VipFeature.PREMIUM_THEMES)
                                return@clickable
                            }
                            previewThemeId = theme.id
                            scope.launch {
                                viewModel.settingsRepo.update {
                                    it.copy(selectedThemeId = theme.id, customAccentHex = null)
                                }
                            }
                        }
                        .testTag("theme_card_${theme.id}")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Mini swatch bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(theme.background))
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(Color(theme.primary)))
                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(theme.secondary)))
                            Spacer(Modifier.weight(1f))
                            Box(Modifier.width(24.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(Color(theme.toolbar)))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    theme.name,
                                    color = Color(theme.textPrimary),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${theme.category} • ${if (theme.isDark) "Dark" else "Light"}",
                                    color = Color(theme.textSecondary),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                            if (isLocked) {
                                VipBadgeChip()
                            } else if (isActive) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Active theme",
                                    tint = Color(theme.primary),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
