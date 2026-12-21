package com.niamo.nmanager.resources

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class XmlValidationResult(
    val isValid: Boolean,
    val message: String,
    val line: Int? = null,
    val column: Int? = null
)

private data class EncodedAttr(
    val nsUri: String,
    val name: String,
    val rawValue: String,
    val resId: Int,
    val typedType: Int,
    val typedData: Int
)

private data class XmlNodeEvent(
    val kind: Int, // 0 = startNs, 1 = endNs, 2 = startTag, 3 = endTag, 4 = text
    val lineNumber: Int,
    val nsUri: String = "",
    val name: String = "",
    val attrs: List<EncodedAttr> = emptyList()
)

object AxmlEncoder {
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_XML = 0x0003
    private const val CHUNK_XML_RESOURCE_MAP = 0x0180
    private const val CHUNK_XML_START_NAMESPACE = 0x0100
    private const val CHUNK_XML_END_NAMESPACE = 0x0101
    private const val CHUNK_XML_START_TAG = 0x0102
    private const val CHUNK_XML_END_TAG = 0x0103
    private const val CHUNK_XML_TEXT = 0x0104

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_ATTRIBUTE = 0x02
    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12
    private const val TYPE_FIRST_COLOR = 0x1C

    private val coreAndroidAttrIds: Map<String, Int> = mapOf(
        "theme" to 0x01010000,
        "label" to 0x01010001,
        "icon" to 0x01010002,
        "name" to 0x01010003,
        "manageSpaceActivity" to 0x01010004,
        "permission" to 0x01010006,
        "readPermission" to 0x01010007,
        "writePermission" to 0x01010008,
        "sharedUserId" to 0x0101000b,
        "enabled" to 0x0101000e,
        "exported" to 0x01010010,
        "process" to 0x01010011,
        "taskAffinity" to 0x01010012,
        "authorities" to 0x01010018,
        "launchMode" to 0x0101001d,
        "screenOrientation" to 0x0101001e,
        "configChanges" to 0x0101001f,
        "targetPackage" to 0x01010021,
        "value" to 0x01010024,
        "targetActivity" to 0x01010202,
        "minSdkVersion" to 0x0101020c,
        "versionCode" to 0x0101021b,
        "versionName" to 0x0101021c,
        "windowSoftInputMode" to 0x0101022b,
        "targetSdkVersion" to 0x01010270,
        "backupAgent" to 0x0101027f,
        "allowBackup" to 0x01010280,
        "contentAuthority" to 0x01010290,
        "logo" to 0x010102be,
        "hardwareAccelerated" to 0x010102d3,
        "supportsRtl" to 0x010103af,
        "banner" to 0x010103f2,
        "usesCleartextTraffic" to 0x010104ec,
        "roundIcon" to 0x0101052c,
        "appComponentFactory" to 0x0101057a,
        "isSplitRequired" to 0x01010591,
        "splitTypes" to 0x0101064f
    )

    private val androidAttrIds: Map<String, Int> by lazy {
        val map = HashMap<String, Int>(512)
        runCatching {
            android.R.attr::class.java.fields.forEach { field ->
                if (field.type == Int::class.javaPrimitiveType) {
                    map[field.name] = field.getInt(null)
                }
            }
        }
        coreAndroidAttrIds.forEach { (k, v) -> map.putIfAbsent(k, v) }
        map
    }

    fun validateXml(xmlText: String): XmlValidationResult {
        if (xmlText.isBlank()) {
            return XmlValidationResult(false, "XML content is empty", 1, 1)
        }
        return try {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xmlText))
            var rootTag: String? = null
            var hasPackage = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && rootTag == null) {
                    rootTag = parser.name
                    val pkg = parser.getAttributeValue(null, "package")
                    hasPackage = !pkg.isNullOrBlank()
                }
                event = parser.next()
            }
            when {
                rootTag == null -> XmlValidationResult(false, "Missing root XML element")
                rootTag == "manifest" && !hasPackage -> XmlValidationResult(
                    false,
                    "Manifest root element should define a non-empty 'package' attribute",
                    1,
                    1
                )
                else -> XmlValidationResult(true, "XML is well-formed (root=<$rootTag>)")
            }
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            XmlValidationResult(
                isValid = false,
                message = e.message ?: "Malformed XML",
                line = e.lineNumber.takeIf { it > 0 },
                column = e.columnNumber.takeIf { it > 0 }
            )
        } catch (t: Throwable) {
            XmlValidationResult(false, t.message ?: "XML validation error")
        }
    }

    fun compileXmlToBinary(
        xmlText: String,
        resourceRefToId: Map<String, Int> = emptyMap()
    ): Result<ByteArray> = runCatching {
        val validation = validateXml(xmlText)
        if (!validation.isValid) {
            throw IllegalArgumentException(
                "Invalid XML${validation.line?.let { " at line $it" } ?: ""}: ${validation.message}"
            )
        }

        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xmlText))

        val events = mutableListOf<XmlNodeEvent>()
        val nsPrefixes = linkedMapOf<String, String>() // uri -> prefix
        val resAttrNames = linkedMapOf<String, Int>() // attrName -> resId
        val otherStrings = linkedSetOf<String>()

        fun registerString(s: String) {
            if (s !in resAttrNames) otherStrings.add(s)
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val depth = parser.depth
                    val nsCountStart = parser.getNamespaceCount(depth - 1)
                    val nsCountEnd = parser.getNamespaceCount(depth)
                    for (i in nsCountStart until nsCountEnd) {
                        val prefix = parser.getNamespacePrefix(i) ?: "android"
                        val uri = parser.getNamespaceUri(i) ?: ""
                        if (uri.isNotEmpty() && uri !in nsPrefixes) {
                            nsPrefixes[uri] = prefix
                            registerString(prefix)
                            registerString(uri)
                            events += XmlNodeEvent(0, parser.lineNumber, uri, prefix)
                        }
                    }

                    val tagNs = parser.namespace ?: ""
                    val tagName = parser.name
                    if (tagNs.isNotEmpty()) registerString(tagNs)
                    registerString(tagName)

                    val attrs = mutableListOf<EncodedAttr>()
                    for (i in 0 until parser.attributeCount) {
                        val aNs = parser.getAttributeNamespace(i) ?: ""
                        val aName = parser.getAttributeName(i)
                        val aVal = parser.getAttributeValue(i) ?: ""
                        val resId = if (aNs == ANDROID_NS) androidAttrIds[aName] ?: 0 else 0
                        if (resId != 0) {
                            resAttrNames.putIfAbsent(aName, resId)
                        } else {
                            registerString(aName)
                        }
                        if (aNs.isNotEmpty()) registerString(aNs)

                        val (vType, vData) = inferTypedValue(aName, aVal, resourceRefToId)
                        if (vType == TYPE_STRING) {
                            registerString(aVal)
                        }
                        attrs += EncodedAttr(aNs, aName, aVal, resId, vType, vData)
                    }
                    // Sort attributes with known resource IDs first, matching Android's AAPT ordering
                    val sortedAttrs = attrs.sortedWith(compareBy({ if (it.resId == 0) Int.MAX_VALUE else it.resId }, { it.name }))
                    events += XmlNodeEvent(2, parser.lineNumber, tagNs, tagName, sortedAttrs)
                }

                XmlPullParser.TEXT -> {
                    val txt = parser.text?.trim()
                    if (!txt.isNullOrEmpty()) {
                        registerString(txt)
                        events += XmlNodeEvent(4, parser.lineNumber, name = txt)
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tagNs = parser.namespace ?: ""
                    val tagName = parser.name
                    events += XmlNodeEvent(3, parser.lineNumber, tagNs, tagName)
                }
            }
            event = parser.next()
        }

        // Close namespaces in reverse order
        nsPrefixes.entries.reversed().forEach { (uri, prefix) ->
            events += XmlNodeEvent(1, 0, uri, prefix)
        }

        // Build final string table: resource-mapped attribute names first, then other strings
        val stringList = mutableListOf<String>()
        val resourceIds = mutableListOf<Int>()
        resAttrNames.forEach { (name, id) ->
            stringList += name
            resourceIds += id
        }
        otherStrings.forEach { s ->
            if (s !in resAttrNames) stringList += s
        }
        val stringIndexMap = HashMap<String, Int>(stringList.size)
        stringList.forEachIndexed { idx, s -> stringIndexMap[s] = idx }

        val bodyOut = ByteArrayOutputStream()
        writeStringPoolChunk(bodyOut, stringList)
        if (resourceIds.isNotEmpty()) {
            writeResourceMapChunk(bodyOut, resourceIds)
        }

        for (ev in events) {
            when (ev.kind) {
                0 -> writeNamespaceChunk(
                    bodyOut,
                    CHUNK_XML_START_NAMESPACE,
                    ev.lineNumber,
                    stringIndexMap[ev.name] ?: -1,
                    stringIndexMap[ev.nsUri] ?: -1
                )
                1 -> writeNamespaceChunk(
                    bodyOut,
                    CHUNK_XML_END_NAMESPACE,
                    ev.lineNumber,
                    stringIndexMap[ev.name] ?: -1,
                    stringIndexMap[ev.nsUri] ?: -1
                )
                2 -> writeStartTagChunk(bodyOut, ev, stringIndexMap)
                3 -> writeEndTagChunk(bodyOut, ev, stringIndexMap)
                4 -> writeTextChunk(bodyOut, ev, stringIndexMap)
            }
        }

        val bodyBytes = bodyOut.toByteArray()
        val totalSize = 8 + bodyBytes.size
        val rootBuf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        rootBuf.putShort(CHUNK_XML.toShort())
        rootBuf.putShort(8)
        rootBuf.putInt(totalSize)
        rootBuf.put(bodyBytes)
        rootBuf.array()
    }

    private fun inferTypedValue(
        attrName: String,
        value: String,
        resourceRefToId: Map<String, Int>
    ): Pair<Int, Int> {
        if (value.startsWith("@0x", ignoreCase = true)) {
            value.substring(3).toLongOrNull(16)?.let { return TYPE_REFERENCE to it.toInt() }
        }
        if (value.startsWith("@")) {
            val cleanRef = value.removePrefix("@")
            resourceRefToId[cleanRef]?.let { return TYPE_REFERENCE to it }
        }
        if (value.startsWith("?0x", ignoreCase = true)) {
            value.substring(3).toLongOrNull(16)?.let { return TYPE_ATTRIBUTE to it.toInt() }
        }
        if (value.startsWith("?")) {
            val cleanRef = value.removePrefix("?")
            resourceRefToId[cleanRef]?.let { return TYPE_ATTRIBUTE to it }
        }
        if (attrName == "label" || attrName == "versionName") {
            return TYPE_STRING to 0
        }
        if (value == "true") return TYPE_INT_BOOLEAN to -1
        if (value == "false") return TYPE_INT_BOOLEAN to 0
        if (value.startsWith("#") && (value.length == 7 || value.length == 9)) {
            val hex = value.substring(1)
            hex.toLongOrNull(16)?.let { raw ->
                val colorInt = if (hex.length == 6) (0xFF000000L or raw).toInt() else raw.toInt()
                return TYPE_FIRST_COLOR to colorInt
            }
        }
        if (value.startsWith("0x", ignoreCase = true)) {
            value.substring(2).toLongOrNull(16)?.let { return TYPE_INT_HEX to it.toInt() }
        }
        val intAttrHints = setOf(
            "versionCode", "minSdkVersion", "targetSdkVersion", "compileSdkVersion",
            "maxSdkVersion", "installLocation", "launchMode", "screenOrientation",
            "configChanges", "windowSoftInputMode"
        )
        if (attrName in intAttrHints) {
            value.toIntOrNull()?.let { return TYPE_INT_DEC to it }
        }
        return TYPE_STRING to 0
    }

    private fun writeStringPoolChunk(out: ByteArrayOutputStream, strings: List<String>) {
        val headerSize = 28
        val offsetsSize = strings.size * 4
        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)

        strings.forEachIndexed { idx, s ->
            offsets[idx] = dataOut.size()
            val utf8 = s.toByteArray(Charsets.UTF_8)
            val charLen = s.length
            writeVarLenUtf8(dataOut, charLen)
            writeVarLenUtf8(dataOut, utf8.size)
            dataOut.write(utf8)
            dataOut.write(0) // null terminator
        }
        while (dataOut.size() % 4 != 0) {
            dataOut.write(0)
        }

        val strData = dataOut.toByteArray()
        val stringsStart = headerSize + offsetsSize
        val chunkSize = stringsStart + strData.size
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_STRING_POOL.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(1 shl 8) // UTF-8 flag
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        offsets.forEach { buf.putInt(it) }
        buf.put(strData)
        out.write(buf.array())
    }

    private fun writeVarLenUtf8(out: ByteArrayOutputStream, value: Int) {
        if (value < 0x80) {
            out.write(value)
        } else {
            out.write(((value shr 8) and 0x7F) or 0x80)
            out.write(value and 0xFF)
        }
    }

    private fun writeResourceMapChunk(out: ByteArrayOutputStream, resIds: List<Int>) {
        val chunkSize = 8 + resIds.size * 4
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_XML_RESOURCE_MAP.toShort())
        buf.putShort(8)
        buf.putInt(chunkSize)
        resIds.forEach { buf.putInt(it) }
        out.write(buf.array())
    }

    private fun writeNamespaceChunk(
        out: ByteArrayOutputStream,
        chunkType: Int,
        lineNumber: Int,
        prefixIdx: Int,
        uriIdx: Int
    ) {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(chunkType.toShort())
        buf.putShort(16)
        buf.putInt(24)
        buf.putInt(lineNumber.coerceAtLeast(1))
        buf.putInt(-1) // comment
        buf.putInt(prefixIdx)
        buf.putInt(uriIdx)
        out.write(buf.array())
    }

    private fun writeStartTagChunk(
        out: ByteArrayOutputStream,
        ev: XmlNodeEvent,
        strMap: Map<String, Int>
    ) {
        val attrCount = ev.attrs.size
        val chunkSize = 36 + attrCount * 20
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_XML_START_TAG.toShort())
        buf.putShort(16)
        buf.putInt(chunkSize)
        buf.putInt(ev.lineNumber.coerceAtLeast(1))
        buf.putInt(-1) // comment
        buf.putInt(if (ev.nsUri.isNotEmpty()) strMap[ev.nsUri] ?: -1 else -1)
        buf.putInt(strMap[ev.name] ?: -1)
        buf.putShort(20) // attributeStart
        buf.putShort(20) // attributeSize
        buf.putShort(attrCount.toShort())
        buf.putShort(0) // idIndex
        buf.putShort(0) // classIndex
        buf.putShort(0) // styleIndex

        for (attr in ev.attrs) {
            buf.putInt(if (attr.nsUri.isNotEmpty()) strMap[attr.nsUri] ?: -1 else -1)
            buf.putInt(strMap[attr.name] ?: -1)
            val strIdx = if (attr.typedType == TYPE_STRING) strMap[attr.rawValue] ?: -1 else -1
            buf.putInt(strIdx)
            buf.putShort(8) // resValue size
            buf.put(0) // res0
            buf.put(attr.typedType.toByte())
            val data = if (attr.typedType == TYPE_STRING) strIdx else attr.typedData
            buf.putInt(data)
        }
        out.write(buf.array())
    }

    private fun writeEndTagChunk(
        out: ByteArrayOutputStream,
        ev: XmlNodeEvent,
        strMap: Map<String, Int>
    ) {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_XML_END_TAG.toShort())
        buf.putShort(16)
        buf.putInt(24)
        buf.putInt(ev.lineNumber.coerceAtLeast(1))
        buf.putInt(-1) // comment
        buf.putInt(if (ev.nsUri.isNotEmpty()) strMap[ev.nsUri] ?: -1 else -1)
        buf.putInt(strMap[ev.name] ?: -1)
        out.write(buf.array())
    }

    private fun writeTextChunk(
        out: ByteArrayOutputStream,
        ev: XmlNodeEvent,
        strMap: Map<String, Int>
    ) {
        val buf = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_XML_TEXT.toShort())
        buf.putShort(16)
        buf.putInt(28)
        buf.putInt(ev.lineNumber.coerceAtLeast(1))
        buf.putInt(-1)
        buf.putInt(strMap[ev.name] ?: -1)
        buf.putInt(0)
        buf.putInt(0)
        out.write(buf.array())
    }
}
