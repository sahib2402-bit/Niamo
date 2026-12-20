package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Real-time Performance Diagnostics screen displaying genuine device & process telemetry:
 * FPS & frame timing, RAM usage, CPU usage, startup time, navigation timing, background tasks,
 * and memory warnings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceDiagnosticsScreen(
    onBack: () -> Unit,
    onOpenShowFps: () -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val snap by PerformanceMonitor.snapshot.collectAsStateWithLifecycle()
    val semantic = LocalNManagerColors.current

    LaunchedEffect(Unit) {
        while (true) {
            PerformanceMonitor.refreshDeviceTelemetry(context)
            delay(1500L)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Performance Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Live device & UI measurements • ${snap.tier.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("perf_diag_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { PerformanceMonitor.refreshDeviceTelemetry(context) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh telemetry")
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
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Frame Rendering & Refresh Rate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = onOpenShowFps) { Text("Show FPS") }
                        }
                        DiagMetricRow("Current UI FPS", "${snap.currentFps} FPS (cap ${snap.displayRefreshRateHz.roundToInt()} Hz)")
                        DiagMetricRow("Average / Min / Max", "${snap.averageFps} / ${snap.minFps} / ${snap.maxFps} FPS")
                        DiagMetricRow("Frame Render Time", "${"%.2f".format(snap.frameTimeMs)} ms")
                        DiagMetricRow("Frame Drops / Increases", "${snap.totalFrameDrops} drops • ${snap.totalFpsIncreases} rises")
                        LiveFpsGraph(
                            samples = snap.fpsHistory,
                            maxHz = snap.displayRefreshRateHz.coerceAtLeast(60f),
                            lineColor = MaterialTheme.colorScheme.primary,
                            dropColor = MaterialTheme.colorScheme.error,
                            gridColor = MaterialTheme.colorScheme.outlineVariant
                        )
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Memory & CPU Telemetry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        val heapFrac = if (snap.javaHeapMaxMb > 0) (snap.javaHeapUsedMb.toFloat() / snap.javaHeapMaxMb).coerceIn(0f, 1f) else 0f
                        DiagMetricRow("Java Heap Usage", "${snap.javaHeapUsedMb} MB / ${snap.javaHeapMaxMb} MB")
                        LinearProgressIndicator(progress = { heapFrac }, modifier = Modifier.fillMaxWidth())
                        DiagMetricRow("Native Heap Allocated", "${snap.nativeHeapMb} MB")
                        DiagMetricRow("System RAM Available", "${snap.systemRamAvailMb} MB / ${snap.systemRamTotalMb} MB")
                        DiagMetricRow("Process CPU Usage", "${"%.1f".format(snap.cpuUsagePercent)}%")
                        val ramFrac = if (snap.systemRamTotalMb > 0) ((snap.systemRamTotalMb - snap.systemRamAvailMb).toFloat() / snap.systemRamTotalMb).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { ramFrac }, modifier = Modifier.fillMaxWidth())
                        if (snap.isLowMemory || snap.memoryWarningCount > 0) {
                            HorizontalDivider()
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                                Text(
                                    "Low memory state: ${if (snap.isLowMemory) "ACTIVE" else "Normal"} • Trim warnings: ${snap.memoryWarningCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (snap.isLowMemory) MaterialTheme.colorScheme.error else semantic.warning
                                )
                            }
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
                        Text("Startup, Navigation & Tasks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        DiagMetricRow("Cold Startup Time", if (snap.startupTimeMs > 0) "${snap.startupTimeMs} ms" else "Measuring…")
                        DiagMetricRow("Active Screen", snap.activeScreen)
                        DiagMetricRow("Last Navigation Time", if (snap.lastNavigationMs > 0) "${snap.lastNavigationMs} ms" else "—")
                        DiagMetricRow("Active Background Tasks", "${snap.activeBackgroundTasks}")
                        DiagMetricRow("Adaptive Worker Tier", "${snap.tier.label} (max ${snap.tier.maxParallelWorkers} workers)")
                    }
                }
            }

            if (snap.screenHistory.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Per-Screen Performance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            snap.screenHistory.forEach { rec ->
                                DiagMetricRow(
                                    rec.screenName,
                                    "${"%.0f".format(rec.avgFps)} avg • ${rec.frameDrops} drops • nav ${rec.lastNavMs}ms"
                                )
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
private fun DiagMetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.SemiBold)
    }
}
