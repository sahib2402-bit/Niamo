package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.apk.ApkIconCache
import com.niamo.nmanager.apk.ApkLauncherIconResolver
import com.niamo.nmanager.apk.NApkEditOptions
import com.niamo.nmanager.apk.NApkEditorEngine
import com.niamo.nmanager.apk.VerificationStatus
import com.niamo.nmanager.resources.ArscIconAndLabelPatcher
import com.niamo.nmanager.resources.AxmlEncoder
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class NApkEditorIconPreservationTest {

    @Test
    fun renderSquarePreservingAspectDoesNotStretchOrCropNonSquareImage() {
        val wide = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        wide.eraseColor(Color.rgb(30, 120, 240))
        val squared = ApkLauncherIconResolver.renderSquarePreservingAspect(wide, 200)
        try {
            assertEquals(200, squared.width)
            assertEquals(200, squared.height)
            // Center pixel must match exact blue RGB
            val center = squared.getPixel(100, 100)
            assertEquals(Color.rgb(30, 120, 240), center)
            // Top & bottom letterbox margins stay transparent (not stretched/cropped)
            assertEquals(0, Color.alpha(squared.getPixel(100, 10)))
            assertEquals(0, Color.alpha(squared.getPixel(100, 190)))
            // Left & right edges contain the image
            assertEquals(255, Color.alpha(squared.getPixel(5, 100)))
            assertEquals(255, Color.alpha(squared.getPixel(195, 100)))
        } finally {
            wide.recycle()
            squared.recycle()
        }
    }

    @Test
    fun compareBitmapsSimilarityDetectsExactMatchAndRejectsGrayscaleGradient() {
        val winterStyle = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until 192) {
                for (x in 0 until 192) {
                    val color = when {
                        (x - 96) * (x - 96) + (y - 64) * (y - 64) <= 26 * 26 -> Color.rgb(220, 45, 55)
                        x in 30..162 && y in 30..162 -> Color.WHITE
                        else -> Color.rgb(90, 165, 245)
                    }
                    setPixel(x, y, color)
                }
            }
        }
        val grayscaleGradient = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until 192) {
                for (x in 0 until 192) {
                    val v = (((x + y) / 382f) * 255f).toInt().coerceIn(0, 255)
                    setPixel(x, y, Color.rgb(v, v, v))
                }
            }
        }
        try {
            val selfReport = ApkLauncherIconResolver.compareBitmapsSimilarity(winterStyle, winterStyle)
            assertTrue(selfReport.matches)
            assertTrue("Expected ~100% self similarity, got ${selfReport.similarityPercent}", selfReport.similarityPercent > 99.5)

            val mismatchReport = ApkLauncherIconResolver.compareBitmapsSimilarity(winterStyle, grayscaleGradient)
            assertFalse("Grayscale gradient must fail match against blue/red/white icon", mismatchReport.matches)
            assertTrue("Expected low similarity, got ${mismatchReport.similarityPercent}", mismatchReport.similarityPercent < 80.0)
        } finally {
            winterStyle.recycle()
            grayscaleGradient.recycle()
        }
    }

    @Test
    fun drawableToCrispBitmapAvoidsTinyBlurredGradientOutput() {
        val tinyGradient = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.BLACK, Color.WHITE)
        ).apply {
            setSize(2, 2)
        }
        val bmp = ApkLauncherIconResolver.drawableToCrispBitmap(tinyGradient, minSizePx = 192)
        try {
            assertTrue("Expected crisp width >= 192, got ${bmp.width}", bmp.width >= 192)
            assertTrue("Expected crisp height >= 192, got ${bmp.height}", bmp.height >= 192)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun apkIconCacheInvalidatesOnExplicitCallAndFileChange() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File(context.cacheDir, "icon_cache_test_${System.currentTimeMillis()}.apk")
        tempFile.writeText("v1")
        val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        try {
            ApkIconCache.put(tempFile, bmp)
            assertNotNull(ApkIconCache.get(tempFile))

            ApkIconCache.invalidate(tempFile.absolutePath)
            assertNull(ApkIconCache.get(tempFile))

            ApkIconCache.put(tempFile, bmp)
            tempFile.writeText("v2_longer_payload")
            assertNull("Cache key must change when file size/mtime changes", ApkIconCache.get(tempFile))
        } finally {
            ApkIconCache.invalidate(tempFile.absolutePath)
            bmp.recycle()
            tempFile.delete()
        }
    }

    @Test
    fun rebuildPreservesNonSquareCustomIconAcrossAdaptiveRoundAndActivityAlias() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "napk_icon_preserve_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val sourceApk = File(tempDir, "source_multi_icon.apk")
            val outputApk = File(tempDir, "rebuilt_multi_icon.apk")
            val customIconFile = File(tempDir, "custom_wide_winter.png")

            // Create distinctive non-square 320x160 blue/red/white icon with exact pixel values
            val customBmp = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888).apply {
                for (y in 0 until 160) {
                    for (x in 0 until 320) {
                        val color = when {
                            (x - 160) * (x - 160) + (y - 80) * (y - 80) <= 36 * 36 -> Color.rgb(225, 40, 60)
                            x in 80..240 && y in 20..140 -> Color.WHITE
                            else -> Color.rgb(55, 140, 240)
                        }
                        setPixel(x, y, color)
                    }
                }
            }
            customIconFile.writeBytes(bitmapToPng(customBmp))
            customBmp.recycle()

            val oldBlackPng = createSolidPng(Color.rgb(18, 18, 18), 48)
            val arscBytes = buildMultiIconArsc()

            val manifestXml = """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.test.multiicon"
                    android:versionName="3.1.0"
                    android:versionCode="31">
                    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36" />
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
                        <activity-alias
                            android:name=".WinterAlias"
                            android:targetActivity=".MainActivity"
                            android:exported="true"
                            android:label="@0x7f010000"
                            android:icon="@0x7f020002">
                            <intent-filter>
                                <action android:name="android.intent.action.MAIN" />
                                <category android:name="android.intent.category.LAUNCHER" />
                            </intent-filter>
                        </activity-alias>
                    </application>
                </manifest>
            """.trimIndent()
            val manifestBytes = AxmlEncoder.compileXmlToBinary(manifestXml).getOrThrow()

            ZipOutputStream(FileOutputStream(sourceApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBytes)
                zos.closeEntry()

                writeStored(zos, "resources.arsc", arscBytes)
                writeStored(zos, "res/mipmap-mdpi/ic_launcher.png", oldBlackPng)
                writeStored(zos, "res/mipmap-hdpi/ic_launcher.png", oldBlackPng)
                writeStored(zos, "res/mipmap-xhdpi/ic_launcher.png", oldBlackPng)
                writeStored(zos, "res/mipmap-xxhdpi/ic_launcher.png", oldBlackPng)
                writeStored(zos, "res/mipmap-xxxhdpi/ic_launcher.png", oldBlackPng)
                zos.putNextEntry(ZipEntry("res/mipmap-anydpi-v26/ic_launcher.xml"))
                zos.write("<adaptive-icon/>".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("res/mipmap-anydpi-v26/ic_launcher_round.xml"))
                zos.write("<adaptive-icon/>".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("res/mipmap-anydpi-v26/ic_alias.xml"))
                zos.write("<adaptive-icon/>".toByteArray())
                zos.closeEntry()
            }

            val meta = NApkEditorEngine.inspectApk(context, sourceApk).getOrThrow()
            assertEquals(3, meta.iconResourceCount)

            val progress = NApkEditorEngine.rebuildApk(
                context = context,
                metadata = meta,
                outputApk = outputApk,
                options = NApkEditOptions(
                    newAppName = "Winter Multi",
                    newPackageName = "com.test.multiicon",
                    newVersionName = "3.1.0",
                    newVersionCode = 31L,
                    customIconFile = customIconFile,
                    autoSign = true
                )
            ).last()

            assertNull("Unexpected rebuild error: ${progress.error}", progress.error)
            val result = progress.result!!
            assertTrue("All edits must verify: ${result.verificationChecks}", result.allEditsVerified)
            assertEquals(3, result.arscIconIdsPatched)
            assertNotNull(result.iconSimilarityPercent)
            assertTrue("Expected >= 90% icon pixel similarity, got ${result.iconSimilarityPercent}", result.iconSimilarityPercent!! >= 90.0)
            assertTrue(result.verificationChecks.any { it.field == "Icon Pixel Match" && it.status == VerificationStatus.PASS })

            // Verify EVERY config slot across ALL 3 icon resource IDs points to STORED injected PNGs (zero XML!)
            ZipFile(outputApk).use { zip ->
                val outArsc = zip.getInputStream(zip.getEntry("resources.arsc")).use { it.readBytes() }
                val snaps = ArscIconAndLabelPatcher.resolveEntriesForResIds(
                    outArsc,
                    setOf(0x7f020000, 0x7f020001, 0x7f020002)
                )
                assertEquals(3, snaps.size)
                snaps.values.flatten().forEach { snap ->
                    val path = snap.stringValue
                    assertNotNull(path)
                    assertTrue("Expected injected PNG path, got $path", path!!.endsWith(".png"))
                    val entry = zip.getEntry(path)
                    assertNotNull("Missing ZIP entry $path", entry)
                    assertEquals("Injected PNG should be STORED: $path", ZipEntry.STORED, entry.method)
                }

                // Check non-square aspect ratio preserved in injected anydpi/xxxhdpi PNG
                val anydpiEntry = zip.getEntry("res/mipmap-anydpi/n_mgr_ic.png")
                assertNotNull("Expected high-res anydpi PNG", anydpiEntry)
                val anydpiBytes = zip.getInputStream(anydpiEntry).use { it.readBytes() }
                val anydpiBmp = BitmapFactory.decodeByteArray(anydpiBytes, 0, anydpiBytes.size)
                assertNotNull(anydpiBmp)
                try {
                    // Top margin must be transparent because source was 320x160 (2:1)
                    assertEquals(0, Color.alpha(anydpiBmp.getPixel(anydpiBmp.width / 2, 4)))
                    // Center circle must be red
                    val center = anydpiBmp.getPixel(anydpiBmp.width / 2, anydpiBmp.height / 2)
                    assertTrue("Expected red center pixel, got R=${Color.red(center)} G=${Color.green(center)} B=${Color.blue(center)}",
                        Color.red(center) > 180 && Color.blue(center) < 90)
                } finally {
                    anydpiBmp.recycle()
                }
            }

            // Re-open the exported APK via inspectApk and confirm its extracted icon matches the selected custom icon
            val reopened = NApkEditorEngine.inspectApk(context, outputApk).getOrThrow()
            assertNotNull(reopened.iconBitmap)
            val expectedBmp = BitmapFactory.decodeFile(customIconFile.absolutePath)
            try {
                val reopenSim = ApkLauncherIconResolver.compareBitmapsSimilarity(expectedBmp, reopened.iconBitmap!!)
                assertTrue("Reopened APK icon must match selected custom icon: ${reopenSim.summary}", reopenSim.matches)
            } finally {
                expectedBmp.recycle()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun rebuildAbortsAndDoesNotExportWrongIconWhenArscIsMissing() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "napk_missing_arsc_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val sourceApk = File(tempDir, "no_arsc.apk")
            val outputApk = File(tempDir, "should_not_exist.apk")
            val customIconFile = File(tempDir, "custom.png").apply {
                writeBytes(createSolidPng(Color.rgb(0, 180, 255), 128))
            }

            val manifestXml = """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.test.noarsc"
                    android:versionName="1.0"
                    android:versionCode="1">
                    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                    <application android:label="NoArsc" android:icon="@0x7f020000" />
                </manifest>
            """.trimIndent()
            val manifestBytes = AxmlEncoder.compileXmlToBinary(manifestXml).getOrThrow()

            ZipOutputStream(FileOutputStream(sourceApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBytes)
                zos.closeEntry()
            }

            val meta = NApkEditorEngine.inspectApk(context, sourceApk).getOrThrow()
            val progress = NApkEditorEngine.rebuildApk(
                context = context,
                metadata = meta,
                outputApk = outputApk,
                options = NApkEditOptions(
                    newAppName = "NoArsc Edited",
                    newPackageName = "com.test.noarsc",
                    newVersionName = "1.0",
                    newVersionCode = 1L,
                    customIconFile = customIconFile,
                    autoSign = false
                )
            ).last()

            assertNotNull("Must report honest error when resources.arsc is missing", progress.error)
            assertFalse("Must NOT silently export a wrong-icon APK", outputApk.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun writeStored(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            crc = CRC32().apply { update(bytes) }.value
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun createSolidPng(color: Int, sizePx: Int): ByteArray {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = bitmapToPng(bmp)
        bmp.recycle()
        return out
    }

    private fun bitmapToPng(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun buildMultiIconArsc(): ByteArray {
        val globalStrings = listOf(
            "OrigMulti",
            "res/mipmap-mdpi/ic_launcher.png",
            "res/mipmap-hdpi/ic_launcher.png",
            "res/mipmap-xhdpi/ic_launcher.png",
            "res/mipmap-xxhdpi/ic_launcher.png",
            "res/mipmap-xxxhdpi/ic_launcher.png",
            "res/mipmap-anydpi-v26/ic_launcher.xml",
            "res/mipmap-anydpi-v26/ic_launcher_round.xml",
            "res/mipmap-anydpi-v26/ic_alias.xml"
        )
        val typeStrings = listOf("string", "mipmap")
        val keyStrings = listOf("app_name", "ic_launcher", "ic_launcher_round", "ic_alias")

        val globalPool = buildStringPool(globalStrings)
        val typePool = buildStringPool(typeStrings)
        val keyPool = buildStringPool(keyStrings)

        val chunks = listOf(
            buildTypeChunk(1, 0, 1, listOf(Triple(0, 0, 0))),
            buildTypeChunk(2, 160, 3, listOf(Triple(0, 1, 1))),
            buildTypeChunk(2, 240, 3, listOf(Triple(0, 1, 2))),
            buildTypeChunk(2, 320, 3, listOf(Triple(0, 1, 3))),
            buildTypeChunk(2, 480, 3, listOf(Triple(0, 1, 4))),
            buildTypeChunk(2, 640, 3, listOf(Triple(0, 1, 5))),
            buildTypeChunk(
                2, 0xFFFE, 3,
                listOf(
                    Triple(0, 1, 6),
                    Triple(1, 2, 7),
                    Triple(2, 3, 8)
                )
            )
        )

        val pkgHeaderSize = 288
        val pkgBody = ByteArrayOutputStream().apply {
            write(typePool)
            write(keyPool)
            chunks.forEach { write(it) }
        }.toByteArray()
        val pkgSize = pkgHeaderSize + pkgBody.size

        val pkgHeader = ByteBuffer.allocate(pkgHeaderSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0200.toShort())
            putShort(pkgHeaderSize.toShort())
            putInt(pkgSize)
            putInt(0x7f)
            put("com.test.multiicon".toByteArray(Charsets.UTF_16LE))
            position(12 + 256)
            putInt(pkgHeaderSize)
            putInt(typeStrings.size)
            putInt(pkgHeaderSize + typePool.size)
            putInt(keyStrings.size)
            putInt(0)
        }.array()

        val totalSize = 12 + globalPool.size + pkgHeader.size + pkgBody.size
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0002.toShort())
            putShort(12.toShort())
            putInt(totalSize)
            putInt(1)
            put(globalPool)
            put(pkgHeader)
            put(pkgBody)
        }.array()
    }

    private fun buildStringPool(strings: List<String>): ByteArray {
        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        strings.forEachIndexed { idx, s ->
            offsets[idx] = dataOut.size()
            val bytes = s.toByteArray(Charsets.UTF_8)
            dataOut.write(s.length)
            dataOut.write(bytes.size)
            dataOut.write(bytes)
            dataOut.write(0)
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
            putInt(0)
            putInt(1 shl 8)
            putInt(stringsStart)
            putInt(0)
            offsets.forEach { putInt(it) }
            put(data)
        }.array()
    }

    private fun buildTypeChunk(
        typeId: Int,
        density: Int,
        totalEntryCount: Int,
        entries: List<Triple<Int, Int, Int>>
    ): ByteArray {
        val configSize = 64
        val headerSize = 20 + configSize
        val entryMap = entries.associateBy { it.first }
        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(totalEntryCount) { -1 }
        for (i in 0 until totalEntryCount) {
            val t = entryMap[i] ?: continue
            offsets[i] = dataOut.size()
            dataOut.write(
                ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putShort(8.toShort())
                    putShort(0.toShort())
                    putInt(t.second)
                    putShort(8.toShort())
                    put(0.toByte())
                    put(0x03.toByte())
                    putInt(t.third)
                }.array()
            )
        }
        val offBuf = ByteBuffer.allocate(totalEntryCount * 4).order(ByteOrder.LITTLE_ENDIAN)
        offsets.forEach { offBuf.putInt(it) }
        val offsetBytes = offBuf.array()
        val entriesData = dataOut.toByteArray()
        val entriesStart = headerSize + offsetBytes.size
        val chunkSize = entriesStart + entriesData.size
        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0201.toShort())
            putShort(headerSize.toShort())
            putInt(chunkSize)
            put(typeId.toByte())
            put(0.toByte())
            putShort(0.toShort())
            putInt(totalEntryCount)
            putInt(entriesStart)
            putInt(configSize)
            putInt(0)
            putInt(0)
            put(0.toByte())
            put(0.toByte())
            putShort(density.toShort())
            position(headerSize)
            put(offsetBytes)
            put(entriesData)
        }.array()
    }
}
