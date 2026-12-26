package com.niamo.nmanager.smali

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local JSON persistence store for Custom Smali Patcher patterns.
 * Supports save, edit, delete, and enable/disable toggles without requiring cloud storage.
 */
class SmaliPatchPatternStore(private val storageFile: File) {

    constructor(context: Context) : this(File(context.filesDir, "nmanager_smali_patterns.json"))

    companion object {
        /**
         * One genuinely harmless sample refactoring pattern (disabled by default) to illustrate
         * exact Smali search-and-replace syntax without touching any license or security checks.
         */
        val DEFAULT_SAMPLE_PATTERNS: List<SmaliPatchPattern> = listOf(
            SmaliPatchPattern(
                id = "sample_debug_tag_refactor",
                name = "Sample: Refactor Debug Tag String",
                originalPattern = "const-string v0, \"NManagerDemoOld\"",
                replacementPattern = "const-string v0, \"NManagerDemoNew\"",
                enabled = false,
                description = "Harmless sample string refactor (disabled by default). Edit or add your own authorized patterns.",
                isBuiltInSample = true
            )
        )

        fun serialize(patterns: List<SmaliPatchPattern>): String {
            val arr = JSONArray()
            patterns.forEach { p ->
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("originalPattern", p.originalPattern)
                        put("replacementPattern", p.replacementPattern)
                        put("enabled", p.enabled)
                        put("description", p.description)
                        put("isBuiltInSample", p.isBuiltInSample)
                    }
                )
            }
            return arr.toString(2)
        }

        fun deserialize(jsonText: String): List<SmaliPatchPattern> {
            val arr = JSONArray(jsonText)
            val result = mutableListOf<SmaliPatchPattern>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val orig = obj.optString("originalPattern", "")
                if (orig.isBlank()) continue
                result += SmaliPatchPattern(
                    id = obj.optString("id").ifBlank { "pattern_$i" },
                    name = obj.optString("name", "Untitled Pattern"),
                    originalPattern = orig,
                    replacementPattern = obj.optString("replacementPattern", ""),
                    enabled = obj.optBoolean("enabled", true),
                    description = obj.optString("description", ""),
                    isBuiltInSample = obj.optBoolean("isBuiltInSample", false)
                )
            }
            return result
        }
    }

    suspend fun loadPatterns(): List<SmaliPatchPattern> = withContext(Dispatchers.IO) {
        if (!storageFile.exists()) {
            savePatternsSync(DEFAULT_SAMPLE_PATTERNS)
            return@withContext DEFAULT_SAMPLE_PATTERNS
        }
        runCatching {
            val text = storageFile.readText(Charsets.UTF_8)
            if (text.isBlank()) DEFAULT_SAMPLE_PATTERNS else deserialize(text)
        }.getOrElse {
            DEFAULT_SAMPLE_PATTERNS
        }
    }

    suspend fun savePatterns(patterns: List<SmaliPatchPattern>) = withContext(Dispatchers.IO) {
        savePatternsSync(patterns)
    }

    private fun savePatternsSync(patterns: List<SmaliPatchPattern>) {
        storageFile.parentFile?.mkdirs()
        val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
        tmp.writeText(serialize(patterns), Charsets.UTF_8)
        if (!tmp.renameTo(storageFile)) {
            tmp.copyTo(storageFile, overwrite = true)
            tmp.delete()
        }
    }

    suspend fun upsert(pattern: SmaliPatchPattern): List<SmaliPatchPattern> {
        val current = loadPatterns().toMutableList()
        val idx = current.indexOfFirst { it.id == pattern.id }
        if (idx >= 0) current[idx] = pattern else current.add(0, pattern)
        savePatterns(current)
        return current
    }

    suspend fun delete(patternId: String): List<SmaliPatchPattern> {
        val next = loadPatterns().filterNot { it.id == patternId }
        savePatterns(next)
        return next
    }

    suspend fun setEnabled(patternId: String, enabled: Boolean): List<SmaliPatchPattern> {
        val next = loadPatterns().map { if (it.id == patternId) it.copy(enabled = enabled) else it }
        savePatterns(next)
        return next
    }
}
