package com.niamo.nmanager.apk

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Exact-offset ZIP aligner for Android APKs.
 *
 * Tracks the real running byte offset of the output ZIP stream so that every STORED entry's
 * payload starts at an exact multiple of its required alignment:
 * - `resources.arsc`: always STORED and 4-byte aligned (required on Android 11+ / targetSdk 30+).
 * - `lib/<abi>/<name>.so` (when STORED): 4096-byte aligned (or 16384-byte aligned if ELF needs 16KB page size).
 * - Other STORED entries: 4-byte aligned.
 *
 * Strips legacy JAR signature files (`META-INF/<name>.SF`, `.RSA`, `.DSA`, `.EC`, `MANIFEST.MF`, `SIG-*`)
 * so `ApkSigner` can cleanly apply fresh v1/v2/v3 signatures without stale digest conflicts.
 */
object ApkZipAligner {

    private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray) {
            out.write(b)
            bytesWritten += b.size
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            bytesWritten += len
        }
    }

    /**
     * Stateful ZIP writer that aligns every `STORED` entry's actual file-data offset.
     */
    class AlignedZipWriter(rawOut: OutputStream, compressionLevel: Int = 6) : AutoCloseable {
        private val counting = CountingOutputStream(BufferedOutputStream(rawOut, 64 * 1024))
        private val zos = ZipOutputStream(counting).apply {
            setLevel(compressionLevel.coerceIn(0, 9))
        }
        private val writtenNames = HashSet<String>()

        fun hasEntry(name: String): Boolean = name in writtenNames

        fun writeEntry(
            name: String,
            data: ByteArray,
            stored: Boolean,
            alignment: Int = defaultAlignmentFor(name, data)
        ): Boolean {
            val normalized = name.replace('\\', '/')
            if (!writtenNames.add(normalized)) return false

            val entry = ZipEntry(normalized)
            if (stored) {
                val crc = CRC32().apply { update(data) }.value
                entry.method = ZipEntry.STORED
                entry.size = data.size.toLong()
                entry.compressedSize = data.size.toLong()
                entry.crc = crc
                if (alignment > 1) {
                    zos.flush()
                    val nameBytesLen = normalized.toByteArray(Charsets.UTF_8).size
                    val baseHeaderEnd = counting.bytesWritten + 30L + nameBytesLen.toLong()
                    val rem = (baseHeaderEnd % alignment.toLong()).toInt()
                    val pad = if (rem == 0) 0 else alignment - rem
                    if (pad > 0) {
                        entry.extra = ByteArray(pad)
                    }
                }
            } else {
                entry.method = ZipEntry.DEFLATED
            }

            zos.putNextEntry(entry)
            zos.write(data)
            zos.closeEntry()
            return true
        }

        fun writeStoredFromStream(
            name: String,
            size: Long,
            crc: Long,
            alignment: Int,
            copyAction: (OutputStream) -> Unit
        ): Boolean {
            val normalized = name.replace('\\', '/')
            if (!writtenNames.add(normalized)) return false
            val entry = ZipEntry(normalized).apply {
                method = ZipEntry.STORED
                this.size = size
                this.compressedSize = size
                this.crc = crc
            }
            if (alignment > 1) {
                zos.flush()
                val nameBytesLen = normalized.toByteArray(Charsets.UTF_8).size
                val baseHeaderEnd = counting.bytesWritten + 30L + nameBytesLen.toLong()
                val rem = (baseHeaderEnd % alignment.toLong()).toInt()
                val pad = if (rem == 0) 0 else alignment - rem
                if (pad > 0) {
                    entry.extra = ByteArray(pad)
                }
            }
            zos.putNextEntry(entry)
            copyAction(zos)
            zos.closeEntry()
            return true
        }

        fun writeDeflatedFromStream(
            name: String,
            copyAction: (OutputStream) -> Unit
        ): Boolean {
            val normalized = name.replace('\\', '/')
            if (!writtenNames.add(normalized)) return false
            val entry = ZipEntry(normalized).apply {
                method = ZipEntry.DEFLATED
            }
            zos.putNextEntry(entry)
            copyAction(zos)
            zos.closeEntry()
            return true
        }

        override fun close() {
            zos.close()
        }
    }

    fun isLegacySignatureEntry(entryName: String): Boolean {
        val upper = entryName.replace('\\', '/').uppercase(Locale.ROOT)
        if (!upper.startsWith("META-INF/")) return false
        val leaf = upper.substringAfter("META-INF/")
        if (leaf.contains('/')) return false
        return leaf == "MANIFEST.MF" ||
            leaf.endsWith(".SF") ||
            leaf.endsWith(".RSA") ||
            leaf.endsWith(".DSA") ||
            leaf.endsWith(".EC") ||
            leaf.startsWith("SIG-")
    }

    fun defaultAlignmentFor(entryName: String, data: ByteArray? = null): Int {
        val lower = entryName.replace('\\', '/').lowercase(Locale.ROOT)
        return when {
            lower == "resources.arsc" -> 4
            lower.startsWith("lib/") && lower.endsWith(".so") -> {
                if (data != null && requires16KbAlignment(data)) 16384 else 4096
            }
            else -> 4
        }
    }

    /**
     * Checks ELF `PT_LOAD` segment `p_align` values to detect 16KB page-size native libraries.
     */
    fun requires16KbAlignment(soBytes: ByteArray): Boolean {
        if (soBytes.size < 64) return false
        if (soBytes[0] != 0x7F.toByte() || soBytes[1] != 'E'.code.toByte() ||
            soBytes[2] != 'L'.code.toByte() || soBytes[3] != 'F'.code.toByte()
        ) return false
        val eiClass = soBytes[4].toInt() and 0xFF
        val eiData = soBytes[5].toInt() and 0xFF
        val order = if (eiData == 2) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        val buf = ByteBuffer.wrap(soBytes).order(order)
        return runCatching {
            if (eiClass == 2 && soBytes.size >= 64) { // ELF64
                val phOff = buf.getLong(32)
                val phEntSize = buf.getShort(54).toInt() and 0xFFFF
                val phNum = buf.getShort(56).toInt() and 0xFFFF
                for (i in 0 until phNum) {
                    val off = phOff + i.toLong() * phEntSize
                    if (off < 0 || off + 56 > soBytes.size) break
                    val pType = buf.getInt(off.toInt())
                    if (pType == 1) { // PT_LOAD
                        val pAlign = buf.getLong(off.toInt() + 48)
                        if (pAlign >= 16384L) return true
                    }
                }
            } else if (eiClass == 1 && soBytes.size >= 52) { // ELF32
                val phOff = buf.getInt(28).toLong() and 0xFFFFFFFFL
                val phEntSize = buf.getShort(42).toInt() and 0xFFFF
                val phNum = buf.getShort(44).toInt() and 0xFFFF
                for (i in 0 until phNum) {
                    val off = phOff + i.toLong() * phEntSize
                    if (off < 0 || off + 32 > soBytes.size) break
                    val pType = buf.getInt(off.toInt())
                    if (pType == 1) { // PT_LOAD
                        val pAlign = buf.getInt(off.toInt() + 28).toLong() and 0xFFFFFFFFL
                        if (pAlign >= 16384L) return true
                    }
                }
            }
            false
        }.getOrDefault(false)
    }

    /**
     * Copies an APK while stripping old JAR signature metadata and enforcing exact byte alignment
     * for `resources.arsc` (always STORED, 4-byte aligned) and any `STORED` entries (including `.so`).
     */
    fun copyAlignedStrippedApk(
        srcApk: File,
        dstApk: File,
        forceStoreNativeLibs: Boolean = false
    ) {
        dstApk.parentFile?.mkdirs()
        ZipFile(srcApk).use { zip ->
            AlignedZipWriter(FileOutputStream(dstApk)).use { writer ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    val name = e.name
                    if (isLegacySignatureEntry(name)) continue

                    val lower = name.lowercase(Locale.ROOT)
                    val isArsc = lower == "resources.arsc"
                    val isNative = lower.startsWith("lib/") && lower.endsWith(".so")

                    when {
                        isArsc -> {
                            val bytes = zip.getInputStream(e).use { it.readBytes() }
                            writer.writeEntry(name, bytes, stored = true, alignment = 4)
                        }
                        isNative && (e.method == ZipEntry.STORED || forceStoreNativeLibs) -> {
                            val bytes = zip.getInputStream(e).use { it.readBytes() }
                            val align = if (requires16KbAlignment(bytes)) 16384 else 4096
                            writer.writeEntry(name, bytes, stored = true, alignment = align)
                        }
                        e.method == ZipEntry.STORED && e.size >= 0 && e.crc >= 0 -> {
                            writer.writeStoredFromStream(
                                name = name,
                                size = e.size,
                                crc = e.crc,
                                alignment = 4
                            ) { out ->
                                zip.getInputStream(e).use { it.copyTo(out) }
                            }
                        }
                        else -> {
                            writer.writeDeflatedFromStream(name) { out ->
                                zip.getInputStream(e).use { it.copyTo(out) }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Reads the ZIP Central Directory directly from disk to find [targetEntryName] and then reads its
     * local file header to verify the exact payload data offset alignment.
     * Immune to DEFLATED entries carrying data descriptors (flag bit 3).
     */
    fun inspectEntryDataOffset(apkFile: File, targetEntryName: String): Long? {
        return runCatching {
            java.io.RandomAccessFile(apkFile, "r").use { raf ->
                val fileLen = raf.length()
                if (fileLen < 22L) return null
                val searchLen = minOf(fileLen, 65557L).toInt()
                val tailStart = fileLen - searchLen
                val tail = ByteArray(searchLen)
                raf.seek(tailStart)
                raf.readFully(tail)
                val tailBuf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)

                var eocdIdx = -1
                for (i in searchLen - 22 downTo 0) {
                    if (tailBuf.getInt(i) == 0x06054B50) {
                        eocdIdx = i
                        break
                    }
                }
                if (eocdIdx < 0) return null

                val cdCount = tailBuf.getShort(eocdIdx + 10).toInt() and 0xFFFF
                val cdOffset = tailBuf.getInt(eocdIdx + 16).toLong() and 0xFFFFFFFFL
                val targetNormalized = targetEntryName.replace('\\', '/')

                raf.seek(cdOffset)
                val cdHeader = ByteArray(46)
                for (i in 0 until cdCount) {
                    if (raf.read(cdHeader) < 46) return null
                    val buf = ByteBuffer.wrap(cdHeader).order(ByteOrder.LITTLE_ENDIAN)
                    if (buf.getInt(0) != 0x02014B50) return null
                    val method = buf.getShort(10).toInt() and 0xFFFF
                    val nameLen = buf.getShort(28).toInt() and 0xFFFF
                    val extraLen = buf.getShort(30).toInt() and 0xFFFF
                    val commentLen = buf.getShort(32).toInt() and 0xFFFF
                    val localHeaderOffset = buf.getInt(42).toLong() and 0xFFFFFFFFL

                    val nameBytes = ByteArray(nameLen)
                    raf.readFully(nameBytes)
                    val name = String(nameBytes, Charsets.UTF_8).replace('\\', '/')
                    if (name == targetNormalized) {
                        val lfh = ByteArray(30)
                        raf.seek(localHeaderOffset)
                        raf.readFully(lfh)
                        val lfhBuf = ByteBuffer.wrap(lfh).order(ByteOrder.LITTLE_ENDIAN)
                        if (lfhBuf.getInt(0) != 0x04034B50) return null
                        val lfhNameLen = lfhBuf.getShort(26).toInt() and 0xFFFF
                        val lfhExtraLen = lfhBuf.getShort(28).toInt() and 0xFFFF
                        val dataStart = localHeaderOffset + 30L + lfhNameLen.toLong() + lfhExtraLen.toLong()
                        return if (method == ZipEntry.STORED) dataStart else -dataStart
                    }
                    val skip = (extraLen + commentLen).toLong()
                    if (skip > 0L) raf.seek(raf.filePointer + skip)
                }
                null
            }
        }.getOrNull()
    }

    private fun readFully(fis: FileInputStream, dest: ByteArray): Int {
        var total = 0
        while (total < dest.size) {
            val n = fis.read(dest, total, dest.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun skipFully(fis: FileInputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = fis.skip(remaining)
            if (skipped <= 0L) {
                if (fis.read() < 0) break
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }
}
