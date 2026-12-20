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
    private val graphRing = ArrayDeque<FpsSample>(MAX_GRAPH_SAMPLES)

    private data class MutableScreenStats(
        var samples: Int = 0,
        var fpsSum: Long = 0L,
        var minFps: Int = Int.MAX_VALUE,
        var maxFps: Int = 0,
        var drops: Int = 0,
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
        lastReportedFps = 0
        latestFrameDurationMs = 0f
        sessionStartMs = SystemClock.elapsedRealtime()
        graphRing.clear()
        _snapshot.value = _snapshot.value.copy(
            currentFps = 0,
            averageFps = 0,
            minFps = 0,
            maxFps = 0,
            frameTimeMs = 0f,
            totalFrameDrops = 0,
            totalFpsIncreases = 0,
            sessionDurationSec = 0L,
            fpsHistory = emptyList()
        )
    }

    fun resetHistory() {
        synchronized(screenMap) {
            screenMap.clear()
        }
        resetStatistics()
        _snapshot.value = _snapshot.value.copy(screenHistory = emptyList())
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
        _snapshot.value = _snapshot.value.copy(
            javaHeapUsedMb = javaUsedMb,
            javaHeapMaxMb = javaMaxMb,
            nativeHeapMb = nativeMb,
            systemRamAvailMb = availMb,
            systemRamTotalMb = totalMb,
            isLowMemory = memInfo.lowMemory,
            cpuUsagePercent = lastCpuPercent,
            sessionDurationSec = sessionSec,
            tier = detectTier(context),
            activeBackgroundTasks = activeBgTasks.get(),
            memoryWarningCount = memoryWarnings.get()
        )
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
        if (lastFrameNs != 0L) {
            val deltaMs = (frameTimeNanos - lastFrameNs) / 1_000_000f
            if (deltaMs in 0.5f..500f && latestFrameDurationMs <= 0f) {
                latestFrameDurationMs = deltaMs
            }
        }
        lastFrameNs = frameTimeNanos
        frameCountInWindow++

        val elapsedNs = frameTimeNanos - windowStartNs
        // Update stats roughly every 500ms for smooth responsive FPS updates with tiny overhead
        if (elapsedNs >= 500_000_000L) {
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

            val screenSnapshot = synchronized(screenMap) {
                val st = screenMap.getOrPut(currentScreenName) { MutableScreenStats() }
                st.samples++
                st.fpsSum += measuredFps
                if (measuredFps < st.minFps) st.minFps = measuredFps
                if (measuredFps > st.maxFps) st.maxFps = measuredFps
                if (isDrop) st.drops++
                screenMap.entries.map { (name, s) ->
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
            }

            val now = SystemClock.elapsedRealtime()
            val ctx = appContext
            if (ctx != null && (now - lastTelemetrySampleMs) >= 1500L) {
                lastTelemetrySampleMs = now
                refreshDeviceTelemetry(ctx)
            }

            _snapshot.value = _snapshot.value.copy(
                currentFps = measuredFps,
                averageFps = avgFps,
                minFps = if (minFpsSeen == Int.MAX_VALUE) 0 else minFpsSeen,
                maxFps = maxFpsSeen,
                frameTimeMs = avgFrameMs,
                totalFrameDrops = totalDrops,
                totalFpsIncreases = totalIncreases,
                lastNavigationMs = lastNavMs,
                sessionDurationSec = if (sessionStartMs > 0L) (now - sessionStartMs) / 1000L else 0L,
                fpsHistory = graphRing.toList(),
                screenHistory = screenSnapshot
            )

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
