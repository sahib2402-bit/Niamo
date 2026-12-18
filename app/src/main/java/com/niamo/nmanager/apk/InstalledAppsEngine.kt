package com.niamo.nmanager.apk

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class AppFilterMode(val label: String) {
    ALL("All Apps"),
    USER("User Apps"),
    SYSTEM("System Apps")
}

enum class AppSortMode(val label: String) {
    NAME("App Name"),
    PACKAGE("Package Name"),
    SIZE("Installed Size"),
    UPDATED("Last Updated"),
    VERSION("Version Code")
}

data class SplitApkPart(
    val splitName: String,
    val file: File,
    val sizeBytes: Long
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean,
    val baseApkFile: File,
    val baseSizeBytes: Long,
    val splitApks: List<SplitApkPart>,
    val totalSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val minSdk: Int?,
    val targetSdk: Int,
    val uid: Int? = null
)

data class ApkExtractProgress(
    val currentFileName: String,
    val completedFiles: Int,
    val totalFiles: Int,
    val bytesCopied: Long,
    val totalBytes: Long,
    val outputSummaryPath: String = "",
    val isFinished: Boolean = false
)

object InstalledAppsEngine {

    suspend fun loadInstalledApps(context: Context): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }

        packages.mapNotNull { pkg ->
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val sourcePath = appInfo.sourceDir ?: appInfo.publicSourceDir ?: return@mapNotNull null
            val baseFile = File(sourcePath)
            val baseSize = if (baseFile.exists()) baseFile.length() else 0L

            val splitPaths = appInfo.splitSourceDirs ?: emptyArray()
            val splitNames = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appInfo.splitNames ?: emptyArray()
            } else emptyArray()

            val splits = splitPaths.mapIndexed { idx, path ->
                val f = File(path)
                val sName = splitNames.getOrNull(idx) ?: f.nameWithoutExtension
                SplitApkPart(
                    splitName = sName,
                    file = f,
                    sizeBytes = if (f.exists()) f.length() else 0L
                )
            }

            val flags = appInfo.flags
            val isSys = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSys = (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg.packageName)
            val minSdkVal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else null

            InstalledAppInfo(
                packageName = pkg.packageName,
                appName = label.ifBlank { pkg.packageName },
                versionName = pkg.versionName ?: "—",
                versionCode = PackageInfoCompat.getLongVersionCode(pkg),
                isSystemApp = isSys,
                isUpdatedSystemApp = isUpdatedSys,
                baseApkFile = baseFile,
                baseSizeBytes = baseSize,
                splitApks = splits,
                totalSizeBytes = baseSize + splits.sumOf { it.sizeBytes },
                firstInstallTime = pkg.firstInstallTime,
                lastUpdateTime = pkg.lastUpdateTime,
                minSdk = minSdkVal,
                targetSdk = appInfo.targetSdkVersion,
                uid = appInfo.uid
            )
        }.sortedBy { it.appName.lowercase() }
    }

    suspend fun findByPackage(context: Context, packageName: String): InstalledAppInfo? = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val pkg = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull() ?: return@withContext null

        val appInfo = pkg.applicationInfo ?: return@withContext null
        val sourcePath = appInfo.sourceDir ?: appInfo.publicSourceDir ?: return@withContext null
        val baseFile = File(sourcePath)
        val baseSize = if (baseFile.exists()) baseFile.length() else 0L
        val splitPaths = appInfo.splitSourceDirs ?: emptyArray()
        val splitNames = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appInfo.splitNames ?: emptyArray()
        } else emptyArray()
        val splits = splitPaths.mapIndexed { idx, path ->
            val f = File(path)
            SplitApkPart(splitNames.getOrNull(idx) ?: f.nameWithoutExtension, f, if (f.exists()) f.length() else 0L)
        }
        val flags = appInfo.flags
        InstalledAppInfo(
            packageName = pkg.packageName,
            appName = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg.packageName),
            versionName = pkg.versionName ?: "—",
            versionCode = PackageInfoCompat.getLongVersionCode(pkg),
            isSystemApp = (flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            isUpdatedSystemApp = (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
            baseApkFile = baseFile,
            baseSizeBytes = baseSize,
            splitApks = splits,
            totalSizeBytes = baseSize + splits.sumOf { it.sizeBytes },
            firstInstallTime = pkg.firstInstallTime,
            lastUpdateTime = pkg.lastUpdateTime,
            minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else null,
            targetSdk = appInfo.targetSdkVersion,
            uid = appInfo.uid
        )
    }

    fun loadAppIconBitmap(context: Context, packageName: String): Bitmap? {
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable)
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) return drawable.bitmap
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun filterAndSort(
        apps: List<InstalledAppInfo>,
        filterMode: AppFilterMode,
        sortMode: AppSortMode,
        ascending: Boolean,
        query: String
    ): List<InstalledAppInfo> {
        val filtered = apps.filter { app ->
            val matchesFilter = when (filterMode) {
                AppFilterMode.ALL -> true
                AppFilterMode.USER -> !app.isSystemApp || app.isUpdatedSystemApp
                AppFilterMode.SYSTEM -> app.isSystemApp
            }
            val matchesQuery = query.isBlank() ||
                app.appName.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }

        val comparator: Comparator<InstalledAppInfo> = when (sortMode) {
            AppSortMode.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.appName }
            AppSortMode.PACKAGE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.packageName }
            AppSortMode.SIZE -> compareBy { it.totalSizeBytes }
            AppSortMode.UPDATED -> compareBy { it.lastUpdateTime }
            AppSortMode.VERSION -> compareBy { it.versionCode }
        }
        return if (ascending) filtered.sortedWith(comparator) else filtered.sortedWith(comparator.reversed())
    }

    fun extractApksToLocalDir(
        sourceFiles: List<Pair<String, File>>,
        destDir: File
    ): Flow<ApkExtractProgress> = flow {
        require(sourceFiles.isNotEmpty()) { "No APK files selected for extraction" }
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IllegalStateException("Cannot create output directory: ${destDir.absolutePath}")
        }
        if (!destDir.canWrite()) {
            throw SecurityException("Output directory is not writable: ${destDir.absolutePath}")
        }

        val totalBytes = sourceFiles.sumOf { (_, f) -> f.length().coerceAtLeast(0L) }.coerceAtLeast(1L)
        var copiedTotal = 0L

        sourceFiles.forEachIndexed { idx, (targetName, srcFile) ->
            currentCoroutineContext().ensureActive()
            if (!srcFile.exists() || !srcFile.canRead()) {
                throw SecurityException("Cannot read APK file: ${srcFile.absolutePath}")
            }
            val outFile = File(destDir, targetName)
            outFile.parentFile?.mkdirs()
            val buf = ByteArray(32 * 1024)
            FileInputStream(srcFile).use { input ->
                FileOutputStream(outFile).use { output ->
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        currentCoroutineContext().ensureActive()
                        output.write(buf, 0, read)
                        copiedTotal += read
                        emit(
                            ApkExtractProgress(
                                currentFileName = targetName,
                                completedFiles = idx,
                                totalFiles = sourceFiles.size,
                                bytesCopied = copiedTotal,
                                totalBytes = totalBytes,
                                outputSummaryPath = destDir.absolutePath
                            )
                        )
                    }
                }
            }
        }

        val summaryOut = if (sourceFiles.size == 1) {
            File(destDir, sourceFiles.first().first).absolutePath
        } else {
            File(destDir, "split_apks_info.txt").writeText(
                buildString {
                    appendLine("Extracted APK Bundle (${sourceFiles.size} files)")
                    appendLine("Note: Split APKs require all split packages (or Bundle installer) rather than a single standalone APK.")
                    sourceFiles.forEach { (name, f) ->
                        appendLine("- $name (${f.length()} bytes)")
                    }
                }
            )
            destDir.absolutePath
        }

        emit(
            ApkExtractProgress(
                currentFileName = "Extraction Complete",
                completedFiles = sourceFiles.size,
                totalFiles = sourceFiles.size,
                bytesCopied = totalBytes,
                totalBytes = totalBytes,
                outputSummaryPath = summaryOut,
                isFinished = true
            )
        )
    }.flowOn(Dispatchers.IO)

    fun extractApksToSafDir(
        context: Context,
        sourceFiles: List<Pair<String, File>>,
        treeUri: Uri
    ): Flow<ApkExtractProgress> = flow {
        require(sourceFiles.isNotEmpty()) { "No APK files selected for extraction" }
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Unable to access selected SAF folder")
        val totalBytes = sourceFiles.sumOf { (_, f) -> f.length().coerceAtLeast(0L) }.coerceAtLeast(1L)
        var copiedTotal = 0L

        sourceFiles.forEachIndexed { idx, (targetName, srcFile) ->
            currentCoroutineContext().ensureActive()
            if (!srcFile.exists() || !srcFile.canRead()) {
                throw SecurityException("Cannot read APK file: ${srcFile.absolutePath}")
            }
            rootDoc.findFile(targetName)?.delete()
            val outDoc = rootDoc.createFile("application/vnd.android.package-archive", targetName)
                ?: throw IllegalStateException("Unable to create SAF file: $targetName")

            val buf = ByteArray(32 * 1024)
            FileInputStream(srcFile).use { input ->
                context.contentResolver.openOutputStream(outDoc.uri)?.use { output ->
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        currentCoroutineContext().ensureActive()
                        output.write(buf, 0, read)
                        copiedTotal += read
                        emit(
                            ApkExtractProgress(
                                currentFileName = targetName,
                                completedFiles = idx,
                                totalFiles = sourceFiles.size,
                                bytesCopied = copiedTotal,
                                totalBytes = totalBytes,
                                outputSummaryPath = rootDoc.name ?: treeUri.toString()
                            )
                        )
                    }
                } ?: throw IllegalStateException("Unable to write to SAF URI")
            }
        }

        emit(
            ApkExtractProgress(
                currentFileName = "Extraction Complete",
                completedFiles = sourceFiles.size,
                totalFiles = sourceFiles.size,
                bytesCopied = totalBytes,
                totalBytes = totalBytes,
                outputSummaryPath = "${rootDoc.name ?: "SAF Folder"} (${sourceFiles.size} file(s))",
                isFinished = true
            )
        )
    }.flowOn(Dispatchers.IO)

    suspend fun prepareShareableApkCopy(context: Context, sourceApk: File, label: String): File =
        withContext(Dispatchers.IO) {
            val safeName = label.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val cacheDir = File(context.cacheDir, "shared_apks").apply { mkdirs() }
            val out = File(cacheDir, "$safeName.apk")
            sourceApk.copyTo(out, overwrite = true)
            out
        }
}
