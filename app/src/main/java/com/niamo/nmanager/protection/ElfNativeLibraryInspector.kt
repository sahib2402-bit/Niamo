package com.niamo.nmanager.protection

import com.niamo.nmanager.security.AppProtectionEngine
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/**
 * Real ELF32/ELF64 binary header parser for native `.so` libraries inside APKs.
 * Checks magic bytes, ABI folder accuracy, SHA-256 hash, and Android 15+/16+ 16KB page alignment
 * via PT_LOAD program header `p_align`.
 */
object ElfNativeLibraryInspector {

    private const val PT_LOAD = 1
    private const val PAGE_16KB = 16384L

    private const val EM_386 = 3
    private const val EM_ARM = 40
    private const val EM_X86_64 = 62
    private const val EM_AARCH64 = 183

    fun inspectApkLibraries(apkFile: File): List<NativeLibraryReport> {
        if (!apkFile.isFile) return emptyList()
        val results = mutableListOf<NativeLibraryReport>()
        ZipFile(apkFile).use { zip ->
            zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.startsWith("lib/") && it.name.endsWith(".so") }
                .sortedBy { it.name }
                .forEach { entry ->
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    val declaredAbi = entry.name.split('/').getOrNull(1).orEmpty()
                    results.add(inspectBytes(entry.name, declaredAbi, bytes))
                }
        }
        return results
    }

    fun inspectBytes(
        entryPath: String,
        declaredAbi: String,
        bytes: ByteArray,
    ): NativeLibraryReport {
        val sha = AppProtectionEngine.sha256Hex(bytes)
        if (bytes.size < 52 ||
            bytes[0] != 0x7F.toByte() ||
            bytes[1] != 'E'.code.toByte() ||
            bytes[2] != 'L'.code.toByte() ||
            bytes[3] != 'F'.code.toByte()
        ) {
            return NativeLibraryReport(
                entryPath = entryPath,
                declaredAbi = declaredAbi,
                detectedArch = "Invalid ELF",
                elfBits = 0,
                isValidElf = false,
                abiMatchesFolder = false,
                pageAligned16Kb = false,
                minLoadAlignBytes = 0L,
                sizeBytes = bytes.size.toLong(),
                sha256 = sha,
                warning = "Not a valid ELF shared library (missing 0x7F ELF header).",
            )
        }

        val elfClass = bytes[4].toInt() and 0xFF // 1=32-bit, 2=64-bit
        val elfData = bytes[5].toInt() and 0xFF // 1=LE, 2=BE
        val order = if (elfData == 2) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        val buf = ByteBuffer.wrap(bytes).order(order)

        val eMachine = buf.getShort(18).toInt() and 0xFFFF
        val (detectedArch, expectedAbi) = when (eMachine) {
            EM_AARCH64 -> "ARM64 (aarch64)" to "arm64-v8a"
            EM_ARM -> "ARM32 (arm)" to "armeabi-v7a"
            EM_X86_64 -> "x86_64" to "x86_64"
            EM_386 -> "x86" to "x86"
            else -> "Unknown ($eMachine)" to ""
        }
        val elfBits = when (elfClass) {
            2 -> 64
            1 -> 32
            else -> 0
        }
        val abiMatches = expectedAbi.isEmpty() || declaredAbi.equals(expectedAbi, ignoreCase = true)

        val minLoadAlign = parseMinPtLoadAlignment(buf, bytes.size, elfClass)
        val aligned16Kb = elfBits != 64 || minLoadAlign >= PAGE_16KB || minLoadAlign == 0L

        val warnings = mutableListOf<String>()
        if (!abiMatches) {
            warnings.add("ABI mismatch: $detectedArch placed inside lib/$declaredAbi/.")
        }
        if (elfBits == 64 && minLoadAlign in 1L until PAGE_16KB) {
            warnings.add("PT_LOAD align=$minLoadAlign bytes (< 16KB). May fail on Android 15+/16+ 16KB page devices.")
        }

        return NativeLibraryReport(
            entryPath = entryPath,
            declaredAbi = declaredAbi,
            detectedArch = detectedArch,
            elfBits = elfBits,
            isValidElf = true,
            abiMatchesFolder = abiMatches,
            pageAligned16Kb = aligned16Kb,
            minLoadAlignBytes = minLoadAlign,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha,
            warning = warnings.joinToString(" ").ifBlank { null },
        )
    }

    private fun parseMinPtLoadAlignment(buf: ByteBuffer, size: Int, elfClass: Int): Long {
        return runCatching {
            var minAlign = Long.MAX_VALUE
            if (elfClass == 2 && size >= 64) {
                val phOff = buf.getLong(32)
                val phEntSize = buf.getShort(54).toInt() and 0xFFFF
                val phNum = buf.getShort(56).toInt() and 0xFFFF
                if (phOff > 0 && phEntSize >= 56) {
                    for (i in 0 until phNum) {
                        val off = phOff + i.toLong() * phEntSize
                        if (off + 56 > size) break
                        val pType = buf.getInt(off.toInt())
                        if (pType == PT_LOAD) {
                            val pAlign = buf.getLong((off + 48).toInt())
                            if (pAlign > 0 && pAlign < minAlign) {
                                minAlign = pAlign
                            }
                        }
                    }
                }
            } else if (elfClass == 1 && size >= 52) {
                val phOff = buf.getInt(28).toLong() and 0xFFFFFFFFL
                val phEntSize = buf.getShort(42).toInt() and 0xFFFF
                val phNum = buf.getShort(44).toInt() and 0xFFFF
                if (phOff > 0 && phEntSize >= 32) {
                    for (i in 0 until phNum) {
                        val off = phOff + i.toLong() * phEntSize
                        if (off + 32 > size) break
                        val pType = buf.getInt(off.toInt())
                        if (pType == PT_LOAD) {
                            val pAlign = buf.getInt((off + 28).toInt()).toLong() and 0xFFFFFFFFL
                            if (pAlign > 0 && pAlign < minAlign) {
                                minAlign = pAlign
                            }
                        }
                    }
                }
            }
            if (minAlign == Long.MAX_VALUE) 0L else minAlign
        }.getOrDefault(0L)
    }
}
