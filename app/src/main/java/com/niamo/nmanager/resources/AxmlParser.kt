package com.niamo.nmanager.resources

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ManifestApplicationInfo(
    val name: String? = null,
    val label: String? = null,
    val icon: String? = null,
    val roundIcon: String? = null,
    val theme: String? = null,
    val allowBackup: String? = null,
    val debuggable: String? = null
)

data class ManifestIntentFilter(
    val componentName: String,
    val actions: List<String>,
    val categories: List<String>,
    val schemes: List<String>
)

data class ManifestParsedInfo(
    val packageName: String,
    val versionCode: Long?,
    val versionName: String,
    val minSdk: Int?,
    val targetSdk: Int?,
    val permissions: List<String>,
    val activities: List<String>,
    val services: List<String>,
    val receivers: List<String>,
    val providers: List<String>,
    val xmlText: String,
    val applicationInfo: ManifestApplicationInfo = ManifestApplicationInfo(),
    val intentFilters: List<ManifestIntentFilter> = emptyList()
)

object AxmlParser {
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_XML = 0x0003
    private const val CHUNK_XML_RESOURCE_MAP = 0x0180
    private const val CHUNK_XML_START_NAMESPACE = 0x0100
    private const val CHUNK_XML_END_NAMESPACE = 0x0101
    private const val CHUNK_XML_START_TAG = 0x0102
    private const val CHUNK_XML_END_TAG = 0x0103
    private const val CHUNK_XML_TEXT = 0x0104

    private const val TYPE_NULL = 0x00
    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_ATTRIBUTE = 0x02
    private const val TYPE_STRING = 0x03
    private const val TYPE_FLOAT = 0x04
    private const val TYPE_DIMENSION = 0x05
    private const val TYPE_FRACTION = 0x06
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12
    private const val TYPE_FIRST_COLOR = 0x1C
    private const val TYPE_LAST_COLOR = 0x1F

    private val coreAttrIdToName: Map<Int, String> = mapOf(
        0x01010000 to "theme",
        0x01010001 to "label",
        0x01010002 to "icon",
        0x01010003 to "name",
        0x01010004 to "manageSpaceActivity",
        0x01010006 to "permission",
        0x01010007 to "readPermission",
        0x01010008 to "writePermission",
        0x0101000b to "sharedUserId",
        0x0101000e to "enabled",
        0x01010010 to "exported",
        0x01010011 to "process",
        0x01010012 to "taskAffinity",
        0x01010018 to "authorities",
        0x0101001d to "launchMode",
        0x0101001e to "screenOrientation",
        0x0101001f to "configChanges",
        0x01010021 to "targetPackage",
        0x01010024 to "value",
        0x01010202 to "targetActivity",
        0x0101020c to "minSdkVersion",
        0x0101021b to "versionCode",
        0x0101021c to "versionName",
        0x0101022b to "windowSoftInputMode",
        0x01010270 to "targetSdkVersion",
        0x0101027f to "backupAgent",
        0x01010280 to "allowBackup",
        0x01010290 to "contentAuthority",
        0x010102be to "logo",
        0x010102d3 to "hardwareAccelerated",
        0x010103af to "supportsRtl",
        0x010103f2 to "banner",
        0x010104ec to "usesCleartextTraffic",
        0x0101052c to "roundIcon",
        0x0101057a to "appComponentFactory",
        0x01010591 to "isSplitRequired",
        0x0101064f to "splitTypes"
    )

    fun decodeXml(bytes: ByteArray, resourceIdMap: Map<Int, String> = emptyMap()): Result<String> = runCatching {
        if (bytes.isEmpty()) throw IllegalArgumentException("Empty binary XML buffer")
        val trimmed = bytes.decodeToString().trimStart()
        if (trimmed.startsWith("<")) {
            return@runCatching bytes.decodeToString()
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val rootType = buf.short.toInt() and 0xFFFF
        val rootHeaderSize = buf.short.toInt() and 0xFFFF
        val rootSize = buf.int
        if (rootType != CHUNK_XML) {
            throw IllegalArgumentException("Not an Android binary XML file (magic=0x${rootType.toString(16)})")
        }

        var strings: List<String> = emptyList()
        var resourceMap: IntArray = IntArray(0)
        val namespaces = mutableMapOf<String, String>() // uri -> prefix
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        var indent = 0
        var openTagHasChildren = false
        val tagStack = ArrayDeque<String>()

        buf.position(rootHeaderSize)
        val endLimit = minOf(rootSize, bytes.size)

        while (buf.position() + 8 <= endLimit) {
            val chunkStart = buf.position()
            val chunkType = buf.short.toInt() and 0xFFFF
            val headerSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int
            if (chunkSize < 8 || chunkStart + chunkSize > endLimit) break

            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    strings = parseStringPool(bytes, chunkStart)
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

                CHUNK_XML_START_NAMESPACE -> {
                    buf.position(chunkStart + headerSize)
                    if (buf.remaining() >= 8) {
                        val prefixIdx = buf.int
                        val uriIdx = buf.int
                        val prefix = strings.getOrNull(prefixIdx) ?: "ns"
                        val uri = strings.getOrNull(uriIdx) ?: ""
                        if (uri.isNotEmpty()) namespaces[uri] = prefix
                    }
                }

                CHUNK_XML_START_TAG -> {
                    if (tagStack.isNotEmpty() && !openTagHasChildren) {
                        sb.append(">\n")
                    }
                    openTagHasChildren = false
                    buf.position(chunkStart + headerSize)
                    val nsIdx = buf.int
                    val nameIdx = buf.int
                    buf.short // attributeStart
                    val attrSize = (buf.short.toInt() and 0xFFFF).coerceAtLeast(20)
                    val attrCount = buf.short.toInt() and 0xFFFF
                    buf.short // idIndex
                    buf.short // classIndex
                    buf.short // styleIndex

                    val tagName = strings.getOrNull(nameIdx) ?: "node"
                    val tagNs = if (nsIdx >= 0) strings.getOrNull(nsIdx) else null
                    val qualifiedTag = if (!tagNs.isNullOrEmpty() && namespaces[tagNs] != null) {
                        "${namespaces[tagNs]}:$tagName"
                    } else tagName

                    sb.append("  ".repeat(indent)).append("<").append(qualifiedTag)
                    if (indent == 0) {
                        namespaces.forEach { (uri, prefix) ->
                            sb.append(" xmlns:").append(prefix).append("=\"").append(escapeXml(uri)).append("\"")
                        }
                    }

                    val attrsStart = buf.position()
                    for (i in 0 until attrCount) {
                        val attrPos = attrsStart + i * attrSize
                        if (attrPos + 20 > chunkStart + chunkSize) break
                        buf.position(attrPos)
                        val aNsIdx = buf.int
                        val aNameIdx = buf.int
                        val aRawStrIdx = buf.int
                        buf.short // resValue size
                        buf.get() // res0
                        val aValueType = buf.get().toInt() and 0xFF
                        val aValueData = buf.int

                        val rawAttrName = strings.getOrNull(aNameIdx).orEmpty()
                        val aName = if (rawAttrName.isNotBlank()) {
                            rawAttrName
                        } else {
                            val attrResId = if (aNameIdx in resourceMap.indices) resourceMap[aNameIdx] else 0
                            coreAttrIdToName[attrResId] ?: "attr"
                        }
                        val aNs = if (aNsIdx >= 0) strings.getOrNull(aNsIdx) else null
                        val prefix = if (!aNs.isNullOrEmpty()) namespaces[aNs] ?: "android" else null
                        val attrQName = if (prefix != null) "$prefix:$aName" else aName

                        val valueStr = formatTypedValue(
                            type = aValueType,
                            data = aValueData,
                            rawString = if (aRawStrIdx >= 0) strings.getOrNull(aRawStrIdx) else null,
                            strings = strings,
                            resourceIdMap = resourceIdMap
                        )
                        sb.append("\n").append("  ".repeat(indent + 1))
                            .append(attrQName).append("=\"").append(escapeXml(valueStr)).append("\"")
                    }

                    tagStack.addLast(qualifiedTag)
                    indent++
                }

                CHUNK_XML_END_TAG -> {
                    indent = (indent - 1).coerceAtLeast(0)
                    val closedTag = if (tagStack.isNotEmpty()) tagStack.removeLast() else "node"
                    if (!openTagHasChildren) {
                        sb.append(" />\n")
                    } else {
                        sb.append("  ".repeat(indent)).append("</").append(closedTag).append(">\n")
                    }
                    openTagHasChildren = true
                }

                CHUNK_XML_TEXT -> {
                    buf.position(chunkStart + headerSize)
                    val dataIdx = buf.int
                    val text = strings.getOrNull(dataIdx)?.trim()
                    if (!text.isNullOrEmpty()) {
                        if (!openTagHasChildren) {
                            sb.append(">\n")
                            openTagHasChildren = true
                        }
                        sb.append("  ".repeat(indent)).append(escapeXml(text)).append("\n")
                    }
                }
            }
            buf.position(chunkStart + chunkSize)
        }
        sb.toString()
    }

    fun parseManifest(bytes: ByteArray, resourceIdMap: Map<Int, String> = emptyMap()): Result<ManifestParsedInfo> =
        runCatching {
            val xml = decodeXml(bytes, resourceIdMap).getOrThrow()
            parseManifestFromXml(xml)
        }

    fun parseManifestFromXml(xml: String): ManifestParsedInfo {
        val pkg = Regex("""package="([^"]+)"""").find(xml)?.groupValues?.get(1) ?: "unknown.package"
        val vName = Regex("""android:versionName="([^"]+)"""").find(xml)?.groupValues?.get(1) ?: "—"
        val vCode = Regex("""android:versionCode="(\d+)"""").find(xml)?.groupValues?.get(1)?.toLongOrNull()
        val minSdk = Regex("""android:minSdkVersion="(\d+)"""").find(xml)?.groupValues?.get(1)?.toIntOrNull()
        val targetSdk = Regex("""android:targetSdkVersion="(\d+)"""").find(xml)?.groupValues?.get(1)?.toIntOrNull()

        val perms = Regex("""<uses-permission[^>]*android:name="([^"]+)"""")
            .findAll(xml).map { it.groupValues[1] }.distinct().toList()
        val activities = Regex("""<activity[^>]*android:name="([^"]+)"""")
            .findAll(xml).map { it.groupValues[1] }.distinct().toList()
        val services = Regex("""<service[^>]*android:name="([^"]+)"""")
            .findAll(xml).map { it.groupValues[1] }.distinct().toList()
        val receivers = Regex("""<receiver[^>]*android:name="([^"]+)"""")
            .findAll(xml).map { it.groupValues[1] }.distinct().toList()
        val providers = Regex("""<provider[^>]*android:name="([^"]+)"""")
            .findAll(xml).map { it.groupValues[1] }.distinct().toList()

        var appInfo = ManifestApplicationInfo()
        val intentFilters = mutableListOf<ManifestIntentFilter>()

        runCatching {
            val factory = org.xmlpull.v1.XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
            val parser = factory.newPullParser()
            parser.setInput(java.io.StringReader(xml))
            var currentComponent: String? = null
            var inIntentFilter = false
            val curActions = mutableListOf<String>()
            val curCats = mutableListOf<String>()
            val curSchemes = mutableListOf<String>()
            var ev = parser.eventType
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    org.xmlpull.v1.XmlPullParser.START_TAG -> {
                        val nameAttr = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                            ?: parser.getAttributeValue(null, "android:name")
                        when (parser.name) {
                            "application" -> {
                                fun a(attr: String): String? =
                                    parser.getAttributeValue("http://schemas.android.com/apk/res/android", attr)
                                        ?: parser.getAttributeValue(null, "android:$attr")
                                appInfo = ManifestApplicationInfo(
                                    name = a("name"),
                                    label = a("label"),
                                    icon = a("icon"),
                                    roundIcon = a("roundIcon"),
                                    theme = a("theme"),
                                    allowBackup = a("allowBackup"),
                                    debuggable = a("debuggable")
                                )
                            }
                            "activity", "activity-alias", "service", "receiver" -> {
                                currentComponent = nameAttr ?: parser.name
                            }
                            "intent-filter" -> {
                                inIntentFilter = true
                                curActions.clear()
                                curCats.clear()
                                curSchemes.clear()
                            }
                            "action" -> if (inIntentFilter && !nameAttr.isNullOrBlank()) curActions += nameAttr
                            "category" -> if (inIntentFilter && !nameAttr.isNullOrBlank()) curCats += nameAttr
                            "data" -> if (inIntentFilter) {
                                val sch = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "scheme")
                                    ?: parser.getAttributeValue(null, "android:scheme")
                                val host = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "host")
                                    ?: parser.getAttributeValue(null, "android:host")
                                val desc = listOfNotNull(sch, host).joinToString("://")
                                if (desc.isNotBlank()) curSchemes += desc
                            }
                        }
                    }
                    org.xmlpull.v1.XmlPullParser.END_TAG -> {
                        when (parser.name) {
                            "intent-filter" -> {
                                if (inIntentFilter) {
                                    intentFilters += ManifestIntentFilter(
                                        componentName = currentComponent ?: "Component",
                                        actions = curActions.toList(),
                                        categories = curCats.toList(),
                                        schemes = curSchemes.toList()
                                    )
                                }
                                inIntentFilter = false
                            }
                            "activity", "activity-alias", "service", "receiver" -> {
                                currentComponent = null
                            }
                        }
                    }
                }
                ev = parser.next()
            }
        }

        return ManifestParsedInfo(
            packageName = pkg,
            versionCode = vCode,
            versionName = vName,
            minSdk = minSdk,
            targetSdk = targetSdk,
            permissions = perms,
            activities = activities,
            services = services,
            receivers = receivers,
            providers = providers,
            xmlText = xml,
            applicationInfo = appInfo,
            intentFilters = intentFilters
        )
    }

    internal fun parseStringPool(bytes: ByteArray, chunkStart: Int): List<String> {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(chunkStart + 2)
        val headerSize = buf.short.toInt() and 0xFFFF
        val chunkSize = buf.int
        val stringCount = buf.int
        buf.int // styleCount
        val flags = buf.int
        val stringsStart = buf.int
        buf.int // stylesStart

        val isUtf8 = (flags and (1 shl 8)) != 0
        val offsetsStart = chunkStart + headerSize
        val poolDataStart = chunkStart + stringsStart
        val chunkEnd = minOf(chunkStart + chunkSize, bytes.size)
        val result = ArrayList<String>(stringCount.coerceAtLeast(0))

        for (i in 0 until stringCount) {
            val offsetPos = offsetsStart + i * 4
            if (offsetPos + 4 > chunkEnd) break
            buf.position(offsetPos)
            val strOffset = buf.int
            val pos = poolDataStart + strOffset
            if (pos < 0 || pos >= chunkEnd) {
                result.add("")
                continue
            }
            result.add(if (isUtf8) readUtf8String(bytes, pos, chunkEnd) else readUtf16String(bytes, pos, chunkEnd))
        }
        return result
    }

    private fun readUtf8String(bytes: ByteArray, start: Int, limit: Int): String {
        var p = start
        if (p >= limit) return ""
        // Skip char count (1 or 2 bytes)
        val c1 = bytes[p++].toInt() and 0xFF
        if ((c1 and 0x80) != 0 && p < limit) p++
        if (p >= limit) return ""
        var byteLen = bytes[p++].toInt() and 0xFF
        if ((byteLen and 0x80) != 0 && p < limit) {
            val low = bytes[p++].toInt() and 0xFF
            byteLen = ((byteLen and 0x7F) shl 8) or low
        }
        val safeLen = byteLen.coerceIn(0, (limit - p).coerceAtLeast(0))
        return String(bytes, p, safeLen, Charsets.UTF_8)
    }

    private fun readUtf16String(bytes: ByteArray, start: Int, limit: Int): String {
        if (start + 2 > limit) return ""
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(start)
        var charLen = buf.short.toInt() and 0xFFFF
        if ((charLen and 0x8000) != 0 && buf.position() + 2 <= limit) {
            val low = buf.short.toInt() and 0xFFFF
            charLen = ((charLen and 0x7FFF) shl 16) or low
        }
        val byteLen = (charLen * 2).coerceIn(0, (limit - buf.position()).coerceAtLeast(0))
        return String(bytes, buf.position(), byteLen, Charsets.UTF_16LE)
    }

    internal fun formatTypedValue(
        type: Int,
        data: Int,
        rawString: String?,
        strings: List<String>,
        resourceIdMap: Map<Int, String>
    ): String {
        if (!rawString.isNullOrEmpty() && type == TYPE_STRING) return rawString
        return when (type) {
            TYPE_NULL -> ""
            TYPE_STRING -> strings.getOrNull(data) ?: rawString ?: ""
            TYPE_REFERENCE -> resourceIdMap[data]?.let { "@$it" } ?: "@0x${Integer.toHexString(data)}"
            TYPE_ATTRIBUTE -> resourceIdMap[data]?.let { "?$it" } ?: "?0x${Integer.toHexString(data)}"
            TYPE_FLOAT -> java.lang.Float.intBitsToFloat(data).toString()
            TYPE_DIMENSION -> decodeComplex(data, isFraction = false)
            TYPE_FRACTION -> decodeComplex(data, isFraction = true)
            TYPE_INT_DEC -> data.toString()
            TYPE_INT_HEX -> "0x${Integer.toHexString(data)}"
            TYPE_INT_BOOLEAN -> if (data != 0) "true" else "false"
            in TYPE_FIRST_COLOR..TYPE_LAST_COLOR -> "#${String.format("%08X", data)}"
            else -> rawString ?: "0x${Integer.toHexString(data)}"
        }
    }

    private fun decodeComplex(data: Int, isFraction: Boolean): String {
        val mantissaShift = 8
        val radixShift = 4
        val radixMuls = floatArrayOf(1.0f, 1.0f / (1 shl 7), 1.0f / (1 shl 15), 1.0f / (1 shl 23))
        val mantissa = (data shr mantissaShift).toFloat()
        val radix = (data shr radixShift) and 0x3
        val value = mantissa * radixMuls[radix]
        val unit = data and 0xF
        val suffix = if (isFraction) {
            when (unit) {
                0 -> "%"
                1 -> "%p"
                else -> "%"
            }
        } else {
            when (unit) {
                0 -> "px"
                1 -> "dp"
                2 -> "sp"
                3 -> "pt"
                4 -> "in"
                5 -> "mm"
                else -> "dp"
            }
        }
        return if (value == value.toInt().toFloat()) "${value.toInt()}$suffix" else "$value$suffix"
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
