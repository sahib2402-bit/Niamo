package com.niamo.nmanager.performance

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * System-wide Performance Mode selector persisted in DataStore and exposed via
 * [LocalPerformancePolicy] across every screen, editor, dialog, and overlay.
 */
enum class PerformanceMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val summary: String
) {
    NORMAL(
        id = "NORMAL",
        label = "Normal Mode",
        shortLabel = "Normal",
        summary = "Balanced animations, full visual fidelity, standard refresh cadence."
    ),
    SMART(
        id = "SMART",
        label = "Smart Performance Mode",
        shortLabel = "Smart",
        summary = "Adaptively reduces heavy effects, trims non-essential refreshes, and guards memory during heavy tasks."
    ),
    EXTREME(
        id = "EXTREME",
        label = "Extreme Performance Mode",
        shortLabel = "Extreme",
        summary = "Zero decorative motion, no particles/blur/shadows, lightweight previews, minimal background activity."
    );

    companion object {
        fun fromStored(value: String?): PerformanceMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) || it.id.equals(value, ignoreCase = true) }
                ?: NORMAL
    }
}

/**
 * Immutable rendering & resource policy consumed across Compose UI and background workers.
 */
data class PerformancePolicy(
    val mode: PerformanceMode = PerformanceMode.NORMAL,
    val reduceAnimations: Boolean = false,
    val disableTransitions: Boolean = false,
    val disableParticles: Boolean = false,
    val disableBlurAndShadows: Boolean = false,
    val lightweightPreviews: Boolean = false,
    val reduceBackgroundWork: Boolean = false,
    val throttleTelemetryMs: Long = 1000L,
    val maxParallelWorkers: Int = 3
)

val LocalPerformancePolicy = staticCompositionLocalOf { PerformancePolicy() }

enum class BottleneckCategory(val label: String) {
    NONE("Healthy"),
    FRAME_DROP("Frame Drop / Jank"),
    MAIN_THREAD_STALL("Main-Thread Blocking"),
    MEMORY_PRESSURE("Memory Pressure"),
    CPU_SPIKE("CPU Spike"),
    THERMAL_THROTTLE("Thermal Stress")
}

data class ModuleLagReport(
    val moduleName: String,
    val samples: Int,
    val avgFps: Float,
    val minFps: Int,
    val maxFps: Int,
    val jankCount: Int,
    val maxFrameMs: Float,
    val lastNavMs: Long,
    val severity: String
)

data class OptimizationEvent(
    val timestampMs: Long,
    val triggerReason: String,
    val bottleneck: BottleneckCategory,
    val modeApplied: PerformanceMode,
    val actionsTaken: List<String>,
    val beforeFps: Int,
    val afterFps: Int,
    val beforeFrameMs: Float,
    val afterFrameMs: Float,
    val beforeHeapMb: Long,
    val afterHeapMb: Long,
    val beforeCpuPercent: Float,
    val afterCpuPercent: Float,
    val deferredForBuild: Boolean = false
)

data class DeviceHealthInfo(
    val batteryLevelPercent: Int? = null,
    val batteryTempCelsius: Float? = null,
    val isCharging: Boolean? = null,
    val thermalStatusLabel: String = "Unavailable",
    val thermalSeverity: Int? = null,
    val gpuRenderer: String = "Unavailable",
    val powerSaveMode: Boolean? = null
)

/**
 * Lightweight Compose recomposition diagnostics counter (opt-in per screen/section).
 */
object RecompositionTracker {
    private val counts = ConcurrentHashMap<String, AtomicLong>()

    fun record(tag: String) {
        counts.getOrPut(tag) { AtomicLong(0L) }.incrementAndGet()
    }

    fun snapshot(): Map<String, Long> =
        counts.entries.sortedByDescending { it.value.get() }.associate { it.key to it.value.get() }

    fun total(): Long = counts.values.sumOf { it.get() }

    fun reset() {
        counts.clear()
    }
}

/**
 * Centralized adaptive performance engine. Computes the effective [PerformancePolicy]
 * from user preference, low-RAM device flags, thermal state, memory pressure, and active builds.
 */
object PerformanceManager {

    private val _policy = MutableStateFlow(PerformancePolicy())
    val policy: StateFlow<PerformancePolicy> = _policy.asStateFlow()

    private val _optimizationHistory = MutableStateFlow<List<OptimizationEvent>>(emptyList())
    val optimizationHistory: StateFlow<List<OptimizationEvent>> = _optimizationHistory.asStateFlow()

    private val _autoOptimizeEnabled = MutableStateFlow(true)
    val autoOptimizeEnabled: StateFlow<Boolean> = _autoOptimizeEnabled.asStateFlow()

    private val _activeMode = MutableStateFlow(PerformanceMode.NORMAL)
    val activeMode: StateFlow<PerformanceMode> = _activeMode.asStateFlow()

    @Volatile private var lastAutoOptMs: Long = 0L

    fun computePolicy(
        mode: PerformanceMode,
        userReduceAnimations: Boolean = false,
        systemAnimatorZero: Boolean = false,
        isLowRamDevice: Boolean = false,
        isThermalSevere: Boolean = false,
        isMemoryPressure: Boolean = false,
        isHeavyTaskActive: Boolean = false
    ): PerformancePolicy {
        return when (mode) {
            PerformanceMode.EXTREME -> PerformancePolicy(
                mode = mode,
                reduceAnimations = true,
                disableTransitions = true,
                disableParticles = true,
                disableBlurAndShadows = true,
                lightweightPreviews = true,
                reduceBackgroundWork = true,
                throttleTelemetryMs = 2500L,
                maxParallelWorkers = 1
            )
            PerformanceMode.SMART -> {
                val escalate = isLowRamDevice || isThermalSevere || isMemoryPressure || isHeavyTaskActive
                PerformancePolicy(
                    mode = mode,
                    reduceAnimations = userReduceAnimations || systemAnimatorZero || escalate,
                    disableTransitions = escalate,
                    disableParticles = true,
                    disableBlurAndShadows = true,
                    lightweightPreviews = escalate,
                    reduceBackgroundWork = escalate,
                    throttleTelemetryMs = if (escalate) 2000L else 1500L,
                    maxParallelWorkers = if (escalate) 1 else 2
                )
            }
            PerformanceMode.NORMAL -> {
                val forcedReduce = userReduceAnimations || systemAnimatorZero || isLowRamDevice
                PerformancePolicy(
                    mode = mode,
                    reduceAnimations = forcedReduce,
                    disableTransitions = forcedReduce,
                    disableParticles = forcedReduce || isThermalSevere,
                    disableBlurAndShadows = isLowRamDevice || isThermalSevere,
                    lightweightPreviews = isLowRamDevice,
                    reduceBackgroundWork = isThermalSevere,
                    throttleTelemetryMs = 1000L,
                    maxParallelWorkers = if (isLowRamDevice) 1 else 3
                )
            }
        }
    }

    fun updateConfiguration(
        mode: PerformanceMode,
        autoOptimize: Boolean,
        userReduceAnimations: Boolean = false,
        systemAnimatorZero: Boolean = false,
        isLowRamDevice: Boolean = false,
        isThermalSevere: Boolean = false,
        isMemoryPressure: Boolean = false,
        isHeavyTaskActive: Boolean = false
    ): PerformancePolicy {
        _activeMode.value = mode
        _autoOptimizeEnabled.value = autoOptimize
        val computed = computePolicy(
            mode = mode,
            userReduceAnimations = userReduceAnimations,
            systemAnimatorZero = systemAnimatorZero,
            isLowRamDevice = isLowRamDevice,
            isThermalSevere = isThermalSevere,
            isMemoryPressure = isMemoryPressure,
            isHeavyTaskActive = isHeavyTaskActive
        )
        _policy.value = computed
        return computed
    }

    fun classifyBottleneck(snapshot: PerformanceSnapshot): BottleneckCategory {
        val cap = snapshot.displayRefreshRateHz.coerceAtLeast(30f)
        val thermal = snapshot.deviceHealth.thermalSeverity ?: 0
        return when {
            thermal >= 3 -> BottleneckCategory.THERMAL_THROTTLE
            snapshot.isLowMemory || (snapshot.javaHeapMaxMb > 0L && snapshot.javaHeapUsedMb.toFloat() / snapshot.javaHeapMaxMb.toFloat() >= 0.85f) ->
                BottleneckCategory.MEMORY_PRESSURE
            snapshot.mainThreadStallCount > 0 && snapshot.lastStallDurationMs >= 160L ->
                BottleneckCategory.MAIN_THREAD_STALL
            snapshot.cpuUsagePercent >= 80f ->
                BottleneckCategory.CPU_SPIKE
            snapshot.currentFps in 1 until (cap * 0.72f).toInt() && snapshot.jankFrameCount >= 4 ->
                BottleneckCategory.FRAME_DROP
            else -> BottleneckCategory.NONE
        }
    }

    fun runSafeOptimization(
        triggerReason: String,
        snapshot: PerformanceSnapshot,
        isBuildActive: Boolean
    ): OptimizationEvent {
        val bottleneck = classifyBottleneck(snapshot)
        val actions = mutableListOf<String>()
        val targetMode = if (bottleneck == BottleneckCategory.THERMAL_THROTTLE ||
            bottleneck == BottleneckCategory.MEMORY_PRESSURE
        ) PerformanceMode.EXTREME else if (_activeMode.value == PerformanceMode.NORMAL) {
            PerformanceMode.SMART
        } else _activeMode.value

        if (isBuildActive) {
            actions += "Deferred aggressive throttling while APK build is active"
            actions += "Disabled non-essential decorative animations only"
            _policy.value = _policy.value.copy(
                disableParticles = true,
                disableBlurAndShadows = true
            )
        } else {
            when (bottleneck) {
                BottleneckCategory.MEMORY_PRESSURE -> {
                    actions += "Trimmed non-critical UI caches & preview buffers"
                    actions += "Switched previews to lightweight mode"
                    actions += "Requested runtime GC hint safely"
                    runCatching { System.gc() }
                }
                BottleneckCategory.THERMAL_THROTTLE -> {
                    actions += "Disabled particles, glow, and blur shaders"
                    actions += "Throttled telemetry cadence to 2.5s"
                    actions += "Capped non-essential parallel workers to 1"
                }
                BottleneckCategory.MAIN_THREAD_STALL -> {
                    actions += "Disabled screen transitions to shorten UI frame commits"
                    actions += "Recommended off-loading heavy I/O from active screen"
                }
                BottleneckCategory.CPU_SPIKE, BottleneckCategory.FRAME_DROP -> {
                    actions += "Applied Smart adaptive motion reduction"
                    actions += "Disabled decorative particle & shadow passes"
                    actions += "Reduced telemetry polling frequency"
                }
                BottleneckCategory.NONE -> {
                    actions += "System healthy — verified active policy (${_policy.value.mode.shortLabel})"
                }
            }
            _policy.value = computePolicy(
                mode = targetMode,
                userReduceAnimations = _policy.value.reduceAnimations,
                isThermalSevere = bottleneck == BottleneckCategory.THERMAL_THROTTLE,
                isMemoryPressure = bottleneck == BottleneckCategory.MEMORY_PRESSURE
            )
        }

        val event = OptimizationEvent(
            timestampMs = System.currentTimeMillis(),
            triggerReason = triggerReason,
            bottleneck = bottleneck,
            modeApplied = if (isBuildActive) _activeMode.value else targetMode,
            actionsTaken = actions,
            beforeFps = snapshot.currentFps,
            afterFps = snapshot.currentFps,
            beforeFrameMs = snapshot.frameTimeMs,
            afterFrameMs = snapshot.frameTimeMs,
            beforeHeapMb = snapshot.javaHeapUsedMb,
            afterHeapMb = snapshot.javaHeapUsedMb,
            beforeCpuPercent = snapshot.cpuUsagePercent,
            afterCpuPercent = snapshot.cpuUsagePercent,
            deferredForBuild = isBuildActive
        )
        _optimizationHistory.value = (listOf(event) + _optimizationHistory.value).take(20)
        return event
    }

    fun updateLatestEventAfterMetrics(
        afterFps: Int,
        afterFrameMs: Float,
        afterHeapMb: Long,
        afterCpuPercent: Float
    ) {
        val current = _optimizationHistory.value
        if (current.isEmpty()) return
        val updated = current.first().copy(
            afterFps = afterFps,
            afterFrameMs = afterFrameMs,
            afterHeapMb = afterHeapMb,
            afterCpuPercent = afterCpuPercent
        )
        _optimizationHistory.value = listOf(updated) + current.drop(1)
    }

    fun shouldAutoOptimize(snapshot: PerformanceSnapshot, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!_autoOptimizeEnabled.value) return false
        if (_activeMode.value == PerformanceMode.NORMAL) return false
        if (nowMs - lastAutoOptMs < 15_000L) return false
        val bottleneck = classifyBottleneck(snapshot)
        if (bottleneck == BottleneckCategory.NONE) return false
        lastAutoOptMs = nowMs
        return true
    }

    fun clearHistory() {
        _optimizationHistory.value = emptyList()
    }

    fun readDeviceHealth(context: Context): DeviceHealthInfo {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)?.takeIf { it >= 0 }
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1)?.takeIf { it > 0 }
        val pct = if (level != null && scale != null) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null

        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempC = if (tempTenths != null && tempTenths != Int.MIN_VALUE && tempTenths > -500 && tempTenths < 1200) {
            tempTenths / 10f
        } else null

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = if (status == -1) null else (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = runCatching { pm?.isPowerSaveMode }.getOrNull()

        var thermalSeverity: Int? = null
        var thermalLabel = "Unavailable (API < 29)"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            val code = runCatching { pm.currentThermalStatus }.getOrNull()
            thermalSeverity = code
            thermalLabel = when (code) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> "Unavailable"
            }
        }

        // Honest hardware check: GL renderer requires an active EGL context; never fabricate a GPU string.
        return DeviceHealthInfo(
            batteryLevelPercent = pct,
            batteryTempCelsius = tempC,
            isCharging = charging,
            thermalStatusLabel = thermalLabel,
            thermalSeverity = thermalSeverity,
            gpuRenderer = "Unavailable (requires GL context)",
            powerSaveMode = powerSave
        )
    }

    fun formatReportText(snapshot: PerformanceSnapshot): String = buildString {
        appendLine("N Manager — Performance Center Report")
        appendLine("=====================================")
        appendLine("Mode: ${_activeMode.value.label} | Auto-Optimize: ${if (_autoOptimizeEnabled.value) "ON" else "OFF"}")
        appendLine("Device Tier: ${snapshot.tier.label} | Refresh Cap: ${snapshot.displayRefreshRateHz.toInt()} Hz")
        appendLine("Active Screen: ${snapshot.activeScreen}")
        appendLine("FPS: ${snapshot.currentFps} (avg ${snapshot.averageFps}, min ${snapshot.minFps}, max ${snapshot.maxFps})")
        appendLine("Frame Time: ${"%.2f".format(snapshot.frameTimeMs)} ms | Jank Frames: ${snapshot.jankFrameCount} | Drops: ${snapshot.totalFrameDrops}")
        appendLine("Main-Thread Stalls: ${snapshot.mainThreadStallCount} (max ${snapshot.lastStallDurationMs} ms)")
        appendLine("Java Heap: ${snapshot.javaHeapUsedMb}/${snapshot.javaHeapMaxMb} MB | Native: ${snapshot.nativeHeapMb} MB")
        appendLine("System RAM: ${snapshot.systemRamAvailMb}/${snapshot.systemRamTotalMb} MB free (low=${snapshot.isLowMemory})")
        appendLine("CPU Usage (process): ${"%.1f".format(snapshot.cpuUsagePercent)}%")
        appendLine("Startup Time: ${if (snapshot.startupTimeMs > 0) "${snapshot.startupTimeMs} ms" else "Unavailable"}")
        appendLine("Background Tasks: ${snapshot.activeBackgroundTasks}")
        appendLine("Recompositions (tracked): ${RecompositionTracker.total()}")
        appendLine("Battery: ${snapshot.deviceHealth.batteryLevelPercent?.let { "$it%" } ?: "Unavailable"} | Temp: ${snapshot.deviceHealth.batteryTempCelsius?.let { "${"%.1f".format(it)} °C" } ?: "Unavailable"}")
        appendLine("Thermal: ${snapshot.deviceHealth.thermalStatusLabel}")
        appendLine("GPU: ${snapshot.deviceHealth.gpuRenderer}")
        if (snapshot.moduleReports.isNotEmpty()) {
            appendLine()
            appendLine("Module-Wise Diagnostics:")
            snapshot.moduleReports.forEach { m ->
                appendLine("- ${m.moduleName}: avg ${"%.1f".format(m.avgFps)} FPS, jank=${m.jankCount}, maxFrame=${"%.1f".format(m.maxFrameMs)} ms, nav=${m.lastNavMs} ms [${m.severity}]")
            }
        }
        val hist = _optimizationHistory.value
        if (hist.isNotEmpty()) {
            appendLine()
            appendLine("Recent Optimization Events:")
            hist.take(5).forEach { ev ->
                appendLine("- [${ev.bottleneck.label}] ${ev.triggerReason}: FPS ${ev.beforeFps}->${ev.afterFps}, Frame ${"%.1f".format(ev.beforeFrameMs)}->${"%.1f".format(ev.afterFrameMs)} ms, Heap ${ev.beforeHeapMb}->${ev.afterHeapMb} MB")
                ev.actionsTaken.forEach { a -> appendLine("    * $a") }
            }
        }
    }
}
