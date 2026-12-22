package com.niamo.nmanager.ocr

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * OCR script selection.
 *
 * ML Kit Text Recognition v2 genuinely bundles 5 on-device script models:
 * Latin, Chinese, Devanagari, Japanese, and Korean.
 * Bengali is surfaced transparently with model-status checks (`ben.traineddata`)
 * because ML Kit v2 does NOT ship an on-device Bengali model and no fake OCR output is ever returned.
 */
enum class OcrScript(
    val displayName: String,
    val badge: String,
    val estimatedModelSizeLabel: String,
    val languagesCovered: String,
    val isBundledMlKit: Boolean
) {
    LATIN(
        displayName = "English / Latin",
        badge = "Bundled Offline",
        estimatedModelSizeLabel = "~1.6 MB (bundled ML Kit v2)",
        languagesCovered = "English, Spanish, French, German, Portuguese, Italian, Dutch, Polish, Turkish, Vietnamese, Indonesian, and other Latin-script languages.",
        isBundledMlKit = true
    ),
    BENGALI(
        displayName = "Bengali (বাংলা)",
        badge = "Model Needed",
        estimatedModelSizeLabel = "~2–12 MB (ben.traineddata)",
        languagesCovered = "Bengali script is NOT bundled in ML Kit Text Recognition v2. Import a compatible Tesseract ben.traineddata file locally. Executing .traineddata also requires a native Tesseract runtime (tesseract4android), which is not included in this APK build.",
        isBundledMlKit = false
    ),
    CHINESE(
        displayName = "Chinese",
        badge = "Bundled Offline",
        estimatedModelSizeLabel = "~6.5 MB (bundled ML Kit v2)",
        languagesCovered = "Simplified & Traditional Chinese (plus embedded Latin text).",
        isBundledMlKit = true
    ),
    DEVANAGARI(
        displayName = "Devanagari",
        badge = "Bundled Offline",
        estimatedModelSizeLabel = "~3.2 MB (bundled ML Kit v2)",
        languagesCovered = "Hindi, Marathi, Nepali, Sanskrit (plus embedded Latin text).",
        isBundledMlKit = true
    ),
    JAPANESE(
        displayName = "Japanese",
        badge = "Bundled Offline",
        estimatedModelSizeLabel = "~5.1 MB (bundled ML Kit v2)",
        languagesCovered = "Japanese Kanji, Hiragana, Katakana (plus embedded Latin text).",
        isBundledMlKit = true
    ),
    KOREAN(
        displayName = "Korean",
        badge = "Bundled Offline",
        estimatedModelSizeLabel = "~3.4 MB (bundled ML Kit v2)",
        languagesCovered = "Korean Hangul (plus embedded Latin text).",
        isBundledMlKit = true
    ),
}

enum class OcrErrorKind(val label: String) {
    URI_ACCESS_DENIED("URI access denied"),
    IMAGE_FILE_MISSING("Image file missing"),
    UNSUPPORTED_FORMAT("Unsupported image format"),
    IMAGE_DECODING_FAILED("Image decoding failed"),
    IMAGE_TOO_LARGE("Image too large"),
    MODEL_UNAVAILABLE("OCR model unavailable"),
    OCR_PROCESSING_FAILED("OCR processing failed"),
    INSUFFICIENT_MEMORY("Insufficient memory"),
}

class OcrEngineException(
    val kind: OcrErrorKind,
    message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

data class OcrDiagnosticEntry(
    val stage: String,
    val ok: Boolean,
    val detail: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class OcrCachedImage(
    val file: File,
    val sourceUri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val diagnostics: List<OcrDiagnosticEntry>
)

data class OcrLoadedPreview(
    val cachedImage: OcrCachedImage,
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
    val exifRotationApplied: Int,
    val diagnostics: List<OcrDiagnosticEntry>
)

data class OcrScriptModelInfo(
    val script: OcrScript,
    val installed: Boolean,
    val offlineReady: Boolean,
    val statusLabel: String,
    val sizeLabel: String,
    val detail: String,
    val canImport: Boolean = false,
    val canDelete: Boolean = false
)

data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class OcrTextLine(
    val text: String,
    val box: NormalizedBox?
)

data class OcrTextBlock(
    val text: String,
    val box: NormalizedBox?,
    val lines: List<OcrTextLine>
)

data class OcrExtractionResult(
    val text: String,
    val blockCount: Int,
    val lineCount: Int,
    val script: OcrScript,
    val imageWidth: Int,
    val imageHeight: Int,
    val exifRotationApplied: Int,
    val blocks: List<OcrTextBlock>,
    val previewBitmap: Bitmap? = null,
    val diagnostics: List<OcrDiagnosticEntry> = emptyList()
)

data class BengaliModelStatus(
    val file: File,
    val isPresent: Boolean,
    val sizeBytes: Long,
    val runtimeAvailable: Boolean,
    val note: String
)

/**
 * Real offline OCR engine backed by bundled ML Kit v2 Text Recognition models (no network needed).
 *
 * Root-cause fix for "Unable to open selected image.":
 * - Copies the selected `content://` / `file://` image stream ONCE into app-private cache
 *   (`context.cacheDir/ocr_images/`) so ephemeral Photo Picker / Gallery URIs never fail on
 *   subsequent bounds, EXIF, decode, rotate, or retry passes.
 * - Falls back to `ContentResolver.openFileDescriptor(uri, "r")` when `openInputStream` returns null.
 * - Supports JPEG, PNG, WebP, and HEIC/HEIF (via `ImageDecoder` on API 28+).
 * - Handles EXIF orientation correction, manual rotation, OOM-safe sampling, and real diagnostics.
 */
object OfflineOcrEngine {

    val unsupportedOfflineScripts: List<String> = listOf(
        "Bengali / Assamese (not shipped in ML Kit v2; requires Tesseract native runtime + ben.traineddata)",
        "Arabic / Urdu / Persian",
        "Cyrillic (Russian, Ukrainian, Bulgarian)",
        "Greek",
        "Hebrew",
        "Thai / Lao / Khmer",
        "Tamil / Telugu / Kannada / Malayalam",
    )

    private const val MAX_BITMAP_EDGE_PX = 2048
    private const val MAX_CACHED_IMAGE_BYTES = 80L * 1024L * 1024L // 80 MB guard
    private const val OCR_CACHE_DIR = "ocr_images"

    private val SUPPORTED_MIME_PREFIXES = listOf("image/")
    private val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif")

    fun cacheDir(context: Context): File =
        File(context.cacheDir, OCR_CACHE_DIR).apply { mkdirs() }

    fun cleanupOldCachedImages(context: Context, keepFile: File? = null) {
        val dir = File(context.cacheDir, OCR_CACHE_DIR)
        if (!dir.isDirectory) return
        val keepPath = keepFile?.canonicalPath
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.canonicalPath != keepPath) {
                runCatching { f.delete() }
            }
        }
    }

    fun tessdataDir(context: Context): File =
        File(context.filesDir, "tessdata").apply { mkdirs() }

    fun bengaliModelFile(context: Context): File =
        File(tessdataDir(context), "ben.traineddata")

    fun inspectBengaliModel(context: Context): BengaliModelStatus {
        val file = bengaliModelFile(context)
        val exists = file.exists() && file.length() > 16_384L
        val runtimeAvailable = runCatching {
            Class.forName("com.googlecode.tesseract.android.TessBaseAPI")
            true
        }.getOrDefault(false) || runCatching {
            Class.forName("cz.adaptech.tesseract4android.TessBaseAPI")
            true
        }.getOrDefault(false)
        val note = when {
            !exists -> "ben.traineddata is not installed. Import a real Tesseract Bengali model file to store it locally. Note: ML Kit v2 does not ship a Bengali model, and this APK build does not include the native Tesseract engine runtime."
            !runtimeAvailable -> "ben.traineddata (${file.length() / 1024} KB) is saved locally, but this APK build lacks the native Tesseract runtime (tesseract4android) required to run .traineddata models. No fake OCR text will be returned."
            else -> "Bengali model ready (${file.length() / 1024} KB)."
        }
        return BengaliModelStatus(
            file = file,
            isPresent = exists,
            sizeBytes = if (file.exists()) file.length() else 0L,
            runtimeAvailable = runtimeAvailable,
            note = note
        )
    }

    fun listScriptModels(context: Context): List<OcrScriptModelInfo> {
        val ben = inspectBengaliModel(context)
        return OcrScript.entries.map { script ->
            if (script == OcrScript.BENGALI) {
                OcrScriptModelInfo(
                    script = script,
                    installed = ben.isPresent,
                    offlineReady = ben.isPresent && ben.runtimeAvailable,
                    statusLabel = when {
                        ben.isPresent && ben.runtimeAvailable -> "Installed & Ready"
                        ben.isPresent -> "Model Saved (Runtime Missing)"
                        else -> "Not Installed"
                    },
                    sizeLabel = if (ben.isPresent) "${ben.sizeBytes / 1024} KB local" else script.estimatedModelSizeLabel,
                    detail = ben.note,
                    canImport = true,
                    canDelete = ben.isPresent
                )
            } else {
                OcrScriptModelInfo(
                    script = script,
                    installed = true,
                    offlineReady = true,
                    statusLabel = "Bundled Offline",
                    sizeLabel = script.estimatedModelSizeLabel,
                    detail = script.languagesCovered,
                    canImport = false,
                    canDelete = false
                )
            }
        }
    }

    suspend fun importBengaliModel(context: Context, uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = bengaliModelFile(context)
            val tmp = File(dest.parentFile, "ben.traineddata.tmp")
            try {
                openImageInputStream(context, uri).use { inp ->
                    FileOutputStream(tmp).use { out -> inp.copyTo(out) }
                }
                require(tmp.length() > 16_384L) {
                    "Selected file is too small (${tmp.length()} bytes) to be a valid Tesseract ben.traineddata model."
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                }
                dest
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    fun removeBengaliModel(context: Context): Boolean =
        bengaliModelFile(context).let { if (it.exists()) it.delete() else true }

    /**
     * Step 1–2 of the OCR pipeline: validates URI, attempts persistable permission where allowed,
     * and copies the image stream ONCE into app-private cache so subsequent decoding/rotation/retries
     * never fail due to expired or single-use `content://` streams.
     */
    suspend fun cacheSelectedImage(
        context: Context,
        uri: Uri
    ): OcrCachedImage = withContext(Dispatchers.IO) {
        val diag = mutableListOf<OcrDiagnosticEntry>()
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        diag += OcrDiagnosticEntry("URI Validation", true, "scheme=${scheme.ifEmpty { "none" }}, host=${uri.host.orEmpty()}")

        if (scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                diag += OcrDiagnosticEntry("Persistable Permission", true, "Persisted read grant.")
            }.onFailure {
                diag += OcrDiagnosticEntry("Persistable Permission", true, "Transient grant (normal for Photo Picker / Camera).")
            }
        }

        // Query metadata without touching deprecated DATA column
        var displayName = "selected_image"
        var mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        var reportedSize = -1L

        if (scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx).orEmpty().ifBlank { displayName }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }.onFailure {
                diag += OcrDiagnosticEntry("Metadata Query", false, "Query skipped: ${it.message}")
            }
        } else if (scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null) {
                if (!f.exists() || !f.canRead()) {
                    throw OcrEngineException(
                        OcrErrorKind.IMAGE_FILE_MISSING,
                        "Image file missing or unreadable: ${f.name}"
                    )
                }
                displayName = f.name
                reportedSize = f.length()
            }
        }

        if (reportedSize > MAX_CACHED_IMAGE_BYTES) {
            throw OcrEngineException(
                OcrErrorKind.IMAGE_TOO_LARGE,
                "Image too large (${reportedSize / (1024 * 1024)} MB). Maximum supported size is 80 MB."
            )
        }

        val ext = guessExtension(displayName, mimeType)
        val outFile = File(cacheDir(context), "ocr_${System.currentTimeMillis()}.$ext")
        var copiedBytes = 0L

        try {
            openImageInputStream(context, uri).use { inp ->
                FileOutputStream(outFile).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        copiedBytes += n
                        if (copiedBytes > MAX_CACHED_IMAGE_BYTES) {
                            throw OcrEngineException(
                                OcrErrorKind.IMAGE_TOO_LARGE,
                                "Image stream exceeds 80 MB safety limit."
                            )
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
        } catch (oe: OcrEngineException) {
            outFile.delete()
            throw oe
        } catch (se: SecurityException) {
            outFile.delete()
            throw OcrEngineException(
                OcrErrorKind.URI_ACCESS_DENIED,
                "URI access denied. The Gallery permission expired or was revoked — please select the image again.",
                se
            )
        } catch (fnf: FileNotFoundException) {
            outFile.delete()
            throw OcrEngineException(
                OcrErrorKind.IMAGE_FILE_MISSING,
                "Image file missing. It may have been moved or deleted from the device.",
                fnf
            )
        } catch (io: IOException) {
            outFile.delete()
            throw OcrEngineException(
                OcrErrorKind.IMAGE_DECODING_FAILED,
                "Failed to read selected image stream: ${io.message ?: "I/O error"}",
                io
            )
        }

        if (copiedBytes <= 0L) {
            outFile.delete()
            throw OcrEngineException(
                OcrErrorKind.IMAGE_FILE_MISSING,
                "Selected image returned 0 bytes. Please choose another image."
            )
        }

        val detectedFormat = sniffImageMimeType(outFile)
        val origExt = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val finalMime = detectedFormat ?: mimeType.ifBlank { "application/octet-stream" }
        val isSupportedMime = detectedFormat != null ||
            SUPPORTED_MIME_PREFIXES.any { finalMime.startsWith(it, ignoreCase = true) } ||
            origExt in SUPPORTED_EXTENSIONS

        if (!isSupportedMime) {
            outFile.delete()
            throw OcrEngineException(
                OcrErrorKind.UNSUPPORTED_FORMAT,
                "Unsupported image format ($finalMime). Use JPEG, PNG, WebP, or HEIC/HEIF."
            )
        }

        diag += OcrDiagnosticEntry(
            "Image Stream Loading",
            true,
            "Cached ${copiedBytes / 1024} KB as ${outFile.name} ($finalMime)."
        )

        OcrCachedImage(
            file = outFile,
            sourceUri = uri,
            displayName = displayName,
            mimeType = finalMime,
            sizeBytes = copiedBytes,
            diagnostics = diag
        )
    }

    /**
     * Loads and EXIF-orients a cached image for preview and OCR reuse.
     */
    suspend fun loadPreviewFromCached(
        cached: OcrCachedImage,
        extraRotationDegrees: Int = 0
    ): OcrLoadedPreview = withContext(Dispatchers.IO) {
        val diag = cached.diagnostics.toMutableList()
        if (!cached.file.exists() || cached.file.length() <= 0L) {
            throw OcrEngineException(
                OcrErrorKind.IMAGE_FILE_MISSING,
                "Cached image is no longer available. Please re-select the image."
            )
        }
        val (bitmap, origW, origH, appliedRot) = decodeFromFile(cached.file, extraRotationDegrees, diag)
        OcrLoadedPreview(
            cachedImage = cached,
            bitmap = bitmap,
            originalWidth = origW,
            originalHeight = origH,
            exifRotationApplied = appliedRot,
            diagnostics = diag
        )
    }

    suspend fun loadOrientedBitmap(
        context: Context,
        uri: Uri,
        extraRotationDegrees: Int = 0
    ): Pair<Bitmap, Int> = withContext(Dispatchers.IO) {
        val cached = cacheSelectedImage(context, uri)
        try {
            val loaded = loadPreviewFromCached(cached, extraRotationDegrees)
            loaded.bitmap to loaded.exifRotationApplied
        } finally {
            runCatching { cached.file.delete() }
        }
    }

    suspend fun recognizeFromCached(
        context: Context,
        cached: OcrCachedImage,
        script: OcrScript,
        extraRotationDegrees: Int = 0
    ): OcrExtractionResult {
        val loaded = loadPreviewFromCached(cached, extraRotationDegrees)
        if (script == OcrScript.BENGALI) {
            val status = inspectBengaliModel(context)
            loaded.bitmap.recycle()
            throw OcrEngineException(
                OcrErrorKind.MODEL_UNAVAILABLE,
                if (!status.isPresent) {
                    "Bengali OCR model unavailable: ben.traineddata is not installed (ML Kit v2 does not bundle Bengali). Import ben.traineddata in Script Model Manager or switch to English/Latin or Devanagari."
                } else {
                    "Bengali model (${status.sizeBytes / 1024} KB) is saved, but this APK build does not include the native Tesseract runtime required to run it. Switch to a bundled ML Kit script for instant offline OCR."
                }
            )
        }
        return recognizeBitmap(
            bitmap = loaded.bitmap,
            script = script,
            exifRotationApplied = loaded.exifRotationApplied,
            keepBitmap = true,
            priorDiagnostics = loaded.diagnostics
        )
    }

    suspend fun recognizeFromUri(
        context: Context,
        uri: Uri,
        script: OcrScript,
        extraRotationDegrees: Int = 0
    ): OcrExtractionResult {
        val cached = cacheSelectedImage(context, uri)
        return try {
            recognizeFromCached(context, cached, script, extraRotationDegrees)
        } finally {
            runCatching { cached.file.delete() }
        }
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        script: OcrScript,
        exifRotationApplied: Int = 0,
        keepBitmap: Boolean = false,
        priorDiagnostics: List<OcrDiagnosticEntry> = emptyList()
    ): OcrExtractionResult {
        if (script == OcrScript.BENGALI) {
            throw OcrEngineException(
                OcrErrorKind.MODEL_UNAVAILABLE,
                "Bengali OCR model/runtime is not bundled in this APK (ML Kit v2 does not support Bengali)."
            )
        }
        val diag = priorDiagnostics.toMutableList()
        diag += OcrDiagnosticEntry("Model Check", true, "${script.displayName} (bundled ML Kit v2 offline)")

        val recognizer = when (script) {
            OcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            OcrScript.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            OcrScript.DEVANAGARI -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            OcrScript.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            OcrScript.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            OcrScript.BENGALI -> error("Unsupported")
        }
        val image = InputImage.fromBitmap(bitmap, 0)
        return try {
            val visionText = suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { error ->
                        if (cont.isActive) cont.resumeWithException(error)
                    }
            }
            val w = bitmap.width.coerceAtLeast(1).toFloat()
            val h = bitmap.height.coerceAtLeast(1).toFloat()
            val blocks = visionText.textBlocks.map { block ->
                val lines = block.lines.map { line ->
                    OcrTextLine(
                        text = line.text,
                        box = line.boundingBox?.toNormalized(w, h)
                    )
                }
                OcrTextBlock(
                    text = lines.joinToString("\n") { it.text },
                    box = block.boundingBox?.toNormalized(w, h),
                    lines = lines
                )
            }
            val formatted = blocks.joinToString("\n\n") { it.text }.trim()
            val lineCount = blocks.sumOf { it.lines.size }
            diag += OcrDiagnosticEntry(
                "Text Extraction",
                true,
                "Extracted ${blocks.size} block(s), $lineCount line(s), ${formatted.length} char(s)."
            )
            OcrExtractionResult(
                text = formatted,
                blockCount = blocks.size,
                lineCount = lineCount,
                script = script,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                exifRotationApplied = exifRotationApplied,
                blocks = blocks,
                previewBitmap = if (keepBitmap) bitmap else null,
                diagnostics = diag
            )
        } catch (t: Throwable) {
            throw OcrEngineException(
                OcrErrorKind.OCR_PROCESSING_FAILED,
                "OCR processing failed (${script.displayName}): ${t.message ?: t::class.java.simpleName}",
                t
            )
        } finally {
            recognizer.close()
            if (!keepBitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private fun openImageInputStream(context: Context, uri: Uri): java.io.InputStream {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme == "file") {
            val path = uri.path ?: throw FileNotFoundException("Empty file URI path")
            val f = File(path)
            if (!f.exists()) throw FileNotFoundException("File does not exist: ${f.name}")
            return FileInputStream(f)
        }
        val primary = runCatching { context.contentResolver.openInputStream(uri) }.getOrElse { err ->
            if (err is SecurityException || err is FileNotFoundException) throw err
            null
        }
        if (primary != null) return primary

        // Fallback via openFileDescriptor for providers that omit direct stream support
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw FileNotFoundException("ContentResolver returned null stream for selected image.")
        return object : FileInputStream(pfd.fileDescriptor) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    runCatching { pfd.close() }
                }
            }
        }
    }

    private fun sniffImageMimeType(file: File): String? = runCatching {
        val head = ByteArray(16)
        val n = FileInputStream(file).use { it.read(head) }
        if (n < 4) return@runCatching null
        when {
            head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte() -> "image/jpeg"
            head[0] == 0x89.toByte() && head[1] == 0x50.toByte() && head[2] == 0x4E.toByte() && head[3] == 0x47.toByte() -> "image/png"
            n >= 12 && head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
                head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte() &&
                head[8] == 'W'.code.toByte() && head[9] == 'E'.code.toByte() &&
                head[10] == 'B'.code.toByte() && head[11] == 'P'.code.toByte() -> "image/webp"
            n >= 12 && head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() &&
                head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte() -> {
                val brand = String(head, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
                if (brand.startsWith("hei") || brand.startsWith("mif") || brand.startsWith("avi")) "image/heic" else null
            }
            head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte() && head[2] == 'F'.code.toByte() -> "image/gif"
            head[0] == 'B'.code.toByte() && head[1] == 'M'.code.toByte() -> "image/bmp"
            else -> null
        }
    }.getOrNull()

    private fun guessExtension(displayName: String, mimeType: String): String {
        val fromName = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (fromName in SUPPORTED_EXTENSIONS) return fromName
        return when (mimeType.lowercase(Locale.ROOT)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/bmp" -> "bmp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
    }

    private fun Rect.toNormalized(imgW: Float, imgH: Float): NormalizedBox =
        NormalizedBox(
            left = (left / imgW).coerceIn(0f, 1f),
            top = (top / imgH).coerceIn(0f, 1f),
            right = (right / imgW).coerceIn(0f, 1f),
            bottom = (bottom / imgH).coerceIn(0f, 1f)
        )

    private fun readExifTransformFromFile(file: File): Pair<Int, Boolean> = runCatching {
        val exif = ExifInterface(file.absolutePath)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90 to false
            ExifInterface.ORIENTATION_ROTATE_180 -> 180 to false
            ExifInterface.ORIENTATION_ROTATE_270 -> 270 to false
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0 to true
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180 to true
            ExifInterface.ORIENTATION_TRANSPOSE -> 90 to true
            ExifInterface.ORIENTATION_TRANSVERSE -> 270 to true
            else -> 0 to false
        }
    }.getOrDefault(0 to false)

    private data class DecodedImageData(
        val bitmap: Bitmap,
        val originalWidth: Int,
        val originalHeight: Int,
        val totalRotation: Int
    )

    private fun decodeFromFile(
        file: File,
        extraRotationDegrees: Int,
        diag: MutableList<OcrDiagnosticEntry>
    ): DecodedImageData {
        // API 28+ ImageDecoder handles HEIC/HEIF, WebP, PNG, JPEG & EXIF orientation natively!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val imageDecoderResult = runCatching {
                var origW = 0
                var origH = 0
                val source = ImageDecoder.createSource(file)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    origW = info.size.width
                    origH = info.size.height
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val maxEdge = maxOf(origW, origH)
                    if (maxEdge > MAX_BITMAP_EDGE_PX) {
                        val scale = MAX_BITMAP_EDGE_PX.toFloat() / maxEdge.toFloat()
                        decoder.setTargetSize(
                            (origW * scale).toInt().coerceAtLeast(1),
                            (origH * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
                val normRot = ((extraRotationDegrees % 360) + 360) % 360
                val finalBmp = if (normRot != 0) {
                    val m = Matrix().apply { postRotate(normRot.toFloat()) }
                    val r = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                    if (r !== decoded && !decoded.isRecycled) decoded.recycle()
                    r
                } else decoded
                diag += OcrDiagnosticEntry(
                    "Bitmap Decoding",
                    true,
                    "Decoded via ImageDecoder (${origW}x${origH} -> ${finalBmp.width}x${finalBmp.height}, rot=${normRot}°)."
                )
                DecodedImageData(finalBmp, origW, origH, normRot)
            }
            if (imageDecoderResult.isSuccess) return imageDecoderResult.getOrThrow()
            diag += OcrDiagnosticEntry("ImageDecoder Fallback", true, "Trying BitmapFactory: ${imageDecoderResult.exceptionOrNull()?.message}")
        }

        // Fallback (API 24–27 or formats ImageDecoder rejected)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw OcrEngineException(
                OcrErrorKind.UNSUPPORTED_FORMAT,
                "Selected file could not be decoded as an image (corrupted or unsupported format)."
            )
        }

        val (exifDeg, flipH) = readExifTransformFromFile(file)
        val totalRotation = ((exifDeg + extraRotationDegrees) % 360 + 360) % 360
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > MAX_BITMAP_EDGE_PX) sample *= 2

        var decoded: Bitmap? = null
        var attempt = 0
        var lastOom: OutOfMemoryError? = null
        while (decoded == null && attempt < 4) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
                if (decoded == null) break
            } catch (oom: OutOfMemoryError) {
                lastOom = oom
                sample *= 2
                attempt++
            }
        }
        val base = decoded ?: throw OcrEngineException(
            if (lastOom != null) OcrErrorKind.INSUFFICIENT_MEMORY else OcrErrorKind.IMAGE_DECODING_FAILED,
            if (lastOom != null) "Insufficient memory to decode image. Try a smaller image." else "Image decoding failed (corrupted or unsupported).",
            lastOom
        )

        val finalBmp = if (totalRotation == 0 && !flipH) {
            base
        } else {
            val matrix = Matrix().apply {
                if (flipH) postScale(-1f, 1f)
                if (totalRotation != 0) postRotate(totalRotation.toFloat())
            }
            val rotated = try {
                Bitmap.createBitmap(base, 0, 0, base.width, base.height, matrix, true)
            } catch (_: OutOfMemoryError) {
                base
            }
            if (rotated !== base && !base.isRecycled) base.recycle()
            rotated
        }

        diag += OcrDiagnosticEntry(
            "Bitmap Decoding",
            true,
            "Decoded via BitmapFactory (sample=$sample, ${bounds.outWidth}x${bounds.outHeight} -> ${finalBmp.width}x${finalBmp.height}, exif=${exifDeg}°, rot=${totalRotation}°)."
        )
        return DecodedImageData(finalBmp, bounds.outWidth, bounds.outHeight, totalRotation)
    }
}
