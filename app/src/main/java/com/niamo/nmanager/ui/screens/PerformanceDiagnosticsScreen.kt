package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.niamo.nmanager.performance.BottleneckCategory
import com.niamo.nmanager.performance.PerformanceManager
import com.niamo.nmanager.performance.PerformanceMode
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.performance.RecompositionTracker
import com.niamo.nmanager.settings.LocalNStrings
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Adaptive Performance Center displaying genuine live device & process telemetry,
 * 3-mode global optimization selector (Normal / Smart / Extreme), module-wise lag
 * diagnostics, bottleneck classification, and before/after optimization reports.
 *
 * Unavailable hardware metrics are explicitly labeled "Unavailable" rather than 0.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceDiagnosticsScreen(
    onBack: () -> Unit,
    onOpenShowFps: () -> Unit,
    activeMode: PerformanceMode = PerformanceManager.activeMode.collectAsStateWithLifecycle().value,
    autoOptimizeEnabled: Boolean = PerformanceManager.autoOptimizeEnabled.collectAsStateWithLifecycle().value,
    onSelectMode: (PerformanceMode) -> Unit = { mode ->
        PerformanceManager.updateConfiguration(mode, autoOptimizeEnabled)
    },
    onToggleAutoOptimize: (Boolean) -> Unit = { enabled ->
        PerformanceManager.updateConfiguration(activeMode, enabled)
    }
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val s = LocalNStrings.current
    val snap by PerformanceMonitor.snapshot.collectAsStateWithLifecycle()
    val policy by PerformanceManager.policy.collectAsStateWithLifecycle()
    val history by PerformanceManager.optimizationHistory.collectAsStateWithLifecycle()
    val semantic = LocalNManagerColors.current

    LaunchedEffect(policy.throttleTelemetryMs) {
        val interval = policy.throttleTelemetryMs.coerceIn(1200L, 3000L)
        while (true) {
            PerformanceMonitor.refreshDeviceTelemetry(context)
            delay(interval)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            s.performanceCenter,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${activeMode.label} • ${snap.tier.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("perf_diag_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val report = PerformanceManager.formatReportText(snap)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("N Manager Performance Report", report))
                            Toast.makeText(context, "Performance report copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("perf_copy_report_btn")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy report")
                    }
                    IconButton(
                        onClick = { PerformanceMonitor.refreshDeviceTelemetry(context) },
                        modifier = Modifier.testTag("perf_refresh_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = s.refresh)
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
            // Mode Selector Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(s.performanceModeTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PerformanceMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = activeMode == mode,
                                    onClick = { onSelectMode(mode) },
                                    label = { Text(mode.shortLabel, maxLines = 1) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("perf_mode_${mode.name.lowercase()}")
                                )
                            }
                        }
                        Text(
                            activeMode.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.autoOptimize, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Detects lag/memory pressure and applies safe optimizations without interrupting APK builds.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = autoOptimizeEnabled,
                                onCheckedChange = onToggleAutoOptimize,
                                modifier = Modifier.testTag("perf_auto_optimize_switch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    PerformanceMonitor.refreshDeviceTelemetry(context)
                                    val ev = PerformanceManager.runSafeOptimization(
                                        triggerReason = "Manual optimization scan",
                                        snapshot = PerformanceMonitor.snapshot.value,
                                        isBuildActive = PerformanceMonitor.isBuildingApk()
                                    )
                                    Toast.makeText(
                                        context,
                                        if (ev.deferredForBuild) "Safe light tuning applied (build active)"
                                        else "Optimized (${ev.modeApplied.shortLabel}): ${ev.bottleneck.label}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("perf_optimize_now_btn")
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.optimizeNow)
                            }
                            OutlinedButton(
                                onClick = { PerformanceMonitor.resetHistory() },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("perf_reset_stats_btn")
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.reset)
                            }
                        }
                        // Active policy flags summary
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PolicyPill("Motion: ${if (policy.reduceAnimations) "Reduced" else "Full"}")
                            PolicyPill("Particles: ${if (policy.disableParticles) "Off" else "On"}")
                            PolicyPill("Workers: ${policy.maxParallelWorkers}")
                        }
                    }
                }
            }

            // Live FPS & Frame Rendering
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
                            Text(
                                "Frame Rendering & Jank",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = onOpenShowFps, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text("Show FPS")
                            }
                        }
                        DiagMetricRow(
                            "Current UI FPS",
                            if (snap.currentFps > 0) "${snap.currentFps} FPS (cap ${snap.displayRefreshRateHz.roundToInt()} Hz)"
                            else "Measuring…"
                        )
                        DiagMetricRow(
                            "Average / Min / Max",
                            if (snap.averageFps > 0) "${snap.averageFps} / ${snap.minFps} / ${snap.maxFps} FPS" else "Unavailable"
                        )
                        DiagMetricRow(
                            "Frame Render Time",
                            if (snap.frameTimeMs > 0f) "${"%.2f".format(snap.frameTimeMs)} ms" else "Measuring…"
                        )
                        DiagMetricRow("Jank Frames / Drops", "${snap.jankFrameCount} jank • ${snap.totalFrameDrops} drops")
                        DiagMetricRow(
                            "Main-Thread Stalls (>=160ms)",
                            "${snap.mainThreadStallCount}" + if (snap.lastStallDurationMs > 0) " (max ${snap.lastStallDurationMs} ms)" else ""
                        )
                        DiagMetricRow(
                            "Health Status",
                            snap.bottleneck.label,
                            highlightError = snap.bottleneck != BottleneckCategory.NONE
                        )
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

            // Memory & CPU
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Memory, CPU & GPU Telemetry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        val heapFrac = if (snap.javaHeapMaxMb > 0) (snap.javaHeapUsedMb.toFloat() / snap.javaHeapMaxMb).coerceIn(0f, 1f) else 0f
                        DiagMetricRow("Java Heap Usage", "${snap.javaHeapUsedMb} MB / ${snap.javaHeapMaxMb} MB")
                        LinearProgressIndicator(progress = { heapFrac }, modifier = Modifier.fillMaxWidth())
                        DiagMetricRow("Native Heap Allocated", "${snap.nativeHeapMb} MB")
                        DiagMetricRow(
                            "System RAM Available",
                            if (snap.systemRamTotalMb > 0) "${snap.systemRamAvailMb} MB / ${snap.systemRamTotalMb} MB" else "Unavailable"
                        )
                        val ramFrac = if (snap.systemRamTotalMb > 0) ((snap.systemRamTotalMb - snap.systemRamAvailMb).toFloat() / snap.systemRamTotalMb).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { ramFrac }, modifier = Modifier.fillMaxWidth())
                        DiagMetricRow("Process CPU Usage", "${"%.1f".format(snap.cpuUsagePercent)}%")
                        DiagMetricRow("GPU Renderer", snap.deviceHealth.gpuRenderer)
                        if (snap.isLowMemory || snap.memoryWarningCount > 0) {
                            HorizontalDivider()
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(18.dp))
                                Text(
                                    "Low memory: ${if (snap.isLowMemory) "ACTIVE" else "Normal"} • Trim warnings: ${snap.memoryWarningCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (snap.isLowMemory) MaterialTheme.colorScheme.error else semantic.warning
                                )
                            }
                        }
                    }
                }
            }

            // Battery, Thermal, Startup & Recompositions
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Thermostat, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Battery, Thermal & Lifecycle", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        val health = snap.deviceHealth
                        DiagMetricRow(
                            "Battery Level",
                            health.batteryLevelPercent?.let {
                                "$it%${if (health.isCharging == true) " (Charging)" else ""}"
                            } ?: "Unavailable"
                        )
                        DiagMetricRow(
                            "Battery Temperature",
                            health.batteryTempCelsius?.let { "${"%.1f".format(it)} °C" } ?: "Unavailable"
                        )
                        DiagMetricRow("Thermal Status", health.thermalStatusLabel)
                        DiagMetricRow(
                            "System Power Save",
                            when (health.powerSaveMode) {
                                true -> "ON"
                                false -> "OFF"
                                null -> "Unavailable"
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DiagMetricRow("Cold Startup Time", if (snap.startupTimeMs > 0) "${snap.startupTimeMs} ms" else "Measuring…")
                        DiagMetricRow("Active Screen", snap.activeScreen)
                        DiagMetricRow("Last Navigation Time", if (snap.lastNavigationMs > 0) "${snap.lastNavigationMs} ms" else "Unavailable")
                        DiagMetricRow("Active Background Tasks", "${snap.activeBackgroundTasks}")
                        DiagMetricRow("Tracked Recompositions", "${RecompositionTracker.total()}")
                    }
                }
            }

            // Module-wise Lag Detection
            if (snap.moduleReports.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Module-Wise Lag Detection", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            snap.moduleReports.forEach { rec ->
                                DiagMetricRow(
                                    "${rec.moduleName} (${rec.severity})",
                                    "${"%.0f".format(rec.avgFps)} FPS • ${rec.jankCount} jank • max ${"%.0f".format(rec.maxFrameMs)}ms",
                                    highlightError = rec.severity == "High Lag"
                                )
                            }
                        }
                    }
                }
            }

            // Optimization History (Before / After)
            if (history.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Optimization Report (Before -> After)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { PerformanceManager.clearHistory() }) {
                                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear history")
                                }
                            }
                            history.take(5).forEach { ev ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            "${ev.bottleneck.label} • ${ev.modeApplied.shortLabel}${if (ev.deferredForBuild) " (build-safe)" else ""}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            ev.triggerReason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "FPS ${ev.beforeFps}->${ev.afterFps} | Frame ${"%.1f".format(ev.beforeFrameMs)}->${"%.1f".format(ev.afterFrameMs)}ms | Heap ${ev.beforeHeapMb}->${ev.afterHeapMb}MB",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily
                                        )
                                        ev.actionsTaken.forEach { act ->
                                            Text("• $act", style = MaterialTheme.typography.labelSmall)
                                        }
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
private fun PolicyPill(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun DiagMetricRow(
    label: String,
    value: String,
    highlightError: Boolean = false
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.SemiBold,
            color = if (highlightError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
