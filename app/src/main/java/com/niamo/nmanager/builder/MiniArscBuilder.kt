package com.niamo.nmanager.builder

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class MiniArscResult(
    val bytes: ByteArray,
    val refToId: Map<String, Int>,
    val idToRef: Map<Int, String>,
    val appNameResId: Int,
    val iconResId: Int,
    val splashResId: Int?
)

/**
 * Generates a compact, spec-compliant UTF-8 Android `resources.arsc` table for
 * standalone HTML-to-APK WebView builds without needing external `aapt2`.
 *
 * Includes:
 * - `string/app_name` (`0x7f010000`)
 * - `mipmap/ic_launcher` (`0x7f020000`) with default + mdpi..xxxhdpi PNG configs
 * - Optional `drawable/nbuilder_splash` (`0x7f030000`) when a custom splash image is selected
 */
object MiniArscBuilder {

    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val RES_TABLE_TYPE_TYPE = 0x0201
    private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202

    private const val TYPE_STRING = 0x03
    private const val FLAG_UTF8 = 1 shl 8
    private const val PACKAGE_ID = 0x7f
    private const val CONFIG_DENSITY = 0x00000100
    private const val SPEC_PUBLIC = 0x40000000

    const val APP_NAME_RES_ID = 0x7f010000
    const val ICON_RES_ID = 0x7f020000
    const val SPLASH_RES_ID = 0x7f030000

    private const val CONFIG_SIZE = 64

    fun build(
        packageName: String,
        appName: String,
        iconPathsByDensity: Map<String, String>,
        splashDrawablePath: String?
    ): MiniArscResult {
        val densitySpecs = listOf(
            "mdpi" to 160,
            "hdpi" to 240,
            "xhdpi" to 320,
            "xxhdpi" to 480,
            "xxxhdpi" to 640
        )

        val fallbackIconPath = iconPathsByDensity["xxxhdpi"]
            ?: iconPathsByDensity["xxhdpi"]
            ?: iconPathsByDensity["xhdpi"]
            ?: iconPathsByDensity.values.firstOrNull()
            ?: "res/mipmap-xxxhdpi/ic_launcher.png"

        val globalStrings = ArrayList<String>()
        fun internGlobal(value: String): Int {
            val existing = globalStrings.indexOf(value)
            if (existing >= 0) return existing
            globalStrings.add(value)
            return globalStrings.lastIndex
        }

        val appNameStrIdx = internGlobal(appName)
        val fallbackIconStrIdx = internGlobal(fallbackIconPath)
        val densityIconStrIndices = densitySpecs.mapNotNull { (bucket, dpi) ->
            iconPathsByDensity[bucket]?.let { path -> dpi to internGlobal(path) }
        }
        val splashStrIdx = splashDrawablePath?.let { internGlobal(it) }

        val typeNames = mutableListOf("string", "mipmap")
        val keyNames = mutableListOf("app_name", "ic_launcher")
        if (splashStrIdx != null) {
            typeNames += "drawable"
            keyNames += "nbuilder_splash"
        }

        val typeStringsChunk = buildStringPoolChunk(typeNames)
        val keyStringsChunk = buildStringPoolChunk(keyNames)

        val pkgChildren = ByteArrayOutputStream()

        // Type 1: string/app_name
        pkgChildren.write(buildTypeSpecChunk(typeId = 1, flags = intArrayOf(SPEC_PUBLIC)))
        pkgChildren.write(
            buildSingleEntryTypeChunk(
                typeId = 1,
                densityDpi = 0,
                keyIdx = 0,
                valueType = TYPE_STRING,
                valueData = appNameStrIdx
            )
        )

        // Type 2: mipmap/ic_launcher (default fallback + every available density bucket)
        pkgChildren.write(
            buildTypeSpecChunk(
                typeId = 2,
                flags = intArrayOf(SPEC_PUBLIC or CONFIG_DENSITY)
            )
        )
        pkgChildren.write(
            buildSingleEntryTypeChunk(
                typeId = 2,
                densityDpi = 0,
                keyIdx = 1,
                valueType = TYPE_STRING,
                valueData = fallbackIconStrIdx
            )
        )
        for ((dpi, strIdx) in densityIconStrIndices) {
            pkgChildren.write(
                buildSingleEntryTypeChunk(
                    typeId = 2,
                    densityDpi = dpi,
                    keyIdx = 1,
                    valueType = TYPE_STRING,
                    valueData = strIdx
                )
            )
        }

        // Type 3 (optional): drawable/nbuilder_splash
        val splashResIdOut = if (splashStrIdx != null) {
            pkgChildren.write(buildTypeSpecChunk(typeId = 3, flags = intArrayOf(SPEC_PUBLIC)))
            pkgChildren.write(
                buildSingleEntryTypeChunk(
                    typeId = 3,
                    densityDpi = 0,
                    keyIdx = 2,
                    valueType = TYPE_STRING,
                    valueData = splashStrIdx
                )
            )
            SPLASH_RES_ID
        } else {
            null
        }

        val pkgHeaderSize = 288 // 0x0120 standard ResTable_package header
        val typeStringsOffset = pkgHeaderSize
        val keyStringsOffset = typeStringsOffset + typeStringsChunk.size
        val pkgChildrenBytes = pkgChildren.toByteArray()
        val pkgTotalSize = keyStringsOffset + keyStringsChunk.size + pkgChildrenBytes.size

        val pkgBuf = ByteBuffer.allocate(pkgTotalSize).order(ByteOrder.LITTLE_ENDIAN)
        pkgBuf.putShort(RES_TABLE_PACKAGE_TYPE.toShort())
        pkgBuf.putShort(pkgHeaderSize.toShort())
        pkgBuf.putInt(pkgTotalSize)
        pkgBuf.putInt(PACKAGE_ID)

        // Package name: char16_t name[128] = 256 bytes UTF-16LE null-padded
        val nameUtf16 = packageName.toByteArray(Charsets.UTF_16LE)
        val paddedName = ByteArray(256)
        System.arraycopy(nameUtf16, 0, paddedName, 0, minOf(nameUtf16.size, 254))
        pkgBuf.put(paddedName)

        pkgBuf.putInt(typeStringsOffset) // typeStrings
        pkgBuf.putInt(typeNames.size) // lastPublicType
        pkgBuf.putInt(keyStringsOffset) // keyStrings
        pkgBuf.putInt(keyNames.size) // lastPublicKey
        pkgBuf.putInt(0) // typeIdOffset

        pkgBuf.put(typeStringsChunk)
        pkgBuf.put(keyStringsChunk)
        pkgBuf.put(pkgChildrenBytes)
        val pkgChunk = pkgBuf.array()

        val globalPoolChunk = buildStringPoolChunk(globalStrings)
        val tableHeaderSize = 12
        val totalSize = tableHeaderSize + globalPoolChunk.size + pkgChunk.size

        val tableBuf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        tableBuf.putShort(RES_TABLE_TYPE.toShort())
        tableBuf.putShort(tableHeaderSize.toShort())
        tableBuf.putInt(totalSize)
        tableBuf.putInt(1) // packageCount
        tableBuf.put(globalPoolChunk)
        tableBuf.put(pkgChunk)

        val refToId = linkedMapOf(
            "string/app_name" to APP_NAME_RES_ID,
            "mipmap/ic_launcher" to ICON_RES_ID
        )
        val idToRef = linkedMapOf(
            APP_NAME_RES_ID to "string/app_name",
            ICON_RES_ID to "mipmap/ic_launcher"
        )
        if (splashResIdOut != null) {
            refToId["drawable/nbuilder_splash"] = splashResIdOut
            idToRef[splashResIdOut] = "drawable/nbuilder_splash"
        }

        return MiniArscResult(
            bytes = tableBuf.array(),
            refToId = refToId,
            idToRef = idToRef,
            appNameResId = APP_NAME_RES_ID,
            iconResId = ICON_RES_ID,
            splashResId = splashResIdOut
        )
    }

    private fun buildTypeSpecChunk(typeId: Int, flags: IntArray): ByteArray {
        val headerSize = 16
        val totalSize = headerSize + flags.size * 4
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(RES_TABLE_TYPE_SPEC_TYPE.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(totalSize)
        buf.put(typeId.toByte())
        buf.put(0) // res0
        buf.putShort(0) // res1
        buf.putInt(flags.size)
        for (f in flags) buf.putInt(f)
        return buf.array()
    }

    private fun buildSingleEntryTypeChunk(
        typeId: Int,
        densityDpi: Int,
        keyIdx: Int,
        valueType: Int,
        valueData: Int
    ): ByteArray {
        val headerSize = 20 + CONFIG_SIZE // 84 bytes
        val offsetsSize = 4 // 1 entry
        val entriesStart = headerSize + offsetsSize // 88 bytes
        val entryPayloadSize = 16 // ResTable_entry (8) + Res_value (8)
        val totalSize = entriesStart + entryPayloadSize

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(RES_TABLE_TYPE_TYPE.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(totalSize)
        buf.put(typeId.toByte())
        buf.put(0) // flags (non-sparse, uint32 offsets)
        buf.putShort(0) // reserved
        buf.putInt(1) // entryCount
        buf.putInt(entriesStart)

        // ResTable_config (64 bytes, little-endian)
        val configStart = buf.position()
        buf.putInt(CONFIG_SIZE) // size
        buf.position(configStart + 14) // offset 14 = uint16 density
        buf.putShort(densityDpi.toShort())
        buf.position(configStart + CONFIG_SIZE)

        // Entry offset array
        buf.putInt(0)

        // ResTable_entry (8 bytes)
        buf.putShort(8) // size
        buf.putShort(0) // flags (non-complex, non-compact)
        buf.putInt(keyIdx)

        // Res_value (8 bytes)
        buf.putShort(8) // size
        buf.put(0) // res0
        buf.put(valueType.toByte())
        buf.putInt(valueData)

        return buf.array()
    }

    private fun buildStringPoolChunk(strings: List<String>): ByteArray {
        val headerSize = 28
        val offsetsSize = strings.size * 4
        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)

        strings.forEachIndexed { idx, s ->
            offsets[idx] = dataOut.size()
            val utf8 = s.toByteArray(Charsets.UTF_8)
            writeVarLenUtf8(dataOut, s.length)
            writeVarLenUtf8(dataOut, utf8.size)
            dataOut.write(utf8)
            dataOut.write(0)
        }
        while (dataOut.size() % 4 != 0) dataOut.write(0)

        val strData = dataOut.toByteArray()
        val stringsStart = headerSize + offsetsSize
        val totalSize = stringsStart + strData.size

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(RES_STRING_POOL_TYPE.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(totalSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(FLAG_UTF8)
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        offsets.forEach { buf.putInt(it) }
        buf.put(strData)
        return buf.array()
    }

    private fun writeVarLenUtf8(out: ByteArrayOutputStream, value: Int) {
        if (value < 0x80) {
            out.write(value)
        } else {
            out.write(((value shr 8) and 0x7F) or 0x80)
            out.write(value and 0xFF)
        }
    }
}
