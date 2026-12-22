package com.niamo.nmanager.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32
import java.util.zip.ZipFile

data class DexFileHeaderInfo(
    val dexName: String,
    val magicVersion: String,
    val sizeBytes: Int,
    val headerFileSize: Int,
    val storedAdler32: Long,
    val computedAdler32: Long,
    val storedSha1Hex: String,
    val computedSha1Hex: String,
    val classCount: Int,
    val methodCount: Int,
    val fieldCount: Int,
    val stringCount: Int,
    val parseError: String? = null
) {
    val checksumValid: Boolean get() = storedAdler32 == computedAdler32
    val signatureValid: Boolean get() = storedSha1Hex.equals(computedSha1Hex, ignoreCase = true)
    val fileSizeValid: Boolean get() = sizeBytes == headerFileSize
    val isHealthy: Boolean get() = parseError == null && checksumValid && signatureValid && fileSizeValid
}

data class DexRepairReport(
    val dexName: String,
    val fixedFileSize: Boolean,
    val fixedSha1: Boolean,
    val fixedAdler32: Boolean,
    val wasAlreadyHealthy: Boolean,
    val message: String,
    val repairedBytes: ByteArray?
)

data class MultiDexSearchHit(
    val dexName: String,
    val kind: String,
    val value: String
)

data class DexComparisonSummary(
    val leftDex: String,
    val rightDex: String,
    val leftClassCount: Int,
    val rightClassCount: Int,
    val commonClassCount: Int,
    val onlyInLeft: List<String>,
    val onlyInRight: List<String>
)

object DexRepairAndInfoEngine {
    private const val HEADER_MIN_SIZE = 112

    fun inspectDexFiles(apkFile: File, dexNames: List<String>): List<DexFileHeaderInfo> {
        if (!apkFile.exists()) return emptyList()
        return ZipFile(apkFile).use { zip ->
            dexNames.mapNotNull { name ->
                val entry = zip.getEntry(name) ?: return@mapNotNull null
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                inspectDexBytes(name, bytes)
            }
        }
    }

    fun inspectDexBytes(dexName: String, bytes: ByteArray): DexFileHeaderInfo {
        if (bytes.size < HEADER_MIN_SIZE) {
            return DexFileHeaderInfo(
                dexName, "invalid", bytes.size, 0, 0L, 0L, "", "", 0, 0, 0, 0,
                parseError = "File smaller than minimum DEX header ($HEADER_MIN_SIZE bytes)."
            )
        }
        val magic = bytes.copyOfRange(0, 8).toString(Charsets.US_ASCII)
        if (!magic.startsWith("dex\n")) {
            return DexFileHeaderInfo(
                dexName, magic.trim(), bytes.size, 0, 0L, 0L, "", "", 0, 0, 0, 0,
                parseError = "Missing DEX magic prefix ('dex\\n')."
            )
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val storedChecksum = bb.getInt(8).toLong() and 0xFFFFFFFFL
        val storedSha1 = bytes.copyOfRange(12, 32).joinToString("") { "%02x".format(it) }
        val headerFileSize = bb.getInt(32)

        val computedSha1 = sha1Hex(bytes, 32, bytes.size - 32)
        val computedChecksum = adler32(bytes, 12, bytes.size - 12)

        var clsCount = 0
        var mthCount = 0
        var fldCount = 0
        var strCount = 0
        val parseErr = runCatching {
            val dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), bytes.inputStream())
            clsCount = dex.classes.size
            strCount = dex.stringSection.size
            mthCount = dex.methodSection.size
            fldCount = dex.fieldSection.size
        }.exceptionOrNull()?.message

        return DexFileHeaderInfo(
            dexName = dexName,
            magicVersion = magic.trim().replace("\n", " ").replace("\u0000", ""),
            sizeBytes = bytes.size,
            headerFileSize = headerFileSize,
            storedAdler32 = storedChecksum,
            computedAdler32 = computedChecksum,
            storedSha1Hex = storedSha1,
            computedSha1Hex = computedSha1,
            classCount = clsCount,
            methodCount = mthCount,
            fieldCount = fldCount,
            stringCount = strCount,
            parseError = parseErr
        )
    }

    /**
     * Validates and repairs DEX header file_size, SHA-1 signature, and Adler32 checksum.
     * Refuses to fabricate bytes when the magic prefix is missing or truncated.
     */
    fun repairDexBytes(dexName: String, original: ByteArray): DexRepairReport {
        if (original.size < HEADER_MIN_SIZE) {
            return DexRepairReport(dexName, false, false, false, false, "Cannot repair: DEX file is truncated (< 112 bytes).", null)
        }
        val magic = original.copyOfRange(0, 4).toString(Charsets.US_ASCII)
        if (magic != "dex\n") {
            return DexRepairReport(dexName, false, false, false, false, "Cannot repair: invalid DEX magic header.", null)
        }

        val repaired = original.copyOf()
        val bb = ByteBuffer.wrap(repaired).order(ByteOrder.LITTLE_ENDIAN)

        val oldFileSize = bb.getInt(32)
        val fixedSize = oldFileSize != repaired.size
        if (fixedSize) bb.putInt(32, repaired.size)

        val oldSha1 = repaired.copyOfRange(12, 32)
        val newSha1 = MessageDigest.getInstance("SHA-1").apply {
            update(repaired, 32, repaired.size - 32)
        }.digest()
        val fixedSha1 = !oldSha1.contentEquals(newSha1)
        if (fixedSha1) System.arraycopy(newSha1, 0, repaired, 12, 20)

        val oldChecksum = bb.getInt(8).toLong() and 0xFFFFFFFFL
        val newChecksum = adler32(repaired, 12, repaired.size - 12)
        val fixedChecksum = oldChecksum != newChecksum
        if (fixedChecksum) bb.putInt(8, newChecksum.toInt())

        val healthy = !fixedSize && !fixedSha1 && !fixedChecksum
        val details = buildList {
            if (fixedSize) add("file_size ($oldFileSize -> ${repaired.size})")
            if (fixedSha1) add("SHA-1 signature")
            if (fixedChecksum) add("Adler32 checksum")
        }
        return DexRepairReport(
            dexName = dexName,
            fixedFileSize = fixedSize,
            fixedSha1 = fixedSha1,
            fixedAdler32 = fixedChecksum,
            wasAlreadyHealthy = healthy,
            message = if (healthy) "$dexName header, SHA-1, and Adler32 are already valid."
            else "Repaired ${details.joinToString(", ")} in $dexName.",
            repairedBytes = repaired
        )
    }

    fun searchAcrossDex(
        apkFile: File,
        dexNames: List<String>,
        query: String,
        maxHits: Int = 150
    ): List<MultiDexSearchHit> {
        val q = query.trim()
        if (q.isEmpty() || !apkFile.exists()) return emptyList()
        val hits = mutableListOf<MultiDexSearchHit>()
        ZipFile(apkFile).use { zip ->
            for (name in dexNames) {
                if (hits.size >= maxHits) break
                val entry = zip.getEntry(name) ?: continue
                runCatching {
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    val dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), bytes.inputStream())
                    for (cls in dex.classes) {
                        if (hits.size >= maxHits) break
                        if (cls.type.contains(q, ignoreCase = true)) {
                            hits += MultiDexSearchHit(name, "Class", cls.type)
                        }
                        for (m in cls.methods) {
                            if (hits.size >= maxHits) break
                            if (m.name.contains(q, ignoreCase = true)) {
                                hits += MultiDexSearchHit(name, "Method", "${cls.type}->${m.name}")
                            }
                        }
                    }
                    if (hits.size < maxHits) {
                        for (i in 0 until dex.stringSection.size) {
                            if (hits.size >= maxHits) break
                            val s = dex.stringSection[i]
                            if (s.contains(q, ignoreCase = true)) {
                                hits += MultiDexSearchHit(name, "String", s.take(140))
                            }
                        }
                    }
                }
            }
        }
        return hits
    }

    fun compareDexPair(apkFile: File, leftDex: String, rightDex: String): Result<DexComparisonSummary> = runCatching {
        ZipFile(apkFile).use { zip ->
            fun readClasses(name: String): Set<String> {
                val entry = zip.getEntry(name) ?: throw IllegalArgumentException("Missing $name in APK.")
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), bytes.inputStream())
                return dex.classes.map { it.type }.toSet()
            }
            val left = readClasses(leftDex)
            val right = readClasses(rightDex)
            val common = left.intersect(right).size
            DexComparisonSummary(
                leftDex = leftDex,
                rightDex = rightDex,
                leftClassCount = left.size,
                rightClassCount = right.size,
                commonClassCount = common,
                onlyInLeft = (left - right).sorted().take(100),
                onlyInRight = (right - left).sorted().take(100)
            )
        }
    }

    fun dexToJarStatusMessage(): String =
        "DEX-to-JAR conversion requires a desktop JVM bytecode converter (such as dex2jar/d2j-dex2jar) which is not bundled inside the Android runtime. " +
            "Use DEX Editor Plus / DEX Information / Search to inspect bytecode directly, or export the selected DEX files to convert on desktop."

    private fun adler32(bytes: ByteArray, offset: Int, length: Int): Long {
        val adler = Adler32()
        adler.update(bytes, offset, length)
        return adler.value
    }

    private fun sha1Hex(bytes: ByteArray, offset: Int, length: Int): String =
        MessageDigest.getInstance("SHA-1").apply {
            update(bytes, offset, length)
        }.digest().joinToString("") { "%02x".format(it) }
}
