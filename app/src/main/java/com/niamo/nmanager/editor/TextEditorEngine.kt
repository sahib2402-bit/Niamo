package com.niamo.nmanager.editor

import com.niamo.nmanager.filesystem.HashAndCryptoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset

data class EditorTabState(
    val id: String,
    val filePath: String,
    val title: String,
    val text: String,
    val language: EditorLanguage,
    val encodingName: String,
    val isDirty: Boolean = false,
    val isReadOnly: Boolean = false,
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList(),
    val activeLine: Int = 1,
    val totalLines: Int = 1,
    val lastSearchQuery: String = "",
    val lastMatchIndex: Int = -1
)

object TextEditorEngine {

    private const val MAX_DIRECT_EDIT_BYTES = 8 * 1024 * 1024L // 8 MB safe threshold for full text buffer

    suspend fun loadFile(file: File, preferredEncoding: String? = null): Result<EditorTabState> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!file.exists()) throw IllegalStateException("File not found: ${file.name}")
                if (file.length() > MAX_DIRECT_EDIT_BYTES) {
                    throw IllegalStateException(
                        "File is ${file.length() / (1024 * 1024)} MB. Open in Hex Editor for large-file streaming."
                    )
                }
                val bytes = file.readBytes()
                val detected = HashAndCryptoUtils.detectEncoding(bytes.take(4096).toByteArray())
                val encoding = preferredEncoding ?: detected.charsetName
                val charset = HashAndCryptoUtils.resolveCharset(encoding)
                val decoded = String(bytes, charset).removePrefix("\uFEFF")
                val lineCount = decoded.count { it == '\n' } + 1
                EditorTabState(
                    id = file.absolutePath,
                    filePath = file.absolutePath,
                    title = file.name,
                    text = decoded,
                    language = EditorLanguage.fromExtension(file.extension),
                    encodingName = encoding,
                    isDirty = false,
                    isReadOnly = !file.canWrite(),
                    totalLines = lineCount
                )
            }
        }

    suspend fun saveFileAtomically(file: File, content: String, encodingName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val charset: Charset = HashAndCryptoUtils.resolveCharset(encodingName)
                file.parentFile?.mkdirs()
                val temp = File(file.parentFile, ".${file.name}.save.tmp")
                FileOutputStream(temp).use { fos ->
                    fos.write(content.toByteArray(charset))
                    fos.fd.sync()
                }
                if (file.exists() && !file.delete()) {
                    // Fallback overwrite if delete fails due to directory permissions
                    FileOutputStream(file, false).use { fos ->
                        fos.write(content.toByteArray(charset))
                        fos.fd.sync()
                    }
                    temp.delete()
                } else if (!temp.renameTo(file)) {
                    temp.copyTo(file, overwrite = true)
                    temp.delete()
                }
                Unit
            }
        }

    fun applyTextChange(tab: EditorTabState, newText: String): EditorTabState {
        if (newText == tab.text) return tab
        val nextUndo = (tab.undoStack + tab.text).takeLast(60)
        return tab.copy(
            text = newText,
            isDirty = true,
            undoStack = nextUndo,
            redoStack = emptyList(),
            totalLines = newText.count { it == '\n' } + 1
        )
    }

    fun undo(tab: EditorTabState): EditorTabState {
        if (tab.undoStack.isEmpty()) return tab
        val previous = tab.undoStack.last()
        return tab.copy(
            text = previous,
            isDirty = true,
            undoStack = tab.undoStack.dropLast(1),
            redoStack = (tab.redoStack + tab.text).takeLast(60),
            totalLines = previous.count { it == '\n' } + 1
        )
    }

    fun redo(tab: EditorTabState): EditorTabState {
        if (tab.redoStack.isEmpty()) return tab
        val restored = tab.redoStack.last()
        return tab.copy(
            text = restored,
            isDirty = true,
            undoStack = (tab.undoStack + tab.text).takeLast(60),
            redoStack = tab.redoStack.dropLast(1),
            totalLines = restored.count { it == '\n' } + 1
        )
    }

    fun findMatches(text: String, query: String, useRegex: Boolean, ignoreCase: Boolean = true): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        return if (useRegex) {
            runCatching {
                val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
                Regex(query, options).findAll(text).map { it.range }.toList()
            }.getOrDefault(emptyList())
        } else {
            val matches = mutableListOf<IntRange>()
            var idx = text.indexOf(query, 0, ignoreCase)
            while (idx >= 0) {
                matches += idx until (idx + query.length)
                idx = text.indexOf(query, idx + query.length.coerceAtLeast(1), ignoreCase)
            }
            matches
        }
    }

    fun replaceAll(text: String, query: String, replacement: String, useRegex: Boolean, ignoreCase: Boolean = true): Result<Pair<String, Int>> {
        return runCatching {
            if (query.isEmpty()) return@runCatching text to 0
            if (useRegex) {
                val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
                val regex = Regex(query, options)
                val count = regex.findAll(text).count()
                regex.replace(text, replacement) to count
            } else {
                val matches = findMatches(text, query, useRegex = false, ignoreCase = ignoreCase)
                if (matches.isEmpty()) return@runCatching text to 0
                val sb = StringBuilder()
                var last = 0
                for (r in matches) {
                    sb.append(text, last, r.first)
                    sb.append(replacement)
                    last = r.last + 1
                }
                sb.append(text, last, text.length)
                sb.toString() to matches.size
            }
        }
    }

    fun computeAutoIndent(previousLine: String): String {
        val indent = previousLine.takeWhile { it == ' ' || it == '\t' }
        val trimmed = previousLine.trimEnd()
        return if (trimmed.endsWith("{") || trimmed.endsWith(":")) "$indent    " else indent
    }
}
