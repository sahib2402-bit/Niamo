package com.niamo.nmanager.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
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
import java.io.FileOutputStream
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
    val languagesCovered: String,
    val isBundledMlKit: Boolean
) {
    LATIN(
        displayName = "English / Latin",
        badge = "Bundled Offline",
        languagesCovered = "English, Spanish, French, German, Portuguese, Italian, Dutch, Polish, Turkish, Vietnamese, Indonesian, and other Latin-script languages.",
        isBundledMlKit = true
    ),
    BENGALI(
        displayName = "Bengali (বাংলা)",
        badge = "Model Needed",
        languagesCovered = "Bengali script is NOT included in ML Kit Text Recognition v2. Import a compatible Tesseract ben.traineddata model file to store it locally. (A native Tesseract runtime is required to execute .traineddata models.)",
        isBundledMlKit = false
    ),
    CHINESE(
        displayName = "Chinese",
        badge = "Bundled Offline",
        languagesCovered = "Simplified & Traditional Chinese (plus embedded Latin text).",
        isBundledMlKit = true
    ),
    DEVANAGARI(
        displayName = "Devanagari",
        badge = "Bundled Offline",
        languagesCovered = "Hindi, Marathi, Nepali, Sanskrit (plus embedded Latin text).",
        isBundledMlKit = true
    ),
    JAPANESE(
        displayName = "Japanese",
        badge = "Bundled Offline",
        languagesCovered = "Japanese Kanji, Hiragana, Katakana (plus embedded Latin text).",
        isBundledMlKit = true
    ),
    KOREAN(
        displayName = "Korean",
        badge = "Bundled Offline",
        languagesCovered = "Korean Hangul (plus embedded Latin text).",
        isBundledMlKit = true
    ),
}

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
    val previewBitmap: Bitmap? = null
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
 * Handles EXIF orientation correction, manual rotation, OOM-safe downsampling, and bounding boxes.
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

    fun tessdataDir(context: Context): File =
        File(context.filesDir, "tessdata").apply { mkdirs() }

    fun bengaliModelFile(context: Context): File =
        File(tessdataDir(context), "ben.traineddata")

    fun inspectBengaliModel(context: Context): BengaliModelStatus {
        val file = bengaliModelFile(context)
        val exists = file.exists() && file.length() > 1024L
        val runtimeAvailable = runCatching {
            Class.forName("com.googlecode.tesseract.android.TessBaseAPI")
            true
        }.getOrDefault(false) || runCatching {
            Class.forName("cz.adaptech.tesseract4android.TessBaseAPI")
            true
        }.getOrDefault(false)
        val note = when {
            !exists -> "ben.traineddata is not installed yet. Import a real Tesseract Bengali model file to prepare it locally. Note: ML Kit v2 does not support Bengali."
            !runtimeAvailable -> "ben.traineddata (${file.length() / 1024} KB) is saved locally, but this APK build does not include the native Tesseract engine runtime (tesseract4android). No fake OCR text will be generated."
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

    suspend fun importBengaliModel(context: Context, uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = bengaliModelFile(context)
            val tmp = File(dest.parentFile, "ben.traineddata.tmp")
            try {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    FileOutputStream(tmp).use { out -> inp.copyTo(out) }
                } ?: error("Could not open selected model file.")
                require(tmp.length() > 16_384L) {
                    "Selected file is too small (${tmp.length()} bytes) to be a valid Tesseract ben.traineddata model."
                }
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
                dest
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    fun removeBengaliModel(context: Context): Boolean =
        bengaliModelFile(context).let { if (it.exists()) it.delete() else true }

    /**
     * Loads an oriented preview bitmap cleanly for UI display and OCR reuse.
     */
    suspend fun loadOrientedBitmap(
        context: Context,
        uri: Uri,
        extraRotationDegrees: Int = 0
    ): Pair<Bitmap, Int> = withContext(Dispatchers.IO) {
        decodeSampledAndOrientedBitmap(context, uri, extraRotationDegrees)
    }

    suspend fun recognizeFromUri(
        context: Context,
        uri: Uri,
        script: OcrScript,
        extraRotationDegrees: Int = 0
    ): OcrExtractionResult {
        if (script == OcrScript.BENGALI) {
            val status = inspectBengaliModel(context)
            throw IllegalStateException(
                if (!status.isPresent) {
                    "Bengali OCR requires a compatible ben.traineddata model (ML Kit v2 does not bundle Bengali script). Import a model file or switch to English/Latin or Devanagari."
                } else {
                    "ben.traineddata is present, but this build lacks the native Tesseract OCR engine runtime required to execute it. Switch to a bundled ML Kit script or install a Tesseract-enabled build."
                }
            )
        }
        val (bitmap, appliedRotation) = withContext(Dispatchers.IO) {
            decodeSampledAndOrientedBitmap(context, uri, extraRotationDegrees)
        }
        return recognizeBitmap(bitmap, script, appliedRotation, keepBitmap = true)
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        script: OcrScript,
        exifRotationApplied: Int = 0,
        keepBitmap: Boolean = false
    ): OcrExtractionResult {
        if (script == OcrScript.BENGALI) {
            throw IllegalStateException("Bengali OCR model/runtime is not bundled in this APK (ML Kit v2 does not support Bengali).")
        }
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
            OcrExtractionResult(
                text = formatted,
                blockCount = blocks.size,
                lineCount = lineCount,
                script = script,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                exifRotationApplied = exifRotationApplied,
                blocks = blocks,
                previewBitmap = if (keepBitmap) bitmap else null
            )
        } finally {
            recognizer.close()
            if (!keepBitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private fun Rect.toNormalized(imgW: Float, imgH: Float): NormalizedBox =
        NormalizedBox(
            left = (left / imgW).coerceIn(0f, 1f),
            top = (top / imgH).coerceIn(0f, 1f),
            right = (right / imgW).coerceIn(0f, 1f),
            bottom = (bottom / imgH).coerceIn(0f, 1f)
        )

    private fun readExifTransform(context: Context, uri: Uri): Pair<Int, Boolean> {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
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
            } ?: (0 to false)
        }.getOrDefault(0 to false)
    }

    private fun decodeSampledAndOrientedBitmap(
        context: Context,
        uri: Uri,
        extraRotationDegrees: Int
    ): Pair<Bitmap, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: error("Unable to open selected image.")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "Selected file is not a valid image (try PNG, JPEG, or WEBP)."
        }

        val (exifDeg, flipH) = readExifTransform(context, uri)
        val totalRotation = ((exifDeg + extraRotationDegrees) % 360 + 360) % 360

        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > MAX_BITMAP_EDGE_PX) {
            sample *= 2
        }

        // OOM-safe retry loop increasing sample size automatically on low-RAM devices
        var decoded: Bitmap? = null
        var attempt = 0
        while (decoded == null && attempt < 4) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
                if (decoded == null) break
            } catch (_: OutOfMemoryError) {
                sample *= 2
                attempt++
            }
        }
        val base = decoded ?: error("Failed to decode image into memory (image too large or unsupported).")

        if (totalRotation == 0 && !flipH) {
            return base to 0
        }
        val matrix = Matrix().apply {
            if (flipH) postScale(-1f, 1f)
            if (totalRotation != 0) postRotate(totalRotation.toFloat())
        }
        val rotated = try {
            Bitmap.createBitmap(base, 0, 0, base.width, base.height, matrix, true)
        } catch (_: OutOfMemoryError) {
            base
        }
        if (rotated !== base && !base.isRecycled) {
            base.recycle()
        }
        return rotated to totalRotation
    }
}
