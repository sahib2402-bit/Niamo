package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.performance.FpsSample
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.FpsPositionPreset
import com.niamo.nmanager.ui.components.FpsRgbMode
import com.niamo.nmanager.ui.components.MinecraftPixelFont
import com.niamo.nmanager.ui.components.SilkscreenPixelFont
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val FPS_PRESET_COLORS = listOf(
    0xFF7C3AEDL, // Violet
    0xFF00E5FFL, // Cyan
    0xFF22C55EL, // Minecraft Green
    0xFFFACC15L, // Gold
    0xFFF43F5EL, // Redstone
    0xFF38BDF8L, // Diamond
    0xFFFFFFFFL  // White
)

private val MONITORED_SCREENS = listOf(
    "Files", "Tools", "Settings", "Workspace", "DexSmali", "ApkInspector", "NBuilder", "OfflineOcr"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShowFpsSettingsScreen(
    viewModel: NManagerViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snap by PerformanceMonitor.snapshot.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val semantic = LocalNManagerColors.current

    val selectedScreens = remember(settings.fpsSelectedScreensCsv) {
        settings.fpsSelectedScreensCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Show FPS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Minecraft-inspired RGB UI FPS counter • Real Choreographer data",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("show_fps_back_btn")) {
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
            // Master Toggle + Preview
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Floating FPS Overlay", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Display N Manager's live rendered FPS (${snap.displayRefreshRateHz.roundToInt()}Hz panel cap)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.showFpsEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        viewModel.settingsRepo.update { it.copy(showFpsEnabled = enabled) }
                                    }
                                },
                                modifier = Modifier.testTag("show_fps_master_switch")
                            )
                        }

                        // Pixel Preview Badge
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF141024))
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val accent = Color(settings.fpsStaticColorHex)
                            Column(
                                modifier = Modifier
                                    .background(Color(0xFF0E0B1A).copy(alpha = settings.fpsBgAlpha), RoundedCornerShape(if (settings.fpsPixelFrame) 3.dp else 10.dp))
                                    .border(if (settings.fpsPixelFrame) 2.dp else 1.25.dp, accent, RoundedCornerShape(if (settings.fpsPixelFrame) 3.dp else 10.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "FPS: ${snap.currentFps}",
                                    fontFamily = MinecraftPixelFont,
                                    fontSize = settings.fpsTextSizeSp.sp,
                                    color = accent
                                )
                                Text(
                                    "AVG:${snap.averageFps} MIN:${snap.minFps} MAX:${snap.maxFps}",
                                    fontFamily = SilkscreenPixelFont,
                                    fontSize = (settings.fpsTextSizeSp - 1).coerceIn(7, 13).sp,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (snap.isPaused) PerformanceMonitor.resume() else PerformanceMonitor.pause()
                                },
                                modifier = Modifier.weight(1f).testTag("show_fps_pause_btn")
                            ) {
                                Icon(if (snap.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (snap.isPaused) "Resume" else "Pause")
                            }
                            OutlinedButton(
                                onClick = { PerformanceMonitor.resetStatistics() },
                                modifier = Modifier.weight(1f).testTag("show_fps_reset_stats_btn")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset Stats")
                            }
                        }
                    }
                }
            }

            // Real-Time Metrics
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Live UI Rendering Metrics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FpsStatPill("FPS", "${snap.currentFps}")
                            FpsStatPill("AVG", "${snap.averageFps}")
                            FpsStatPill("MIN", "${snap.minFps}")
                            FpsStatPill("MAX", "${snap.maxFps}")
                            FpsStatPill("Frame", "${"%.1f".format(snap.frameTimeMs)} ms")
                            FpsStatPill("Drops", "${snap.totalFrameDrops}")
                            FpsStatPill("Rises", "${snap.totalFpsIncreases}")
                            FpsStatPill("Panel", "${snap.displayRefreshRateHz.roundToInt()} Hz")
                        }
                        LiveFpsGraph(
                            samples = snap.fpsHistory,
                            maxHz = snap.displayRefreshRateHz.coerceAtLeast(60f),
                            lineColor = MaterialTheme.colorScheme.primary,
                            dropColor = MaterialTheme.colorScheme.error,
                            gridColor = MaterialTheme.colorScheme.outlineVariant
                        )
                        Text(
                            "Measured directly from N Manager UI frames via Choreographer & FrameMetrics (never confused with display refresh rate or external games).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // RGB Lighting & Frame Style
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("RGB Lighting & Style", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FpsRgbMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.fpsRgbMode == mode.name,
                                    onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(fpsRgbMode = mode.name) } } },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        if (settings.fpsRgbMode == FpsRgbMode.STATIC.name || settings.fpsRgbMode == FpsRgbMode.CUSTOM.name || settings.fpsRgbMode == FpsRgbMode.PULSE.name) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Color:", style = MaterialTheme.typography.labelMedium)
                                FPS_PRESET_COLORS.forEach { hex ->
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex))
                                            .border(
                                                width = if (settings.fpsStaticColorHex == hex) 2.5.dp else 1.dp,
                                                color = if (settings.fpsStaticColorHex == hex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .clickable { scope.launch { viewModel.settingsRepo.update { it.copy(fpsStaticColorHex = hex) } } }
                                    )
                                }
                            }
                        }

                        Text("Glow Intensity: ${(settings.fpsGlowIntensity * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = settings.fpsGlowIntensity,
                            onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(fpsGlowIntensity = v) } } }
                        )

                        Text("Text Size: ${settings.fpsTextSizeSp} sp", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = settings.fpsTextSizeSp.toFloat(),
                            valueRange = 7f..16f,
                            steps = 8,
                            onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(fpsTextSizeSp = v.roundToInt()) } } }
                        )

                        Text("Background Opacity: ${(settings.fpsBgAlpha * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = settings.fpsBgAlpha,
                            valueRange = 0.25f..0.95f,
                            onValueChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(fpsBgAlpha = v) } } }
                        )

                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Pixel-Style Frame (vs Rounded)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Switch(
                                checked = settings.fpsPixelFrame,
                                onCheckedChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(fpsPixelFrame = v) } } }
                            )
                        }
                    }
                }
            }

            // Position & Monitoring Options
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Position & Monitoring Options", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FpsPositionPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = settings.fpsPositionPreset == preset.name,
                                    onClick = { scope.launch { viewModel.settingsRepo.update { it.copy(fpsPositionPreset = preset.name) } } },
                                    label = { Text(preset.label) }
                                )
                            }
                        }
                        Text("You can also drag the floating counter freely anywhere inside N Manager.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Hide overlay while building APKs", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Switch(
                                checked = settings.fpsHideDuringBuild,
                                onCheckedChange = { v -> scope.launch { viewModel.settingsRepo.update { it.copy(fpsHideDuringBuild = v) } } }
                            )
                        }
                        HorizontalDivider()
                        Text(
                            "Show on selected screens (empty = all N Manager screens):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            MONITORED_SCREENS.forEach { screen ->
                                val active = screen in selectedScreens
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        val next = if (active) selectedScreens - screen else selectedScreens + screen
                                        scope.launch {
                                            viewModel.settingsRepo.update { it.copy(fpsSelectedScreensCsv = next.joinToString(",")) }
                                        }
                                    },
                                    label = { Text(screen) }
                                )
                            }
                        }
                    }
                }
            }

            // Session FPS History
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("FPS Session History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Duration: ${snap.sessionDurationSec}s • Avg ${snap.averageFps} • Low ${snap.minFps} • High ${snap.maxFps} • Drops ${snap.totalFrameDrops}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { PerformanceMonitor.resetHistory() }) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                        if (snap.screenHistory.isEmpty()) {
                            Text("Navigate around N Manager to record real per-screen FPS metrics.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            snap.screenHistory.forEach { rec ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(rec.screenName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(
                                        "AVG ${"%.0f".format(rec.avgFps)} · ${rec.minFps}–${rec.maxFps} · ${rec.frameDrops} drops",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (rec.frameDrops > 3) semantic.warning else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun FpsStatPill(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun LiveFpsGraph(
    samples: List<FpsSample>,
    maxHz: Float,
    lineColor: Color,
    dropColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(8.dp)
    ) {
        if (samples.size < 2) {
            Text(
                "Collecting real frame samples…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center)
            )
            return
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Horizontal grid lines (25%, 50%, 75%)
            listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                drawLine(
                    color = gridColor.copy(alpha = 0.45f),
                    start = Offset(0f, h * frac),
                    end = Offset(w, h * frac),
                    strokeWidth = 1f
                )
            }
            val stepX = w / (samples.size - 1).coerceAtLeast(1)
            val path = Path()
            samples.forEachIndexed { i, sample ->
                val x = i * stepX
                val y = h - ((sample.fps.toFloat() / maxHz).coerceIn(0f, 1f) * h)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path = path, color = lineColor, style = Stroke(width = 3f, cap = StrokeCap.Round))

            samples.forEachIndexed { i, sample ->
                if (sample.isDrop) {
                    val x = i * stepX
                    val y = h - ((sample.fps.toFloat() / maxHz).coerceIn(0f, 1f) * h)
                    drawCircle(color = dropColor, radius = 4.5f, center = Offset(x, y))
                }
            }
        }
    }
}
