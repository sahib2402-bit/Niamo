package com.niamo.nmanager.dex

import com.niamo.nmanager.filesystem.HashAndCryptoUtils.toHexString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32
import java.util.zip.ZipFile
import kotlin.math.log2

data class DexIntegrityReport(
    val entryName: String,
    val sizeBytes: Long,
    val magicHeader: String,
    val isStandardDex: Boolean,
    val dexVersion: String,
    val headerAdler32Hex: String,
    val computedAdler32Hex: String,
    val checksumValid: Boolean,
    val sha1SignatureValid: Boolean,
    val md5: String,
    val sha256: String,
    val entropyBitsPerByte: Double,
    val protectionNotes: List<String>
)

data class EncryptedDexContainerReport(
    val sourceFile: File,
    val isApkContainer: Boolean,
    val dexReports: List<DexIntegrityReport>,
    val detectedIndicators: List<String>,
    val suspiciousBlobs: List<Pair<String, Long>>,
    val summaryNote: String
)

data class AuthorizedXorPreviewResult(
    val entryName: String,
    val decryptedMagic: String,
    val isValidDexHeader: Boolean,
    val checksumValid: Boolean,
    val sizeBytes: Long,
    val message: String
)

object EncryptedDexAnalyzer {

    private val knownPackerSignatures: List<Pair<String, String>> = listOf(
        "libjiagu" to "Qihoo 360 Jiagu packer native library",
        "libprotectclass" to "360 Jiagu protection module",
        "libsecexe" to "Bangcle / SecNeo DEX shield",
        "libdexhelper" to "Bangcle DexHelper native loader",
        "libshell" to "Tencent Legu / shell loader",
        "libtup" to "Tencent Tup protection",
        "libexec" to "Ijiami / native DEX protection",
        "libbaiduprotect" to "Baidu AppProtect native loader",
        "libsgmain" to "Alibaba SecurityGuard native library",
        "libmobisec" to "Alibaba Mobisec wrapper",
        "libapkprotect" to "ApkProtect native wrapper",
        "dexprotector" to "DexProtector indicator"
    )

    suspend fun inspectTarget(targetFile: File): Result<EncryptedDexContainerReport> = withContext(Dispatchers.IO) {
        runCatching {
            if (!targetFile.exists()) throw IllegalArgumentException("Target file not found")

            val isApk = targetFile.extension.equals("apk", ignoreCase = true) ||
                targetFile.extension.equals("zip", ignoreCase = true)

            if (!isApk) {
                val bytes = targetFile.readBytes()
                val report = analyzeDexBytes(targetFile.name, bytes)
                val indicators = mutableListOf<String>()
                if (!report.isStandardDex) {
                    indicators += if (bytes.size >= 4 && bytes[0] == 'N'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == 'E'.code.toByte() && bytes[3] == 'X'.code.toByte()) {
                        "NDEX authorized user wrapper header detected"
                    } else {
                        "Non-standard DEX magic ('${report.magicHeader}'); file appears encrypted or custom-packed"
                    }
                }
                if (report.entropyBitsPerByte > 7.4) {
                    indicators += "High Shannon entropy (${String.format("%.2f", report.entropyBitsPerByte)} bits/byte) typical of encrypted/compressed payloads"
                }
                return@runCatching EncryptedDexContainerReport(
                    sourceFile = targetFile,
                    isApkContainer = false,
                    dexReports = listOf(report),
                    detectedIndicators = indicators,
                    suspiciousBlobs = emptyList(),
                    summaryNote = if (report.isStandardDex && report.checksumValid) {
                        "Valid unencrypted DEX file verified."
                    } else {
                        "File is non-standard or encrypted; proprietary third-party packers are reported as unsupported unless a supported user-owned container key is supplied."
                    }
                )
            }

            val dexReports = mutableListOf<DexIntegrityReport>()
            val indicators = linkedSetOf<String>()
            val suspiciousBlobs = mutableListOf<Pair<String, Long>>()

            ZipFile(targetFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    val lower = e.name.lowercase()

                    knownPackerSignatures.forEach { (needle, desc) ->
                        if (lower.contains(needle)) {
                            indicators += "$desc (${e.name})"
                        }
                    }

                    if (lower.endsWith(".dex")) {
                        val bytes = zip.getInputStream(e).readBytes()
                        val rep = analyzeDexBytes(e.name, bytes)
                        dexReports += rep
                        if (!rep.isStandardDex) {
                            indicators += "Encrypted or malformed DEX header in ${e.name}: '${rep.magicHeader}'"
                        } else if (!rep.checksumValid) {
                            indicators += "DEX Adler32 checksum mismatch in ${e.name} (stub or modified header)"
                        }
                        if (rep.entropyBitsPerByte > 7.4) {
                            indicators += "High entropy (${String.format("%.2f", rep.entropyBitsPerByte)}) in ${e.name}"
                        }
                    } else if ((lower.startsWith("assets/") && (lower.endsWith(".dat") || lower.endsWith(".bin") || lower.endsWith(".enc") || lower.endsWith(".so") || lower.contains("dex"))) ||
                        (lower.contains("classes") && !lower.endsWith(".dex"))
                    ) {
                        suspiciousBlobs += e.name to e.size
                    }
                }
            }

            if (dexReports.isEmpty()) {
                indicators += "No standard .dex entries located in APK archive"
            }

            val summary = when {
                indicators.isEmpty() -> "All ${dexReports.size} DEX file(s) passed magic, Adler32, and SHA-1 integrity checks."
                else -> "Detected ${indicators.size} protection or anomaly indicator(s) across ${dexReports.size} DEX entry(ies)."
            }

            EncryptedDexContainerReport(
                sourceFile = targetFile,
                isApkContainer = true,
                dexReports = dexReports.sortedBy { it.entryName },
                detectedIndicators = indicators.toList(),
                suspiciousBlobs = suspiciousBlobs.take(30),
                summaryNote = summary
            )
        }
    }

    suspend fun inspectWithUserXorKey(
        targetFile: File,
        entryName: String?,
        hexKey: String
    ): Result<AuthorizedXorPreviewResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanHex = hexKey.replace(" ", "").replace("0x", "", ignoreCase = true)
            require(cleanHex.isNotEmpty() && cleanHex.length % 2 == 0) {
                "Enter an even-length hex key (e.g. 5A or A5F1)"
            }
            val keyBytes = ByteArray(cleanHex.length / 2) { i ->
                cleanHex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }

            val rawBytes = if (targetFile.extension.equals("apk", ignoreCase = true) ||
                targetFile.extension.equals("zip", ignoreCase = true)
            ) {
                require(!entryName.isNullOrBlank()) { "Select an entry inside the APK to inspect" }
                ZipFile(targetFile).use { zip ->
                    val entry = zip.getEntry(entryName) ?: throw IllegalArgumentException("Entry '$entryName' not found")
                    zip.getInputStream(entry).readBytes()
                }
            } else {
                targetFile.readBytes()
            }

            // Strip optional 8-byte 'NDEX' user wrapper if present
            val payload = if (rawBytes.size > 8 &&
                rawBytes[0] == 'N'.code.toByte() &&
                rawBytes[1] == 'D'.code.toByte() &&
                rawBytes[2] == 'E'.code.toByte() &&
                rawBytes[3] == 'X'.code.toByte()
            ) {
                rawBytes.copyOfRange(8, rawBytes.size)
            } else {
                rawBytes
            }

            val decoded = ByteArray(payload.size) { idx ->
                (payload[idx].toInt() xor keyBytes[idx % keyBytes.size].toInt()).toByte()
            }
            val report = analyzeDexBytes(entryName ?: targetFile.name, decoded)
            AuthorizedXorPreviewResult(
                entryName = entryName ?: targetFile.name,
                decryptedMagic = report.magicHeader,
                isValidDexHeader = report.isStandardDex,
                checksumValid = report.checksumValid,
                sizeBytes = decoded.size.toLong(),
                message = if (report.isStandardDex && report.checksumValid) {
                    "Valid DEX header (v${report.dexVersion}) and Adler32 checksum verified in memory."
                } else {
                    "Decoded magic '${report.magicHeader}' is not a valid standard DEX or checksum failed. Unsupported encryption format or wrong key."
                }
            )
        }
    }

    fun analyzeDexBytes(name: String, bytes: ByteArray): DexIntegrityReport {
        val magicBytes = if (bytes.size >= 8) bytes.copyOfRange(0, 8) else bytes
        val magicReadable = magicBytes.joinToString("") { b ->
            val c = b.toInt() and 0xFF
            when (c) {
                0x0A -> "\\n"
                0x00 -> "\\0"
                in 0x20..0x7E -> c.toChar().toString()
                else -> String.format("\\x%02X", c)
            }
        }
        val isStdDex = bytes.size >= 32 &&
            bytes[0] == 'd'.code.toByte() &&
            bytes[1] == 'e'.code.toByte() &&
            bytes[2] == 'x'.code.toByte() &&
            bytes[3] == '\n'.code.toByte() &&
            bytes[7] == 0.toByte()
        val version = if (isStdDex) String(bytes, 4, 3, Charsets.US_ASCII) else "N/A"

        var hdrAdlerHex = "—"
        var compAdlerHex = "—"
        var adlerValid = false
        var sha1Valid = false

        if (bytes.size >= 32) {
            val hdrAdler = ByteBuffer.wrap(bytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int.toUInt()
            hdrAdlerHex = String.format("%08x", hdrAdler.toLong())

            val adler = Adler32()
            adler.update(bytes, 12, bytes.size - 12)
            val compAdler = adler.value.toUInt()
            compAdlerHex = String.format("%08x", compAdler.toLong())
            adlerValid = isStdDex && (hdrAdler == compAdler)

            val embeddedSha1 = bytes.copyOfRange(12, 32)
            val computedSha1 = MessageDigest.getInstance("SHA-1").apply {
                update(bytes, 32, bytes.size - 32)
            }.digest()
            sha1Valid = isStdDex && embeddedSha1.contentEquals(computedSha1)
        }

        val md5 = MessageDigest.getInstance("MD5").digest(bytes).toHexString()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
        val entropy = computeShannonEntropy(bytes)

        val notes = mutableListOf<String>()
        if (!isStdDex) notes += "Header magic does not match standard DEX (035-041)"
        if (isStdDex && !adlerValid) notes += "Adler32 header checksum mismatch"
        if (isStdDex && !sha1Valid) notes += "Embedded SHA-1 signature mismatch"
        if (entropy > 7.4) notes += "High Shannon entropy (> 7.4 bits/byte)"

        return DexIntegrityReport(
            entryName = name,
            sizeBytes = bytes.size.toLong(),
            magicHeader = magicReadable,
            isStandardDex = isStdDex,
            dexVersion = version,
            headerAdler32Hex = hdrAdlerHex,
            computedAdler32Hex = compAdlerHex,
            checksumValid = adlerValid,
            sha1SignatureValid = sha1Valid,
            md5 = md5,
            sha256 = sha256,
            entropyBitsPerByte = entropy,
            protectionNotes = notes
        )
    }

    private fun computeShannonEntropy(bytes: ByteArray): Double {
        if (bytes.isEmpty()) return 0.0
        val counts = IntArray(256)
        for (b in bytes) counts[b.toInt() and 0xFF]++
        val len = bytes.size.toDouble()
        var entropy = 0.0
        for (c in counts) {
            if (c > 0) {
                val p = c / len
                entropy -= p * log2(p)
            }
        }
        return entropy
    }
}
