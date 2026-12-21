package com.niamo.nmanager.apk

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.niamo.nmanager.resources.ArscIconAndLabelPatcher
import com.niamo.nmanager.resources.AxmlParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

enum class IconSourceKind {
    DIRECT_RASTER,
    PACKAGE_MANAGER,
    NONE
}

data class ResolvedApkIcon(
    val bitmap: Bitmap?,
    val sourceKind: IconSourceKind,
    val entryPath: String? = null,
    val manifestIconResIds: Set<Int> = emptySet(),
    val resolvedPaths: List<String> = emptyList(),
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val diagnostic: String? = null
)

data class IconSimilarityReport(
    val similarityPercent: Double,
    val meanAbsoluteError: Double, // 0.0 (identical) .. 1.0 (completely opposite)
    val matches: Boolean,
    val expectedSize: String,
    val actualSize: String,
    val summary: String
)

/**
 * Versioned icon cache keyed by canonical path, lastModified timestamp, and file size so rebuilt
 * or overwritten APKs never display a stale launcher icon in File Manager or dialogs.
 */
object ApkIconCache {
    private val cache = android.util.LruCache<String, Bitmap>(80)

    private fun keyFor(file: File): String = "${file.absolutePath}|${file.lastModified()}|${file.length()}"

    fun get(file: File): Bitmap? = cache.get(keyFor(file))

    fun put(file: File, bitmap: Bitmap) {
        cache.put(keyFor(file), bitmap)
    }

    fun invalidate(apkPath: String) {
        val prefix = "$apkPath|"
        val snapshot = cache.snapshot().keys.toList()
        for (k in snapshot) {
            if (k == apkPath || k.startsWith(prefix)) {
                cache.remove(k)
            }
        }
    }

    fun clear() {
        cache.evictAll()
    }
}

/**
 * Shared, accurate launcher icon extractor, aspect-ratio-preserving scaler, EXIF normalizer,
 * and pixel-level similarity verifier for N APK Editor, APK Information Dialog, and File Manager.
 */
object ApkLauncherIconResolver {
    val RASTER_EXTS = setOf("png", "webp", "jpg", "jpeg")

    private const val MIN_RENDER_SIZE_PX = 192
    private const val COMPARE_GRID = 32
    // Mean absolute error threshold (0..1) and minimum similarity % required to confirm icon match.
    private const val MATCH_SIMILARITY_THRESHOLD = 82.0
    private const val MATCH_MAX_MAE = 0.18

    /**
     * Extracts the real launcher icon directly from an APK file on disk without relying on stale
     * caches or tiny drawable intrinsic sizes. Prefers the highest-resolution raster entry referenced
     * by `AndroidManifest.xml` -> `resources.arsc`, and falls back to `PackageManager` rendered at
     * a crisp minimum resolution (`>= 192px`).
     */
    fun extractBestIconFromApk(
        context: Context,
        apkFile: File,
        preferDirectRaster: Boolean = true
    ): ResolvedApkIcon {
        if (!apkFile.exists() || !apkFile.isFile) {
            return ResolvedApkIcon(null, IconSourceKind.NONE, diagnostic = "APK file not found.")
        }

        var manifestIconIds: Set<Int> = emptySet()
        val resolvedPaths = linkedSetOf<String>()
        var bestRasterPath: String? = null
        var bestRasterBmp: Bitmap? = null

        runCatching {
            ZipFile(apkFile).use { zip ->
                val manifestBytes = zip.getEntry("AndroidManifest.xml")?.let {
                    zip.getInputStream(it).use { s -> s.readBytes() }
                }
                val arscBytes = zip.getEntry("resources.arsc")?.let {
                    zip.getInputStream(it).use { s -> s.readBytes() }
                }

                if (manifestBytes != null) {
                    val targets = ArscIconAndLabelPatcher.extractManifestTargetResources(manifestBytes)
                    manifestIconIds = targets.allIconResIds

                    // 1. Direct literal raster paths declared in AndroidManifest.xml (rare legacy APKs)
                    targets.appIconRawPaths.forEach { p ->
                        val norm = p.replace('\\', '/')
                        if (isRasterPath(norm) && zip.getEntry(norm) != null) {
                            resolvedPaths += norm
                        }
                    }

                    // 2. Resolve exact ARSC resource IDs across all configs
                    if (arscBytes != null && manifestIconIds.isNotEmpty()) {
                        val allSnaps = ArscIconAndLabelPatcher.resolveEntriesForResIds(arscBytes, manifestIconIds)
                        allSnaps.values.flatten().forEach { snap ->
                            val path = snap.stringValue?.replace('\\', '/') ?: return@forEach
                            if (path.isNotBlank()) {
                                resolvedPaths += path
                            }
                        }
                    }
                }

                // Score candidate raster entries by pixel area & density bucket hint
                val rasterCandidates = resolvedPaths
                    .filter { isRasterPath(it) && zip.getEntry(it) != null }
                    .distinct()

                if (preferDirectRaster && rasterCandidates.isNotEmpty()) {
                    var bestScore = -1L
                    for (path in rasterCandidates) {
                        val entry = zip.getEntry(path) ?: continue
                        val bytes = zip.getInputStream(entry).use { it.readBytes() }
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                        val score = scoreRasterCandidate(path, bmp.width, bmp.height)
                        if (score > bestScore) {
                            bestRasterBmp?.recycle()
                            bestRasterBmp = bmp
                            bestRasterPath = path
                            bestScore = score
                        } else {
                            bmp.recycle()
                        }
                    }
                }
            }
        }

        val finalRaster = bestRasterBmp
        if (finalRaster != null && bestRasterPath != null) {
            return ResolvedApkIcon(
                bitmap = finalRaster,
                sourceKind = IconSourceKind.DIRECT_RASTER,
                entryPath = bestRasterPath,
                manifestIconResIds = manifestIconIds,
                resolvedPaths = resolvedPaths.toList(),
                widthPx = finalRaster.width,
                heightPx = finalRaster.height
            )
        }

        // 3. Fall back to Android PackageManager archive loader (renders adaptive/vector icons crisply)
        val pmIcon = loadViaPackageManager(context, apkFile)
        if (pmIcon != null) {
            return ResolvedApkIcon(
                bitmap = pmIcon,
                sourceKind = IconSourceKind.PACKAGE_MANAGER,
                entryPath = resolvedPaths.firstOrNull(),
                manifestIconResIds = manifestIconIds,
                resolvedPaths = resolvedPaths.toList(),
                widthPx = pmIcon.width,
                heightPx = pmIcon.height
            )
        }

        // 4. Last resort: decode any raster candidate if preferDirectRaster was false
        if (!preferDirectRaster) {
            return extractBestIconFromApk(context, apkFile, preferDirectRaster = true)
        }

        return ResolvedApkIcon(
            bitmap = null,
            sourceKind = IconSourceKind.NONE,
            manifestIconResIds = manifestIconIds,
            resolvedPaths = resolvedPaths.toList(),
            diagnostic = "Could not extract launcher icon from APK."
        )
    }

    /**
     * Reads raw bytes of an image, checks EXIF orientation, preserves full quality & aspect ratio,
     * and writes a lossless PNG file into cache (no unwanted cropping, tinting, or blurring).
     */
    fun decodeNormalizedImageBytes(rawBytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "Selected file is not a supported image format (use PNG, JPEG, or WEBP)."
        }

        // Avoid destructive downsampling unless image is genuinely huge (> 2048px)
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            ?: error("Unable to decode selected image.")

        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(rawBytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        return applyExifOrientation(decoded, orientation)
    }

    /**
     * Renders `source` onto a crisp `sizePx x sizePx` ARGB_8888 canvas while preserving the exact
     * aspect ratio (no stretching, cropping, tinting, gradients, or overlays).
     */
    fun renderSquarePreservingAspect(source: Bitmap, sizePx: Int): Bitmap {
        val target = sizePx.coerceAtLeast(1)
        val safeSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else source
        try {
            if (safeSource.width == target && safeSource.height == target && safeSource.config == Bitmap.Config.ARGB_8888) {
                return safeSource.copy(Bitmap.Config.ARGB_8888, false)
            }
            val scale = min(target.toFloat() / safeSource.width.toFloat(), target.toFloat() / safeSource.height.toFloat())
            val drawW = (safeSource.width * scale).roundToInt().coerceIn(1, target)
            val drawH = (safeSource.height * scale).roundToInt().coerceIn(1, target)
            val scaled = if (safeSource.width == drawW && safeSource.height == drawH) {
                safeSource
            } else {
                Bitmap.createScaledBitmap(safeSource, drawW, drawH, true)
            }
            val argbScaled = if (scaled.config == Bitmap.Config.ARGB_8888) {
                scaled
            } else {
                scaled.copy(Bitmap.Config.ARGB_8888, false).also {
                    if (scaled !== safeSource) scaled.recycle()
                }
            }
            val out = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
            val left = (target - drawW) / 2
            val top = (target - drawH) / 2
            val pixels = IntArray(drawW * drawH)
            argbScaled.getPixels(pixels, 0, drawW, 0, 0, drawW, drawH)
            out.setPixels(pixels, 0, drawW, left, top, drawW, drawH)
            if (argbScaled !== safeSource) argbScaled.recycle()
            return out
        } finally {
            if (safeSource !== source) safeSource.recycle()
        }
    }

    fun encodeSquarePngBytes(source: Bitmap, sizePx: Int): ByteArray {
        val fitted = renderSquarePreservingAspect(source, sizePx)
        val baos = ByteArrayOutputStream()
        fitted.compress(Bitmap.CompressFormat.PNG, 100, baos)
        fitted.recycle()
        return baos.toByteArray()
    }

    fun encodeMatchingFormatBytes(source: Bitmap, origEntryBytes: ByteArray, entryName: String): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(origEntryBytes, 0, origEntryBytes.size, bounds)
        val targetSize = maxOf(bounds.outWidth.takeIf { it > 0 } ?: 192, bounds.outHeight.takeIf { it > 0 } ?: 192)
            .coerceIn(48, 512)
        val fitted = renderSquarePreservingAspect(source, targetSize)
        val baos = ByteArrayOutputStream()
        val ext = entryName.substringAfterLast('.', "png").lowercase(Locale.ROOT)
        when (ext) {
            "jpg", "jpeg" -> {
                // JPEG has no alpha channel; fill clean white only for legacy JPEG targets
                val opaque = Bitmap.createBitmap(fitted.width, fitted.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(opaque)
                c.drawColor(Color.WHITE)
                c.drawBitmap(fitted, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                opaque.compress(Bitmap.CompressFormat.JPEG, 96, baos)
                opaque.recycle()
            }
            "webp" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitted.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, baos)
                } else {
                    @Suppress("DEPRECATION")
                    fitted.compress(Bitmap.CompressFormat.WEBP, 100, baos)
                }
            }
            else -> fitted.compress(Bitmap.CompressFormat.PNG, 100, baos)
        }
        fitted.recycle()
        return baos.toByteArray()
    }

    /**
     * Converts any Android `Drawable` into a crisp ARGB_8888 bitmap, avoiding tiny 1x1 / 2x2
     * blurred results from `GradientDrawable`, `ColorDrawable`, or `AdaptiveIconDrawable`.
     */
    fun drawableToCrispBitmap(drawable: Drawable, minSizePx: Int = MIN_RENDER_SIZE_PX): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val bmp = drawable.bitmap
            if (bmp.width >= 32 && bmp.height >= 32) {
                return bmp.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
        val rawW = drawable.intrinsicWidth
        val rawH = drawable.intrinsicHeight
        val isAdaptive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable
        val targetW = when {
            isAdaptive -> maxOf(rawW, minSizePx)
            rawW <= 16 -> minSizePx
            else -> rawW.coerceIn(minSizePx, 512)
        }
        val targetH = when {
            isAdaptive -> maxOf(rawH, minSizePx)
            rawH <= 16 -> minSizePx
            else -> rawH.coerceIn(minSizePx, 512)
        }
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawable.setBounds(0, 0, targetW, targetH)
        drawable.draw(canvas)
        return out
    }

    /**
     * Computes real pixel similarity between the user's selected icon and an extracted icon
     * from the rebuilt/exported/installed APK.
     */
    fun compareBitmapsSimilarity(expected: Bitmap, actual: Bitmap): IconSimilarityReport {
        val expGrid = renderSquarePreservingAspect(expected, COMPARE_GRID)
        val actGrid = renderSquarePreservingAspect(actual, COMPARE_GRID)
        return try {
            var totalDiff = 0.0
            var samples = 0
            for (y in 0 until COMPARE_GRID) {
                for (x in 0 until COMPARE_GRID) {
                    val c1 = expGrid.getPixel(x, y)
                    val c2 = actGrid.getPixel(x, y)
                    val a1 = Color.alpha(c1)
                    val a2 = Color.alpha(c2)
                    // Compare RGB + alpha fairly
                    val dr = abs(Color.red(c1) - Color.red(c2))
                    val dg = abs(Color.green(c1) - Color.green(c2))
                    val db = abs(Color.blue(c1) - Color.blue(c2))
                    val da = abs(a1 - a2)
                    totalDiff += (dr + dg + db + da) / (4.0 * 255.0)
                    samples++
                }
            }
            val mae = if (samples > 0) totalDiff / samples else 1.0
            val similarity = ((1.0 - mae) * 100.0).coerceIn(0.0, 100.0)
            val ok = similarity >= MATCH_SIMILARITY_THRESHOLD && mae <= MATCH_MAX_MAE
            val simText = String.format(Locale.US, "%.1f%%", similarity)
            IconSimilarityReport(
                similarityPercent = similarity,
                meanAbsoluteError = mae,
                matches = ok,
                expectedSize = "${expected.width}×${expected.height}",
                actualSize = "${actual.width}×${actual.height}",
                summary = if (ok) "Pixel match $simText" else "Icon mismatch ($simText match)"
            )
        } finally {
            expGrid.recycle()
            actGrid.recycle()
        }
    }

    /**
     * Checks if an XML entry in an APK is an `<adaptive-icon>` and returns its raw text for
     * diagnostic reporting.
     */
    fun inspectAdaptiveIconXml(xmlBytes: ByteArray): List<String> {
        val decoded = AxmlParser.decodeXml(xmlBytes).getOrNull() ?: return emptyList()
        if (!decoded.contains("adaptive-icon", ignoreCase = true)) return emptyList()
        val refs = Regex("""android:drawable="([^"]+)"""")
            .findAll(decoded)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
        return refs
    }

    fun loadViaPackageManager(context: Context, apkFile: File): Bitmap? {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            } ?: return@runCatching null
            val appInfo = info.applicationInfo ?: return@runCatching null
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
            drawableToCrispBitmap(appInfo.loadIcon(pm))
        }.getOrNull()
    }

    fun loadInstalledAppIcon(context: Context, packageName: String): Bitmap? {
        return runCatching {
            val pm = context.packageManager
            drawableToCrispBitmap(pm.getApplicationIcon(packageName))
        }.getOrNull()
    }

    fun isRasterPath(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in RASTER_EXTS
    }

    private fun scoreRasterCandidate(path: String, w: Int, h: Int): Long {
        val lower = path.lowercase(Locale.ROOT)
        val densityBonus = when {
            lower.contains("xxxhdpi") -> 640L
            lower.contains("nodpi") -> 600L
            lower.contains("xxhdpi") -> 480L
            lower.contains("xhdpi") -> 320L
            lower.contains("hdpi") -> 240L
            lower.contains("mdpi") -> 160L
            else -> 100L
        }
        val area = (w.toLong() * h.toLong()).coerceAtMost(512L * 512L)
        return area * 10L + densityBonus
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) bitmap.recycle()
            rotated
        }.getOrDefault(bitmap)
    }

    fun formatPercent(value: Double): String = "${value.roundToInt()}%"
}
