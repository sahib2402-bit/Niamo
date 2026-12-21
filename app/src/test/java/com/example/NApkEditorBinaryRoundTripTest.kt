package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.apk.NApkEditOptions
import com.niamo.nmanager.apk.NApkEditorEngine
import com.niamo.nmanager.apk.VerificationStatus
import com.niamo.nmanager.resources.ArscIconAndLabelPatcher
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NApkEditorBinaryRoundTripTest {

    private val densityPaths = linkedMapOf(
        "mdpi" to "res/mipmap-mdpi/n_mgr_ic.png",
        "hdpi" to "res/mipmap-hdpi/n_mgr_ic.png",
        "xhdpi" to "res/mipmap-xhdpi/n_mgr_ic.png",
        "xxhdpi" to "res/mipmap-xxhdpi/n_mgr_ic.png",
        "xxxhdpi" to "res/mipmap-xxxhdpi/n_mgr_ic.png"
    )

    @Test
    fun arscPatcherReplacesAdaptiveIconRoundIconAndLabelUtf8() {
        val arsc = buildMinimalArsc(utf8 = true, useOffset16AndCompact = false)
        val patch = ArscIconAndLabelPatcher.patchArsc(
            arscBytes = arsc,
            iconResIds = setOf(0x7f020000, 0x7f020001),
            labelResIds = setOf(0x7f010000),
            newAppName = "New Super App",
            iconPathsByDensity = densityPaths
        ).getOrThrow()

        assertTrue(ArscIconAndLabelPatcher.verifyArscStructure(patch.patchedBytes))
        assertEquals(2, patch.iconResIdsPatched.size)
        assertEquals(1, patch.labelResIdsPatched.size)

        // All icon configs must point directly to injected PNG paths (not .xml)
        val launcherSnaps = ArscIconAndLabelPatcher.resolveEntriesForResIds(
            patch.patchedBytes,
            setOf(0x7f020000, 0x7f020001)
        )
        val icLauncherValues = launcherSnaps.getValue(0x7f020000)
        assertEquals("res/mipmap-mdpi/n_mgr_ic.png", icLauncherValues.first { it.density == 160 }.stringValue)
        assertTrue("ic_launcher must not remain in DENSITY_ANY (0xFFFE)", icLauncherValues.none { it.density == 0xFFFE })

        val roundValues = launcherSnaps.getValue(0x7f020001)
        assertTrue("roundIcon must not remain in DENSITY_ANY (0xFFFE)", roundValues.none { it.density == 0xFFFE })
        assertEquals("res/mipmap-xxxhdpi/n_mgr_ic.png", roundValues.first().stringValue)

        // Label updated while unrelated string stays untouched
        assertEquals("New Super App", ArscIconAndLabelPatcher.resolveBestStringForResId(patch.patchedBytes, 0x7f010000))
        assertEquals("Untouched", ArscIconAndLabelPatcher.resolveBestStringForResId(patch.patchedBytes, 0x7f010001))

        val parsed = ArscParser.parse(patch.patchedBytes, maxEntries = Int.MAX_VALUE).getOrThrow()
        assertEquals("New Super App", parsed.entries.first { it.id == 0x7f010000 }.valueText)
        assertEquals("Untouched", parsed.entries.first { it.id == 0x7f010001 }.valueText)
    }

    @Test
    fun arscPatcherWorksWithUtf16PoolAndCompactOffset16Entries() {
        val arsc = buildMinimalArsc(utf8 = false, useOffset16AndCompact = true)
        val patch = ArscIconAndLabelPatcher.patchArsc(
            arscBytes = arsc,
            iconResIds = setOf(0x7f020000, 0x7f020001),
            labelResIds = setOf(0x7f010000),
            newAppName = "CompactApp",
            iconPathsByDensity = densityPaths
        ).getOrThrow()

        assertTrue(ArscIconAndLabelPatcher.verifyArscStructure(patch.patchedBytes))
        assertEquals("CompactApp", ArscIconAndLabelPatcher.resolveBestStringForResId(patch.patchedBytes, 0x7f010000))
        assertEquals("Untouched", ArscIconAndLabelPatcher.resolveBestStringForResId(patch.patchedBytes, 0x7f010001))
        assertEquals(
            "res/mipmap-xxxhdpi/n_mgr_ic.png",
            ArscIconAndLabelPatcher.resolveBestStringForResId(patch.patchedBytes, 0x7f020000, preferFilePath = true)
        )
        val parsed = ArscParser.parse(patch.patchedBytes, maxEntries = Int.MAX_VALUE).getOrThrow()
        assertEquals("CompactApp", parsed.entries.first { it.id == 0x7f010000 }.valueText)
    }

    @Test
    fun axmlEncoderPreservesTrueAndHexStringsInLabelAndVersionName() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.test.edge"
                android:versionName="0x123"
                android:versionCode="7">
                <application android:label="true" />
            </manifest>
        """.trimIndent()
        val compiled = AxmlEncoder.compileXmlToBinary(xml).getOrThrow()
        val parsed = AxmlParser.parseManifest(compiled).getOrThrow()
        assertEquals("com.test.edge", parsed.packageName)
        assertEquals("0x123", parsed.versionName)
        assertEquals(7L, parsed.versionCode)
        assertEquals("true", parsed.applicationInfo.label)
    }

    @Test
    fun fullRebuildApkReplacesAdaptiveIconNamePackageVersionAndVerifiesOutput() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "napk_test_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val sourceApk = File(tempDir, "source.apk")
            val outputApk = File(tempDir, "edited_signed.apk")
            val customIconFile = File(tempDir, "custom_green.png")

            // Write new custom solid-GREEN icon PNG
            createSolidPng(Color.rgb(0, 200, 83), 192).let { customIconFile.writeBytes(it) }
            // Write original solid-RED icon PNG
            val originalRedPng = createSolidPng(Color.rgb(220, 30, 30), 48)

            val arscBytes = buildMinimalArsc(utf8 = true, useOffset16AndCompact = false)
            val manifestXml = """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.demo.orig"
                    android:versionName="1.0.0"
                    android:versionCode="10">
                    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                    <application
                        android:label="@0x7f010000"
                        android:icon="@0x7f020000"
                        android:roundIcon="@0x7f020001">
                        <activity
                            android:name=".MainActivity"
                            android:exported="true"
                            android:label="@0x7f010000"
                            android:icon="@0x7f020000">
                            <intent-filter>
                                <action android:name="android.intent.action.MAIN" />
                                <category android:name="android.intent.category.LAUNCHER" />
                            </intent-filter>
                        </activity>
                    </application>
                </manifest>
            """.trimIndent()
            val manifestBytes = AxmlEncoder.compileXmlToBinary(manifestXml).getOrThrow()

            // Create real minimal source APK with STORED resources.arsc and adaptive icon XML
            ZipOutputStream(FileOutputStream(sourceApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBytes)
                zos.closeEntry()

                val arscEntry = ZipEntry("resources.arsc").apply {
                    method = ZipEntry.STORED
                    size = arscBytes.size.toLong()
                    compressedSize = arscBytes.size.toLong()
                    crc = CRC32().apply { update(arscBytes) }.value
                }
                zos.putNextEntry(arscEntry)
                zos.write(arscBytes)
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("res/mipmap-anydpi-v26/ic_launcher.xml"))
                zos.write("<adaptive-icon/>".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("res/mipmap-anydpi-v26/ic_launcher_round.xml"))
                zos.write("<adaptive-icon/>".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("res/mipmap-mdpi/ic_launcher.png"))
                zos.write(originalRedPng)
                zos.closeEntry()
            }

            val meta = NApkEditorEngine.inspectApk(context, sourceApk).getOrThrow()
            assertEquals("com.demo.orig", meta.packageName)
            assertEquals("OldApp", meta.appName)
            assertEquals(2, meta.iconResourceCount)

            val progress = NApkEditorEngine.rebuildApk(
                context = context,
                metadata = meta,
                outputApk = outputApk,
                options = NApkEditOptions(
                    newAppName = "Edited App",
                    newPackageName = "com.demo.edited",
                    newVersionName = "2.5.0",
                    newVersionCode = 25L,
                    customIconFile = customIconFile,
                    autoSign = true
                )
            ).last()

            assertTrue("Expected no build error, got: ${progress.error}", progress.error == null)
            val result = progress.result
            assertNotNull(result)
            result!!

            assertTrue("Expected all edits verified: ${result.verificationChecks}", result.allEditsVerified)
            assertTrue("Expected signed & verified", result.signedAndVerified)
            assertTrue(result.verificationChecks.all { it.status == VerificationStatus.PASS })

            // Directly re-open the exported APK ZIP from disk and verify raw bytes & ARSC
            ZipFile(outputApk).use { zip ->
                val outArscEntry = zip.getEntry("resources.arsc")
                assertNotNull(outArscEntry)
                assertEquals("resources.arsc must stay STORED", ZipEntry.STORED, outArscEntry.method)
                val outArscBytes = zip.getInputStream(outArscEntry).use { it.readBytes() }
                assertTrue(ArscIconAndLabelPatcher.verifyArscStructure(outArscBytes))

                val outManifestBytes = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { it.readBytes() }
                val outTargets = ArscIconAndLabelPatcher.extractManifestTargetResources(outManifestBytes)
                val parsedManifest = AxmlParser.parseManifest(outManifestBytes).getOrThrow()
                assertEquals("com.demo.edited", parsedManifest.packageName)
                assertEquals("2.5.0", parsedManifest.versionName)
                assertEquals(25L, parsedManifest.versionCode)
                assertEquals("Edited App", parsedManifest.applicationInfo.label)
                assertTrue("MainActivity must expand to original package class", parsedManifest.xmlText.contains("com.demo.orig.MainActivity"))

                // Confirm EVERY icon resource ID points directly to an injected PNG with our GREEN pixels
                assertTrue(outTargets.allIconResIds.isNotEmpty())
                for (iconId in outTargets.allIconResIds) {
                    val path = ArscIconAndLabelPatcher.resolveBestStringForResId(outArscBytes, iconId, preferFilePath = true)
                    assertNotNull(path)
                    assertTrue("Icon path must be PNG, was $path", path!!.endsWith(".png"))
                    val pngEntry = zip.getEntry(path)
                    assertNotNull("Injected icon entry missing: $path", pngEntry)
                    val pngBytes = zip.getInputStream(pngEntry).use { it.readBytes() }
                    val bmp = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
                    assertNotNull(bmp)
                    val center = bmp.getPixel(bmp.width / 2, bmp.height / 2)
                    assertTrue("Expected green replacement icon pixel, got R=${Color.red(center)} G=${Color.green(center)} B=${Color.blue(center)}",
                        Color.green(center) > 150 && Color.red(center) < 60)
                }

                // Confirm string/app_name inside resources.arsc updated too
                assertEquals("Edited App", ArscIconAndLabelPatcher.resolveBestStringForResId(outArscBytes, 0x7f010000))
                assertEquals("Untouched", ArscIconAndLabelPatcher.resolveBestStringForResId(outArscBytes, 0x7f010001))
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun createSolidPng(color: Int, sizePx: Int): ByteArray {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    /**
     * Constructs a valid minimal Android `resources.arsc` with package `com.demo.orig` (id 0x7f):
     * - 0x7f010000: string/app_name = "OldApp"
     * - 0x7f010001: string/keep_me = "Untouched"
     * - 0x7f020000: mipmap/ic_launcher (mdpi -> res/mipmap-mdpi/ic_launcher.png, anydpi-v26 -> res/mipmap-anydpi-v26/ic_launcher.xml)
     * - 0x7f020001: mipmap/ic_launcher_round (anydpi-v26 -> res/mipmap-anydpi-v26/ic_launcher_round.xml)
     */
    private fun buildMinimalArsc(utf8: Boolean, useOffset16AndCompact: Boolean): ByteArray {
        val globalStrings = listOf(
            "OldApp",
            "Untouched",
            "res/mipmap-mdpi/ic_launcher.png",
            "res/mipmap-anydpi-v26/ic_launcher.xml",
            "res/mipmap-anydpi-v26/ic_launcher_round.xml"
        )
        val typeStrings = listOf("string", "mipmap")
        val keyStrings = listOf("app_name", "keep_me", "ic_launcher", "ic_launcher_round")

        val globalPool = buildStringPool(globalStrings, utf8 = utf8)
        val typePool = buildStringPool(typeStrings, utf8 = false)
        val keyPool = buildStringPool(keyStrings, utf8 = false)

        val stringTypeChunk = buildTypeChunk(
            typeId = 1,
            density = 0,
            totalEntryCount = 2,
            entries = listOf(
                Triple(0, 0, 0), // entry 0: key=app_name, globalStr=0 ("OldApp")
                Triple(1, 1, 1)  // entry 1: key=keep_me, globalStr=1 ("Untouched")
            ),
            useOffset16AndCompact = useOffset16AndCompact
        )
        val mipmapMdpiChunk = buildTypeChunk(
            typeId = 2,
            density = 160,
            totalEntryCount = 2,
            entries = listOf(
                Triple(0, 2, 2)  // entry 0: key=ic_launcher, globalStr=2
            ),
            useOffset16AndCompact = useOffset16AndCompact
        )
        val mipmapAnydpiChunk = buildTypeChunk(
            typeId = 2,
            density = 0xFFFE,
            totalEntryCount = 2,
            entries = listOf(
                Triple(0, 2, 3), // entry 0: key=ic_launcher, globalStr=3 (.xml)
                Triple(1, 3, 4)  // entry 1: key=ic_launcher_round, globalStr=4 (.xml)
            ),
            useOffset16AndCompact = useOffset16AndCompact
        )

        val pkgHeaderSize = 288
        val typeStringsRel = pkgHeaderSize
        val keyStringsRel = typeStringsRel + typePool.size
        val pkgBody = ByteArrayOutputStream().apply {
            write(typePool)
            write(keyPool)
            write(stringTypeChunk)
            write(mipmapMdpiChunk)
            write(mipmapAnydpiChunk)
        }.toByteArray()
        val pkgSize = pkgHeaderSize + pkgBody.size

        val pkgHeader = ByteBuffer.allocate(pkgHeaderSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0200.toShort())
            putShort(pkgHeaderSize.toShort())
            putInt(pkgSize)
            putInt(0x7f) // pkgId
            val nameBytes = "com.demo.orig".toByteArray(Charsets.UTF_16LE)
            put(nameBytes)
            position(12 + 256)
            putInt(typeStringsRel)
            putInt(typeStrings.size)
            putInt(keyStringsRel)
            putInt(keyStrings.size)
            putInt(0) // typeIdOffset
        }.array()

        val totalSize = 12 + globalPool.size + pkgHeader.size + pkgBody.size
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0002.toShort()) // RES_TABLE_TYPE
            putShort(12.toShort())
            putInt(totalSize)
            putInt(1) // packageCount
            put(globalPool)
            put(pkgHeader)
            put(pkgBody)
        }.array()
    }

    private fun buildStringPool(strings: List<String>, utf8: Boolean): ByteArray {
        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        strings.forEachIndexed { idx, s ->
            offsets[idx] = dataOut.size()
            if (utf8) {
                val bytes = s.toByteArray(Charsets.UTF_8)
                dataOut.write(s.length)
                dataOut.write(bytes.size)
                dataOut.write(bytes)
                dataOut.write(0)
            } else {
                val lenBuf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(s.length.toShort()).array()
                dataOut.write(lenBuf)
                dataOut.write(s.toByteArray(Charsets.UTF_16LE))
                dataOut.write(0)
                dataOut.write(0)
            }
        }
        while (dataOut.size() % 4 != 0) dataOut.write(0)
        val data = dataOut.toByteArray()
        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val chunkSize = stringsStart + data.size
        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0001.toShort())
            putShort(headerSize.toShort())
            putInt(chunkSize)
            putInt(strings.size)
            putInt(0) // styleCount
            putInt(if (utf8) (1 shl 8) else 0)
            putInt(stringsStart)
            putInt(0) // stylesStart
            offsets.forEach { putInt(it) }
            put(data)
        }.array()
    }

    /**
     * @param entries list of (entryIndex, keyIndex, globalStringIndex)
     */
    private fun buildTypeChunk(
        typeId: Int,
        density: Int,
        totalEntryCount: Int,
        entries: List<Triple<Int, Int, Int>>,
        useOffset16AndCompact: Boolean
    ): ByteArray {
        val configSize = 64
        val headerSize = 20 + configSize
        val entryMap = entries.associateBy { it.first }

        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(totalEntryCount) { -1 }
        for (i in 0 until totalEntryCount) {
            val triple = entryMap[i] ?: continue
            offsets[i] = dataOut.size()
            if (useOffset16AndCompact) {
                val flags = 0x0008 or (0x03 shl 8) // FLAG_COMPACT + TYPE_STRING
                val eb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putShort(triple.second.toShort())
                    putShort(flags.toShort())
                    putInt(triple.third)
                }.array()
                dataOut.write(eb)
            } else {
                val eb = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putShort(8.toShort()) // entry size
                    putShort(0.toShort()) // flags
                    putInt(triple.second) // key index
                    putShort(8.toShort()) // Res_value size
                    put(0.toByte()) // res0
                    put(0x03.toByte()) // TYPE_STRING
                    putInt(triple.third)
                }.array()
                dataOut.write(eb)
            }
        }
        val offsetsOut = ByteArrayOutputStream()
        if (useOffset16AndCompact) {
            val ob = ByteBuffer.allocate(totalEntryCount * 2).order(ByteOrder.LITTLE_ENDIAN)
            offsets.forEach { off ->
                ob.putShort((if (off < 0) 0xFFFF else (off / 4)).toShort())
            }
            offsetsOut.write(ob.array())
            while (offsetsOut.size() % 4 != 0) offsetsOut.write(0)
        } else {
            val ob = ByteBuffer.allocate(totalEntryCount * 4).order(ByteOrder.LITTLE_ENDIAN)
            offsets.forEach { ob.putInt(it) }
            offsetsOut.write(ob.array())
        }
        val offsetBytes = offsetsOut.toByteArray()
        val entriesData = dataOut.toByteArray()
        val entriesStart = headerSize + offsetBytes.size
        val chunkSize = entriesStart + entriesData.size

        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0201.toShort()) // RES_TABLE_TYPE_TYPE
            putShort(headerSize.toShort())
            putInt(chunkSize)
            put(typeId.toByte())
            put((if (useOffset16AndCompact) 0x02 else 0x00).toByte()) // FLAG_OFFSET16
            putShort(0.toShort()) // reserved
            putInt(totalEntryCount)
            putInt(entriesStart)
            // ResTable_config (64 bytes)
            putInt(configSize)
            putInt(0) // mcc/mnc
            putInt(0) // language/country
            put(0.toByte()) // orientation
            put(0.toByte()) // touchscreen
            putShort(density.toShort())
            position(headerSize)
            put(offsetBytes)
            put(entriesData)
        }.array()
    }
}
