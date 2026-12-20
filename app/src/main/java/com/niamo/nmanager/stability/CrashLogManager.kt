package com.niamo.nmanager.stability

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.niamo.nmanager.filesystem.NManagerStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashLogEntry(
    val file: File,
    val title: String,
    val timestampMs: Long,
    val sizeBytes: Long,
    val preview: String
)

data class RuntimeMemorySnapshot(
    val usedHeapMb: Long,
    val maxHeapMb: Long,
    val isLowRamDevice: Boolean,
    val freeSystemMb: Long,
    val totalSystemMb: Long
)

/**
 * Records real uncaught exceptions and handled critical errors to local storage so crashes
 * are never silently swallowed, and provides safe temp-file cleanup & memory diagnostics.
 */
object CrashLogManager {
    private const val MAX_LOG_FILES = 25
    private const val MAX_PREVIEW_CHARS = 360
    private const val CRASH_DIR_NAME = "crash_logs"

    @Volatile
    private var installed = false

    fun logsDir(context: Context): File =
        File(context.filesDir, CRASH_DIR_NAME).apply { runCatching { mkdirs() } }

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val appCtx = context.applicationContext
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    recordThrowableSync(appCtx, tag = "UNCAUGHT:${thread.name}", throwable = throwable)
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    fun recordError(context: Context, tag: String, throwable: Throwable) {
        runCatching { recordThrowableSync(context.applicationContext, tag, throwable) }
    }

    fun recordThrowableSync(context: Context, tag: String, throwable: Throwable): File? {
        return runCatching {
            val dir = logsDir(context)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val file = File(dir, "crash_${stamp}.log")
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val mem = inspectMemory(context)
            val body = buildString {
                appendLine("N Manager Crash / Error Log")
                appendLine("Timestamp: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())}")
                appendLine("Tag: $tag")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("Heap: ${mem.usedHeapMb} MB / ${mem.maxHeapMb} MB • LowRAM=${mem.isLowRamDevice}")
                appendLine("System RAM: ${mem.freeSystemMb} MB free / ${mem.totalSystemMb} MB total")
                appendLine("Error: ${throwable::class.java.name}: ${throwable.message.orEmpty()}")
                appendLine()
                appendLine(sw.toString())
            }
            file.writeText(body)

            // Also mirror a copy into N Manager/Logs when accessible
            runCatching {
                val mirrorDir = NManagerStorage.logsDir(context)
                File(mirrorDir, file.name).writeText(body)
            }

            pruneOldLogs(dir)
            file
        }.getOrNull()
    }

    suspend fun listLogs(context: Context): List<CrashLogEntry> = withContext(Dispatchers.IO) {
        val dir = logsDir(context)
        dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension.equals("log", ignoreCase = true) }
            .sortedByDescending { it.lastModified() }
            .map { f ->
                val text = runCatching { f.readText() }.getOrDefault("")
                val errorLine = text.lineSequence().firstOrNull { it.startsWith("Error:") }?.removePrefix("Error:")?.trim()
                    ?: f.nameWithoutExtension
                CrashLogEntry(
                    file = f,
                    title = errorLine.ifBlank { f.name },
                    timestampMs = f.lastModified(),
                    sizeBytes = f.length(),
                    preview = text.take(MAX_PREVIEW_CHARS)
                )
            }
    }

    suspend fun clearAllLogs(context: Context): Int = withContext(Dispatchers.IO) {
        val files = logsDir(context).listFiles().orEmpty()
        var deleted = 0
        files.forEach { if (it.isFile && it.delete()) deleted++ }
        deleted
    }

    fun inspectMemory(context: Context): RuntimeMemorySnapshot {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxMb = (rt.maxMemory()) / (1024L * 1024L)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        val hasMi = runCatching { am?.getMemoryInfo(mi); am != null }.getOrDefault(false)
        return RuntimeMemorySnapshot(
            usedHeapMb = usedMb.coerceAtLeast(0L),
            maxHeapMb = maxMb.coerceAtLeast(1L),
            isLowRamDevice = runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false),
            freeSystemMb = if (hasMi) mi.availMem / (1024L * 1024L) else 0L,
            totalSystemMb = if (hasMi) mi.totalMem / (1024L * 1024L) else 0L
        )
    }

    /**
     * Cleans stale temporary cache artifacts older than [maxAgeMs] without touching active workspace outputs.
     */
    suspend fun cleanupStaleTempFiles(context: Context, maxAgeMs: Long = 24L * 60L * 60L * 1000L): Int =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cacheTargets = listOf(
                File(context.cacheDir, "picked_tools"),
                File(context.cacheDir, "drawer_picks"),
                File(context.cacheDir, "n_apk_editor_icons"),
                File(context.cacheDir, "n_apk_editor_inputs"),
                File(context.cacheDir, "protection_inputs"),
                File(context.cacheDir, "ocr_inputs"),
                File(context.cacheDir, "html_preview_tmp")
            )
            var removed = 0
            for (dir in cacheTargets) {
                if (!dir.exists() || !dir.isDirectory) continue
                dir.listFiles().orEmpty().forEach { f ->
                    if (now - f.lastModified() > maxAgeMs) {
                        val ok = runCatching { if (f.isDirectory) f.deleteRecursively() else f.delete() }.getOrDefault(false)
                        if (ok) removed++
                    }
                }
            }
            // Clean leftover .nedited_tmp_* or .nenc_step_* temp APKs
            runCatching {
                val edited = NManagerStorage.editedApkDir(context)
                val prot = NManagerStorage.protectedApkDir(context)
                listOf(edited, prot).forEach { dir ->
                    dir.listFiles().orEmpty().forEach { f ->
                        val isTemp = f.name.startsWith(".nedited_tmp_") || f.name.startsWith(".nenc_step_") || f.name.startsWith(".opt_")
                        if (isTemp && now - f.lastModified() > 60L * 60L * 1000L && f.delete()) removed++
                    }
                }
            }
            removed
        }

    private fun pruneOldLogs(dir: File) {
        val sorted = dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension.equals("log", ignoreCase = true) }
            .sortedByDescending { it.lastModified() }
        sorted.drop(MAX_LOG_FILES).forEach { runCatching { it.delete() } }
    }
}
