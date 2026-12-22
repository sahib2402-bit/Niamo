package com.niamo.nmanager.apk

import android.os.Build
import com.niamo.nmanager.protection.ElfNativeLibraryInspector
import com.niamo.nmanager.resources.AxmlParser
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class NativeLibEntryFingerprint(
    val entryPath: String,
    val abi: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val method: Int,
    val isValidElf: Boolean,
    val dataOffset: Long?,
    val alignmentBytes: Int,
) {
    val isStored: Boolean get() = method == ZipEntry.STORED
    val isAligned: Boolean
        get() = if (!isStored) true else (dataOffset != null && dataOffset >= 0L && dataOffset % alignmentBytes.toLong() == 0L)
}

data class AbiCompatibilityReport(
    val deviceAbis: List<String>,
    val apkAbis: List<String>,
    val matchingAbis: List<String>,
    val isCompatibleWithDevice: Boolean,
    val isUniversalOrNoNative: Boolean,
    val hasLibMain: Boolean,
    val libMainAbis: List<String>,
    val isSplitBaseWarning: Boolean,
    val splitIndicators: List<String>,
    val extractNativeLibsFalse: Boolean,
    val nativeLibraries: List<NativeLibEntryFingerprint>,
    val warnings: List<String>,
) {
    fun summaryLine(): String = when {
        nativeLibraries.isEmpty() -> "No native .so libraries (ABI-independent)"
        isCompatibleWithDevice -> "Compatible (${matchingAbis.joinToString()}) • ${nativeLibraries.size} .so lib(s)"
        else -> "INCOMPATIBLE: Device=${deviceAbis.joinToString()}, APK=${apkAbis.joinToString()}"
    }
}

data class NativeLibraryDiffReport(
    val originalCount: Int,
    val rebuiltCount: Int,
    val missingEntries: List<String>,
    val modifiedShaEntries: List<String>,
    val unalignedStoredEntries: List<String>,
    val libMainPreserved: Boolean,
    val allPreserved: Boolean,
    val summary: String,
)

/**
 * Real ABI & native `.so` compatibility analyzer + pre/post rebuild SHA-256 validator.
 * Directly guards against "App isn't compatible with your tablet", "UnsatisfiedLinkError",
 * and "Failed to load 'libmain.so'" caused by stripped/corrupted/unaligned native libraries.
 */
object AbiCompatibilityAnalyzer {

    fun analyzeApk(apkFile: File): AbiCompatibilityReport {
        val deviceAbis = Build.SUPPORTED_ABIS.orEmpty().toList()
        val libs = mutableListOf<NativeLibEntryFingerprint>()
        val splitIndicators = mutableListOf<String>()
        var extractNativeLibsFalse = false

        ZipFile(apkFile).use { zip ->
            val manifestEntry = zip.getEntry("AndroidManifest.xml")
            if (manifestEntry != null) {
                val manifestBytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                val xml = AxmlParser.decodeXml(manifestBytes).getOrNull().orEmpty()
                if (xml.contains("android:isSplitRequired=\"true\"", ignoreCase = true)) {
                    splitIndicators += "Manifest declares android:isSplitRequired=\"true\" (requires companion split APKs)."
                }
                if (xml.contains("com.android.vending.splits.required", ignoreCase = true)) {
                    splitIndicators += "Play App Bundle split metadata detected (com.android.vending.splits.required)."
                }
                if (xml.contains("android:splitTypes=", ignoreCase = true)) {
                    splitIndicators += "Manifest declares android:splitTypes attribute."
                }
                if (xml.contains("android:extractNativeLibs=\"false\"", ignoreCase = true)) {
                    extractNativeLibsFalse = true
                }
            }

            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (e.isDirectory) continue
                val norm = e.name.replace('\\', '/')
                val lower = norm.lowercase(Locale.ROOT)
                if (!lower.startsWith("lib/") || !lower.endsWith(".so")) continue
                val parts = norm.split('/')
                if (parts.size < 3) continue
                val abi = parts[1]
                val fileName = parts.last()
                val bytes = zip.getInputStream(e).use { it.readBytes() }
                val elf = ElfNativeLibraryInspector.inspectBytes(norm, abi, bytes)
                val alignReq = if (ApkZipAligner.requires16KbAlignment(bytes)) 16384 else 4096
                val offset = if (e.method == ZipEntry.STORED) {
                    ApkZipAligner.inspectEntryDataOffset(apkFile, norm)
                } else null
                libs += NativeLibEntryFingerprint(
                    entryPath = norm,
                    abi = abi,
                    fileName = fileName,
                    sizeBytes = bytes.size.toLong(),
                    sha256 = sha256Hex(bytes),
                    method = e.method,
                    isValidElf = elf.isValidElf,
                    dataOffset = offset,
                    alignmentBytes = alignReq,
                )
            }
        }

        val apkAbis = libs.map { it.abi }.distinct().sorted()
        val matchingAbis = deviceAbis.filter { it in apkAbis }
        val isNoNative = libs.isEmpty()
        val compatible = isNoNative || matchingAbis.isNotEmpty()
        val libMainAbis = libs.filter { it.fileName.equals("libmain.so", ignoreCase = true) }.map { it.abi }.distinct()
        val hasLibMain = libMainAbis.isNotEmpty()

        val warnings = mutableListOf<String>()
        if (!compatible) {
            warnings += "Device supports [${deviceAbis.joinToString()}], but APK only contains [${apkAbis.joinToString()}]. Android will show 'App isn't compatible with your device'."
        }
        if (splitIndicators.isNotEmpty()) {
            warnings += splitIndicators
            warnings += "Modifying a single base APK from a split bundle may break runtime resources/native libs unless all required split APKs match."
        }
        if (extractNativeLibsFalse) {
            val unaligned = libs.filter { !it.isStored || !it.isAligned }
            if (unaligned.isNotEmpty()) {
                warnings += "extractNativeLibs=false requires all .so files to be STORED and page-aligned (4KB/16KB). ${unaligned.size} lib(s) need alignment/store."
            }
        }
        val badElf = libs.filter { !it.isValidElf }
        if (badElf.isNotEmpty()) {
            warnings += "${badElf.size} native library file(s) failed ELF header validation: ${badElf.take(3).joinToString { it.entryPath }}"
        }

        return AbiCompatibilityReport(
            deviceAbis = deviceAbis,
            apkAbis = apkAbis,
            matchingAbis = matchingAbis,
            isCompatibleWithDevice = compatible,
            isUniversalOrNoNative = isNoNative || apkAbis.size >= 2,
            hasLibMain = hasLibMain,
            libMainAbis = libMainAbis,
            isSplitBaseWarning = splitIndicators.isNotEmpty(),
            splitIndicators = splitIndicators,
            extractNativeLibsFalse = extractNativeLibsFalse,
            nativeLibraries = libs,
            warnings = warnings,
        )
    }

    /**
     * Compares every original `lib/<abi>/<name>.so` entry in [originalApk] against [rebuiltApk]
     * using exact SHA-256 digests and ZIP payload alignment checks.
     */
    fun compareNativeLibraries(
        originalApk: File,
        rebuiltApk: File
    ): NativeLibraryDiffReport {
        val before = readNativeFingerprints(originalApk)
        val after = readNativeFingerprints(rebuiltApk)

        val missing = mutableListOf<String>()
        val modified = mutableListOf<String>()
        val unaligned = mutableListOf<String>()

        for ((path, origFp) in before) {
            val newFp = after[path]
            if (newFp == null) {
                missing += path
                continue
            }
            if (!origFp.sha256.equals(newFp.sha256, ignoreCase = true)) {
                modified += path
            }
            if (newFp.isStored && !newFp.isAligned) {
                unaligned += "$path (offset=${newFp.dataOffset}, req=${newFp.alignmentBytes})"
            }
        }

        val beforeHasLibMain = before.keys.any { it.lowercase(Locale.ROOT).endsWith("/libmain.so") }
        val libMainMissing = beforeHasLibMain && (missing + modified).any { it.lowercase(Locale.ROOT).endsWith("/libmain.so") }
        val allOk = missing.isEmpty() && modified.isEmpty() && unaligned.isEmpty()

        val summary = when {
            before.isEmpty() -> "No native .so libraries in original APK."
            allOk -> "Verified ${before.size}/${before.size} native .so lib(s) preserved (SHA-256 identical & aligned)."
            else -> buildList {
                if (missing.isNotEmpty()) add("missing=${missing.size}")
                if (modified.isNotEmpty()) add("shaMismatch=${modified.size}")
                if (unaligned.isNotEmpty()) add("unaligned=${unaligned.size}")
            }.joinToString(", ").let { "Native lib issue: $it" }
        }

        return NativeLibraryDiffReport(
            originalCount = before.size,
            rebuiltCount = after.size,
            missingEntries = missing,
            modifiedShaEntries = modified,
            unalignedStoredEntries = unaligned,
            libMainPreserved = !libMainMissing,
            allPreserved = allOk,
            summary = summary,
        )
    }

    private fun readNativeFingerprints(apkFile: File): Map<String, NativeLibEntryFingerprint> {
        val map = linkedMapOf<String, NativeLibEntryFingerprint>()
        ZipFile(apkFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (e.isDirectory) continue
                val norm = e.name.replace('\\', '/')
                val lower = norm.lowercase(Locale.ROOT)
                if (!lower.startsWith("lib/") || !lower.endsWith(".so")) continue
                val parts = norm.split('/')
                if (parts.size < 3) continue
                val bytes = zip.getInputStream(e).use { it.readBytes() }
                val alignReq = if (ApkZipAligner.requires16KbAlignment(bytes)) 16384 else 4096
                val offset = if (e.method == ZipEntry.STORED) {
                    ApkZipAligner.inspectEntryDataOffset(apkFile, norm)
                } else null
                map[norm] = NativeLibEntryFingerprint(
                    entryPath = norm,
                    abi = parts[1],
                    fileName = parts.last(),
                    sizeBytes = bytes.size.toLong(),
                    sha256 = sha256Hex(bytes),
                    method = e.method,
                    isValidElf = ElfNativeLibraryInspector.inspectBytes(norm, parts[1], bytes).isValidElf,
                    dataOffset = offset,
                    alignmentBytes = alignReq,
                )
            }
        }
        return map
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append(String.format(Locale.US, "%02x", b))
        return sb.toString()
    }
}
