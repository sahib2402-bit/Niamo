package com.niamo.nmanager.resources

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ArscResourceEntry(
    val id: Int,
    val idHex: String,
    val packageName: String,
    val typeName: String,
    val entryName: String,
    val configQualifier: String,
    val valueText: String,
    val colorInt: Int? = null
)

data class ArscTableResult(
    val packageNames: List<String>,
    val entries: List<ArscResourceEntry>,
    val idToRefMap: Map<Int, String>
)

object ArscParser {
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val RES_TABLE_TYPE_TYPE = 0x0201
    private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202

    private const val TYPE_FLAG_SPARSE = 0x01
    private const val TYPE_FLAG_OFFSET16 = 0x02

    private const val ENTRY_FLAG_COMPLEX = 0x0001
    private const val ENTRY_FLAG_COMPACT = 0x0008

    fun parse(bytes: ByteArray, maxEntries: Int = 15_000): Result<ArscTableResult> = runCatching {
        if (bytes.size < 12) throw IllegalArgumentException("Invalid resources.arsc: file too small")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val tableType = buf.short.toInt() and 0xFFFF
        val headerSize = buf.short.toInt() and 0xFFFF
        val totalSize = minOf(buf.int, bytes.size)
        if (tableType != RES_TABLE_TYPE) {
            throw IllegalArgumentException("Invalid resources.arsc magic: 0x${tableType.toString(16)}")
        }

        var globalStrings: List<String> = emptyList()
        val packages = mutableListOf<String>()
        val entries = mutableListOf<ArscResourceEntry>()
        val idToRef = mutableMapOf<Int, String>()

        buf.position(headerSize)
        while (buf.position() + 8 <= totalSize) {
            val chunkStart = buf.position()
            val chunkType = buf.short.toInt() and 0xFFFF
            val chunkHeaderSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int
            if (chunkSize < 8 || chunkStart + chunkSize > totalSize) break

            when (chunkType) {
                RES_STRING_POOL_TYPE -> {
                    globalStrings = AxmlParser.parseStringPool(bytes, chunkStart)
                }

                RES_TABLE_PACKAGE_TYPE -> {
                    parsePackage(
                        bytes = bytes,
                        pkgStart = chunkStart,
                        pkgHeaderSize = chunkHeaderSize,
                        pkgEnd = chunkStart + chunkSize,
                        globalStrings = globalStrings,
                        outPackages = packages,
                        outEntries = entries,
                        outIdMap = idToRef,
                        maxEntries = maxEntries
                    )
                }
            }
            buf.position(chunkStart + chunkSize)
        }

        ArscTableResult(
            packageNames = packages,
            entries = entries,
            idToRefMap = idToRef
        )
    }

    private fun parsePackage(
        bytes: ByteArray,
        pkgStart: Int,
        pkgHeaderSize: Int,
        pkgEnd: Int,
        globalStrings: List<String>,
        outPackages: MutableList<String>,
        outEntries: MutableList<ArscResourceEntry>,
        outIdMap: MutableMap<Int, String>,
        maxEntries: Int
    ) {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(pkgStart + 8)
        val pkgId = buf.int
        val nameBytes = ByteArray(256)
        buf.get(nameBytes)
        val pkgName = String(nameBytes, Charsets.UTF_16LE).trimEnd('\u0000')
        outPackages += pkgName

        val typeStringsRel = buf.int
        buf.int // lastPublicType
        val keyStringsRel = buf.int
        buf.int // lastPublicKey

        val typeStrings = if (typeStringsRel > 0 && pkgStart + typeStringsRel < pkgEnd) {
            AxmlParser.parseStringPool(bytes, pkgStart + typeStringsRel)
        } else emptyList()

        val keyStrings = if (keyStringsRel > 0 && pkgStart + keyStringsRel < pkgEnd) {
            AxmlParser.parseStringPool(bytes, pkgStart + keyStringsRel)
        } else emptyList()

        buf.position(pkgStart + pkgHeaderSize)
        while (buf.position() + 8 <= pkgEnd) {
            val childStart = buf.position()
            val childType = buf.short.toInt() and 0xFFFF
            val childHeaderSize = buf.short.toInt() and 0xFFFF
            val childSize = buf.int
            if (childSize < 8 || childStart + childSize > pkgEnd) break

            if (childType == RES_TABLE_TYPE_TYPE) {
                parseTypeChunk(
                    bytes = bytes,
                    chunkStart = childStart,
                    chunkHeaderSize = childHeaderSize,
                    chunkEnd = childStart + childSize,
                    pkgId = pkgId,
                    pkgName = pkgName,
                    typeStrings = typeStrings,
                    keyStrings = keyStrings,
                    globalStrings = globalStrings,
                    outEntries = outEntries,
                    outIdMap = outIdMap,
                    maxEntries = maxEntries
                )
            }
            buf.position(childStart + childSize)
        }
    }

    private fun parseTypeChunk(
        bytes: ByteArray,
        chunkStart: Int,
        chunkHeaderSize: Int,
        chunkEnd: Int,
        pkgId: Int,
        pkgName: String,
        typeStrings: List<String>,
        keyStrings: List<String>,
        globalStrings: List<String>,
        outEntries: MutableList<ArscResourceEntry>,
        outIdMap: MutableMap<Int, String>,
        maxEntries: Int
    ) {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(chunkStart + 8)
        val typeId = buf.get().toInt() and 0xFF
        val typeFlags = buf.get().toInt() and 0xFF
        buf.short // reserved
        val entryCount = buf.int
        val entriesStart = buf.int

        // Config
        val configSize = if (buf.position() + 4 <= chunkEnd) buf.int else 0
        val configQualifier = readConfigQualifier(bytes, buf.position(), configSize)

        val typeName = typeStrings.getOrNull(typeId - 1) ?: "type_$typeId"
        val offsetsStart = chunkStart + chunkHeaderSize
        val dataStart = chunkStart + entriesStart
        val isSparse = (typeFlags and TYPE_FLAG_SPARSE) != 0
        val isOffset16 = (typeFlags and TYPE_FLAG_OFFSET16) != 0

        for (slot in 0 until entryCount) {
            if (outEntries.size >= maxEntries) break
            val entryIndex: Int
            val entryOffset: Int
            when {
                isSparse -> {
                    val pos = offsetsStart + slot * 4
                    if (pos + 4 > chunkEnd) break
                    buf.position(pos)
                    entryIndex = buf.short.toInt() and 0xFFFF
                    val off16 = buf.short.toInt() and 0xFFFF
                    if (off16 == 0xFFFF) continue
                    entryOffset = off16 * 4
                }
                isOffset16 -> {
                    val pos = offsetsStart + slot * 2
                    if (pos + 2 > chunkEnd) break
                    buf.position(pos)
                    entryIndex = slot
                    val off16 = buf.short.toInt() and 0xFFFF
                    if (off16 == 0xFFFF) continue
                    entryOffset = off16 * 4
                }
                else -> {
                    val pos = offsetsStart + slot * 4
                    if (pos + 4 > chunkEnd) break
                    buf.position(pos)
                    entryIndex = slot
                    entryOffset = buf.int
                    if (entryOffset == -1) continue
                }
            }

            val entryPos = dataStart + entryOffset
            if (entryPos < dataStart || entryPos + 8 > chunkEnd) continue
            buf.position(entryPos)

            val resId = (pkgId shl 24) or (typeId shl 16) or entryIndex
            val idHex = "0x${Integer.toHexString(resId)}"

            val field0 = buf.short.toInt() and 0xFFFF
            val entryFlags = buf.short.toInt() and 0xFFFF
            val isCompactEntry = (entryFlags and ENTRY_FLAG_COMPACT) != 0 || (typeFlags and ENTRY_FLAG_COMPACT) != 0

            if (isCompactEntry) {
                // Compact entry: uint16 key, uint16 flags (dataType in high byte), uint32 data
                val keyIdx = field0
                val valueType = (entryFlags shr 8) and 0xFF
                val data = buf.int
                val entryName = keyStrings.getOrNull(keyIdx) ?: "res_$entryIndex"
                outIdMap[resId] = "$typeName/$entryName"
                val valStr = AxmlParser.formatTypedValue(valueType, data, null, globalStrings, outIdMap)
                val color = if (valueType in 0x1C..0x1F) data else null
                outEntries += ArscResourceEntry(
                    id = resId,
                    idHex = idHex,
                    packageName = pkgName,
                    typeName = typeName,
                    entryName = entryName,
                    configQualifier = configQualifier,
                    valueText = valStr,
                    colorInt = color
                )
            } else {
                val entrySize = field0
                val keyIdx = buf.int
                val entryName = keyStrings.getOrNull(keyIdx) ?: "res_$entryIndex"
                outIdMap[resId] = "$typeName/$entryName"

                if ((entryFlags and ENTRY_FLAG_COMPLEX) != 0) {
                    if (entryPos + entrySize + 8 <= chunkEnd) {
                        buf.position(entryPos + entrySize)
                        buf.int // parent
                        val count = buf.int
                        outEntries += ArscResourceEntry(
                            id = resId,
                            idHex = idHex,
                            packageName = pkgName,
                            typeName = typeName,
                            entryName = entryName,
                            configQualifier = configQualifier,
                            valueText = "Complex Bag ($count items)"
                        )
                    }
                } else if (entryPos + entrySize + 8 <= chunkEnd) {
                    buf.position(entryPos + entrySize)
                    buf.short // valSize
                    buf.get() // res0
                    val valueType = buf.get().toInt() and 0xFF
                    val data = buf.int
                    val valStr = AxmlParser.formatTypedValue(valueType, data, null, globalStrings, outIdMap)
                    val color = if (valueType in 0x1C..0x1F) data else null
                    outEntries += ArscResourceEntry(
                        id = resId,
                        idHex = idHex,
                        packageName = pkgName,
                        typeName = typeName,
                        entryName = entryName,
                        configQualifier = configQualifier,
                        valueText = valStr,
                        colorInt = color
                    )
                }
            }
        }
    }

    private fun readConfigQualifier(bytes: ByteArray, posAfterSize: Int, configSize: Int): String {
        if (configSize < 16 || posAfterSize + 12 > bytes.size) return "default"
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(posAfterSize + 4) // skip mcc/mnc
        val lang = byteArrayOf(buf.get(), buf.get())
        val country = byteArrayOf(buf.get(), buf.get())
        val langStr = lang.filter { it in 0x61..0x7A }.toByteArray().decodeToString()
        val countryStr = country.filter { it in 0x41..0x5A }.toByteArray().decodeToString()
        val parts = mutableListOf<String>()
        if (langStr.isNotEmpty()) {
            parts += if (countryStr.isNotEmpty()) "$langStr-r$countryStr" else langStr
        }
        return if (parts.isEmpty()) "default" else parts.joinToString("-")
    }
}
