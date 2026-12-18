package com.niamo.nmanager.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile

data class HexPage(
    val offset: Long,
    val bytes: ByteArray,
    val totalFileSize: Long
)

object HexEditorEngine {

    const val PAGE_SIZE = 4096 // 256 rows x 16 bytes = 4 KB page for fast streaming

    suspend fun readPage(file: File, pageOffset: Long, length: Int = PAGE_SIZE): Result<HexPage> =
        withContext(Dispatchers.IO) {
            runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val total = raf.length()
                    val clampedOffset = pageOffset.coerceIn(0L, (total - 1).coerceAtLeast(0L))
                    val alignedOffset = (clampedOffset / 16L) * 16L
                    raf.seek(alignedOffset)
                    val toRead = minOf(length.toLong(), (total - alignedOffset).coerceAtLeast(0L)).toInt()
                    val buf = ByteArray(toRead)
                    if (toRead > 0) raf.readFully(buf)
                    HexPage(alignedOffset, buf, total)
                }
            }
        }

    suspend fun searchBytes(
        file: File,
        needle: ByteArray,
        startOffset: Long = 0L
    ): Result<Long?> = withContext(Dispatchers.IO) {
        runCatching {
            if (needle.isEmpty()) return@runCatching null
            RandomAccessFile(file, "r").use { raf ->
                val total = raf.length()
                if (startOffset >= total) return@runCatching null
                val chunk = ByteArray(64 * 1024 + needle.size)
                var pos = startOffset.coerceAtLeast(0L)
                while (pos < total) {
                    raf.seek(pos)
                    val read = raf.read(chunk)
                    if (read <= 0) break
                    val limit = read - needle.size
                    for (i in 0..limit) {
                        var match = true
                        for (j in needle.indices) {
                            if (chunk[i + j] != needle[j]) {
                                match = false
                                break
                            }
                        }
                        if (match) return@runCatching pos + i
                    }
                    if (pos + read >= total) break
                    pos += (read - needle.size + 1).coerceAtLeast(1)
                }
                null
            }
        }
    }

    fun parseHexPattern(input: String): Result<ByteArray> = runCatching {
        val cleaned = input.replace(Regex("\\s+"), "")
        require(cleaned.isNotEmpty() && cleaned.length % 2 == 0) {
            "Enter an even number of hex digits (e.g. 50 4B 03 04)"
        }
        ByteArray(cleaned.length / 2) { idx ->
            cleaned.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    suspend fun applyEditsAtomically(
        file: File,
        stagedPatches: Map<Long, Byte>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (stagedPatches.isEmpty()) return@runCatching
            val tempFile = File(file.parentFile, ".${file.name}.hex.tmp")
            FileInputStream(file).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var offset = 0L
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        for (i in 0 until read) {
                            val patch = stagedPatches[offset + i]
                            if (patch != null) {
                                buf[i] = patch
                            }
                        }
                        output.write(buf, 0, read)
                        offset += read
                    }
                    output.fd.sync()
                }
            }
            if (!tempFile.renameTo(file)) {
                tempFile.copyTo(file, overwrite = true)
                tempFile.delete()
            }
        }
    }
}
