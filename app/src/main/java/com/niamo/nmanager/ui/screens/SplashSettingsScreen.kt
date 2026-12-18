package com.niamo.nmanager.ui.screens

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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.settings.SplashAnimationStyle
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.NManagerLogoImage
import com.niamo.nmanager.ui.components.SplashScreenOverlay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplashSettingsScreen(viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var showPreview by remember { mutableStateOf(false) }

    val logo = LauncherIconCatalog.findByIdOrNull(settings.selectedLogoId)
    val previewBg = if (settings.splashUseLogoBackground && logo != null) {
        Color(logo.splashBgHex)
    } else {
        Color(settings.splashBackgroundHex)
    }
    val presetBgs = listOf(0xFF000000L, 0xFF081020L, 0xFF181818L, 0xFF0D2028L, 0xFF1A0E2EL, 0xFF0E0C08L, 0xFFF8FAFC)

    BackHandler {
        if (showPreview) showPreview = false else viewModel.closeViewer()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("splash_settings_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Splash Screen Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Always synced with active App Icon", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Live Mini Preview Card
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = previewBg)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 26.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NManagerLogoImage(
                                logoId = settings.selectedLogoId,
                                contentDescription = "Splash Logo Preview",
                                modifier = Modifier
                                    .size((settings.splashLogoSizeDp * 0.72f).dp)
                                    .clip(RoundedCornerShape(18.dp))
                            )
                            Text(
                                "N MANAGER",
                                color = if (previewBg == Color(0xFFF8FAFC)) Color.Black else Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Synced: ${logo?.title ?: "Default"} • ${settings.splashAnimation.label} • ${settings.splashDurationMs}ms",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { viewModel.openViewer(ActiveViewer.AppIconStudio) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Change Logo") }
                        Button(
                            onClick = { showPreview = true },
                            modifier = Modifier.weight(1f).testTag("preview_splash_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Preview Splash")
                        }
                    }
                }

                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("Show Splash Screen on Startup", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = settings.splashEnabled,
                                    onCheckedChange = { checked ->
                                        scope.launch { viewModel.settingsRepo.update { it.copy(splashEnabled = checked) } }
                                    },
                                    modifier = Modifier.testTag("splash_enabled_switch")
                                )
                            }

                            Text("Splash Animation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                SplashAnimationStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = settings.splashAnimation == style,
                                        onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(splashAnimation = style) } } },
                                        label = { Text(style.label) }
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("Match Active Logo Background", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = settings.splashUseLogoBackground,
                                    onCheckedChange = { checked ->
                                        scope.launch { viewModel.settingsRepo.update { it.copy(splashUseLogoBackground = checked) } }
                                    }
                                )
                            }

                            if (!settings.splashUseLogoBackground) {
                                Text("Custom Splash Background", style = MaterialTheme.typography.labelMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    presetBgs.forEach { hex ->
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clickable {
                                                    scope.launch { viewModel.settingsRepo.update { it.copy(splashBackgroundHex = hex) } }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(hex))
                                                    .border(
                                                        width = if (settings.splashBackgroundHex == hex) 3.dp else 1.dp,
                                                        color = if (settings.splashBackgroundHex == hex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                        shape = CircleShape
                                                    )
                                            )
                                        }
                                    }
                                }
                            }

                            Text("Logo Size: ${settings.splashLogoSizeDp} dp", style = MaterialTheme.typography.titleSmall)
                            Slider(
                                value = settings.splashLogoSizeDp.toFloat(),
                                onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(splashLogoSizeDp = v.toInt()) } } },
                                valueRange = 64f..220f
                            )

                            Text("Animation Duration: ${settings.splashDurationMs} ms", style = MaterialTheme.typography.titleSmall)
                            Slider(
                                value = settings.splashDurationMs.toFloat(),
                                onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(splashDurationMs = v.toInt()) } } },
                                valueRange = 400f..3500f
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }

        if (showPreview) {
            SplashScreenOverlay(
                settings = settings,
                previewOnly = true,
                onFinished = { showPreview = false }
            )
        }
    }
}
