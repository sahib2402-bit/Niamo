package com.niamo.nmanager.filesystem

import android.net.Uri

data class FileEntry(
    val id: String,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val extension: String,
    val mimeType: String,
    val isHidden: Boolean,
    val canRead: Boolean,
    val canWrite: Boolean,
    val isSafDocument: Boolean = false,
    val safUri: Uri? = null,
    val childCount: Int? = null
)

data class StorageRoot(
    val id: String,
    val label: String,
    val path: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val isSaf: Boolean = false,
    val safUriString: String? = null,
    val categoryHint: String = "internal"
)

data class FileOperationProgress(
    val operationName: String,
    val currentFile: String,
    val processedItems: Int,
    val totalItems: Int,
    val bytesCopied: Long,
    val totalBytes: Long,
    val isFinished: Boolean = false,
    val error: String? = null
)

enum class ClipboardMode { COPY, MOVE }

data class FileClipboard(
    val mode: ClipboardMode,
    val entries: List<FileEntry>
)

data class BatchRenameConfig(
    val prefix: String = "",
    val suffix: String = "",
    val findText: String = "",
    val replaceText: String = "",
    val useRegex: Boolean = false,
    val addNumbering: Boolean = false,
    val startNumber: Int = 1,
    val zeroPadDigits: Int = 2,
    val changeExtension: String = ""
)

data class StorageCategoryStat(
    val categoryName: String,
    val bytes: Long,
    val fileCount: Int
)

data class StorageAnalysisReport(
    val rootPath: String,
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val scannedFiles: Int,
    val scannedFolders: Int,
    val categories: List<StorageCategoryStat>,
    val largestFiles: List<FileEntry>
)
