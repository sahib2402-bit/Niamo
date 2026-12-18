package com.niamo.nmanager.filesystem

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.Charset
import java.security.MessageDigest

data class FileChecksums(
    val md5: String,
    val sha1: String,
    val sha256: String,
    val sha512: String
)

data class EncodingDetectionResult(
    val charsetName: String,
    val hasBom: Boolean,
    val confidence: String
)

data class FileSignatureResult(
    val detectedFormat: String,
    val magicHex: String,
    val mimeHint: String
)

object HashAndCryptoUtils {

    suspend fun computeChecksums(file: File): FileChecksums = withContext(Dispatchers.IO) {
        file.inputStream().buffered().use { computeChecksums(it) }
    }

    fun computeChecksums(input: InputStream): FileChecksums {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val sha512 = MessageDigest.getInstance("SHA-512")

        val buffer = ByteArray(64 * 1024)
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            md5.update(buffer, 0, read)
            sha1.update(buffer, 0, read)
            sha256.update(buffer, 0, read)
            sha512.update(buffer, 0, read)
        }
        return FileChecksums(
            md5 = md5.digest().toHexString(),
            sha1 = sha1.digest().toHexString(),
            sha256 = sha256.digest().toHexString(),
            sha512 = sha512.digest().toHexString()
        )
    }

    fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }

    fun detectEncoding(sample: ByteArray): EncodingDetectionResult {
        if (sample.size >= 3 &&
            sample[0] == 0xEF.toByte() &&
            sample[1] == 0xBB.toByte() &&
            sample[2] == 0xBF.toByte()
        ) {
            return EncodingDetectionResult("UTF-8", hasBom = true, confidence = "BOM Exact")
        }
        if (sample.size >= 2 && sample[0] == 0xFF.toByte() && sample[1] == 0xFE.toByte()) {
            return EncodingDetectionResult("UTF-16LE", hasBom = true, confidence = "BOM Exact")
        }
        if (sample.size >= 2 && sample[0] == 0xFE.toByte() && sample[1] == 0xFF.toByte()) {
            return EncodingDetectionResult("UTF-16BE", hasBom = true, confidence = "BOM Exact")
        }

        // Heuristic UTF-16 without BOM: check null-byte distribution in even/odd indices
        if (sample.size >= 8) {
            var evenZeros = 0
            var oddZeros = 0
            val limit = minOf(sample.size, 512)
            for (i in 0 until limit) {
                if (sample[i].toInt() == 0) {
                    if (i % 2 == 0) evenZeros++ else oddZeros++
                }
            }
            val half = limit / 2
            if (oddZeros > half / 3 && evenZeros < oddZeros / 4) {
                return EncodingDetectionResult("UTF-16LE", hasBom = false, confidence = "Heuristic")
            }
            if (evenZeros > half / 3 && oddZeros < evenZeros / 4) {
                return EncodingDetectionResult("UTF-16BE", hasBom = false, confidence = "Heuristic")
            }
        }

        // Validate UTF-8 sequences
        return if (isValidUtf8(sample)) {
            EncodingDetectionResult("UTF-8", hasBom = false, confidence = "Validated UTF-8")
        } else {
            EncodingDetectionResult("ISO-8859-1", hasBom = false, confidence = "Fallback 8-bit")
        }
    }

    private fun isValidUtf8(bytes: ByteArray): Boolean {
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            val follow = when {
                b <= 0x7F -> 0
                b in 0xC2..0xDF -> 1
                b in 0xE0..0xEF -> 2
                b in 0xF0..0xF4 -> 3
                else -> return false
            }
            if (i + follow >= bytes.size) break
            for (j in 1..follow) {
                val c = bytes[i + j].toInt() and 0xFF
                if (c !in 0x80..0xBF) return false
            }
            i += follow + 1
        }
        return true
    }

    fun inspectSignature(header: ByteArray): FileSignatureResult {
        val magicHex = header.take(16).joinToString(" ") { "%02X".format(it) }
        fun startsWith(vararg ints: Int): Boolean {
            if (header.size < ints.size) return false
            return ints.indices.all { (header[it].toInt() and 0xFF) == ints[it] }
        }
        return when {
            startsWith(0x50, 0x4B, 0x03, 0x04) || startsWith(0x50, 0x4B, 0x05, 0x06) ->
                FileSignatureResult("ZIP / APK / JAR Container", magicHex, "application/zip")
            startsWith(0x64, 0x65, 0x78, 0x0A) ->
                FileSignatureResult("Dalvik Executable (DEX)", magicHex, "application/octet-stream")
            startsWith(0x7F, 0x45, 0x4C, 0x46) ->
                FileSignatureResult("ELF Native Binary / .so", magicHex, "application/x-sharedlib")
            startsWith(0x03, 0x00, 0x08, 0x00) ->
                FileSignatureResult("Android Binary XML (AXML)", magicHex, "application/xml")
            startsWith(0x02, 0x00, 0x0C, 0x00) ->
                FileSignatureResult("Android Resource Table (ARSC)", magicHex, "application/octet-stream")
            startsWith(0x53, 0x51, 0x4C, 0x69, 0x74, 0x65, 0x20, 0x66) ->
                FileSignatureResult("SQLite 3 Database", magicHex, "application/vnd.sqlite3")
            startsWith(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) ->
                FileSignatureResult("7-Zip Archive", magicHex, "application/x-7z-compressed")
            startsWith(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07) ->
                FileSignatureResult("RAR Archive", magicHex, "application/vnd.rar")
            startsWith(0x1F, 0x8B) ->
                FileSignatureResult("GZIP Compressed Stream", magicHex, "application/gzip")
            startsWith(0x42, 0x5A, 0x68) ->
                FileSignatureResult("BZIP2 Compressed Stream", magicHex, "application/x-bzip2")
            startsWith(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) ->
                FileSignatureResult("XZ Compressed Stream", magicHex, "application/x-xz")
            startsWith(0x28, 0xB5, 0x2F, 0xFD) ->
                FileSignatureResult("Zstandard (ZSTD) Stream", magicHex, "application/zstd")
            startsWith(0x04, 0x22, 0x4D, 0x18) ->
                FileSignatureResult("LZ4 Frame", magicHex, "application/x-lz4")
            startsWith(0x89, 0x50, 0x4E, 0x47) ->
                FileSignatureResult("PNG Image", magicHex, "image/png")
            startsWith(0xFF, 0xD8, 0xFF) ->
                FileSignatureResult("JPEG Image", magicHex, "image/jpeg")
            startsWith(0x47, 0x49, 0x46, 0x38) ->
                FileSignatureResult("GIF Image", magicHex, "image/gif")
            startsWith(0x52, 0x49, 0x46, 0x46) && header.size >= 12 &&
                header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() ->
                FileSignatureResult("WEBP Image", magicHex, "image/webp")
            startsWith(0x25, 0x50, 0x44, 0x46) ->
                FileSignatureResult("PDF Document", magicHex, "application/pdf")
            startsWith(0x49, 0x44, 0x33) || startsWith(0xFF, 0xFB) ->
                FileSignatureResult("MP3 Audio", magicHex, "audio/mpeg")
            startsWith(0x66, 0x4C, 0x61, 0x43) ->
                FileSignatureResult("FLAC Audio", magicHex, "audio/flac")
            startsWith(0x4F, 0x67, 0x67, 0x53) ->
                FileSignatureResult("OGG Media Container", magicHex, "audio/ogg")
            startsWith(0x1A, 0x45, 0xDF, 0xA3) ->
                FileSignatureResult("MKV / WebM Container", magicHex, "video/webm")
            header.size >= 8 && header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte() ->
                FileSignatureResult("MP4 / M4A ISO Media", magicHex, "video/mp4")
            header.all { b ->
                val v = b.toInt() and 0xFF
                v == 9 || v == 10 || v == 13 || v in 32..126 || v >= 0x80
            } -> FileSignatureResult("Plain Text / Source Code", magicHex, "text/plain")
            else -> FileSignatureResult("Unknown Binary Data", magicHex, "application/octet-stream")
        }
    }

    fun encodeBase64(input: String): String =
        Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    fun decodeBase64(input: String): Result<String> = runCatching {
        String(Base64.decode(input.trim(), Base64.DEFAULT), Charsets.UTF_8)
    }

    fun encodeUrl(input: String): String = URLEncoder.encode(input, "UTF-8")

    fun decodeUrl(input: String): Result<String> = runCatching {
        URLDecoder.decode(input, "UTF-8")
    }

    fun resolveCharset(name: String): Charset = runCatching { Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
}
