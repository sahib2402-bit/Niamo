package com.niamo.nmanager.resources

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ManifestResourceTargets(
    val appIconResIds: Set<Int>,
    val launcherIconResIds: Set<Int>,
    val appLabelResIds: Set<Int>,
    val launcherLabelResIds: Set<Int>,
    val launcherComponentNames: Set<String>,
    val hasApplicationLabel: Boolean,
    val appIconRawPaths: Set<String>
) {
    val allIconResIds: Set<Int> get() = appIconResIds + launcherIconResIds
    val allLabelResIds: Set<Int> get() = appLabelResIds + launcherLabelResIds
}

data class ArscValueSnapshot(
    val resId: Int,
    val density: Int,
    val valueType: Int,
    val data: Int,
    val stringValue: String?
)

data class ArscPatchResult(
    val patchedBytes: ByteArray,
    val iconResIdsPatched: Set<Int>,
    val iconSlotsPatched: Int,
    val labelResIdsPatched: Set<Int>,
    val labelSlotsPatched: Int,
    val originalIconPaths: Set<String>,
    val densityPathsUsed: Map<String, String>,
    val warnings: List<String>,
    val unpatchedIconResIds: Set<Int> = emptySet(),
    val complexIconResIds: Set<Int> = emptySet(),
    val remainingXmlIconPaths: Set<String> = emptySet(),
    val verifiedAllIconConfigs: Boolean = true
)

/**
 * Binary patcher for Android `resources.arsc` and binary `AndroidManifest.xml` resource ID extraction.
 *
 * Replaces launcher icon entries (including adaptive-icon XMLs, roundIcon, launcher activity icons,
 * and obfuscated paths) across every matching `ResTable_type` config by appending new raster PNG paths
 * to the global StringPool and repointing matching resource entries to `TYPE_STRING`. Also updates
 * referenced `@string/...` app label entries across all locales without modifying unrelated strings.
 *
 * Preserves existing StringPool string bytes, styled spans, and chunk structure verbatim.
 * Supports normal 32-bit offset tables, `FLAG_OFFSET16`, `FLAG_SPARSE`, and per-entry `FLAG_COMPACT`.
 */
object ArscIconAndLabelPatcher {
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val RES_TABLE_TYPE_TYPE = 0x0201
    private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202

    private const val CHUNK_XML = 0x0003
    private const val CHUNK_XML_RESOURCE_MAP = 0x0180
    private const val CHUNK_XML_START_TAG = 0x0102
    private const val CHUNK_XML_END_TAG = 0x0103

    private const val POOL_FLAG_SORTED = 1 shl 0
    private const val POOL_FLAG_UTF8 = 1 shl 8

    private const val TYPE_FLAG_SPARSE = 0x01
    private const val TYPE_FLAG_OFFSET16 = 0x02

    private const val ENTRY_FLAG_COMPLEX = 0x0001
    private const val ENTRY_FLAG_COMPACT = 0x0008

    private const val VALUE_TYPE_REFERENCE = 0x01
    private const val VALUE_TYPE_STRING = 0x03

    private const val ATTR_ID_LABEL = 0x01010001
    private const val ATTR_ID_ICON = 0x01010002
    private const val ATTR_ID_NAME = 0x01010003
    private const val ATTR_ID_ROUND_ICON = 0x0101052c

    private const val DENSITY_LDPI = 120
    private const val DENSITY_MDPI = 160
    private const val DENSITY_HDPI = 240
    private const val DENSITY_XHDPI = 320
    private const val DENSITY_XXHDPI = 480
    private const val DENSITY_XXXHDPI = 640
    internal const val DENSITY_ANY = 0xFFFE
    internal const val DENSITY_NODPI = 0xFFFF

    data class ManifestIconAttributeStatus(
        val tagName: String,
        val attrName: String,
        val attrResId: Int,
        val valueType: Int,
        val valueData: Int
    )

    /**
     * Inspects raw binary `AndroidManifest.xml` and returns every `icon` / `roundIcon` attribute
     * found on `<application>`, `<activity>`, and `<activity-alias>` along with its binary resource
     * map ID and typed value so callers can verify PackageInstaller-visible manifest references.
     */
    fun inspectManifestIconAttributes(manifestBytes: ByteArray): List<ManifestIconAttributeStatus> {
        if (manifestBytes.size < 8) return emptyList()
        val buf = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN)
        val rootType = buf.short.toInt() and 0xFFFF
        val rootHeaderSize = buf.short.toInt() and 0xFFFF
        val rootSize = minOf(buf.int, manifestBytes.size)
        if (rootType != CHUNK_XML) return emptyList()

        var strings: List<String> = emptyList()
        var resourceMap = IntArray(0)
        val out = mutableListOf<ManifestIconAttributeStatus>()

        buf.position(rootHeaderSize)
        while (buf.position() + 8 <= rootSize) {
            val chunkStart = buf.position()
            val chunkType = buf.short.toInt() and 0xFFFF
            val headerSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int
            if (chunkSize < 8 || chunkStart + chunkSize > rootSize) break
            when (chunkType) {
                RES_STRING_POOL_TYPE -> strings = AxmlParser.parseStringPool(manifestBytes, chunkStart)
                CHUNK_XML_RESOURCE_MAP -> {
                    val count = (chunkSize - headerSize) / 4
                    if (count > 0) {
                        resourceMap = IntArray(count)
                        buf.position(chunkStart + headerSize)
                        for (i in 0 until count) {
                            if (buf.position() + 4 <= chunkStart + chunkSize) {
                                resourceMap[i] = buf.int
                            }
                        }
                    }
                }
                CHUNK_XML_START_TAG -> {
                    buf.position(chunkStart + headerSize)
                    buf.int // nsIdx
                    val nameIdx = buf.int
                    buf.short // attributeStart
                    val attrSize = (buf.short.toInt() and 0xFFFF).coerceAtLeast(20)
                    val attrCount = buf.short.toInt() and 0xFFFF
                    buf.short; buf.short; buf.short
                    val tagName = strings.getOrNull(nameIdx).orEmpty()
                    if (tagName == "application" || tagName == "activity" || tagName == "activity-alias") {
                        val attrsStart = buf.position()
                        for (i in 0 until attrCount) {
                            val attrPos = attrsStart + i * attrSize
                            if (attrPos + 20 > chunkStart + chunkSize) break
                            buf.position(attrPos)
                            buf.int // aNsIdx
                            val aNameIdx = buf.int
                            buf.int // rawStrIdx
                            buf.short // valSize
                            buf.get() // res0
                            val valType = buf.get().toInt() and 0xFF
                            val valData = buf.int
                            val attrResId = if (aNameIdx in resourceMap.indices) resourceMap[aNameIdx] else 0
                            val attrName = strings.getOrNull(aNameIdx).orEmpty()
                            val isIconAttr = attrResId == ATTR_ID_ICON || attrResId == ATTR_ID_ROUND_ICON ||
                                attrName == "icon" || attrName == "roundIcon"
                            if (isIconAttr) {
                                out += ManifestIconAttributeStatus(tagName, attrName, attrResId, valType, valData)
                            }
                        }
                    }
                }
            }
            buf.position(chunkStart + chunkSize)
        }
        return out
    }

    private data class NodpiEntrySpec(
        val typeId: Int,
        val entryCount: Int,
        val entryIndex: Int,
        val keyIdx: Int,
        val poolIdx: Int
    )

    private data class ComponentFrame(
        val tagName: String,
        val componentName: String?,
        val iconResIds: MutableSet<Int> = mutableSetOf(),
        val labelResIds: MutableSet<Int> = mutableSetOf(),
        var inIntentFilter: Boolean = false,
        var hasMainAction: Boolean = false,
        var hasLauncherCategory: Boolean = false,
        var isLauncher: Boolean = false
    )

    /**
     * Reads raw binary `AndroidManifest.xml` to extract exact integer `Res_value` resource IDs
     * for `<application>` and every `MAIN` + `LAUNCHER`/`LEANBACK_LAUNCHER` `<activity>` /
     * `<activity-alias>` without depending on potentially truncated or colliding resource names.
     */
    fun extractManifestTargetResources(manifestBytes: ByteArray): ManifestResourceTargets {
        val empty = ManifestResourceTargets(
            appIconResIds = emptySet(),
            launcherIconResIds = emptySet(),
            appLabelResIds = emptySet(),
            launcherLabelResIds = emptySet(),
            launcherComponentNames = emptySet(),
            hasApplicationLabel = false,
            appIconRawPaths = emptySet()
        )
        if (manifestBytes.size < 8) return empty
        val buf = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN)
        val rootType = buf.short.toInt() and 0xFFFF
        val rootHeaderSize = buf.short.toInt() and 0xFFFF
        val rootSize = minOf(buf.int, manifestBytes.size)
        if (rootType != CHUNK_XML) return empty

        var strings: List<String> = emptyList()
        var resourceMap: IntArray = IntArray(0)

        val appIconIds = linkedSetOf<Int>()
        val launcherIconIds = linkedSetOf<Int>()
        val appLabelIds = linkedSetOf<Int>()
        val launcherLabelIds = linkedSetOf<Int>()
        val launcherComponents = linkedSetOf<String>()
        val appIconRawPaths = linkedSetOf<String>()
        var hasAppLabel = false

        var currentComponent: ComponentFrame? = null
        val tagStack = ArrayDeque<String>()

        buf.position(rootHeaderSize)
        while (buf.position() + 8 <= rootSize) {
            val chunkStart = buf.position()
            val chunkType = buf.short.toInt() and 0xFFFF
            val headerSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int
            if (chunkSize < 8 || chunkStart + chunkSize > rootSize) break

            when (chunkType) {
                RES_STRING_POOL_TYPE -> {
                    strings = AxmlParser.parseStringPool(manifestBytes, chunkStart)
                }

                CHUNK_XML_RESOURCE_MAP -> {
                    val count = (chunkSize - headerSize) / 4
                    if (count > 0) {
                        resourceMap = IntArray(count)
                        buf.position(chunkStart + headerSize)
                        for (i in 0 until count) {
                            if (buf.position() + 4 <= chunkStart + chunkSize) {
                                resourceMap[i] = buf.int
                            }
                        }
                    }
                }

                CHUNK_XML_START_TAG -> {
                    buf.position(chunkStart + headerSize)
                    buf.int // nsIdx
                    val nameIdx = buf.int
                    buf.short // attributeStart
                    val attrSize = (buf.short.toInt() and 0xFFFF).coerceAtLeast(20)
                    val attrCount = buf.short.toInt() and 0xFFFF
                    buf.short // idIndex
                    buf.short // classIndex
                    buf.short // styleIndex

                    val tagName = strings.getOrNull(nameIdx).orEmpty()
                    val attrsStart = buf.position()

                    var compName: String? = null
                    val iconIdsHere = mutableSetOf<Int>()
                    val labelIdsHere = mutableSetOf<Int>()
                    var labelSeen = false
                    var actionOrCategoryName: String? = null

                    for (i in 0 until attrCount) {
                        val attrPos = attrsStart + i * attrSize
                        if (attrPos + 20 > chunkStart + chunkSize) break
                        buf.position(attrPos)
                        buf.int // aNsIdx
                        val aNameIdx = buf.int
                        val aRawStrIdx = buf.int
                        buf.short // valSize
                        buf.get() // res0
                        val valType = buf.get().toInt() and 0xFF
                        val valData = buf.int

                        val attrResId = if (aNameIdx in resourceMap.indices) resourceMap[aNameIdx] else 0
                        val attrName = strings.getOrNull(aNameIdx).orEmpty()
                        val strVal = when {
                            valType == VALUE_TYPE_STRING && valData in strings.indices -> strings[valData]
                            aRawStrIdx in strings.indices -> strings[aRawStrIdx]
                            else -> null
                        }

                        val isIconAttr = attrResId == ATTR_ID_ICON || attrResId == ATTR_ID_ROUND_ICON ||
                            attrName == "icon" || attrName == "roundIcon"
                        val isLabelAttr = attrResId == ATTR_ID_LABEL || attrName == "label"
                        val isNameAttr = attrResId == ATTR_ID_NAME || attrName == "name"

                        when {
                            isIconAttr && valType == VALUE_TYPE_REFERENCE && valData != 0 -> {
                                iconIdsHere += valData
                            }
                            isIconAttr && valType == VALUE_TYPE_STRING && !strVal.isNullOrBlank() -> {
                                appIconRawPaths += strVal
                            }
                            isLabelAttr -> {
                                labelSeen = true
                                if (valType == VALUE_TYPE_REFERENCE && valData != 0) {
                                    labelIdsHere += valData
                                }
                            }
                            isNameAttr && !strVal.isNullOrBlank() -> {
                                compName = strVal
                                actionOrCategoryName = strVal
                            }
                        }
                    }

                    when (tagName) {
                        "application" -> {
                            appIconIds += iconIdsHere
                            appLabelIds += labelIdsHere
                            if (labelSeen) hasAppLabel = true
                        }
                        "activity", "activity-alias" -> {
                            currentComponent = ComponentFrame(
                                tagName = tagName,
                                componentName = compName,
                                iconResIds = iconIdsHere,
                                labelResIds = labelIdsHere
                            )
                        }
                        "intent-filter" -> {
                            currentComponent?.apply {
                                inIntentFilter = true
                                hasMainAction = false
                                hasLauncherCategory = false
                            }
                        }
                        "action" -> {
                            if (currentComponent?.inIntentFilter == true &&
                                actionOrCategoryName == "android.intent.action.MAIN"
                            ) {
                                currentComponent.hasMainAction = true
                            }
                        }
                        "category" -> {
                            if (currentComponent?.inIntentFilter == true &&
                                (actionOrCategoryName == "android.intent.category.LAUNCHER" ||
                                    actionOrCategoryName == "android.intent.category.LEANBACK_LAUNCHER")
                            ) {
                                currentComponent.hasLauncherCategory = true
                            }
                        }
                    }
                    tagStack.addLast(tagName)
                }

                CHUNK_XML_END_TAG -> {
                    val closed = if (tagStack.isNotEmpty()) tagStack.removeLast() else ""
                    if (closed == "intent-filter") {
                        currentComponent?.let { frame ->
                            if (frame.hasMainAction && frame.hasLauncherCategory) {
                                frame.isLauncher = true
                            }
                            frame.inIntentFilter = false
                        }
                    } else if (closed == "activity" || closed == "activity-alias") {
                        currentComponent?.let { frame ->
                            if (frame.isLauncher) {
                                launcherIconIds += frame.iconResIds
                                launcherLabelIds += frame.labelResIds
                                frame.componentName?.let { launcherComponents += it }
                            }
                        }
                        currentComponent = null
                    }
                }
            }
            buf.position(chunkStart + chunkSize)
        }

        return ManifestResourceTargets(
            appIconResIds = appIconIds,
            launcherIconResIds = launcherIconIds,
            appLabelResIds = appLabelIds,
            launcherLabelResIds = launcherLabelIds,
            launcherComponentNames = launcherComponents,
            hasApplicationLabel = hasAppLabel,
            appIconRawPaths = appIconRawPaths
        )
    }

    /**
     * Collects all values across all config chunks for the given resource IDs,
     * following `TYPE_REFERENCE` chains safely up to depth 5.
     */
    fun resolveEntriesForResIds(
        arscBytes: ByteArray,
        rootResIds: Set<Int>,
        maxDepth: Int = 5
    ): Map<Int, List<ArscValueSnapshot>> {
        if (rootResIds.isEmpty()) return emptyMap()
        val poolInfo = findGlobalStringPool(arscBytes) ?: return emptyMap()
        val globalStrings = AxmlParser.parseStringPool(arscBytes, poolInfo.chunkStart)
        val rawMap = scanAllTypeEntries(arscBytes, globalStrings)

        val result = linkedMapOf<Int, MutableList<ArscValueSnapshot>>()
        for (rootId in rootResIds) {
            val visited = mutableSetOf<Int>()
            val queue = ArrayDeque<Pair<Int, Int>>()
            queue.add(rootId to 0)
            val collected = mutableListOf<ArscValueSnapshot>()
            while (queue.isNotEmpty()) {
                val (id, depth) = queue.removeFirst()
                if (!visited.add(id)) continue
                val snaps = rawMap[id].orEmpty()
                for (snap in snaps) {
                    collected += snap
                    if (snap.valueType == VALUE_TYPE_REFERENCE && snap.data != 0 && depth < maxDepth) {
                        queue.add(snap.data to (depth + 1))
                    }
                }
            }
            if (collected.isNotEmpty()) {
                result[rootId] = collected
            }
        }
        return result
    }

    /**
     * Resolves the best single string value for a resource ID (prefers default config for labels,
     * highest raster density / anydpi for file paths).
     */
    fun resolveBestStringForResId(arscBytes: ByteArray, resId: Int, preferFilePath: Boolean = false): String? {
        val snaps = resolveEntriesForResIds(arscBytes, setOf(resId))[resId].orEmpty()
        val strings = snaps.filter { it.valueType == VALUE_TYPE_STRING && !it.stringValue.isNullOrEmpty() }
        if (strings.isEmpty()) return null
        return if (preferFilePath) {
            val directRaster = strings.filter {
                val l = it.stringValue!!.lowercase()
                l.endsWith(".png") || l.endsWith(".webp") || l.endsWith(".jpg") || l.endsWith(".jpeg")
            }
            val pool = directRaster.ifEmpty { strings }
            pool.maxByOrNull { densitySortScore(it.density) }?.stringValue
        } else {
            strings.firstOrNull { it.density == 0 }?.stringValue ?: strings.first().stringValue
        }
    }

    /**
     * Patches `resources.arsc` in place after safely appending only the new icon paths and/or
     * new app label string to the global StringPool.
     */
    fun patchArsc(
        arscBytes: ByteArray,
        iconResIds: Set<Int>,
        labelResIds: Set<Int>,
        newAppName: String?,
        iconPathsByDensity: Map<String, String>
    ): Result<ArscPatchResult> = runCatching {
        require(arscBytes.size >= 12) { "Invalid resources.arsc: file too small." }
        val poolInfo = findGlobalStringPool(arscBytes)
            ?: throw IllegalStateException("resources.arsc is missing a valid global StringPool.")
        val globalStrings = AxmlParser.parseStringPool(arscBytes, poolInfo.chunkStart)
        val rawMap = scanAllTypeEntries(arscBytes, globalStrings)

        val warnings = mutableListOf<String>()

        // Expand reference chains for icon and label resource IDs (cycle-safe, max depth 5)
        val originalIconPaths = linkedSetOf<String>()
        val expandedIconIds = linkedSetOf<Int>()
        if (iconResIds.isNotEmpty() && iconPathsByDensity.isNotEmpty()) {
            val visited = mutableSetOf<Int>()
            val queue = ArrayDeque<Pair<Int, Int>>()
            iconResIds.forEach { if (it != 0) queue.add(it to 0) }
            while (queue.isNotEmpty()) {
                val (id, depth) = queue.removeFirst()
                if (!visited.add(id)) continue
                expandedIconIds += id
                rawMap[id].orEmpty().forEach { snap ->
                    when (snap.valueType) {
                        VALUE_TYPE_STRING -> {
                            snap.stringValue?.takeIf { it.isNotBlank() }?.let { originalIconPaths += it }
                        }
                        VALUE_TYPE_REFERENCE -> {
                            if (snap.data != 0 && depth < 5) {
                                queue.add(snap.data to (depth + 1))
                            }
                        }
                    }
                }
            }
        }

        val expandedLabelIds = linkedSetOf<Int>()
        if (labelResIds.isNotEmpty() && !newAppName.isNullOrBlank()) {
            val visited = mutableSetOf<Int>()
            val queue = ArrayDeque<Pair<Int, Int>>()
            labelResIds.forEach { if (it != 0) queue.add(it to 0) }
            while (queue.isNotEmpty()) {
                val (id, depth) = queue.removeFirst()
                if (!visited.add(id)) continue
                expandedLabelIds += id
                rawMap[id].orEmpty().forEach { snap ->
                    if (snap.valueType == VALUE_TYPE_REFERENCE && snap.data != 0 && depth < 5) {
                        queue.add(snap.data to (depth + 1))
                    }
                }
            }
        }

        // Only append strings we actually need
        val stringsToAppend = linkedMapOf<String, Int>()
        val densityPoolIndices = mutableMapOf<String, Int>()
        var nextIdx = poolInfo.stringCount

        fun internNewString(value: String): Int {
            stringsToAppend[value]?.let { return it }
            val existing = globalStrings.indexOf(value)
            if (existing >= 0) return existing
            val idx = nextIdx++
            stringsToAppend[value] = idx
            return idx
        }

        val wantsIcons = expandedIconIds.isNotEmpty() && iconPathsByDensity.isNotEmpty()
        if (wantsIcons) {
            for ((bucket, path) in iconPathsByDensity) {
                densityPoolIndices[bucket] = internNewString(path)
            }
        }
        val fallbackIconPoolIdx = densityPoolIndices["xxxhdpi"]
            ?: densityPoolIndices["nodpi"]
            ?: densityPoolIndices.values.firstOrNull()
        val nodpiIconPoolIdx = densityPoolIndices["nodpi"] ?: fallbackIconPoolIdx

        // Track which icon resource IDs already have at least one non-anydpi (concrete/nodpi/default) config
        val iconIdsWithConcreteDensity = mutableSetOf<Int>()
        if (wantsIcons) {
            for (iconId in expandedIconIds) {
                if (rawMap[iconId].orEmpty().any { it.density != DENSITY_ANY }) {
                    iconIdsWithConcreteDensity += iconId
                }
            }
        }

        val trimmedLabel = newAppName?.trim()?.takeIf { it.isNotEmpty() }
        val wantsLabel = expandedLabelIds.isNotEmpty() && trimmedLabel != null
        val labelPoolIdx = if (wantsLabel) internNewString(trimmedLabel!!) else null

        // Step 1: Grow global StringPool cleanly if any new strings were added
        val baseWorking = if (stringsToAppend.isNotEmpty()) {
            appendStringsToGlobalPool(arscBytes, poolInfo, stringsToAppend.keys.toList())
        } else {
            arscBytes.copyOf()
        }

        // Step 2: Patch every matching Res_value entry in-place across all packages & type configs.
        // Never leave a raster PNG inside a DENSITY_ANY (0xFFFE) ResTable_type chunk because Android's
        // PackageInstaller / ResourcesImpl can scale 0xFFFE bitmaps incorrectly or fall back to a generic icon.
        var iconSlotsPatched = 0
        var labelSlotsPatched = 0
        val patchedIconIds = linkedSetOf<Int>()
        val patchedLabelIds = linkedSetOf<Int>()
        val complexIconIds = linkedSetOf<Int>()

        val sparseDropByChunkStart = linkedMapOf<Int, MutableSet<Int>>()
        val newNodpiByPkgStart = linkedMapOf<Int, MutableList<NodpiEntrySpec>>()

        val buf = ByteBuffer.wrap(baseWorking).order(ByteOrder.LITTLE_ENDIAN)
        val tableHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        val totalSize = minOf(buf.getInt(4), baseWorking.size)

        var pos = tableHeaderSize
        while (pos + 8 <= totalSize) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > totalSize) break

            if (chunkType == RES_TABLE_PACKAGE_TYPE) {
                val pkgStart = pos
                val pkgEnd = pos + chunkSize
                val pkgId = buf.getInt(pos + 8)
                val typeSpecEntryCounts = mutableMapOf<Int, Int>()
                var childPos = pos + chunkHeaderSize
                while (childPos + 8 <= pkgEnd) {
                    val childType = buf.getShort(childPos).toInt() and 0xFFFF
                    val childHeaderSize = buf.getShort(childPos + 2).toInt() and 0xFFFF
                    val childSize = buf.getInt(childPos + 4)
                    if (childSize < 8 || childPos + childSize > pkgEnd) break

                    if (childType == RES_TABLE_TYPE_SPEC_TYPE && childSize >= 16) {
                        val specTypeId = buf.get(childPos + 8).toInt() and 0xFF
                        val specCount = buf.getInt(childPos + 12)
                        if (specCount > 0) typeSpecEntryCounts[specTypeId] = specCount
                    } else if (childType == RES_TABLE_TYPE_TYPE) {
                        val typeId = buf.get(childPos + 8).toInt() and 0xFF
                        val typeFlags = buf.get(childPos + 9).toInt() and 0xFF
                        val entryCount = buf.getInt(childPos + 12)
                        val entriesStart = buf.getInt(childPos + 16)
                        val configSize = if (childPos + 24 <= childPos + childSize) buf.getInt(childPos + 20) else 0
                        val density = if (configSize >= 16 && childPos + 36 <= childPos + childSize) {
                            buf.getShort(childPos + 34).toInt() and 0xFFFF
                        } else 0

                        val offsetsStart = childPos + childHeaderSize
                        val dataStart = childPos + entriesStart
                        val chunkEnd = childPos + childSize
                        val isSparse = (typeFlags and TYPE_FLAG_SPARSE) != 0
                        val isOffset16 = (typeFlags and TYPE_FLAG_OFFSET16) != 0
                        val isAnyDpiChunk = wantsIcons && density == DENSITY_ANY && configSize >= 16 && childPos + 36 <= chunkEnd

                        // Pre-scan anydpi chunks to distinguish pure-icon chunks from mixed chunks
                        var pureIconAnyDpiChunk = false
                        var hasAnyDpiOnlyIcon = false
                        if (isAnyDpiChunk) {
                            var presentCount = 0
                            var targetCount = 0
                            for (slot in 0 until entryCount) {
                                val entryIndex: Int
                                val entryOffset: Int
                                when {
                                    isSparse -> {
                                        val oPos = offsetsStart + slot * 4
                                        if (oPos + 4 > chunkEnd) break
                                        entryIndex = buf.getShort(oPos).toInt() and 0xFFFF
                                        val off16 = buf.getShort(oPos + 2).toInt() and 0xFFFF
                                        if (off16 == 0xFFFF) continue
                                        entryOffset = off16 * 4
                                    }
                                    isOffset16 -> {
                                        val oPos = offsetsStart + slot * 2
                                        if (oPos + 2 > chunkEnd) break
                                        entryIndex = slot
                                        val off16 = buf.getShort(oPos).toInt() and 0xFFFF
                                        if (off16 == 0xFFFF) continue
                                        entryOffset = off16 * 4
                                    }
                                    else -> {
                                        val oPos = offsetsStart + slot * 4
                                        if (oPos + 4 > chunkEnd) break
                                        entryIndex = slot
                                        entryOffset = buf.getInt(oPos)
                                        if (entryOffset == -1) continue
                                    }
                                }
                                presentCount++
                                val resId = (pkgId shl 24) or (typeId shl 16) or entryIndex
                                if (resId in expandedIconIds) {
                                    targetCount++
                                    if (resId !in iconIdsWithConcreteDensity) {
                                        hasAnyDpiOnlyIcon = true
                                    }
                                }
                            }
                            pureIconAnyDpiChunk = presentCount > 0 && presentCount == targetCount
                            if (pureIconAnyDpiChunk && hasAnyDpiOnlyIcon) {
                                // Safely retag this pure-icon anydpi chunk to nodpi (0xFFFF) so Android loads the PNG at native resolution
                                buf.putShort(childPos + 34, DENSITY_NODPI.toShort())
                            }
                        }

                        val retaggedToNodpi = isAnyDpiChunk && pureIconAnyDpiChunk && hasAnyDpiOnlyIcon
                        val targetIconIdx = if (wantsIcons) {
                            if (retaggedToNodpi) {
                                nodpiIconPoolIdx
                            } else {
                                val bucket = densityToBucket(density)
                                densityPoolIndices[bucket] ?: fallbackIconPoolIdx
                            }
                        } else null

                        for (slot in 0 until entryCount) {
                            val oPos: Int
                            val entryIndex: Int
                            val entryOffset: Int
                            when {
                                isSparse -> {
                                    oPos = offsetsStart + slot * 4
                                    if (oPos + 4 > chunkEnd) break
                                    entryIndex = buf.getShort(oPos).toInt() and 0xFFFF
                                    val off16 = buf.getShort(oPos + 2).toInt() and 0xFFFF
                                    if (off16 == 0xFFFF) continue
                                    entryOffset = off16 * 4
                                }
                                isOffset16 -> {
                                    oPos = offsetsStart + slot * 2
                                    if (oPos + 2 > chunkEnd) break
                                    entryIndex = slot
                                    val off16 = buf.getShort(oPos).toInt() and 0xFFFF
                                    if (off16 == 0xFFFF) continue
                                    entryOffset = off16 * 4
                                }
                                else -> {
                                    oPos = offsetsStart + slot * 4
                                    if (oPos + 4 > chunkEnd) break
                                    entryIndex = slot
                                    entryOffset = buf.getInt(oPos)
                                    if (entryOffset == -1) continue
                                }
                            }

                            val resId = (pkgId shl 24) or (typeId shl 16) or entryIndex
                            val isIconTarget = targetIconIdx != null && resId in expandedIconIds
                            val isLabelTarget = labelPoolIdx != null && resId in expandedLabelIds
                            if (!isIconTarget && !isLabelTarget) continue

                            val entryPos = dataStart + entryOffset
                            if (entryPos < dataStart || entryPos + 8 > chunkEnd) continue

                            val field0 = buf.getShort(entryPos).toInt() and 0xFFFF
                            val entryFlags = buf.getShort(entryPos + 2).toInt() and 0xFFFF
                            // FLAG_COMPACT (0x0008) belongs strictly on ResTable_entry.flags, never ResTable_type.flags
                            val isCompactEntry = (entryFlags and ENTRY_FLAG_COMPACT) != 0
                            val isComplex = !isCompactEntry && (entryFlags and ENTRY_FLAG_COMPLEX) != 0
                            if (isComplex) {
                                if (isIconTarget) complexIconIds += resId
                                continue
                            }

                            if (isIconTarget && isAnyDpiChunk && !retaggedToNodpi) {
                                // Remove raster icon from DENSITY_ANY (0xFFFE) chunk so AssetManager2 falls through to concrete densities
                                if (resId !in iconIdsWithConcreteDensity && nodpiIconPoolIdx != null) {
                                    val keyIdx = if (isCompactEntry) field0 else buf.getInt(entryPos + 4)
                                    val specEntryCount = typeSpecEntryCounts[typeId] ?: maxOf(entryCount, entryIndex + 1)
                                    newNodpiByPkgStart.getOrPut(pkgStart) { mutableListOf() } += NodpiEntrySpec(
                                        typeId = typeId,
                                        entryCount = specEntryCount,
                                        entryIndex = entryIndex,
                                        keyIdx = keyIdx,
                                        poolIdx = nodpiIconPoolIdx
                                    )
                                    iconSlotsPatched++
                                    patchedIconIds += resId
                                }
                                when {
                                    isSparse -> sparseDropByChunkStart.getOrPut(childPos) { mutableSetOf() } += entryIndex
                                    isOffset16 -> buf.putShort(oPos, 0xFFFF.toShort())
                                    else -> buf.putInt(oPos, -1)
                                }
                                continue
                            }

                            val newPoolIdx = if (isIconTarget) targetIconIdx!! else labelPoolIdx!!
                            if (isCompactEntry) {
                                val updatedFlags = (entryFlags and 0x00FF) or (VALUE_TYPE_STRING shl 8)
                                buf.putShort(entryPos + 2, updatedFlags.toShort())
                                buf.putInt(entryPos + 4, newPoolIdx)
                            } else {
                                val valuePos = entryPos + field0
                                if (valuePos + 8 > chunkEnd) continue
                                buf.putShort(valuePos, 8.toShort()) // Res_value.size
                                buf.put(valuePos + 2, 0.toByte()) // res0
                                buf.put(valuePos + 3, VALUE_TYPE_STRING.toByte())
                                buf.putInt(valuePos + 4, newPoolIdx)
                            }

                            if (isIconTarget) {
                                iconSlotsPatched++
                                patchedIconIds += resId
                            }
                            if (isLabelTarget) {
                                labelSlotsPatched++
                                patchedLabelIds += resId
                            }
                        }
                    }
                    childPos += childSize
                }
            }
            pos += chunkSize
        }

        // Step 2b: Apply sparse anydpi compactions and/or insert new nodpi (0xFFFF) chunks for mixed anydpi-only icons
        val working = if (sparseDropByChunkStart.isNotEmpty() || newNodpiByPkgStart.isNotEmpty()) {
            rebuildArscWithStructuralEdits(baseWorking, sparseDropByChunkStart, newNodpiByPkgStart)
        } else {
            baseWorking
        }

        require(verifyArscStructure(working)) {
            "Internal check failed: patched resources.arsc structure is inconsistent."
        }

        // Step 3: Post-patch verification pass across ALL configs of every icon resource ID
        val unpatchedIconIds = linkedSetOf<Int>()
        val remainingXmlPaths = linkedSetOf<String>()
        var verifiedAllIconConfigs = true
        if (wantsIcons) {
            if (iconSlotsPatched == 0) {
                warnings += "No matching icon entries were found inside resources.arsc for the manifest icon IDs."
                unpatchedIconIds += expandedIconIds
                verifiedAllIconConfigs = false
            }
            if (complexIconIds.isNotEmpty()) {
                warnings += "Skipped ${complexIconIds.size} complex/bag icon resource ID(s) that cannot be replaced as simple file entries."
                verifiedAllIconConfigs = false
            }
            val expectedPaths = iconPathsByDensity.values.toSet()
            val updatedPool = findGlobalStringPool(working)
            if (updatedPool != null) {
                val updatedStrings = AxmlParser.parseStringPool(working, updatedPool.chunkStart)
                val postMap = scanAllTypeEntries(working, updatedStrings)
                for (iconId in expandedIconIds) {
                    val snaps = postMap[iconId].orEmpty()
                    if (snaps.isEmpty()) {
                        unpatchedIconIds += iconId
                        verifiedAllIconConfigs = false
                        continue
                    }
                    for (snap in snaps) {
                        val s = snap.stringValue
                        val badAnyDpi = snap.density == DENSITY_ANY || (s != null && s.lowercase().contains("/mipmap-anydpi/"))
                        if (snap.valueType != VALUE_TYPE_STRING || s == null || s !in expectedPaths || badAnyDpi) {
                            verifiedAllIconConfigs = false
                            unpatchedIconIds += iconId
                            if (s != null && s.lowercase().endsWith(".xml")) {
                                remainingXmlPaths += s
                            }
                        }
                    }
                }
                if (remainingXmlPaths.isNotEmpty()) {
                    warnings += "Some icon configs still reference XML drawables after patching: ${remainingXmlPaths.take(3).joinToString()}"
                }
            } else {
                verifiedAllIconConfigs = false
            }
        }
        if (wantsLabel && labelSlotsPatched == 0) {
            warnings += "No matching label string entries were found inside resources.arsc."
        }

        ArscPatchResult(
            patchedBytes = working,
            iconResIdsPatched = patchedIconIds,
            iconSlotsPatched = iconSlotsPatched,
            labelResIdsPatched = patchedLabelIds,
            labelSlotsPatched = labelSlotsPatched,
            originalIconPaths = originalIconPaths,
            densityPathsUsed = iconPathsByDensity,
            warnings = warnings,
            unpatchedIconResIds = unpatchedIconIds,
            complexIconResIds = complexIconIds,
            remainingXmlIconPaths = remainingXmlPaths,
            verifiedAllIconConfigs = verifiedAllIconConfigs
        )
    }

    fun verifyArscStructure(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val tableType = buf.getShort(0).toInt() and 0xFFFF
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val totalSize = buf.getInt(4)
        if (tableType != RES_TABLE_TYPE || headerSize < 12 || totalSize != bytes.size) return false

        var pos = headerSize
        var sawPool = false
        while (pos + 8 <= totalSize) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || chunkHeaderSize < 8 || pos + chunkSize > totalSize) return false
            if (chunkType == RES_STRING_POOL_TYPE && !sawPool) {
                sawPool = true
                val stringCount = buf.getInt(pos + 8)
                val stringsStart = buf.getInt(pos + 20)
                if (stringCount < 0 || stringsStart < chunkHeaderSize || stringsStart > chunkSize) return false
                if (chunkHeaderSize + stringCount * 4 > stringsStart) return false
            }
            pos += chunkSize
        }
        return pos == totalSize
    }

    private data class StringPoolInfo(
        val chunkStart: Int,
        val headerSize: Int,
        val chunkSize: Int,
        val stringCount: Int,
        val styleCount: Int,
        val flags: Int,
        val stringsStart: Int,
        val stylesStart: Int
    ) {
        val isUtf8: Boolean get() = (flags and POOL_FLAG_UTF8) != 0
    }

    private fun findGlobalStringPool(bytes: ByteArray): StringPoolInfo? {
        if (bytes.size < 12) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if ((buf.getShort(0).toInt() and 0xFFFF) != RES_TABLE_TYPE) return null
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val totalSize = minOf(buf.getInt(4), bytes.size)

        var pos = headerSize
        while (pos + 28 <= totalSize) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > totalSize) break
            if (chunkType == RES_STRING_POOL_TYPE) {
                return StringPoolInfo(
                    chunkStart = pos,
                    headerSize = chunkHeaderSize,
                    chunkSize = chunkSize,
                    stringCount = buf.getInt(pos + 8),
                    styleCount = buf.getInt(pos + 12),
                    flags = buf.getInt(pos + 16),
                    stringsStart = buf.getInt(pos + 20),
                    stylesStart = buf.getInt(pos + 24)
                )
            }
            pos += chunkSize
        }
        return null
    }

    private fun appendStringsToGlobalPool(
        arscBytes: ByteArray,
        pool: StringPoolInfo,
        newStrings: List<String>
    ): ByteArray {
        val oldChunkStart = pool.chunkStart
        val oldChunkEnd = oldChunkStart + pool.chunkSize
        val oldOffsetsStart = oldChunkStart + pool.headerSize
        val oldStringOffsetsEnd = oldOffsetsStart + pool.stringCount * 4
        val oldStrDataAbsStart = oldChunkStart + pool.stringsStart

        val hasStyles = pool.styleCount > 0 &&
            pool.stylesStart > pool.stringsStart &&
            oldChunkStart + pool.stylesStart <= oldChunkEnd
        val oldStrDataAbsEnd = if (hasStyles) oldChunkStart + pool.stylesStart else oldChunkEnd

        val oldStringOffsets = arscBytes.copyOfRange(oldOffsetsStart, oldStringOffsetsEnd)
        val betweenOffsetsAndData = arscBytes.copyOfRange(oldStringOffsetsEnd, oldStrDataAbsStart)
        val oldStrData = arscBytes.copyOfRange(oldStrDataAbsStart, oldStrDataAbsEnd)
        val oldStylesData = if (hasStyles) arscBytes.copyOfRange(oldStrDataAbsEnd, oldChunkEnd) else ByteArray(0)

        val addedOffsetsBuf = ByteBuffer.allocate(newStrings.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        val addedStrBytesOut = ByteArrayOutputStream()
        for (s in newStrings) {
            val relOffset = oldStrData.size + addedStrBytesOut.size()
            addedOffsetsBuf.putInt(relOffset)
            if (pool.isUtf8) {
                writePoolUtf8(addedStrBytesOut, s)
            } else {
                writePoolUtf16(addedStrBytesOut, s)
            }
        }
        // Pad combined string data to 4-byte boundary so stylesStart / chunk end stay aligned
        while ((oldStrData.size + addedStrBytesOut.size()) % 4 != 0) {
            addedStrBytesOut.write(0)
        }
        val addedStrBytes = addedStrBytesOut.toByteArray()

        // Ensure styles data length is 4-byte aligned too
        val stylePadLen = (4 - (oldStylesData.size % 4)) % 4

        val newStringCount = pool.stringCount + newStrings.size
        val newFlags = pool.flags and POOL_FLAG_SORTED.inv()
        val newStringsStart = pool.stringsStart + newStrings.size * 4
        val newStrDataLen = oldStrData.size + addedStrBytes.size
        val newStylesStart = if (hasStyles) newStringsStart + newStrDataLen else 0
        val newChunkSize = newStringsStart + newStrDataLen + oldStylesData.size + stylePadLen
        val sizeDelta = newChunkSize - pool.chunkSize

        val out = ByteArrayOutputStream(arscBytes.size + sizeDelta)
        // Prefix (ResTable header + any chunks before global StringPool)
        val prefix = arscBytes.copyOfRange(0, oldChunkStart)
        out.write(prefix)

        // New StringPool header
        val header = ByteBuffer.allocate(pool.headerSize).order(ByteOrder.LITTLE_ENDIAN)
        if (pool.headerSize > 28) {
            header.put(arscBytes, oldChunkStart, pool.headerSize)
            header.position(0)
        }
        header.putShort(0, RES_STRING_POOL_TYPE.toShort())
        header.putShort(2, pool.headerSize.toShort())
        header.putInt(4, newChunkSize)
        header.putInt(8, newStringCount)
        header.putInt(12, pool.styleCount)
        header.putInt(16, newFlags)
        header.putInt(20, newStringsStart)
        header.putInt(24, newStylesStart)
        out.write(header.array())

        // Offsets + string data + style data
        out.write(oldStringOffsets)
        out.write(addedOffsetsBuf.array())
        out.write(betweenOffsetsAndData)
        out.write(oldStrData)
        out.write(addedStrBytes)
        if (oldStylesData.isNotEmpty()) {
            out.write(oldStylesData)
            if (stylePadLen > 0) out.write(ByteArray(stylePadLen))
        }

        // Trailing chunks (ResTable_package, etc.) verbatim
        out.write(arscBytes, oldChunkEnd, arscBytes.size - oldChunkEnd)

        val finalBytes = out.toByteArray()
        val finalBuf = ByteBuffer.wrap(finalBytes).order(ByteOrder.LITTLE_ENDIAN)
        val oldTotal = finalBuf.getInt(4)
        finalBuf.putInt(4, oldTotal + sizeDelta)
        return finalBytes
    }

    private fun scanAllTypeEntries(
        bytes: ByteArray,
        globalStrings: List<String>
    ): Map<Int, List<ArscValueSnapshot>> {
        val map = HashMap<Int, MutableList<ArscValueSnapshot>>(1024)
        if (bytes.size < 12) return map
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if ((buf.getShort(0).toInt() and 0xFFFF) != RES_TABLE_TYPE) return map
        val tableHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        val totalSize = minOf(buf.getInt(4), bytes.size)

        var pos = tableHeaderSize
        while (pos + 8 <= totalSize) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > totalSize) break

            if (chunkType == RES_TABLE_PACKAGE_TYPE) {
                val pkgEnd = pos + chunkSize
                val pkgId = buf.getInt(pos + 8)
                var childPos = pos + chunkHeaderSize
                while (childPos + 8 <= pkgEnd) {
                    val childType = buf.getShort(childPos).toInt() and 0xFFFF
                    val childHeaderSize = buf.getShort(childPos + 2).toInt() and 0xFFFF
                    val childSize = buf.getInt(childPos + 4)
                    if (childSize < 8 || childPos + childSize > pkgEnd) break

                    if (childType == RES_TABLE_TYPE_TYPE) {
                        val typeId = buf.get(childPos + 8).toInt() and 0xFF
                        val typeFlags = buf.get(childPos + 9).toInt() and 0xFF
                        val entryCount = buf.getInt(childPos + 12)
                        val entriesStart = buf.getInt(childPos + 16)
                        val configSize = if (childPos + 24 <= childPos + childSize) buf.getInt(childPos + 20) else 0
                        val density = if (configSize >= 16 && childPos + 36 <= childPos + childSize) {
                            buf.getShort(childPos + 34).toInt() and 0xFFFF
                        } else 0

                        val offsetsStart = childPos + childHeaderSize
                        val dataStart = childPos + entriesStart
                        val chunkEnd = childPos + childSize
                        val isSparse = (typeFlags and TYPE_FLAG_SPARSE) != 0
                        val isOffset16 = (typeFlags and TYPE_FLAG_OFFSET16) != 0

                        for (slot in 0 until entryCount) {
                            val entryIndex: Int
                            val entryOffset: Int
                            when {
                                isSparse -> {
                                    val oPos = offsetsStart + slot * 4
                                    if (oPos + 4 > chunkEnd) break
                                    entryIndex = buf.getShort(oPos).toInt() and 0xFFFF
                                    val off16 = buf.getShort(oPos + 2).toInt() and 0xFFFF
                                    if (off16 == 0xFFFF) continue
                                    entryOffset = off16 * 4
                                }
                                isOffset16 -> {
                                    val oPos = offsetsStart + slot * 2
                                    if (oPos + 2 > chunkEnd) break
                                    entryIndex = slot
                                    val off16 = buf.getShort(oPos).toInt() and 0xFFFF
                                    if (off16 == 0xFFFF) continue
                                    entryOffset = off16 * 4
                                }
                                else -> {
                                    val oPos = offsetsStart + slot * 4
                                    if (oPos + 4 > chunkEnd) break
                                    entryIndex = slot
                                    entryOffset = buf.getInt(oPos)
                                    if (entryOffset == -1) continue
                                }
                            }

                            val entryPos = dataStart + entryOffset
                            if (entryPos < dataStart || entryPos + 8 > chunkEnd) continue
                            val resId = (pkgId shl 24) or (typeId shl 16) or entryIndex

                            val field0 = buf.getShort(entryPos).toInt() and 0xFFFF
                            val entryFlags = buf.getShort(entryPos + 2).toInt() and 0xFFFF
                            // FLAG_COMPACT (0x0008) belongs strictly on ResTable_entry.flags, never ResTable_type.flags
                            val isCompactEntry = (entryFlags and ENTRY_FLAG_COMPACT) != 0

                            if (isCompactEntry) {
                                val valueType = (entryFlags shr 8) and 0xFF
                                val data = buf.getInt(entryPos + 4)
                                val strVal = if (valueType == VALUE_TYPE_STRING) globalStrings.getOrNull(data) else null
                                map.getOrPut(resId) { mutableListOf() } += ArscValueSnapshot(resId, density, valueType, data, strVal)
                            } else if ((entryFlags and ENTRY_FLAG_COMPLEX) == 0) {
                                val valuePos = entryPos + field0
                                if (valuePos + 8 > chunkEnd) continue
                                val valueType = buf.get(valuePos + 3).toInt() and 0xFF
                                val data = buf.getInt(valuePos + 4)
                                val strVal = if (valueType == VALUE_TYPE_STRING) globalStrings.getOrNull(data) else null
                                map.getOrPut(resId) { mutableListOf() } += ArscValueSnapshot(resId, density, valueType, data, strVal)
                            }
                        }
                    }
                    childPos += childSize
                }
            }
            pos += chunkSize
        }
        return map
    }

    private fun rebuildArscWithStructuralEdits(
        bytes: ByteArray,
        sparseDropByChunkStart: Map<Int, Set<Int>>,
        newNodpiByPkgStart: Map<Int, List<NodpiEntrySpec>>
    ): ByteArray {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val tableHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        val totalSize = minOf(buf.getInt(4), bytes.size)

        val out = ByteArrayOutputStream(bytes.size + 512)
        out.write(bytes, 0, tableHeaderSize)

        var pos = tableHeaderSize
        while (pos + 8 <= totalSize) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeaderSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > totalSize) {
                out.write(bytes, pos, totalSize - pos)
                break
            }

            if (chunkType == RES_TABLE_PACKAGE_TYPE) {
                val pkgStart = pos
                val pkgEnd = pos + chunkSize
                val pkgOut = ByteArrayOutputStream(chunkSize + 256)
                pkgOut.write(bytes, pkgStart, chunkHeaderSize)

                var childPos = pkgStart + chunkHeaderSize
                while (childPos + 8 <= pkgEnd) {
                    val childSize = buf.getInt(childPos + 4)
                    if (childSize < 8 || childPos + childSize > pkgEnd) {
                        pkgOut.write(bytes, childPos, pkgEnd - childPos)
                        break
                    }
                    val dropIndices = sparseDropByChunkStart[childPos]
                    if (dropIndices != null && dropIndices.isNotEmpty()) {
                        pkgOut.write(compactSparseTypeChunk(bytes, childPos, childSize, dropIndices))
                    } else {
                        pkgOut.write(bytes, childPos, childSize)
                    }
                    childPos += childSize
                }

                val nodpiSpecs = newNodpiByPkgStart[pkgStart].orEmpty()
                if (nodpiSpecs.isNotEmpty()) {
                    val grouped = nodpiSpecs.groupBy { it.typeId to it.entryCount }
                    for ((key, specs) in grouped) {
                        val (typeId, entryCount) = key
                        pkgOut.write(buildNodpiTypeChunk(typeId, entryCount, specs))
                    }
                }

                val pkgBytes = pkgOut.toByteArray()
                ByteBuffer.wrap(pkgBytes).order(ByteOrder.LITTLE_ENDIAN).putInt(4, pkgBytes.size)
                out.write(pkgBytes)
            } else {
                out.write(bytes, pos, chunkSize)
            }
            pos += chunkSize
        }

        val finalBytes = out.toByteArray()
        ByteBuffer.wrap(finalBytes).order(ByteOrder.LITTLE_ENDIAN).putInt(4, finalBytes.size)
        return finalBytes
    }

    private fun compactSparseTypeChunk(
        bytes: ByteArray,
        chunkStart: Int,
        chunkSize: Int,
        dropEntryIndices: Set<Int>
    ): ByteArray {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(chunkStart + 2).toInt() and 0xFFFF
        val entryCount = buf.getInt(chunkStart + 12)
        val entriesStart = buf.getInt(chunkStart + 16)
        val offsetsStart = chunkStart + headerSize

        val keptPairs = ByteArrayOutputStream(entryCount * 4)
        var keptCount = 0
        for (slot in 0 until entryCount) {
            val oPos = offsetsStart + slot * 4
            if (oPos + 4 > chunkStart + chunkSize) break
            val entryIdx = buf.getShort(oPos).toInt() and 0xFFFF
            if (entryIdx !in dropEntryIndices) {
                keptPairs.write(bytes, oPos, 4)
                keptCount++
            }
        }
        val droppedCount = entryCount - keptCount
        if (droppedCount <= 0) return bytes.copyOfRange(chunkStart, chunkStart + chunkSize)

        val newEntriesStart = entriesStart - droppedCount * 4
        val dataStart = chunkStart + entriesStart
        val dataLen = (chunkStart + chunkSize) - dataStart
        val newChunkSize = chunkSize - droppedCount * 4

        val out = ByteArrayOutputStream(newChunkSize)
        val headerBytes = bytes.copyOfRange(chunkStart, chunkStart + headerSize)
        ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(4, newChunkSize)
            putInt(12, keptCount)
            putInt(16, newEntriesStart)
        }
        out.write(headerBytes)
        out.write(keptPairs.toByteArray())
        val betweenStart = offsetsStart + entryCount * 4
        if (dataStart > betweenStart) {
            out.write(bytes, betweenStart, dataStart - betweenStart)
        }
        if (dataLen > 0) {
            out.write(bytes, dataStart, dataLen)
        }
        return out.toByteArray()
    }

    private fun buildNodpiTypeChunk(
        typeId: Int,
        entryCount: Int,
        specs: List<NodpiEntrySpec>
    ): ByteArray {
        val configSize = 64
        val headerSize = 20 + configSize
        val safeCount = maxOf(entryCount, (specs.maxOfOrNull { it.entryIndex } ?: -1) + 1)
        val offsets = IntArray(safeCount) { -1 }
        val dataOut = ByteArrayOutputStream(specs.size * 16)

        specs.distinctBy { it.entryIndex }.sortedBy { it.entryIndex }.forEach { spec ->
            offsets[spec.entryIndex] = dataOut.size()
            val entry = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(8.toShort()) // ResTable_entry.size
                putShort(0.toShort()) // ResTable_entry.flags (simple entry)
                putInt(spec.keyIdx)   // key string index
                putShort(8.toShort()) // Res_value.size
                put(0.toByte())       // res0
                put(VALUE_TYPE_STRING.toByte())
                putInt(spec.poolIdx)
            }.array()
            dataOut.write(entry)
        }

        val offsetsBuf = ByteBuffer.allocate(safeCount * 4).order(ByteOrder.LITTLE_ENDIAN)
        offsets.forEach { offsetsBuf.putInt(it) }
        val entriesData = dataOut.toByteArray()
        val entriesStart = headerSize + safeCount * 4
        val chunkSize = entriesStart + entriesData.size

        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_TABLE_TYPE_TYPE.toShort())
            putShort(headerSize.toShort())
            putInt(chunkSize)
            put(typeId.toByte())
            put(0.toByte()) // flags = 0 (universal 32-bit offset table)
            putShort(0.toShort()) // reserved
            putInt(safeCount)
            putInt(entriesStart)
            putInt(configSize)
            // ResTable_config.density sits at byte offset 34 within the chunk (config offset 14)
            putShort(34, DENSITY_NODPI.toShort())
            position(headerSize)
            put(offsetsBuf.array())
            put(entriesData)
        }.array()
    }

    private fun densityToBucket(density: Int): String = when (density) {
        DENSITY_LDPI, DENSITY_MDPI -> "mdpi"
        DENSITY_HDPI -> "hdpi"
        DENSITY_XHDPI -> "xhdpi"
        DENSITY_XXHDPI -> "xxhdpi"
        DENSITY_XXXHDPI -> "xxxhdpi"
        DENSITY_NODPI -> "nodpi"
        else -> "xxxhdpi" // default config (0), etc. — never route raster PNGs to mipmap-anydpi
    }

    private fun densitySortScore(density: Int): Int = when (density) {
        DENSITY_XXXHDPI -> 640
        DENSITY_XXHDPI -> 480
        DENSITY_XHDPI -> 320
        DENSITY_HDPI -> 240
        DENSITY_MDPI -> 160
        DENSITY_LDPI -> 120
        DENSITY_NODPI -> 500 // nodpi
        DENSITY_ANY -> 10 // deprioritize anydpi behind concrete raster densities
        0 -> 300 // default
        else -> density
    }

    private fun writePoolUtf8(out: ByteArrayOutputStream, s: String) {
        val utf8 = s.toByteArray(Charsets.UTF_8)
        writeVarLenUtf8(out, s.length)
        writeVarLenUtf8(out, utf8.size)
        out.write(utf8)
        out.write(0)
    }

    private fun writeVarLenUtf8(out: ByteArrayOutputStream, value: Int) {
        if (value < 0x80) {
            out.write(value)
        } else {
            out.write(((value shr 8) and 0x7F) or 0x80)
            out.write(value and 0xFF)
        }
    }

    private fun writePoolUtf16(out: ByteArrayOutputStream, s: String) {
        val len = s.length
        val lenBuf = ByteBuffer.allocate(if (len < 0x8000) 2 else 4).order(ByteOrder.LITTLE_ENDIAN)
        if (len < 0x8000) {
            lenBuf.putShort(len.toShort())
        } else {
            lenBuf.putShort((((len shr 16) and 0x7FFF) or 0x8000).toShort())
            lenBuf.putShort((len and 0xFFFF).toShort())
        }
        out.write(lenBuf.array())
        out.write(s.toByteArray(Charsets.UTF_16LE))
        out.write(0)
        out.write(0)
    }
}
