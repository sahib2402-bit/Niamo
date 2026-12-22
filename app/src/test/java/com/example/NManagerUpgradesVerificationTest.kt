package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.apk.AbiCompatibilityAnalyzer
import com.niamo.nmanager.apk.ApkAddReplaceEngine
import com.niamo.nmanager.apk.ApkUpdateMode
import com.niamo.nmanager.apk.ApkZipAligner
import com.niamo.nmanager.builder.MiniArscBuilder
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.ocr.OcrEngineException
import com.niamo.nmanager.ocr.OcrErrorKind
import com.niamo.nmanager.ocr.OcrScript
import com.niamo.nmanager.ocr.OfflineOcrEngine
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NManagerUpgradesVerificationTest {

    private fun ctx(): Context = ApplicationProvider.getApplicationContext()

    private fun buildMinimalElf64Arm64(): ByteArray {
        val bytes = ByteArray(128)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // ELFCLASS64
        bytes[5] = 1 // ELFDATA2LSB
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(18, 183) // EM_AARCH64
        buf.putLong(32, 64L) // e_phoff
        buf.putShort(54, 56) // e_phentsize
        buf.putShort(56, 1) // e_phnum
        buf.putInt(64, 1) // PT_LOAD
        buf.putLong(64 + 48, 4096L) // p_align = 4096
        return bytes
    }

    private fun buildMinimalElf32Arm(): ByteArray {
        val bytes = ByteArray(128)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 1 // ELFCLASS32
        bytes[5] = 1 // ELFDATA2LSB
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(18, 40) // EM_ARM
        buf.putInt(28, 52) // e_phoff
        buf.putShort(42, 32) // e_phentsize
        buf.putShort(44, 1) // e_phnum
        buf.putInt(52, 1) // PT_LOAD
        buf.putInt(52 + 28, 4096) // p_align = 4096
        return bytes
    }

    private fun buildTestApkWithNativeLibs(dir: File): File {
        val xml = """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.test.nativecheck"
                android:versionCode="1"
                android:versionName="1.0">
                <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="34" />
                <application android:label="NativeTest" android:extractNativeLibs="false">
                    <activity android:name=".MainActivity" android:exported="true" />
                </application>
            </manifest>
        """.trimIndent()
        val manifest = AxmlEncoder.compileXmlToBinary(xml).getOrThrow()
        val arsc = MiniArscBuilder.build("com.test.nativecheck", "NativeTest", emptyMap(), null).bytes
        val out = File(dir, "sample_native.apk")
        ApkZipAligner.AlignedZipWriter(FileOutputStream(out)).use { w ->
            w.writeEntry("AndroidManifest.xml", manifest, stored = false)
            w.writeEntry("resources.arsc", arsc, stored = true, alignment = 4)
            w.writeEntry("assets/hello.txt", "original".toByteArray(), stored = false)
            w.writeEntry("lib/arm64-v8a/libmain.so", buildMinimalElf64Arm64(), stored = true, alignment = 4096)
            w.writeEntry("lib/armeabi-v7a/libmain.so", buildMinimalElf32Arm(), stored = true, alignment = 4096)
        }
        return out
    }

    @Test
    fun offlineOcr_cachesImageDecodesRotatesAndHandlesErrorsHonestly() = runBlocking<Unit> {
        val context = ctx()
        val tmpDir = File(context.cacheDir, "ocr_unit_${System.nanoTime()}").apply { mkdirs() }
        try {
            // Valid PNG image
            val imgFile = File(tmpDir, "sample.png")
            val bmp = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
            FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()

            val cached = OfflineOcrEngine.cacheSelectedImage(context, Uri.fromFile(imgFile))
            assertTrue(cached.file.isFile)
            assertEquals("image/png", cached.mimeType)

            val preview0 = OfflineOcrEngine.loadPreviewFromCached(cached, 0)
            assertEquals(120, preview0.bitmap.width)
            assertEquals(60, preview0.bitmap.height)
            preview0.bitmap.recycle()

            val preview90 = OfflineOcrEngine.loadPreviewFromCached(cached, 90)
            assertEquals(60, preview90.bitmap.width)
            assertEquals(120, preview90.bitmap.height)
            preview90.bitmap.recycle()

            // Unsupported format throws UNSUPPORTED_FORMAT
            val badFile = File(tmpDir, "not_image.txt").apply { writeText("hello world") }
            var badKind: OcrErrorKind? = null
            try {
                OfflineOcrEngine.cacheSelectedImage(context, Uri.fromFile(badFile))
            } catch (e: OcrEngineException) {
                badKind = e.kind
            }
            assertEquals(OcrErrorKind.UNSUPPORTED_FORMAT, badKind)

            // Missing file throws IMAGE_FILE_MISSING
            val missingFile = File(tmpDir, "does_not_exist.png")
            var missingKind: OcrErrorKind? = null
            try {
                OfflineOcrEngine.cacheSelectedImage(context, Uri.fromFile(missingFile))
            } catch (e: OcrEngineException) {
                missingKind = e.kind
            }
            assertEquals(OcrErrorKind.IMAGE_FILE_MISSING, missingKind)

            // Bengali script must report honest unavailable status (no fake OCR)
            val models = OfflineOcrEngine.listScriptModels(context)
            val ben = models.first { it.script == OcrScript.BENGALI }
            assertFalse(ben.offlineReady)
            assertTrue(ben.canImport)
            val latin = models.first { it.script == OcrScript.LATIN }
            assertTrue(latin.offlineReady)

            cached.file.delete()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun abiAnalyzer_preservesAllNativeLibsAndAlignment() {
        val context = ctx()
        val tmpDir = File(context.cacheDir, "abi_unit_${System.nanoTime()}").apply { mkdirs() }
        try {
            val orig = buildTestApkWithNativeLibs(tmpDir)
            val report = AbiCompatibilityAnalyzer.analyzeApk(orig)
            assertTrue(report.hasLibMain)
            assertEquals(listOf("arm64-v8a", "armeabi-v7a"), report.apkAbis)
            assertTrue(report.extractNativeLibsFalse)

            val rebuilt = File(tmpDir, "rebuilt.apk")
            ApkZipAligner.copyAlignedStrippedApk(orig, rebuilt, forceStoreNativeLibs = true)

            val arscOff = ApkZipAligner.inspectEntryDataOffset(rebuilt, "resources.arsc")
            assertNotNull(arscOff)
            assertTrue("resources.arsc must be STORED & 4B aligned (got $arscOff)", arscOff!! >= 0 && arscOff % 4L == 0L)

            val soOff = ApkZipAligner.inspectEntryDataOffset(rebuilt, "lib/arm64-v8a/libmain.so")
            assertNotNull(soOff)
            assertTrue("libmain.so must be STORED & 4096B aligned (got $soOff)", soOff!! >= 0 && soOff % 4096L == 0L)

            val diff = AbiCompatibilityAnalyzer.compareNativeLibraries(orig, rebuilt)
            assertTrue(diff.allPreserved)
            assertTrue(diff.libMainPreserved)
            assertEquals(2, diff.originalCount)
            assertEquals(2, diff.rebuiltCount)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun apkAddReplaceEngine_supportsAllFourModesFolderInsertAndAutoSign() = runBlocking<Unit> {
        val context = ctx()
        val tmpDir = File(context.cacheDir, "add_unit_${System.nanoTime()}").apply { mkdirs() }
        try {
            val target = buildTestApkWithNativeLibs(tmpDir)
            val srcDir = File(tmpDir, "inputs").apply { mkdirs() }
            val existingFile = File(srcDir, "hello.txt").apply { writeText("updated") }
            val newFile = File(srcDir, "brand_new.txt").apply { writeText("new content") }
            val folder = File(srcDir, "extra").apply { mkdirs() }
            File(folder, "nested.txt").writeText("inside folder")

            // 1. REPLACE_ALL + folder + AUTO SIGN
            val outAll = File(tmpDir, "out_all.apk")
            val progAll = ApkAddReplaceEngine.addOrReplace(
                context = context,
                targetApk = target,
                sources = listOf(existingFile, newFile, folder),
                destinationPathInApk = "assets/",
                updateMode = ApkUpdateMode.REPLACE_ALL,
                autoSign = true,
                outputApk = outAll,
            ).toList().last()
            assertNotNull(progAll.result)
            val resAll = progAll.result!!
            assertEquals(2, resAll.addedCount)
            assertEquals(1, resAll.replacedCount)
            assertEquals(0, resAll.skippedCount)
            assertTrue(resAll.signedAndVerified)
            ZipFile(outAll).use { zip ->
                assertEquals("updated", zip.getInputStream(zip.getEntry("assets/hello.txt")).use { String(it.readBytes()) })
                assertEquals("new content", zip.getInputStream(zip.getEntry("assets/brand_new.txt")).use { String(it.readBytes()) })
                assertEquals("inside folder", zip.getInputStream(zip.getEntry("assets/extra/nested.txt")).use { String(it.readBytes()) })
                assertNotNull(zip.getEntry("lib/arm64-v8a/libmain.so"))
            }

            // 2. REPLACE_EXISTING (ignores brand_new.txt)
            val outRep = File(tmpDir, "out_rep.apk")
            val resRep = ApkAddReplaceEngine.addOrReplace(
                context, target, listOf(existingFile, newFile), "assets/", ApkUpdateMode.REPLACE_EXISTING, false, outRep
            ).toList().last().result!!
            assertEquals(0, resRep.addedCount)
            assertEquals(1, resRep.replacedCount)
            assertEquals(1, resRep.skippedCount)
            ZipFile(outRep).use { zip ->
                assertEquals("updated", zip.getInputStream(zip.getEntry("assets/hello.txt")).use { String(it.readBytes()) })
                assertTrue(zip.getEntry("assets/brand_new.txt") == null)
            }

            // 3. SKIP_EXISTING (keeps original hello.txt)
            val outSkip = File(tmpDir, "out_skip.apk")
            val resSkip = ApkAddReplaceEngine.addOrReplace(
                context, target, listOf(existingFile, newFile), "assets/", ApkUpdateMode.SKIP_EXISTING, false, outSkip
            ).toList().last().result!!
            assertEquals(1, resSkip.addedCount)
            assertEquals(0, resSkip.replacedCount)
            assertEquals(1, resSkip.skippedCount)
            ZipFile(outSkip).use { zip ->
                assertEquals("original", zip.getInputStream(zip.getEntry("assets/hello.txt")).use { String(it.readBytes()) })
                assertEquals("new content", zip.getInputStream(zip.getEntry("assets/brand_new.txt")).use { String(it.readBytes()) })
            }

            // 4. KEEP_BOTH (keeps original hello.txt AND adds hello_2.txt)
            val outBoth = File(tmpDir, "out_both.apk")
            val resBoth = ApkAddReplaceEngine.addOrReplace(
                context, target, listOf(existingFile, newFile), "assets/", ApkUpdateMode.KEEP_BOTH, false, outBoth
            ).toList().last().result!!
            assertEquals(2, resBoth.addedCount)
            assertEquals(0, resBoth.replacedCount)
            assertEquals(1, resBoth.renamedCount)
            ZipFile(outBoth).use { zip ->
                assertEquals("original", zip.getInputStream(zip.getEntry("assets/hello.txt")).use { String(it.readBytes()) })
                assertEquals("updated", zip.getInputStream(zip.getEntry("assets/hello_2.txt")).use { String(it.readBytes()) })
                assertEquals("new content", zip.getInputStream(zip.getEntry("assets/brand_new.txt")).use { String(it.readBytes()) })
            }

            // Original APK must stay untouched
            ZipFile(target).use { zip ->
                assertArrayEquals("original".toByteArray(), zip.getInputStream(zip.getEntry("assets/hello.txt")).use { it.readBytes() })
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
