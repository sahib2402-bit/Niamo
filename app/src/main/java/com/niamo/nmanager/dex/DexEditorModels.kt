package com.niamo.nmanager.dex

enum class DexSearchType(val label: String) {
    SMALI("Smali"),
    CLASS_NAME("Class name"),
    FIELD_NAME("Field name"),
    METHOD_NAME("Method name"),
    STRING("String"),
    INTEGER("Integer")
}

data class DexSearchOptions(
    val query: String = "",
    val path: String = "/",
    val excludeList: String = "",
    val type: DexSearchType = DexSearchType.SMALI,
    val searchSubdirectories: Boolean = true,
    val matchCase: Boolean = false,
    val regex: Boolean = false,
    val exactlyMatch: Boolean = false,
    val isHex: Boolean = false
)

data class DexFilterOptions(
    val query: String = "",
    val matchCase: Boolean = false,
    val regex: Boolean = false,
    val exactlyMatch: Boolean = false
)

data class DexSearchHit(
    val dexName: String,
    val classDescriptor: String,
    val readableClass: String,
    val simpleName: String,
    val detail: String,
    val lineHint: Int = 1
)

data class DexHistoryEntry(
    val dexName: String,
    val classDescriptor: String,
    val simpleName: String,
    val readableName: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val edited: Boolean = false
)

sealed interface DexTreeRow {
    val stableKey: String
    val depth: Int

    data class FolderRow(
        val fullPath: String,
        val displayName: String,
        override val depth: Int,
        val isExpanded: Boolean,
        val directChildCount: Int
    ) : DexTreeRow {
        override val stableKey: String = "dir:$fullPath"
    }

    data class ClassRow(
        val classInfo: DexClassInfo,
        override val depth: Int
    ) : DexTreeRow {
        override val stableKey: String = "cls:${classInfo.dexName}:${classInfo.descriptor}"
    }
}

data class DexExplorerIndex(
    val childFolders: Map<String, List<String>>,
    val folderLabels: Map<String, String>,
    val folderClasses: Map<String, List<DexClassInfo>>
)

object DexEditorTreeBuilder {
    const val TOO_LONG_FOLDER_NAME = "# TOO_LONG_NAME"
    private const val MAX_SEGMENT_LEN = 64

    fun packageSegments(classInfo: DexClassInfo): List<String> {
        val pkg = classInfo.packageName.trim()
        if (pkg.isEmpty()) return emptyList()
        return pkg.split('.').map { seg ->
            if (seg.length > MAX_SEGMENT_LEN) TOO_LONG_FOLDER_NAME else seg
        }
    }

    fun buildIndex(classes: List<DexClassInfo>): DexExplorerIndex {
        val childMap = mutableMapOf<String, MutableSet<String>>()
        val labelMap = mutableMapOf<String, String>()
        val classMap = mutableMapOf<String, MutableList<DexClassInfo>>()

        for (cls in classes) {
            val segments = packageSegments(cls)
            var currentPath = ""
            for (seg in segments) {
                val nextPath = if (currentPath.isEmpty()) seg else "$currentPath/$seg"
                childMap.getOrPut(currentPath) { mutableSetOf() }.add(nextPath)
                labelMap[nextPath] = seg
                currentPath = nextPath
            }
            classMap.getOrPut(currentPath) { mutableListOf() }.add(cls)
        }

        val sortedChildren = childMap.mapValues { (_, set) ->
            set.sortedWith(compareBy<String>({ labelMap[it] != TOO_LONG_FOLDER_NAME }, { (labelMap[it] ?: it).lowercase() }))
        }
        val sortedClasses = classMap.mapValues { (_, list) ->
            list.sortedBy { it.simpleName.lowercase() }
        }
        return DexExplorerIndex(sortedChildren, labelMap, sortedClasses)
    }

    fun flattenVisible(
        index: DexExplorerIndex,
        expandedPaths: Set<String>
    ): List<DexTreeRow> {
        val rows = mutableListOf<DexTreeRow>()

        fun appendLevel(parentPath: String, depth: Int) {
            val folders = index.childFolders[parentPath].orEmpty()
            for (folderPath in folders) {
                val isExp = folderPath in expandedPaths
                val label = index.folderLabels[folderPath] ?: folderPath.substringAfterLast('/')
                val childCount = (index.childFolders[folderPath]?.size ?: 0) +
                    (index.folderClasses[folderPath]?.size ?: 0)
                rows += DexTreeRow.FolderRow(
                    fullPath = folderPath,
                    displayName = label,
                    depth = depth,
                    isExpanded = isExp,
                    directChildCount = childCount
                )
                if (isExp) {
                    appendLevel(folderPath, depth + 1)
                }
            }
            val directClasses = index.folderClasses[parentPath].orEmpty()
            for (cls in directClasses) {
                rows += DexTreeRow.ClassRow(classInfo = cls, depth = depth)
            }
        }

        appendLevel("", 0)
        return rows
    }

    fun matchesQuery(
        candidate: String,
        query: String,
        matchCase: Boolean,
        regex: Boolean,
        exactlyMatch: Boolean
    ): Boolean {
        if (query.isEmpty()) return true
        return if (regex) {
            val opts = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            val pattern = runCatching { Regex(query, opts) }.getOrNull() ?: return false
            if (exactlyMatch) pattern.matches(candidate) else pattern.containsMatchIn(candidate)
        } else {
            if (exactlyMatch) {
                candidate.equals(query, ignoreCase = !matchCase)
            } else {
                candidate.contains(query, ignoreCase = !matchCase)
            }
        }
    }

    fun matchesPathFilter(readableClass: String, path: String, excludeList: String, subdirs: Boolean): Boolean {
        val cleanPath = path.trim().trim('/').replace('/', '.')
        val pkg = readableClass.substringBeforeLast('.', "")
        if (cleanPath.isNotEmpty()) {
            val ok = if (subdirs) {
                pkg == cleanPath || pkg.startsWith("$cleanPath.") || readableClass.startsWith("$cleanPath.")
            } else {
                pkg == cleanPath
            }
            if (!ok) return false
        }
        val excludes = excludeList.split(',', ';', '\n')
            .map { it.trim().trim('/').replace('/', '.') }
            .filter { it.isNotEmpty() }
        return excludes.none { ex -> pkg == ex || pkg.startsWith("$ex.") || readableClass.contains(ex, ignoreCase = true) }
    }

    data class SmaliMethodRange(
        val name: String,
        val startLine: Int,
        val endLine: Int
    )

    fun detectCurrentMethod(lines: List<String>, cursorLineOneBased: Int): SmaliMethodRange? {
        if (lines.isEmpty()) return null
        val target = (cursorLineOneBased - 1).coerceIn(0, lines.lastIndex)
        var startIdx = -1
        var methodName = ""
        for (i in target downTo 0) {
            val t = lines[i].trim()
            if (t.startsWith(".end method")) {
                if (i < target) return null
            }
            if (t.startsWith(".method ")) {
                startIdx = i
                val signature = t.substringAfterLast(' ')
                methodName = signature.substringBefore('(').ifBlank { signature } + "()"
                break
            }
        }
        if (startIdx < 0) return null
        var endIdx = lines.lastIndex
        for (i in startIdx until lines.size) {
            if (lines[i].trim().startsWith(".end method")) {
                endIdx = i
                break
            }
        }
        return if (target in startIdx..endIdx) {
            SmaliMethodRange(methodName, startIdx + 1, endIdx + 1)
        } else null
    }

    fun escapeSmaliString(raw: String): String = buildString {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }
}
