package com.niamo.nmanager.cleaner

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import com.niamo.nmanager.filesystem.NManagerStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

enum class CleanerFileCategory(val label: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    APKS("APKs"),
    ARCHIVES("Archives"),
    OTHER("Other")
}

data class ScannedFileItem(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val category: CleanerFileCategory,
    val isTempOrJunk: Boolean = false
)

data class FolderSizeEntry(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val fileCount: Int
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<ScannedFileItem>
)

data class SimilarPhotoGroup(
    val id: String,
    val files: List<ScannedFileItem>
)

data class CleanerScanSnapshot(
    val totalStorageBytes: Long,
    val availableStorageBytes: Long,
    val usedStorageBytes: Long,
    val scannedFilesCount: Int,
    val scannedFoldersCount: Int,
    val truncatedByLimit: Boolean,
    val categoryBytes: Map<CleanerFileCategory, Long>,
    val categoryCounts: Map<CleanerFileCategory, Int>,
    val topFolders: List<FolderSizeEntry>,
    val allFiles: List<ScannedFileItem>,
    val emptyFolders: List<String>,
    val tempFiles: List<ScannedFileItem>,
    val oldApks: List<ScannedFileItem>,
    val cacheLeftovers: List<ScannedFileItem>,
    val duplicateGroups: List<DuplicateGroup>,
    val similarPhotoGroups: List<SimilarPhotoGroup>,
    val whatsappStats: MessengerAnalysis,
    val telegramStats: MessengerAnalysis,
    val scannedAtMs: Long,
    val accessNote: String
)

data class MessengerAnalysis(
    val appName: String,
    val accessible: Boolean,
    val rootPaths: List<String>,
    val totalBytes: Long,
    val breakdown: Map<String, Long>,
    val files: List<ScannedFileItem>,
    val note: String
)

data class AppStorageEntry(
    val packageName: String,
    val appName: String,
    val apkSizeBytes: Long,
    val appDataBytes: Long?,
    val cacheBytes: Long?,
    val totalEstimatedBytes: Long,
    val lastUsedMs: Long?,
    val isPotentiallyUnused: Boolean,
    val isSystemApp: Boolean
)

data class CleanupHistoryEntry(
    val timestampMs: Long,
    val actionTitle: String,
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long,
    val backedUp: Boolean
) {
    fun formattedDate(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
}

data class DeleteBatchResult(
    val deletedPaths: List<String>,
    val failedPaths: List<Pair<String, String>>,
    val freedBytes: Long,
    val backupDirPath: String?
)

object NCleanerEngine {
    private const val MAX_SCAN_FILES = 10_000
    private const val MAX_SCAN_DEPTH = 7
    private const val PARTIAL_HASH_BYTES = 16 * 1024
    private const val MAX_HASH_DUPLICATE_SIZE = 250L * 1024L * 1024L
    private const val MAX_SIMILAR_PHOTOS_SAMPLE = 220
    private const val SIMILAR_HAMMING_THRESHOLD = 10
    private const val OLD_APK_AGE_MS = 7L * 24L * 60L * 60L * 1000L
    private const val UNUSED_APP_AGE_MS = 30L * 24L * 60L * 60L * 1000L

    private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    private val videoExts = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "m4v")
    private val audioExts = setOf("mp3", "wav", "aac", "flac", "ogg", "m4a", "opus", "wma")
    private val docExts = setOf("pdf", "doc", "docx", "txt", "md", "rtf", "xls", "xlsx", "ppt", "pptx", "csv", "xml", "json")
    private val archiveExts = setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "xz", "rar", "zst")
    private val tempExts = setOf("tmp", "temp", "bak", "old", "cache", "chk", "dmp")

    fun classifyExtension(fileName: String): CleanerFileCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in imageExts -> CleanerFileCategory.IMAGES
            ext in videoExts -> CleanerFileCategory.VIDEOS
            ext in audioExts -> CleanerFileCategory.AUDIO
            ext in docExts -> CleanerFileCategory.DOCUMENTS
            ext == "apk" || ext == "apks" || ext == "xapk" -> CleanerFileCategory.APKS
            ext in archiveExts -> CleanerFileCategory.ARCHIVES
            else -> CleanerFileCategory.OTHER
        }
    }

    fun isTempFile(file: File): Boolean {
        val lower = file.name.lowercase(Locale.ROOT)
        val ext = lower.substringAfterLast('.', "")
        return ext in tempExts || lower == "thumbs.db" || lower == ".ds_store" ||
            lower.endsWith(".log") && file.parentFile?.name?.lowercase(Locale.ROOT)?.contains("log") == true
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    suspend fun runFullScan(
        context: Context,
        onProgress: (String, Int) -> Unit = { _, _ -> }
    ): CleanerScanSnapshot = withContext(Dispatchers.IO) {
        val statPath = runCatching { Environment.getExternalStorageDirectory().absolutePath }
            .getOrElse { context.filesDir.absolutePath }
        val stat = runCatching { StatFs(statPath) }.getOrNull()
        val totalBytes = stat?.totalBytes ?: 0L
        val availBytes = stat?.availableBytes ?: 0L
        val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)

        val scanRoots = linkedSetOf<File>()
        val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        if (ext != null && ext.exists() && ext.canRead()) {
            scanRoots += ext
        }
        scanRoots += context.filesDir
        context.cacheDir?.let { scanRoots += it }
        context.externalCacheDir?.let { scanRoots += it }
        NManagerStorage.ensureStructure(context).rootDir.let { scanRoots += it }

        val files = ArrayList<ScannedFileItem>(512)
        val folderBytes = HashMap<String, Long>()
        val folderCounts = HashMap<String, Int>()
        val emptyFolders = ArrayList<String>()
        val tempFiles = ArrayList<ScannedFileItem>()
        val oldApks = ArrayList<ScannedFileItem>()
        val cacheLeftovers = ArrayList<ScannedFileItem>()
        val categoryBytes = CleanerFileCategory.entries.associateWith { 0L }.toMutableMap()
        val categoryCounts = CleanerFileCategory.entries.associateWith { 0 }.toMutableMap()
        val seenPaths = HashSet<String>()
        var foldersVisited = 0
        var truncated = false
        val now = System.currentTimeMillis()

        onProgress("Scanning accessible storage…", 10)

        fun walk(dir: File, depth: Int) {
            if (truncated || depth > MAX_SCAN_DEPTH) return
            val children = dir.listFiles() ?: return
            foldersVisited++
            if (children.isEmpty() && depth > 0 && dir.canWrite() && !dir.absolutePath.startsWith(context.filesDir.absolutePath)) {
                emptyFolders += dir.absolutePath
                return
            }
            val isCacheDir = dir.name.equals("cache", ignoreCase = true) ||
                dir.absolutePath.contains("/cache/", ignoreCase = true) ||
                dir.absolutePath.contains("/.cache", ignoreCase = true)
            for (child in children) {
                if (files.size >= MAX_SCAN_FILES) {
                    truncated = true
                    break
                }
                if (child.isDirectory) {
                    // Skip /Android/data and /Android/obb unless readable (Scoped Storage)
                    if (child.name == "data" && child.parentFile?.name == "Android" && !child.canRead()) continue
                    if (child.name == "obb" && child.parentFile?.name == "Android" && !child.canRead()) continue
                    walk(child, depth + 1)
                } else if (child.isFile) {
                    val canonical = child.absolutePath
                    if (!seenPaths.add(canonical)) continue
                    val size = child.length().coerceAtLeast(0L)
                    val modified = child.lastModified()
                    val cat = classifyExtension(child.name)
                    val temp = isTempFile(child)
                    val item = ScannedFileItem(canonical, child.name, size, modified, cat, temp)
                    files += item
                    categoryBytes[cat] = (categoryBytes[cat] ?: 0L) + size
                    categoryCounts[cat] = (categoryCounts[cat] ?: 0) + 1
                    val parent = child.parentFile?.absolutePath ?: dir.absolutePath
                    folderBytes[parent] = (folderBytes[parent] ?: 0L) + size
                    folderCounts[parent] = (folderCounts[parent] ?: 0) + 1

                    if (temp) tempFiles += item
                    if (cat == CleanerFileCategory.APKS && (now - modified) > OLD_APK_AGE_MS) oldApks += item
                    if (isCacheDir && size > 0L) cacheLeftovers += item
                }
            }
            if (foldersVisited % 60 == 0) {
                onProgress("Indexed ${files.size} files…", 28)
            }
        }

        for (root in scanRoots) {
            coroutineContext.ensureActive()
            walk(root, 0)
        }

        onProgress("Finding exact duplicates…", 50)
        val duplicates = findExactDuplicates(files)

        onProgress("Finding similar photos…", 72)
        val similarPhotos = findSimilarPhotos(files)

        onProgress("Analyzing WhatsApp & Telegram…", 88)
        val wa = analyzeMessenger(
            appName = "WhatsApp",
            candidates = listOfNotNull(
                ext?.let { File(it, "Android/media/com.whatsapp/WhatsApp") },
                ext?.let { File(it, "WhatsApp") },
                ext?.let { File(it, "Android/media/com.whatsapp.w4b/WhatsApp Business") }
            )
        )
        val tg = analyzeMessenger(
            appName = "Telegram",
            candidates = listOfNotNull(
                ext?.let { File(it, "Android/media/org.telegram.messenger/Telegram") },
                ext?.let { File(it, "Telegram") },
                ext?.let { File(it, "Pictures/Telegram") },
                ext?.let { File(it, "Movies/Telegram") },
                ext?.let { File(it, "Download/Telegram") }
            )
        )

        val topFolders = folderBytes.entries
            .sortedByDescending { it.value }
            .take(24)
            .map { (path, bytes) ->
                FolderSizeEntry(path, File(path).name.ifBlank { path }, bytes, folderCounts[path] ?: 0)
            }

        val accessNote = if (ext != null && ext.canRead()) {
            if (truncated) "Scanned first $MAX_SCAN_FILES accessible files for low-end device speed."
            else "Scanned accessible storage respecting Android Scoped Storage rules."
        } else {
            "Limited storage access: grant All Files Access in Settings to scan shared media & messenger folders."
        }

        onProgress("Complete", 100)
        CleanerScanSnapshot(
            totalStorageBytes = totalBytes,
            availableStorageBytes = availBytes,
            usedStorageBytes = usedBytes,
            scannedFilesCount = files.size,
            scannedFoldersCount = foldersVisited,
            truncatedByLimit = truncated,
            categoryBytes = categoryBytes,
            categoryCounts = categoryCounts,
            topFolders = topFolders,
            allFiles = files,
            emptyFolders = emptyFolders.take(300),
            tempFiles = tempFiles.sortedByDescending { it.sizeBytes },
            oldApks = oldApks.sortedByDescending { it.sizeBytes },
            cacheLeftovers = cacheLeftovers.sortedByDescending { it.sizeBytes },
            duplicateGroups = duplicates,
            similarPhotoGroups = similarPhotos,
            whatsappStats = wa,
            telegramStats = tg,
            scannedAtMs = now,
            accessNote = accessNote
        )
    }

    private suspend fun findExactDuplicates(files: List<ScannedFileItem>): List<DuplicateGroup> {
        val candidatesBySize = files
            .filter { it.sizeBytes in 1024L..MAX_HASH_DUPLICATE_SIZE }
            .groupBy { it.sizeBytes }
            .filterValues { it.size >= 2 }

        val result = ArrayList<DuplicateGroup>()
        for ((size, group) in candidatesBySize) {
            coroutineContext.ensureActive()
            val byPartial = group.groupBy { item ->
                runCatching { sha256Partial(File(item.path)) }.getOrNull()
            }.filter { (k, v) -> k != null && v.size >= 2 }

            for ((_, partialMatches) in byPartial) {
                val byFull = partialMatches.groupBy { item ->
                    runCatching { sha256Full(File(item.path)) }.getOrNull()
                }.filter { (k, v) -> k != null && v.size >= 2 }
                for ((fullHash, exact) in byFull) {
                    if (fullHash != null) {
                        result += DuplicateGroup(fullHash, size, exact.sortedBy { it.lastModifiedMs })
                    }
                }
            }
        }
        return result.sortedByDescending { it.sizeBytes * (it.files.size - 1) }.take(80)
    }

    private suspend fun findSimilarPhotos(files: List<ScannedFileItem>): List<SimilarPhotoGroup> {
        val photos = files
            .filter { it.category == CleanerFileCategory.IMAGES && it.sizeBytes in 4096L..(30L * 1024L * 1024L) }
            .sortedByDescending { it.lastModifiedMs }
            .take(MAX_SIMILAR_PHOTOS_SAMPLE)

        val hashed = ArrayList<Pair<ScannedFileItem, Long>>()
        for (photo in photos) {
            coroutineContext.ensureActive()
            val hash = runCatching { computeAverageHash(File(photo.path)) }.getOrNull() ?: continue
            hashed += photo to hash
        }

        val used = BooleanArray(hashed.size)
        val groups = ArrayList<SimilarPhotoGroup>()
        for (i in hashed.indices) {
            if (used[i]) continue
            val members = ArrayList<ScannedFileItem>()
            members += hashed[i].first
            used[i] = true
            for (j in i + 1 until hashed.size) {
                if (used[j]) continue
                if (hammingDistance(hashed[i].second, hashed[j].second) <= SIMILAR_HAMMING_THRESHOLD) {
                    members += hashed[j].first
                    used[j] = true
                }
            }
            if (members.size >= 2) {
                groups += SimilarPhotoGroup("sim_${i}_${hashed[i].first.name}", members)
            }
        }
        return groups.take(40)
    }

    private fun computeAverageHash(file: File): Long? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 64 && bounds.outHeight / sample > 64) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val small = Bitmap.createScaledBitmap(bmp, 8, 8, true)
        if (small != bmp) bmp.recycle()
        val pixels = IntArray(64)
        small.getPixels(pixels, 0, 8, 0, 0, 8, 8)
        small.recycle()
        var sum = 0L
        val lum = IntArray(64) { idx ->
            val p = pixels[idx]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val y = (r * 299 + g * 587 + b * 114) / 1000
            sum += y
            y
        }
        val avg = sum / 64
        var hash = 0L
        for (idx in 0 until 64) {
            if (lum[idx] >= avg) hash = hash or (1L shl idx)
        }
        return hash
    }

    private fun analyzeMessenger(appName: String, candidates: List<File>): MessengerAnalysis {
        val foundRoots = candidates.filter { it.exists() && it.canRead() }
        if (foundRoots.isEmpty()) {
            return MessengerAnalysis(
                appName = appName,
                accessible = false,
                rootPaths = emptyList(),
                totalBytes = 0L,
                breakdown = emptyMap(),
                files = emptyList(),
                note = "No accessible $appName folder found. On Android 11+, Scoped Storage restricts access unless All Files Access is granted or the app isn't installed."
            )
        }
        val breakdown = LinkedHashMap<String, Long>()
        val items = ArrayList<ScannedFileItem>()
        var total = 0L
        fun scanMessengerDir(dir: File, label: String, depth: Int) {
            if (depth > 4 || items.size >= 1500) return
            val children = dir.listFiles() ?: return
            for (c in children) {
                if (c.isDirectory) {
                    val subLabel = if (depth == 0) c.name else label
                    scanMessengerDir(c, subLabel, depth + 1)
                } else if (c.isFile) {
                    val sz = c.length().coerceAtLeast(0L)
                    total += sz
                    breakdown[label] = (breakdown[label] ?: 0L) + sz
                    items += ScannedFileItem(c.absolutePath, c.name, sz, c.lastModified(), classifyExtension(c.name))
                }
            }
        }
        for (root in foundRoots) {
            scanMessengerDir(root, "Root", 0)
        }
        return MessengerAnalysis(
            appName = appName,
            accessible = true,
            rootPaths = foundRoots.map { it.absolutePath },
            totalBytes = total,
            breakdown = breakdown.entries.sortedByDescending { it.value }.associate { it.key to it.value },
            files = items.sortedByDescending { it.sizeBytes }.take(120),
            note = "Analyzed ${items.size} accessible $appName files."
        )
    }

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openAppInfo(context: Context, packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun promptUninstall(context: Context, packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    suspend fun loadAppStorageEntries(context: Context): Pair<Boolean, List<AppStorageEntry>> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val usageGranted = hasUsageAccess(context)
            val now = System.currentTimeMillis()
            val lastUsedMap = HashMap<String, Long>()
            if (usageGranted) {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                val stats = runCatching {
                    usm?.queryUsageStats(UsageStatsManager.INTERVAL_MONTHLY, now - 90L * 24L * 3600L * 1000L, now)
                }.getOrNull().orEmpty()
                for (st in stats) {
                    val prev = lastUsedMap[st.packageName] ?: 0L
                    if (st.lastTimeUsed > prev) lastUsedMap[st.packageName] = st.lastTimeUsed
                }
            }

            val ssm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            } else null

            @Suppress("DEPRECATION")
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            val entries = apps.mapNotNull { info ->
                runCatching {
                    val label = pm.getApplicationLabel(info).toString()
                    val apkSize = runCatching { File(info.sourceDir).length() }.getOrDefault(0L)
                    val isSystem = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                    var dataBytes: Long? = null
                    var cacheBytes: Long? = null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ssm != null && usageGranted) {
                        val st = runCatching {
                            ssm.queryStatsForPackage(info.storageUuid, info.packageName, Process.myUserHandle())
                        }.getOrNull()
                        if (st != null) {
                            dataBytes = st.dataBytes
                            cacheBytes = st.cacheBytes
                        }
                    }
                    val lastUsed = lastUsedMap[info.packageName]?.takeIf { it > 0L }
                    val unused = usageGranted && !isSystem && (lastUsed == null || (now - lastUsed) > UNUSED_APP_AGE_MS)
                    val totalEst = apkSize + (dataBytes ?: 0L)
                    AppStorageEntry(
                        packageName = info.packageName,
                        appName = label,
                        apkSizeBytes = apkSize,
                        appDataBytes = dataBytes,
                        cacheBytes = cacheBytes,
                        totalEstimatedBytes = totalEst,
                        lastUsedMs = lastUsed,
                        isPotentiallyUnused = unused,
                        isSystemApp = isSystem
                    )
                }.getOrNull()
            }.sortedByDescending { it.totalEstimatedBytes }
            usageGranted to entries
        }

    suspend fun deletePathsSafely(
        context: Context,
        paths: Collection<String>,
        backupBeforeDelete: Boolean
    ): DeleteBatchResult = withContext(Dispatchers.IO) {
        val deleted = ArrayList<String>()
        val failed = ArrayList<Pair<String, String>>()
        var freed = 0L
        var backupDir: File? = null
        if (backupBeforeDelete) {
            backupDir = File(NManagerStorage.backupsDir(context), "CleanerUndo_${System.currentTimeMillis()}").apply { mkdirs() }
        }
        for (p in paths.distinct()) {
            coroutineContext.ensureActive()
            val f = File(p)
            if (!f.exists()) {
                failed += p to "File no longer exists"
                continue
            }
            val size = if (f.isFile) f.length() else 0L
            try {
                if (backupDir != null && f.isFile && size <= 50L * 1024L * 1024L) {
                    val dest = File(backupDir, "${System.nanoTime()}_${f.name}")
                    f.copyTo(dest, overwrite = true)
                }
                val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
                if (ok) {
                    deleted += p
                    freed += size
                } else {
                    failed += p to "Permission denied or file in use"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                failed += p to (t.message ?: "Delete failed")
            }
        }
        DeleteBatchResult(deleted, failed, freed, backupDir?.takeIf { it.listFiles()?.isNotEmpty() == true }?.absolutePath)
    }

    private fun sha256Partial(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { inp ->
            val buf = ByteArray(PARTIAL_HASH_BYTES)
            val n = inp.read(buf)
            if (n > 0) md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Full(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { inp ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun encodeHistory(list: List<CleanupHistoryEntry>): String = buildJsonArray {
        list.take(50).forEach { e ->
            add(buildJsonObject {
                put("ts", e.timestampMs)
                put("title", e.actionTitle)
                put("deleted", e.deletedCount)
                put("failed", e.failedCount)
                put("freed", e.freedBytes)
                put("backedUp", e.backedUp)
            })
        }
    }.toString()

    fun decodeHistory(json: String?): List<CleanupHistoryEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                CleanupHistoryEntry(
                    timestampMs = o["ts"]?.jsonPrimitive?.longOrNull ?: 0L,
                    actionTitle = o["title"]?.jsonPrimitive?.contentOrNull ?: "Cleanup",
                    deletedCount = o["deleted"]?.jsonPrimitive?.intOrNull ?: 0,
                    failedCount = o["failed"]?.jsonPrimitive?.intOrNull ?: 0,
                    freedBytes = o["freed"]?.jsonPrimitive?.longOrNull ?: 0L,
                    backedUp = o["backedUp"]?.jsonPrimitive?.contentOrNull == "true"
                )
            }
        }.getOrDefault(emptyList())
    }
}
