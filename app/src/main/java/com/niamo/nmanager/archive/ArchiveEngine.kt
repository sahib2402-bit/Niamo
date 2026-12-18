package com.niamo.nmanager.archive

import com.github.junrar.Archive as RarArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveOutputStream
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

enum class ArchiveFormat(val label: String, val supportsCreate: Boolean, val supportsModifyEntries: Boolean, val supportsPassword: Boolean) {
    ZIP("ZIP", true, true, true),
    SEVEN_Z("7Z", true, false, true),
    TAR("TAR", true, false, false),
    TAR_GZ("TAR.GZ", true, false, false),
    GZIP("GZIP", true, false, false),
    BZIP2("BZIP2", true, false, false),
    XZ("XZ", true, false, false),
    ZSTD("ZSTD", true, false, false),
    LZ4("LZ4", true, false, false),
    RAR("RAR4", false, false, false)
}

data class ArchiveEntryItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedSizeBytes: Long,
    val lastModifiedMillis: Long,
    val isEncrypted: Boolean = false
)

data class ArchiveInfo(
    val file: File,
    val format: ArchiveFormat,
    val entryCount: Int,
    val totalUncompressedBytes: Long,
    val totalCompressedBytes: Long,
    val isEncrypted: Boolean
)

data class ArchiveProgress(
    val taskLabel: String,
    val currentEntry: String,
    val processedEntries: Int,
    val totalEntries: Int,
    val isFinished: Boolean = false,
    val error: String? = null
)

object ArchiveEngine {

    fun detectFormat(file: File): ArchiveFormat? {
        val name = file.name.lowercase()
        return when {
            name.endsWith(".tar.gz") || name.endsWith(".tgz") -> ArchiveFormat.TAR_GZ
            name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> ArchiveFormat.BZIP2
            name.endsWith(".tar.xz") || name.endsWith(".txz") -> ArchiveFormat.XZ
            name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar") || name.endsWith(".xapk") -> ArchiveFormat.ZIP
            name.endsWith(".7z") -> ArchiveFormat.SEVEN_Z
            name.endsWith(".tar") -> ArchiveFormat.TAR
            name.endsWith(".gz") -> ArchiveFormat.GZIP
            name.endsWith(".bz2") -> ArchiveFormat.BZIP2
            name.endsWith(".xz") -> ArchiveFormat.XZ
            name.endsWith(".zst") -> ArchiveFormat.ZSTD
            name.endsWith(".lz4") -> ArchiveFormat.LZ4
            name.endsWith(".rar") -> ArchiveFormat.RAR
            else -> null
        }
    }

    suspend fun inspectArchive(file: File, password: String? = null): Result<Pair<ArchiveInfo, List<ArchiveEntryItem>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val format = detectFormat(file)
                    ?: throw IllegalArgumentException("Unsupported archive format: ${file.extension}")
                val entries = when (format) {
                    ArchiveFormat.ZIP -> listZip(file, password)
                    ArchiveFormat.SEVEN_Z -> list7z(file, password)
                    ArchiveFormat.TAR -> listTar(BufferedInputStream(FileInputStream(file)))
                    ArchiveFormat.TAR_GZ -> listTar(GzipCompressorInputStream(BufferedInputStream(FileInputStream(file))))
                    ArchiveFormat.GZIP -> listSingleCompressed(file, file.name.removeSuffix(".gz"))
                    ArchiveFormat.BZIP2 -> {
                        if (file.name.lowercase().endsWith(".tar.bz2") || file.name.lowercase().endsWith(".tbz2")) {
                            listTar(BZip2CompressorInputStream(BufferedInputStream(FileInputStream(file))))
                        } else {
                            listSingleCompressed(file, file.name.removeSuffix(".bz2"))
                        }
                    }
                    ArchiveFormat.XZ -> {
                        if (file.name.lowercase().endsWith(".tar.xz") || file.name.lowercase().endsWith(".txz")) {
                            listTar(XZCompressorInputStream(BufferedInputStream(FileInputStream(file))))
                        } else {
                            listSingleCompressed(file, file.name.removeSuffix(".xz"))
                        }
                    }
                    ArchiveFormat.ZSTD -> listSingleCompressed(file, file.name.removeSuffix(".zst"))
                    ArchiveFormat.LZ4 -> listSingleCompressed(file, file.name.removeSuffix(".lz4"))
                    ArchiveFormat.RAR -> listRar(file)
                }
                val info = ArchiveInfo(
                    file = file,
                    format = format,
                    entryCount = entries.size,
                    totalUncompressedBytes = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                    totalCompressedBytes = file.length(),
                    isEncrypted = entries.any { it.isEncrypted }
                )
                info to entries
            }
        }

    private fun listZip(file: File, password: String?): List<ArchiveEntryItem> {
        val zf = ZipFile(file)
        if (!password.isNullOrEmpty() && zf.isEncrypted) {
            zf.setPassword(password.toCharArray())
        }
        return zf.fileHeaders.map { h ->
            ArchiveEntryItem(
                path = h.fileName,
                name = h.fileName.trimEnd('/').substringAfterLast('/'),
                isDirectory = h.isDirectory,
                sizeBytes = h.uncompressedSize,
                compressedSizeBytes = h.compressedSize,
                lastModifiedMillis = h.lastModifiedTimeEpoch,
                isEncrypted = h.isEncrypted
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun openSevenZ(file: File, password: String?): SevenZFile {
        return if (!password.isNullOrEmpty()) SevenZFile(file, password.toCharArray()) else SevenZFile(file)
    }

    private fun list7z(file: File, password: String?): List<ArchiveEntryItem> {
        val items = mutableListOf<ArchiveEntryItem>()
        openSevenZ(file, password).use { sz ->
            var entry = sz.nextEntry
            while (entry != null) {
                items += ArchiveEntryItem(
                    path = entry.name,
                    name = entry.name.trimEnd('/').substringAfterLast('/'),
                    isDirectory = entry.isDirectory,
                    sizeBytes = entry.size,
                    compressedSizeBytes = -1L,
                    lastModifiedMillis = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L,
                    isEncrypted = false
                )
                entry = sz.nextEntry
            }
        }
        return items
    }

    @Suppress("DEPRECATION")
    private fun listTar(stream: InputStream): List<ArchiveEntryItem> {
        val items = mutableListOf<ArchiveEntryItem>()
        TarArchiveInputStream(stream).use { tis ->
            var entry: TarArchiveEntry? = tis.nextTarEntry
            while (entry != null) {
                items += ArchiveEntryItem(
                    path = entry.name,
                    name = entry.name.trimEnd('/').substringAfterLast('/'),
                    isDirectory = entry.isDirectory,
                    sizeBytes = entry.size,
                    compressedSizeBytes = -1L,
                    lastModifiedMillis = entry.modTime?.time ?: 0L
                )
                entry = tis.nextTarEntry
            }
        }
        return items
    }

    private fun listSingleCompressed(file: File, innerName: String): List<ArchiveEntryItem> {
        return listOf(
            ArchiveEntryItem(
                path = innerName,
                name = innerName,
                isDirectory = false,
                sizeBytes = -1L,
                compressedSizeBytes = file.length(),
                lastModifiedMillis = file.lastModified()
            )
        )
    }

    private fun listRar(file: File): List<ArchiveEntryItem> {
        RarArchive(file).use { rar ->
            if (rar.isEncrypted) {
                throw IllegalStateException("Password-protected RAR archives are not supported.")
            }
            return rar.fileHeaders.map { h ->
                ArchiveEntryItem(
                    path = h.fileName,
                    name = h.fileName.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\'),
                    isDirectory = h.isDirectory,
                    sizeBytes = h.fullUnpackSize,
                    compressedSizeBytes = h.fullPackSize,
                    lastModifiedMillis = h.mTime?.time ?: 0L,
                    isEncrypted = h.isEncrypted
                )
            }
        }
    }

    fun extractArchive(
        archiveFile: File,
        destDir: File,
        selectedPaths: Set<String>? = null,
        password: String? = null
    ): Flow<ArchiveProgress> = flow {
        val format = detectFormat(archiveFile)
            ?: throw IllegalArgumentException("Unsupported archive format")
        if (!destDir.exists()) destDir.mkdirs()

        emit(ArchiveProgress("Extracting ${archiveFile.name}", "", 0, 1))

        when (format) {
            ArchiveFormat.ZIP -> {
                val zf = ZipFile(archiveFile)
                if (!password.isNullOrEmpty() && zf.isEncrypted) {
                    zf.setPassword(password.toCharArray())
                }
                val headers = zf.fileHeaders.filter { selectedPaths == null || it.fileName in selectedPaths }
                headers.forEachIndexed { idx, h ->
                    currentCoroutineContext().ensureActive()
                    val safeDest = safeResolve(destDir, h.fileName)
                    if (h.isDirectory) {
                        safeDest.mkdirs()
                    } else {
                        safeDest.parentFile?.mkdirs()
                        zf.extractFile(h, destDir.absolutePath)
                    }
                    emit(ArchiveProgress("Extracting ZIP", h.fileName, idx + 1, headers.size))
                }
            }

            ArchiveFormat.SEVEN_Z -> {
                openSevenZ(archiveFile, password).use { sz ->
                    val allEntries = sz.entries.toList()
                    val total = allEntries.size.coerceAtLeast(1)
                    var idx = 0
                    var entry = sz.nextEntry
                    while (entry != null) {
                        currentCoroutineContext().ensureActive()
                        if (selectedPaths == null || entry.name in selectedPaths) {
                            val outFile = safeResolve(destDir, entry.name)
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    val buf = ByteArray(32 * 1024)
                                    var read: Int
                                    while (sz.read(buf).also { read = it } > 0) {
                                        fos.write(buf, 0, read)
                                    }
                                }
                            }
                        }
                        idx++
                        emit(ArchiveProgress("Extracting 7Z", entry.name, idx, total))
                        entry = sz.nextEntry
                    }
                }
            }

            ArchiveFormat.TAR -> extractTar(
                BufferedInputStream(FileInputStream(archiveFile)),
                destDir,
                selectedPaths
            ) { name, done -> emit(ArchiveProgress("Extracting TAR", name, done, done + 1)) }

            ArchiveFormat.TAR_GZ -> extractTar(
                GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))),
                destDir,
                selectedPaths
            ) { name, done -> emit(ArchiveProgress("Extracting TAR.GZ", name, done, done + 1)) }

            ArchiveFormat.GZIP -> {
                val outName = archiveFile.name.removeSuffix(".gz").ifBlank { "decompressed" }
                extractSingleStream(
                    GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))),
                    safeResolve(destDir, outName)
                )
                emit(ArchiveProgress("Extracting GZIP", outName, 1, 1))
            }

            ArchiveFormat.BZIP2 -> {
                val bzis = BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile)))
                if (archiveFile.name.lowercase().endsWith(".tar.bz2") || archiveFile.name.lowercase().endsWith(".tbz2")) {
                    extractTar(bzis, destDir, selectedPaths) { name, done ->
                        emit(ArchiveProgress("Extracting TAR.BZ2", name, done, done + 1))
                    }
                } else {
                    val outName = archiveFile.name.removeSuffix(".bz2").ifBlank { "decompressed" }
                    extractSingleStream(bzis, safeResolve(destDir, outName))
                    emit(ArchiveProgress("Extracting BZIP2", outName, 1, 1))
                }
            }

            ArchiveFormat.XZ -> {
                val xzis = XZCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile)))
                if (archiveFile.name.lowercase().endsWith(".tar.xz") || archiveFile.name.lowercase().endsWith(".txz")) {
                    extractTar(xzis, destDir, selectedPaths) { name, done ->
                        emit(ArchiveProgress("Extracting TAR.XZ", name, done, done + 1))
                    }
                } else {
                    val outName = archiveFile.name.removeSuffix(".xz").ifBlank { "decompressed" }
                    extractSingleStream(xzis, safeResolve(destDir, outName))
                    emit(ArchiveProgress("Extracting XZ", outName, 1, 1))
                }
            }

            ArchiveFormat.ZSTD -> {
                val outName = archiveFile.name.removeSuffix(".zst").ifBlank { "decompressed" }
                extractSingleStream(
                    ZstdCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))),
                    safeResolve(destDir, outName)
                )
                emit(ArchiveProgress("Extracting ZSTD", outName, 1, 1))
            }

            ArchiveFormat.LZ4 -> {
                val outName = archiveFile.name.removeSuffix(".lz4").ifBlank { "decompressed" }
                extractSingleStream(
                    FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))),
                    safeResolve(destDir, outName)
                )
                emit(ArchiveProgress("Extracting LZ4", outName, 1, 1))
            }

            ArchiveFormat.RAR -> {
                RarArchive(archiveFile).use { rar ->
                    val headers = rar.fileHeaders.filter { selectedPaths == null || it.fileName in selectedPaths }
                    headers.forEachIndexed { idx, h ->
                        currentCoroutineContext().ensureActive()
                        val normalized = h.fileName.replace('\\', '/')
                        val outFile = safeResolve(destDir, normalized)
                        if (h.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> rar.extractFile(h, fos) }
                        }
                        emit(ArchiveProgress("Extracting RAR4", normalized, idx + 1, headers.size))
                    }
                }
            }
        }

        emit(ArchiveProgress("Extraction Complete", archiveFile.name, 1, 1, isFinished = true))
    }.flowOn(Dispatchers.IO)

    @Suppress("DEPRECATION")
    private suspend inline fun extractTar(
        stream: InputStream,
        destDir: File,
        selectedPaths: Set<String>?,
        onEntry: (String, Int) -> Unit
    ) {
        TarArchiveInputStream(stream).use { tis ->
            var entry: TarArchiveEntry? = tis.nextTarEntry
            var count = 0
            val buf = ByteArray(32 * 1024)
            while (entry != null) {
                currentCoroutineContext().ensureActive()
                if (selectedPaths == null || entry.name in selectedPaths) {
                    val outFile = safeResolve(destDir, entry.name)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            var read: Int
                            while (tis.read(buf).also { read = it } != -1) {
                                fos.write(buf, 0, read)
                            }
                        }
                    }
                }
                count++
                onEntry(entry.name, count)
                entry = tis.nextTarEntry
            }
        }
    }

    private fun extractSingleStream(input: InputStream, outFile: File) {
        outFile.parentFile?.mkdirs()
        input.use { src ->
            FileOutputStream(outFile).use { dst ->
                src.copyTo(dst, 32 * 1024)
            }
        }
    }

    fun createArchive(
        sources: List<File>,
        outputFile: File,
        format: ArchiveFormat,
        compressionLevel: Int = 5,
        password: String? = null
    ): Flow<ArchiveProgress> = flow {
        require(sources.isNotEmpty()) { "No files selected to compress" }
        require(format.supportsCreate) { "Creating ${format.label} is not supported" }
        outputFile.parentFile?.mkdirs()

        val allFiles = collectFilesWithRelativePaths(sources)
        val total = allFiles.size.coerceAtLeast(1)

        when (format) {
            ArchiveFormat.ZIP -> {
                if (outputFile.exists()) outputFile.delete()
                val zf = if (!password.isNullOrEmpty()) {
                    ZipFile(outputFile, password.toCharArray())
                } else {
                    ZipFile(outputFile)
                }
                val params = ZipParameters().apply {
                    compressionMethod = CompressionMethod.DEFLATE
                    this.compressionLevel = mapZip4jLevel(compressionLevel)
                    if (!password.isNullOrEmpty()) {
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                    }
                }
                sources.forEachIndexed { idx, src ->
                    currentCoroutineContext().ensureActive()
                    if (src.isDirectory) zf.addFolder(src, params) else zf.addFile(src, params)
                    emit(ArchiveProgress("Creating ZIP", src.name, idx + 1, sources.size))
                }
            }

            ArchiveFormat.SEVEN_Z -> {
                SevenZOutputFile(outputFile).use { szOut ->
                    szOut.setContentCompression(SevenZMethod.LZMA2)
                    allFiles.forEachIndexed { idx, (file, relPath) ->
                        currentCoroutineContext().ensureActive()
                        val entry: SevenZArchiveEntry = szOut.createArchiveEntry(file, relPath)
                        szOut.putArchiveEntry(entry as ArchiveEntry)
                        if (!file.isDirectory) {
                            FileInputStream(file).use { fis ->
                                val buf = ByteArray(32 * 1024)
                                var read: Int
                                while (fis.read(buf).also { read = it } != -1) {
                                    szOut.write(buf, 0, read)
                                }
                            }
                        }
                        szOut.closeArchiveEntry()
                        emit(ArchiveProgress("Creating 7Z", relPath, idx + 1, total))
                    }
                }
            }

            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ -> {
                val baseStream: OutputStream = BufferedOutputStream(FileOutputStream(outputFile))
                val outStream: OutputStream = if (format == ArchiveFormat.TAR_GZ) {
                    GzipCompressorOutputStream(baseStream)
                } else baseStream

                TarArchiveOutputStream(outStream).use { tos ->
                    tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    tos.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                    @Suppress("UNCHECKED_CAST")
                    val archiveOut = tos as ArchiveOutputStream<ArchiveEntry>
                    allFiles.forEachIndexed { idx, (file, relPath) ->
                        currentCoroutineContext().ensureActive()
                        val entry = TarArchiveEntry(file, relPath)
                        archiveOut.putArchiveEntry(entry)
                        if (!file.isDirectory) {
                            FileInputStream(file).use { it.copyTo(tos) }
                        }
                        tos.closeArchiveEntry()
                        emit(ArchiveProgress("Creating ${format.label}", relPath, idx + 1, total))
                    }
                }
            }

            ArchiveFormat.GZIP, ArchiveFormat.BZIP2, ArchiveFormat.XZ, ArchiveFormat.ZSTD, ArchiveFormat.LZ4 -> {
                val singleFile = sources.firstOrNull { it.isFile }
                    ?: throw IllegalArgumentException("${format.label} compresses a single file. Use TAR.${format.label} or ZIP for folders.")
                val baseOut = BufferedOutputStream(FileOutputStream(outputFile))
                val compressor: OutputStream = when (format) {
                    ArchiveFormat.GZIP -> GzipCompressorOutputStream(baseOut)
                    ArchiveFormat.BZIP2 -> BZip2CompressorOutputStream(baseOut)
                    ArchiveFormat.XZ -> XZCompressorOutputStream(baseOut)
                    ArchiveFormat.ZSTD -> ZstdCompressorOutputStream(baseOut)
                    ArchiveFormat.LZ4 -> FramedLZ4CompressorOutputStream(baseOut)
                }
                compressor.use { out ->
                    FileInputStream(singleFile).use { it.copyTo(out) }
                }
                emit(ArchiveProgress("Creating ${format.label}", singleFile.name, 1, 1))
            }

            ArchiveFormat.RAR -> throw UnsupportedOperationException("Creating RAR archives is proprietary and unsupported.")
        }

        emit(ArchiveProgress("Archive Created", outputFile.name, total, total, isFinished = true))
    }.flowOn(Dispatchers.IO)

    suspend fun addFilesToZip(zipFile: File, files: List<File>, password: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val zf = if (!password.isNullOrEmpty()) ZipFile(zipFile, password.toCharArray()) else ZipFile(zipFile)
                val params = ZipParameters().apply {
                    compressionMethod = CompressionMethod.DEFLATE
                    compressionLevel = CompressionLevel.NORMAL
                }
                files.forEach { f ->
                    if (f.isDirectory) zf.addFolder(f, params) else zf.addFile(f, params)
                }
            }
        }

    suspend fun removeZipEntry(zipFile: File, entryPath: String, password: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val zf = if (!password.isNullOrEmpty()) ZipFile(zipFile, password.toCharArray()) else ZipFile(zipFile)
                zf.removeFile(entryPath)
            }
        }

    suspend fun renameZipEntry(zipFile: File, oldPath: String, newPath: String, password: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val zf = if (!password.isNullOrEmpty()) ZipFile(zipFile, password.toCharArray()) else ZipFile(zipFile)
                zf.renameFile(oldPath, newPath)
            }
        }

    private fun collectFilesWithRelativePaths(sources: List<File>): List<Pair<File, String>> {
        val out = mutableListOf<Pair<File, String>>()
        for (src in sources) {
            val baseParent = src.parentFile
            if (src.isDirectory) {
                src.walkTopDown().forEach { f ->
                    val rel = if (baseParent != null) f.relativeTo(baseParent).path else f.name
                    out += f to rel.replace('\\', '/')
                }
            } else {
                out += src to src.name
            }
        }
        return out
    }

    private fun mapZip4jLevel(level: Int): CompressionLevel = when {
        level <= 1 -> CompressionLevel.FASTEST
        level <= 3 -> CompressionLevel.FAST
        level <= 6 -> CompressionLevel.NORMAL
        level <= 8 -> CompressionLevel.MAXIMUM
        else -> CompressionLevel.ULTRA
    }

    private fun safeResolve(destDir: File, entryPath: String): File {
        val clean = entryPath.trimStart('/', '\\')
        val out = File(destDir, clean)
        val canonicalDest = destDir.canonicalPath
        val canonicalOut = out.canonicalPath
        if (!canonicalOut.startsWith(canonicalDest + File.separator) && canonicalOut != canonicalDest) {
            throw SecurityException("Blocked Zip Slip path traversal: $entryPath")
        }
        return out
    }
}
