package com.niamo.nmanager.filesystem

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.niamo.nmanager.database.NManagerDatabase
import com.niamo.nmanager.database.RecentFileEntity
import com.niamo.nmanager.database.TrashEntryEntity
import com.niamo.nmanager.settings.SortField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

class FileManagerRepository(
    private val context: Context,
    private val db: NManagerDatabase
) {
    private val trashRoot: File by lazy {
        File(context.filesDir, ".nmanager_trash").apply { mkdirs() }
    }

    val appWorkspaceDir: File by lazy {
        File(context.filesDir, "workspace").apply { mkdirs() }
    }

    fun getAvailableStorageRoots(safMounts: List<Pair<String, String>>): List<StorageRoot> {
        val roots = mutableListOf<StorageRoot>()
        val primary = Environment.getExternalStorageDirectory()
        if (primary != null && primary.exists()) {
            val (total, free) = statFs(primary)
            roots += StorageRoot(
                id = "internal",
                label = "Internal Storage",
                path = primary.absolutePath,
                totalBytes = total,
                freeBytes = free,
                categoryHint = "internal"
            )
        }

        // App-private sandbox workspace (always readable/writable without All Files permission)
        val (appTotal, appFree) = statFs(appWorkspaceDir)
        roots += StorageRoot(
            id = "workspace",
            label = "N Manager Workspace",
            path = appWorkspaceDir.absolutePath,
            totalBytes = appTotal,
            freeBytes = appFree,
            categoryHint = "code"
        )

        // Secondary external volumes (SD card / USB OTG) if mounted
        context.getExternalFilesDirs(null).drop(1).forEachIndexed { idx, appDir ->
            if (appDir != null) {
                val volRoot = extractStorageVolumeRoot(appDir)
                if (volRoot != null && volRoot.exists()) {
                    val (t, f) = statFs(volRoot)
                    roots += StorageRoot(
                        id = "ext_$idx",
                        label = "External Volume ${idx + 1}",
                        path = volRoot.absolutePath,
                        totalBytes = t,
                        freeBytes = f,
                        categoryHint = "internal"
                    )
                }
            }
        }

        // Persisted SAF Tree Mounts
        safMounts.forEach { (uriStr, displayName) ->
            roots += StorageRoot(
                id = "saf_${uriStr.hashCode()}",
                label = "$displayName (SAF)",
                path = uriStr,
                totalBytes = 0L,
                freeBytes = 0L,
                isSaf = true,
                safUriString = uriStr,
                categoryHint = "bookmarks"
            )
        }
        return roots
    }

    private fun extractStorageVolumeRoot(appSpecificDir: File): File? {
        var current: File? = appSpecificDir
        while (current != null) {
            if (current.name == "Android") {
                return current.parentFile
            }
            current = current.parentFile
        }
        return appSpecificDir
    }

    private fun statFs(file: File): Pair<Long, Long> = runCatching {
        val stat = StatFs(file.absolutePath)
        stat.totalBytes to stat.availableBytes
    }.getOrDefault(0L to 0L)

    suspend fun listDirectory(
        pathOrUri: String,
        isSaf: Boolean,
        showHidden: Boolean,
        sortField: SortField,
        ascending: Boolean,
        foldersFirst: Boolean,
        includeFolderCounts: Boolean = false
    ): Result<List<FileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = if (isSaf) {
                listSafDirectory(Uri.parse(pathOrUri), showHidden)
            } else {
                val dir = File(pathOrUri)
                if (!dir.exists()) throw IllegalStateException("Directory does not exist: $pathOrUri")
                if (!dir.canRead()) throw SecurityException("Permission denied reading $pathOrUri. Grant Storage Access or mount via SAF.")
                val children = dir.listFiles()
                    ?: throw SecurityException("Cannot list contents of $pathOrUri (Android scoped restriction or missing permission).")
                children.mapNotNull { file ->
                    if (!showHidden && (file.isHidden || file.name.startsWith("."))) return@mapNotNull null
                    fileToEntry(file, includeFolderCounts)
                }
            }
            sortEntries(raw, sortField, ascending, foldersFirst)
        }
    }

    private fun listSafDirectory(treeOrDocUri: Uri, showHidden: Boolean): List<FileEntry> {
        val doc = DocumentFile.fromTreeUri(context, treeOrDocUri)
            ?: DocumentFile.fromSingleUri(context, treeOrDocUri)
            ?: throw IllegalStateException("Unable to open SAF URI")
        return doc.listFiles().mapNotNull { child ->
            val name = child.name ?: "Unnamed"
            val hidden = name.startsWith(".")
            if (!showHidden && hidden) return@mapNotNull null
            val ext = if (child.isDirectory) "" else name.substringAfterLast('.', "")
            FileEntry(
                id = child.uri.toString(),
                name = name,
                path = child.uri.toString(),
                isDirectory = child.isDirectory,
                sizeBytes = if (child.isDirectory) 0L else child.length(),
                lastModifiedMillis = child.lastModified(),
                extension = ext,
                mimeType = child.type ?: detectMimeType(name, child.isDirectory),
                isHidden = hidden,
                canRead = child.canRead(),
                canWrite = child.canWrite(),
                isSafDocument = true,
                safUri = child.uri,
                childCount = null
            )
        }
    }

    fun fileToEntry(file: File, includeFolderCounts: Boolean = false): FileEntry {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else file.name.substringAfterLast('.', "")
        val childrenCount = if (includeFolderCounts && isDir && file.canRead()) file.list()?.size else null
        return FileEntry(
            id = file.absolutePath,
            name = file.name,
            path = file.absolutePath,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            lastModifiedMillis = file.lastModified(),
            extension = ext,
            mimeType = detectMimeType(file.name, isDir),
            isHidden = file.isHidden || file.name.startsWith("."),
            canRead = file.canRead(),
            canWrite = file.canWrite(),
            isSafDocument = false,
            safUri = null,
            childCount = childrenCount
        )
    }

    fun sortEntries(
        entries: List<FileEntry>,
        sortField: SortField,
        ascending: Boolean,
        foldersFirst: Boolean
    ): List<FileEntry> {
        val comparator = Comparator<FileEntry> { a, b ->
            if (foldersFirst && a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (sortField) {
                SortField.NAME -> a.name.lowercase().compareTo(b.name.lowercase())
                SortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                SortField.DATE -> a.lastModifiedMillis.compareTo(b.lastModifiedMillis)
                SortField.TYPE -> a.extension.lowercase().compareTo(b.extension.lowercase())
            }
            if (ascending) cmp else -cmp
        }
        return entries.sortedWith(comparator)
    }

    suspend fun searchFiles(
        rootPath: String,
        query: String,
        showHidden: Boolean,
        maxResults: Int = 250
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val root = File(rootPath)
        if (!root.exists() || !root.canRead()) return@withContext emptyList()
        val results = mutableListOf<FileEntry>()
        val lower = query.lowercase()
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty() && results.size < maxResults) {
            currentCoroutineContext().ensureActive()
            val dir = stack.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (!showHidden && (child.isHidden || child.name.startsWith("."))) continue
                if (child.name.lowercase().contains(lower)) {
                    results += fileToEntry(child)
                    if (results.size >= maxResults) break
                }
                if (child.isDirectory && child.canRead()) {
                    stack.addLast(child)
                }
            }
        }
        results
    }

    suspend fun createFolder(parentPath: String, name: String, isSaf: Boolean): Result<FileEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(name.isNotBlank() && !name.contains('/')) { "Invalid folder name" }
                if (isSaf) {
                    val parentDoc = DocumentFile.fromTreeUri(context, Uri.parse(parentPath))
                        ?: throw IllegalStateException("Invalid SAF folder")
                    val created = parentDoc.createDirectory(name)
                        ?: throw IllegalStateException("Failed to create folder in SAF location")
                    FileEntry(
                        id = created.uri.toString(),
                        name = created.name ?: name,
                        path = created.uri.toString(),
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModifiedMillis = created.lastModified(),
                        extension = "",
                        mimeType = "inode/directory",
                        isHidden = name.startsWith("."),
                        canRead = created.canRead(),
                        canWrite = created.canWrite(),
                        isSafDocument = true,
                        safUri = created.uri
                    )
                } else {
                    val target = File(parentPath, name)
                    if (target.exists()) throw IllegalStateException("Folder already exists")
                    if (!target.mkdirs()) throw IllegalStateException("Could not create folder: permission denied")
                    fileToEntry(target)
                }
            }
        }

    suspend fun createFile(parentPath: String, name: String, isSaf: Boolean): Result<FileEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(name.isNotBlank() && !name.contains('/')) { "Invalid file name" }
                if (isSaf) {
                    val parentDoc = DocumentFile.fromTreeUri(context, Uri.parse(parentPath))
                        ?: throw IllegalStateException("Invalid SAF folder")
                    val mime = detectMimeType(name, false)
                    val created = parentDoc.createFile(mime, name)
                        ?: throw IllegalStateException("Failed to create file in SAF location")
                    FileEntry(
                        id = created.uri.toString(),
                        name = created.name ?: name,
                        path = created.uri.toString(),
                        isDirectory = false,
                        sizeBytes = 0L,
                        lastModifiedMillis = created.lastModified(),
                        extension = name.substringAfterLast('.', ""),
                        mimeType = mime,
                        isHidden = name.startsWith("."),
                        canRead = created.canRead(),
                        canWrite = created.canWrite(),
                        isSafDocument = true,
                        safUri = created.uri
                    )
                } else {
                    val target = File(parentPath, name)
                    if (target.exists()) throw IllegalStateException("File already exists")
                    if (!target.createNewFile()) throw IllegalStateException("Could not create file: permission denied")
                    fileToEntry(target)
                }
            }
        }

    suspend fun renameEntry(entry: FileEntry, newName: String): Result<FileEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(newName.isNotBlank() && !newName.contains('/')) { "Invalid name" }
                if (entry.isSafDocument && entry.safUri != null) {
                    val doc = DocumentFile.fromSingleUri(context, entry.safUri)
                        ?: throw IllegalStateException("Cannot resolve SAF document")
                    if (!doc.renameTo(newName)) throw IllegalStateException("SAF rename failed")
                    entry.copy(
                        name = newName,
                        extension = if (entry.isDirectory) "" else newName.substringAfterLast('.', "")
                    )
                } else {
                    val src = File(entry.path)
                    val dest = File(src.parentFile, newName)
                    if (dest.exists()) throw IllegalStateException("Target name already exists")
                    if (!src.renameTo(dest)) throw IllegalStateException("Rename failed")
                    fileToEntry(dest)
                }
            }
        }

    suspend fun createSymlink(targetFile: File, linkFile: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!targetFile.exists()) {
                    throw IllegalStateException("Source does not exist: ${targetFile.name}")
                }
                if (linkFile.exists()) {
                    throw IllegalStateException("Link target already exists: ${linkFile.name}")
                }
                try {
                    android.system.Os.symlink(targetFile.absolutePath, linkFile.absolutePath)
                } catch (e: android.system.ErrnoException) {
                    throw IllegalStateException(
                        "Symbolic links are not supported on this filesystem (${e.message ?: "EPERM/EACCES"}). Try internal app workspace or rooted storage."
                    )
                }
            }
        }

    suspend fun batchRename(entries: List<FileEntry>, config: BatchRenameConfig): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var renamed = 0
                val regex = if (config.useRegex && config.findText.isNotEmpty()) {
                    Regex(config.findText)
                } else null

                entries.forEachIndexed { index, entry ->
                    val baseName = if (entry.isDirectory) entry.name else entry.name.substringBeforeLast('.', entry.name)
                    val oldExt = if (entry.isDirectory) "" else entry.name.substringAfterLast('.', "")
                    var nextBase = baseName
                    if (config.findText.isNotEmpty()) {
                        nextBase = if (regex != null) {
                            regex.replace(nextBase, config.replaceText)
                        } else {
                            nextBase.replace(config.findText, config.replaceText)
                        }
                    }
                    nextBase = config.prefix + nextBase + config.suffix
                    if (config.addNumbering) {
                        val num = (config.startNumber + index).toString().padStart(config.zeroPadDigits, '0')
                        nextBase = "${nextBase}_$num"
                    }
                    val finalExt = when {
                        entry.isDirectory -> ""
                        config.changeExtension.isNotBlank() -> config.changeExtension.trimStart('.')
                        else -> oldExt
                    }
                    val finalName = if (finalExt.isNotEmpty()) "$nextBase.$finalExt" else nextBase
                    if (finalName != entry.name && renameEntry(entry, finalName).isSuccess) {
                        renamed++
                    }
                }
                renamed
            }
        }

    fun copyOrMoveEntries(
        entries: List<FileEntry>,
        targetDirPath: String,
        targetIsSaf: Boolean,
        move: Boolean,
        overwrite: Boolean
    ): Flow<FileOperationProgress> = flow {
        val allTargets = entries
        val totalBytes = entries.sumOf { computeTotalSize(it) }
        var bytesDone = 0L
        var countDone = 0
        val opLabel = if (move) "Moving" else "Copying"

        emit(FileOperationProgress(opLabel, entries.firstOrNull()?.name ?: "", 0, allTargets.size, 0L, totalBytes))

        for (entry in entries) {
            currentCoroutineContext().ensureActive()
            if (!entry.isSafDocument && !targetIsSaf) {
                val src = File(entry.path)
                val destDir = File(targetDirPath)
                if (!destDir.exists()) destDir.mkdirs()
                val dest = resolveCollision(File(destDir, src.name), overwrite)
                if (move && src.renameTo(dest)) {
                    bytesDone += entry.sizeBytes
                } else {
                    copyFileRecursive(src, dest) { delta ->
                        bytesDone += delta
                    }
                    if (move) {
                        src.deleteRecursively()
                    }
                }
            } else {
                // Cross SAF/Local or SAF-to-SAF streaming copy
                copyViaStreams(entry, targetDirPath, targetIsSaf, overwrite) { delta ->
                    bytesDone += delta
                }
                if (move) {
                    deletePermanentSingle(entry)
                }
            }
            countDone++
            emit(
                FileOperationProgress(
                    opLabel,
                    entry.name,
                    countDone,
                    allTargets.size,
                    bytesDone,
                    totalBytes
                )
            )
        }
        emit(
            FileOperationProgress(
                opLabel,
                "Completed",
                allTargets.size,
                allTargets.size,
                totalBytes,
                totalBytes,
                isFinished = true
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun resolveCollision(candidate: File, overwrite: Boolean): File {
        if (overwrite || !candidate.exists()) return candidate
        val base = candidate.nameWithoutExtension
        val ext = candidate.extension
        var idx = 1
        while (true) {
            val nextName = if (ext.isNotEmpty()) "${base}_($idx).$ext" else "${candidate.name}_($idx)"
            val next = File(candidate.parentFile, nextName)
            if (!next.exists()) return next
            idx++
        }
    }

    private fun copyFileRecursive(src: File, dest: File, onBytes: (Long) -> Unit) {
        if (src.isDirectory) {
            if (!dest.exists()) dest.mkdirs()
            src.listFiles()?.forEach { child ->
                copyFileRecursive(child, File(dest, child.name), onBytes)
            }
        } else {
            val tmp = File(dest.parentFile, ".${dest.name}.tmp")
            FileInputStream(src).use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        output.write(buf, 0, read)
                        onBytes(read.toLong())
                    }
                    output.fd.sync()
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun copyViaStreams(
        entry: FileEntry,
        targetDirPath: String,
        targetIsSaf: Boolean,
        overwrite: Boolean,
        onBytes: (Long) -> Unit
    ) {
        if (entry.isDirectory) {
            if (!targetIsSaf) {
                val destDir = File(targetDirPath, entry.name).apply { mkdirs() }
                if (entry.isSafDocument && entry.safUri != null) {
                    val doc = DocumentFile.fromTreeUri(context, entry.safUri)
                        ?: DocumentFile.fromSingleUri(context, entry.safUri)
                    doc?.listFiles()?.forEach { child ->
                        val childEntry = FileEntry(
                            id = child.uri.toString(),
                            name = child.name ?: "item",
                            path = child.uri.toString(),
                            isDirectory = child.isDirectory,
                            sizeBytes = child.length(),
                            lastModifiedMillis = child.lastModified(),
                            extension = "",
                            mimeType = child.type ?: "application/octet-stream",
                            isHidden = false,
                            canRead = child.canRead(),
                            canWrite = child.canWrite(),
                            isSafDocument = true,
                            safUri = child.uri
                        )
                        copyViaStreams(childEntry, destDir.absolutePath, false, overwrite, onBytes)
                    }
                }
            }
            return
        }

        val input = if (entry.isSafDocument && entry.safUri != null) {
            context.contentResolver.openInputStream(entry.safUri)
                ?: throw IllegalStateException("Unable to read SAF source ${entry.name}")
        } else {
            FileInputStream(File(entry.path))
        }

        input.use { srcStream ->
            if (targetIsSaf) {
                val parentDoc = DocumentFile.fromTreeUri(context, Uri.parse(targetDirPath))
                    ?: throw IllegalStateException("Invalid SAF target folder")
                val existing = parentDoc.findFile(entry.name)
                if (existing != null && overwrite) existing.delete()
                val targetDoc = parentDoc.createFile(entry.mimeType, entry.name)
                    ?: throw IllegalStateException("Unable to create SAF target ${entry.name}")
                context.contentResolver.openOutputStream(targetDoc.uri)?.use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read: Int
                    while (srcStream.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                        onBytes(read.toLong())
                    }
                } ?: throw IllegalStateException("Unable to write to SAF target")
            } else {
                val dest = resolveCollision(File(targetDirPath, entry.name), overwrite)
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read: Int
                    while (srcStream.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                        onBytes(read.toLong())
                    }
                }
            }
        }
    }

    suspend fun deleteEntries(entries: List<FileEntry>, moveToTrash: Boolean): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var count = 0
                for (entry in entries) {
                    if (moveToTrash && !entry.isSafDocument) {
                        val src = File(entry.path)
                        if (src.exists()) {
                            val trashTarget = File(trashRoot, "${System.currentTimeMillis()}_${src.name}")
                            val moved = src.renameTo(trashTarget) || run {
                                copyFileRecursive(src, trashTarget) {}
                                src.deleteRecursively()
                            }
                            if (moved) {
                                db.trashDao().insert(
                                    TrashEntryEntity(
                                        originalPath = entry.path,
                                        trashedPath = trashTarget.absolutePath,
                                        name = entry.name,
                                        isDirectory = entry.isDirectory,
                                        sizeBytes = computeTotalSize(entry)
                                    )
                                )
                                count++
                            }
                        }
                    } else {
                        if (deletePermanentSingle(entry)) count++
                    }
                }
                count
            }
        }

    private fun deletePermanentSingle(entry: FileEntry): Boolean {
        return if (entry.isSafDocument && entry.safUri != null) {
            DocumentFile.fromSingleUri(context, entry.safUri)?.delete() ?: false
        } else {
            val f = File(entry.path)
            if (f.isDirectory) f.deleteRecursively() else f.delete()
        }
    }

    suspend fun restoreFromTrash(item: TrashEntryEntity): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val trashed = File(item.trashedPath)
            val original = File(item.originalPath)
            original.parentFile?.mkdirs()
            if (!trashed.exists()) throw IllegalStateException("Trashed file missing on disk")
            val dest = resolveCollision(original, overwrite = false)
            if (!trashed.renameTo(dest)) {
                copyFileRecursive(trashed, dest) {}
                trashed.deleteRecursively()
            }
            db.trashDao().delete(item)
        }
    }

    suspend fun emptyTrash(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            trashRoot.listFiles()?.forEach { it.deleteRecursively() }
            db.trashDao().clearAll()
        }
    }

    suspend fun analyzeStorage(rootPath: String): StorageAnalysisReport = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        val (total, free) = statFs(root)
        val categoryTotals = mutableMapOf<String, Pair<Long, Int>>()
        val topFiles = mutableListOf<FileEntry>()
        var filesCount = 0
        var dirsCount = 0

        val queue = ArrayDeque<File>()
        if (root.exists() && root.canRead()) queue.addLast(root)
        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    dirsCount++
                    if (child.canRead()) queue.addLast(child)
                } else {
                    filesCount++
                    val len = child.length()
                    val cat = classifyStorageCategory(child.extension.lowercase())
                    val prev = categoryTotals[cat] ?: (0L to 0)
                    categoryTotals[cat] = (prev.first + len) to (prev.second + 1)

                    if (topFiles.size < 25) {
                        topFiles += fileToEntry(child)
                        topFiles.sortByDescending { it.sizeBytes }
                    } else if (len > topFiles.last().sizeBytes) {
                        topFiles[topFiles.lastIndex] = fileToEntry(child)
                        topFiles.sortByDescending { it.sizeBytes }
                    }
                }
            }
        }

        val stats = categoryTotals.entries
            .map { StorageCategoryStat(it.key, it.value.first, it.value.second) }
            .sortedByDescending { it.bytes }

        StorageAnalysisReport(
            rootPath = rootPath,
            totalBytes = total,
            usedBytes = (total - free).coerceAtLeast(0L),
            freeBytes = free,
            scannedFiles = filesCount,
            scannedFolders = dirsCount,
            categories = stats,
            largestFiles = topFiles
        )
    }

    private fun classifyStorageCategory(ext: String): String = when (ext) {
        "apk", "apks", "xapk", "aab" -> "APK & Packages"
        "zip", "7z", "tar", "gz", "bz2", "xz", "zst", "lz4", "rar" -> "Archives"
        "mp4", "mkv", "webm", "avi", "mov", "3gp" -> "Videos"
        "png", "jpg", "jpeg", "webp", "gif", "svg", "heic" -> "Images"
        "mp3", "wav", "aac", "flac", "ogg", "m4a" -> "Audio"
        "kt", "java", "smali", "xml", "json", "html", "css", "js", "py", "db", "sqlite" -> "Code & Databases"
        "pdf", "doc", "docx", "txt", "md", "csv" -> "Documents"
        else -> "Other Files"
    }

    private fun computeTotalSize(entry: FileEntry): Long {
        if (entry.isSafDocument || !entry.isDirectory) return entry.sizeBytes
        val file = File(entry.path)
        var sum = 0L
        file.walkTopDown().forEach { if (it.isFile) sum += it.length() }
        return sum
    }

    suspend fun recordRecent(entry: FileEntry) {
        if (entry.isDirectory) return
        db.recentFileDao().upsert(
            RecentFileEntity(
                path = entry.path,
                name = entry.name,
                mimeType = entry.mimeType,
                sizeBytes = entry.sizeBytes,
                isSafUri = entry.isSafDocument
            )
        )
    }

    fun buildShareIntent(entry: FileEntry): Intent {
        val uri = if (entry.isSafDocument && entry.safUri != null) {
            entry.safUri
        } else {
            FileProvider.getUriForFile(
                context,
                "com.niamo.nmanager.fileprovider",
                File(entry.path)
            )
        }
        return Intent(Intent.ACTION_SEND).apply {
            type = entry.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun detectMimeType(name: String, isDirectory: Boolean): String {
        if (isDirectory) return "inode/directory"
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return "application/octet-stream"
        return when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "smali" -> "text/x-smali"
            "kt", "kts" -> "text/x-kotlin"
            "py" -> "text/x-python"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "yaml", "yml" -> "text/yaml"
            "md" -> "text/markdown"
            "db", "sqlite", "sqlite3" -> "application/vnd.sqlite3"
            "7z" -> "application/x-7z-compressed"
            "zst" -> "application/zstd"
            "lz4" -> "application/x-lz4"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    companion object {
        fun formatSize(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
            return String.format(
                Locale.US,
                "%.2f %s",
                bytes / 1024.0.pow(digitGroups.toDouble()),
                units[digitGroups]
            )
        }

        fun formatDate(millis: Long): String {
            if (millis <= 0L) return "—"
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            return sdf.format(Date(millis))
        }
    }
}
