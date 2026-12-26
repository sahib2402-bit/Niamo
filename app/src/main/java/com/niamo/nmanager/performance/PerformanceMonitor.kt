package com.niamo.nmanager.performance

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import android.view.FrameMetrics
import android.view.Window
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

enum class PerformanceTier(val label: String, val maxParallelWorkers: Int) {
    LOW("Power-Saving (Low RAM)", 1),
    BALANCED("Balanced", 2),
    HIGH("High Performance", 4)
}

data class ScreenFpsRecord(
    val screenName: String,
    val samples: Int,
    val avgFps: Float,
    val minFps: Int,
    val maxFps: Int,
    val frameDrops: Int,
    val lastNavMs: Long
)

data class FpsSample(
    val fps: Int,
    val frameTimeMs: Float,
    val isDrop: Boolean
)

data class PerformanceSnapshot(
    val currentFps: Int = 0,
    val averageFps: Int = 0,
    val minFps: Int = 0,
    val maxFps: Int = 0,
    val frameTimeMs: Float = 0f,
    val totalFrameDrops: Int = 0,
    val totalFpsIncreases: Int = 0,
    val jankFrameCount: Int = 0,
    val mainThreadStallCount: Int = 0,
    val lastStallDurationMs: Long = 0L,
    val displayRefreshRateHz: Float = 60f,
    val sessionDurationSec: Long = 0L,
    val javaHeapUsedMb: Long = 0L,
    val javaHeapMaxMb: Long = 0L,
    val nativeHeapMb: Long = 0L,
    val systemRamAvailMb: Long = 0L,
    val systemRamTotalMb: Long = 0L,
    val isLowMemory: Boolean = false,
    val cpuUsagePercent: Float = 0f,
    val startupTimeMs: Long = 0L,
    val lastNavigationMs: Long = 0L,
    val activeBackgroundTasks: Int = 0,
    val memoryWarningCount: Int = 0,
    val activeScreen: String = "Files",
    val isMonitoring: Boolean = false,
    val isPaused: Boolean = false,
    val tier: PerformanceTier = PerformanceTier.BALANCED,
    val recompositionCount: Long = 0L,
    val bottleneck: BottleneckCategory = BottleneckCategory.NONE,
    val deviceHealth: DeviceHealthInfo = DeviceHealthInfo(),
    val moduleReports: List<ModuleLagReport> = emptyList(),
    val fpsHistory: List<FpsSample> = emptyList(),
    val screenHistory: List<ScreenFpsRecord> = emptyList()
)

/**
 * Genuine UI rendering FPS & device telemetry engine for N Manager.
 *
 * Uses Android's `Choreographer.FrameCallback` (and `Window.OnFrameMetricsAvailableListener`
 * on API 24+ for exact GPU/UI frame durations). Measures ONLY N Manager's actual rendered frames
 * and clamps reported FPS to the device's real display refresh rate so a 60Hz display never
 * falsely reports 90 rendered FPS.
 */
object PerformanceMonitor : Choreographer.FrameCallback {

    private const val MAX_GRAPH_SAMPLES = 120

    private val _snapshot = MutableStateFlow(PerformanceSnapshot())
    val snapshot: StateFlow<PerformanceSnapshot> = _snapshot.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val isAttached = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val activeBgTasks = AtomicInteger(0)
    private val memoryWarnings = AtomicInteger(0)
    private val isBuildingApk = AtomicBoolean(false)

    @Volatile private var appStartRealtimeMs: Long = 0L
    @Volatile private var startupRecorded: Boolean = false
    @Volatile private var recordedStartupMs: Long = 0L
    @Volatile private var currentScreenName: String = "Files"
    @Volatile private var navStartRealtimeMs: Long = 0L
    @Volatile private var pendingNavMeasure: Boolean = false
    @Volatile private var lastNavMs: Long = 0L
    @Volatile private var displayRefreshHz: Float = 60f
    @Volatile private var latestFrameDurationMs: Float = 0f
    @Volatile private var sessionStartMs: Long = 0L
    @Volatile private var appContext: Context? = null

    private var metricsThread: HandlerThread? = null
    private var frameMetricsListener: Window.OnFrameMetricsAvailableListener? = null
    private var trackedWindow: Window? = null

    // Choreographer sliding window counters (main thread only)
    private var windowStartNs: Long = 0L
    private var frameCountInWindow: Int = 0
    private var lastFrameNs: Long = 0L
    private var lastReportedFps: Int = 0
    private var minFpsSeen: Int = Int.MAX_VALUE
    private var maxFpsSeen: Int = 0
    private var totalFpsSum: Long = 0L
    private var totalFpsSamples: Int = 0
    private var totalDrops: Int = 0
    private var totalIncreases: Int = 0
    private var totalJankFrames: Int = 0
    private var mainThreadStalls: Int = 0
    private var maxStallMs: Long = 0L
    private val graphRing = ArrayDeque<FpsSample>(MAX_GRAPH_SAMPLES)

    private data class MutableScreenStats(
        var samples: Int = 0,
        var fpsSum: Long = 0L,
        var minFps: Int = Int.MAX_VALUE,
        var maxFps: Int = 0,
        var drops: Int = 0,
        var jank: Int = 0,
        var maxFrameMs: Float = 0f,
        var lastNavMs: Long = 0L
    )

    private val screenMap = linkedMapOf<String, MutableScreenStats>()

    // CPU sampling deltas
    private var lastCpuTimeMs: Long = 0L
    private var lastWallTimeMs: Long = 0L
    private var lastCpuPercent: Float = 0f
    private var lastTelemetrySampleMs: Long = 0L

    fun markAppStart(context: Context) {
        appContext = context.applicationContext
        if (appStartRealtimeMs == 0L) {
            appStartRealtimeMs = SystemClock.elapsedRealtime()
        }
        lastCpuTimeMs = Process.getElapsedCpuTime()
        lastWallTimeMs = SystemClock.elapsedRealtime()
    }

    fun markFirstFrameRendered() {
        if (!startupRecorded && appStartRealtimeMs > 0L) {
            startupRecorded = true
            recordedStartupMs = (SystemClock.elapsedRealtime() - appStartRealtimeMs).coerceAtLeast(1L)
            _snapshot.value = _snapshot.value.copy(startupTimeMs = recordedStartupMs)
        }
    }

    fun recordMemoryWarning() {
        val count = memoryWarnings.incrementAndGet()
        _snapshot.value = _snapshot.value.copy(memoryWarningCount = count)
    }

    fun setBuildingApk(active: Boolean) {
        isBuildingApk.set(active)
    }

    fun isBuildingApk(): Boolean = isBuildingApk.get()

    fun beginBackgroundTask() {
        val c = activeBgTasks.incrementAndGet()
        _snapshot.value = _snapshot.value.copy(activeBackgroundTasks = c)
    }

    fun endBackgroundTask() {
        val c = activeBgTasks.decrementAndGet().coerceAtLeast(0)
        _snapshot.value = _snapshot.value.copy(activeBackgroundTasks = c)
    }

    inline fun <T> trackBackgroundTask(block: () -> T): T {
        beginBackgroundTask()
        return try {
            block()
        } finally {
            endBackgroundTask()
        }
    }

    fun onScreenChanged(screenName: String) {
        if (screenName == currentScreenName) return
        currentScreenName = screenName
        navStartRealtimeMs = SystemClock.elapsedRealtime()
        pendingNavMeasure = true
        _snapshot.value = _snapshot.value.copy(activeScreen = screenName)
    }

    fun detectTier(context: Context): PerformanceTier {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false)
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val cores = Runtime.getRuntime().availableProcessors()
        return when {
            isLowRam || totalRamGb < 3.0 || cores <= 4 -> PerformanceTier.LOW
            totalRamGb >= 6.0 && cores >= 8 -> PerformanceTier.HIGH
            else -> PerformanceTier.BALANCED
        }
    }

    fun attach(context: Context, window: Window?) {
        appContext = context.applicationContext
        val refresh = readDisplayRefreshRate(window)
        displayRefreshHz = refresh
        val tier = detectTier(context)

        if (sessionStartMs == 0L) {
            sessionStartMs = SystemClock.elapsedRealtime()
        }
        _snapshot.value = _snapshot.value.copy(
            displayRefreshRateHz = refresh,
            tier = tier,
            startupTimeMs = recordedStartupMs
        )

        if (window != null && trackedWindow !== window) {
            detachFrameMetrics()
            attachFrameMetrics(window)
        }

        if (isAttached.compareAndSet(false, true)) {
            windowStartNs = 0L
            frameCountInWindow = 0
            lastFrameNs = 0L
            mainHandler.post {
                Choreographer.getInstance().postFrameCallback(this)
            }
            _snapshot.value = _snapshot.value.copy(
                isMonitoring = true,
                isPaused = isPaused.get()
            )
        }
    }

    fun detach() {
        isAttached.set(false)
        mainHandler.post {
            runCatching { Choreographer.getInstance().removeFrameCallback(this) }
        }
        detachFrameMetrics()
        _snapshot.value = _snapshot.value.copy(isMonitoring = false)
    }

    fun pause() {
        isPaused.set(true)
        _snapshot.value = _snapshot.value.copy(isPaused = true)
    }

    fun resume() {
        isPaused.set(false)
        windowStartNs = 0L
        frameCountInWindow = 0
        lastFrameNs = 0L
        _snapshot.value = _snapshot.value.copy(isPaused = false)
        if (isAttached.get()) {
            mainHandler.post {
                runCatching { Choreographer.getInstance().removeFrameCallback(this) }
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    fun resetStatistics() {
        minFpsSeen = Int.MAX_VALUE
        maxFpsSeen = 0
        totalFpsSum = 0L
        totalFpsSamples = 0
        totalDrops = 0
        totalIncreases = 0
        totalJankFrames = 0
        mainThreadStalls = 0
        maxStallMs = 0L
        lastReportedFps = 0
        latestFrameDurationMs = 0f
        sessionStartMs = SystemClock.elapsedRealtime()
        graphRing.clear()
        RecompositionTracker.reset()
        _snapshot.value = _snapshot.value.copy(
            currentFps = 0,
            averageFps = 0,
            minFps = 0,
            maxFps = 0,
            frameTimeMs = 0f,
            totalFrameDrops = 0,
            totalFpsIncreases = 0,
            jankFrameCount = 0,
            mainThreadStallCount = 0,
            lastStallDurationMs = 0L,
            recompositionCount = 0L,
            bottleneck = BottleneckCategory.NONE,
            sessionDurationSec = 0L,
            fpsHistory = emptyList()
        )
    }

    fun resetHistory() {
        synchronized(screenMap) {
            screenMap.clear()
        }
        resetStatistics()
        _snapshot.value = _snapshot.value.copy(
            screenHistory = emptyList(),
            moduleReports = emptyList()
        )
    }

    /**
     * Refreshes RAM/CPU/memory diagnostics on demand without requiring continuous frame polling.
     */
    fun refreshDeviceTelemetry(context: Context? = appContext) {
        val ctx = context ?: return
        val now = SystemClock.elapsedRealtime()
        val rt = Runtime.getRuntime()
        val javaUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val javaMaxMb = rt.maxMemory() / (1024L * 1024L)
        val nativeMb = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)

        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val availMb = memInfo.availMem / (1024L * 1024L)
        val totalMb = memInfo.totalMem / (1024L * 1024L)

        val cpuNow = Process.getElapsedCpuTime()
        val wallDelta = (now - lastWallTimeMs).coerceAtLeast(1L)
        if (wallDelta >= 250L) {
            val cpuDelta = (cpuNow - lastCpuTimeMs).coerceAtLeast(0L)
            val cores = rt.availableProcessors().coerceAtLeast(1)
            lastCpuPercent = ((cpuDelta.toFloat() / wallDelta.toFloat()) / cores * 100f).coerceIn(0f, 100f)
            lastCpuTimeMs = cpuNow
            lastWallTimeMs = now
        }

        val sessionSec = if (sessionStartMs > 0L) (now - sessionStartMs) / 1000L else 0L
        val health = PerformanceManager.readDeviceHealth(ctx)
        val next = _snapshot.value.copy(
            javaHeapUsedMb = javaUsedMb,
            javaHeapMaxMb = javaMaxMb,
            nativeHeapMb = nativeMb,
            systemRamAvailMb = availMb,
            systemRamTotalMb = totalMb,
            isLowMemory = memInfo.lowMemory,
            cpuUsagePercent = lastCpuPercent,
            sessionDurationSec = sessionSec,
            tier = detectTier(ctx),
            activeBackgroundTasks = activeBgTasks.get(),
            memoryWarningCount = memoryWarnings.get(),
            recompositionCount = RecompositionTracker.total(),
            deviceHealth = health
        )
        val bottleneck = PerformanceManager.classifyBottleneck(next)
        _snapshot.value = next.copy(bottleneck = bottleneck)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!isAttached.get()) return
        if (isPaused.get()) {
            Choreographer.getInstance().postFrameCallback(this)
            return
        }

        if (pendingNavMeasure && navStartRealtimeMs > 0L) {
            pendingNavMeasure = false
            lastNavMs = (SystemClock.elapsedRealtime() - navStartRealtimeMs).coerceAtLeast(1L)
            synchronized(screenMap) {
                screenMap.getOrPut(currentScreenName) { MutableScreenStats() }.lastNavMs = lastNavMs
            }
        }

        if (windowStartNs == 0L) {
            windowStartNs = frameTimeNanos
            frameCountInWindow = 0
        }
        val budgetMs = (1000f / displayRefreshHz.coerceAtLeast(30f)) * 1.35f
        if (lastFrameNs != 0L) {
            val deltaMs = (frameTimeNanos - lastFrameNs) / 1_000_000f
            if (deltaMs in 0.5f..2500f) {
                if (latestFrameDurationMs <= 0f) latestFrameDurationMs = deltaMs
                if (deltaMs > budgetMs) {
                    totalJankFrames++
                    synchronized(screenMap) {
                        val st = screenMap.getOrPut(currentScreenName) { MutableScreenStats() }
                        st.jank++
                        if (deltaMs > st.maxFrameMs) st.maxFrameMs = deltaMs
                    }
                }
                if (deltaMs >= 160f) {
                    mainThreadStalls++
                    val msLong = deltaMs.toLong()
                    if (msLong > maxStallMs) maxStallMs = msLong
                }
            }
        }
        lastFrameNs = frameTimeNanos
        frameCountInWindow++

        val elapsedNs = frameTimeNanos - windowStartNs
        // Adaptive cadence: respect PerformancePolicy throttling to save CPU/battery.
        val throttleMs = PerformanceManager.policy.value.throttleTelemetryMs.coerceIn(500L, 2500L)
        val minWindowNs = throttleMs.coerceAtMost(1000L) * 1_000_000L
        if (elapsedNs >= minWindowNs) {
            val capHz = displayRefreshHz.roundToInt().coerceAtLeast(30)
            val measuredFps = ((frameCountInWindow * 1_000_000_000.0) / elapsedNs.toDouble())
                .roundToInt()
                .coerceIn(1, capHz)
            val avgFrameMs = if (latestFrameDurationMs > 0f) latestFrameDurationMs else (1000f / measuredFps)

            val dropThreshold = (capHz * 0.80f).roundToInt().coerceAtLeast(1)
            val isDrop = lastReportedFps > 0 && (measuredFps < dropThreshold || measuredFps <= lastReportedFps - 10)
            if (isDrop) totalDrops++
            if (lastReportedFps > 0 && measuredFps >= lastReportedFps + 5) totalIncreases++
            lastReportedFps = measuredFps

            if (measuredFps < minFpsSeen) minFpsSeen = measuredFps
            if (measuredFps > maxFpsSeen) maxFpsSeen = measuredFps
            totalFpsSum += measuredFps
            totalFpsSamples++
            val avgFps = (totalFpsSum / totalFpsSamples).toInt()

            if (graphRing.size >= MAX_GRAPH_SAMPLES) graphRing.removeFirst()
            graphRing.addLast(FpsSample(measuredFps, avgFrameMs, isDrop))

            val screenSnapshot: List<ScreenFpsRecord>
            val moduleSnapshot: List<ModuleLagReport>
            synchronized(screenMap) {
                val st = screenMap.getOrPut(currentScreenName) { MutableScreenStats() }
                st.samples++
                st.fpsSum += measuredFps
                if (measuredFps < st.minFps) st.minFps = measuredFps
                if (measuredFps > st.maxFps) st.maxFps = measuredFps
                if (avgFrameMs > st.maxFrameMs) st.maxFrameMs = avgFrameMs
                if (isDrop) st.drops++
                screenSnapshot = screenMap.entries.map { (name, s) ->
                    ScreenFpsRecord(
                        screenName = name,
                        samples = s.samples,
                        avgFps = if (s.samples > 0) s.fpsSum.toFloat() / s.samples else 0f,
                        minFps = if (s.minFps == Int.MAX_VALUE) 0 else s.minFps,
                        maxFps = s.maxFps,
                        frameDrops = s.drops,
                        lastNavMs = s.lastNavMs
                    )
                }.sortedByDescending { it.samples }
                moduleSnapshot = screenMap.entries.map { (name, s) ->
                    val avg = if (s.samples > 0) s.fpsSum.toFloat() / s.samples else 0f
                    val sev = when {
                        avg in 1f..(capHz * 0.6f) || s.maxFrameMs >= 160f -> "High Lag"
                        avg in 1f..(capHz * 0.8f) || s.jank >= 6 -> "Moderate"
                        else -> "Smooth"
                    }
                    ModuleLagReport(
                        moduleName = name,
                        samples = s.samples,
                        avgFps = avg,
                        minFps = if (s.minFps == Int.MAX_VALUE) 0 else s.minFps,
                        maxFps = s.maxFps,
                        jankCount = s.jank,
                        maxFrameMs = s.maxFrameMs,
                        lastNavMs = s.lastNavMs,
                        severity = sev
                    )
                }.sortedByDescending { it.jankCount }
            }

            val now = SystemClock.elapsedRealtime()
            val ctx = appContext
            if (ctx != null && (now - lastTelemetrySampleMs) >= throttleMs.coerceAtLeast(1500L)) {
                lastTelemetrySampleMs = now
                refreshDeviceTelemetry(ctx)
            }

            val updated = _snapshot.value.copy(
                currentFps = measuredFps,
                averageFps = avgFps,
                minFps = if (minFpsSeen == Int.MAX_VALUE) 0 else minFpsSeen,
                maxFps = maxFpsSeen,
                frameTimeMs = avgFrameMs,
                totalFrameDrops = totalDrops,
                totalFpsIncreases = totalIncreases,
                jankFrameCount = totalJankFrames,
                mainThreadStallCount = mainThreadStalls,
                lastStallDurationMs = maxStallMs,
                lastNavigationMs = lastNavMs,
                recompositionCount = RecompositionTracker.total(),
                sessionDurationSec = if (sessionStartMs > 0L) (now - sessionStartMs) / 1000L else 0L,
                fpsHistory = graphRing.toList(),
                screenHistory = screenSnapshot,
                moduleReports = moduleSnapshot
            )
            val bottleneck = PerformanceManager.classifyBottleneck(updated)
            val finalSnap = updated.copy(bottleneck = bottleneck)
            _snapshot.value = finalSnap

            if (PerformanceManager.shouldAutoOptimize(finalSnap)) {
                PerformanceManager.runSafeOptimization(
                    triggerReason = "Auto-detected ${bottleneck.label} on $currentScreenName",
                    snapshot = finalSnap,
                    isBuildActive = isBuildingApk.get()
                )
            } else {
                PerformanceManager.updateLatestEventAfterMetrics(
                    afterFps = measuredFps,
                    afterFrameMs = avgFrameMs,
                    afterHeapMb = finalSnap.javaHeapUsedMb,
                    afterCpuPercent = finalSnap.cpuUsagePercent
                )
            }

            windowStartNs = frameTimeNanos
            frameCountInWindow = 0
            latestFrameDurationMs = 0f
        }

        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun readDisplayRefreshRate(window: Window?): Float {
        return runCatching {
            val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window?.context?.display
            } else {
                @Suppress("DEPRECATION")
                window?.windowManager?.defaultDisplay
            }
            disp?.refreshRate?.takeIf { it in 24f..240f } ?: 60f
        }.getOrDefault(60f)
    }

    private fun attachFrameMetrics(window: Window) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val thread = HandlerThread("NManagerFrameMetrics").apply { start() }
        metricsThread = thread
        val handler = Handler(thread.looper)
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            val totalNs = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            if (totalNs > 0L) {
                latestFrameDurationMs = totalNs / 1_000_000f
            }
        }
        frameMetricsListener = listener
        trackedWindow = window
        runCatching { window.addOnFrameMetricsAvailableListener(listener, handler) }
    }

    private fun detachFrameMetrics() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val listener = frameMetricsListener
            val window = trackedWindow
            if (listener != null && window != null) {
                runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
            }
        }
        frameMetricsListener = null
        trackedWindow = null
        metricsThread?.quitSafely()
        metricsThread = null
    }
}
