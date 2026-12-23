package com.example

import android.app.Application
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.builder.JavaBuilderEngine
import com.niamo.nmanager.builder.JavaBuilderProjectConfig
import com.niamo.nmanager.dex.DexRepairAndInfoEngine
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.security.BiometricAuthHelper
import com.niamo.nmanager.security.BiometricAvailability
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.settings.NFontCatalog
import com.niamo.nmanager.settings.NLocalization
import com.niamo.nmanager.settings.ProgressbarAnimationStyle
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.ui.screens.parseXmlForLayoutPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
class NManagerCoreUpgradeTest {

    private fun appContext(): Context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun unifiedApkOutputFolder_routesAllOutputsToSingleApkDirectory() {
        val ctx = appContext()
        val apkDir = NManagerStorage.apkDir(ctx).canonicalPath
        assertEquals(apkDir, NManagerStorage.signedApkDir(ctx).canonicalPath)
        assertEquals(apkDir, NManagerStorage.clonedApkDir(ctx).canonicalPath)
        assertEquals(apkDir, NManagerStorage.optimizedApkDir(ctx).canonicalPath)
        assertEquals(apkDir, NManagerStorage.protectedApkDir(ctx).canonicalPath)
        assertEquals(apkDir, NManagerStorage.editedApkDir(ctx).canonicalPath)
    }

    @Test
    fun biometricHelper_mapsAllResultsAccurately() {
        assertEquals(BiometricAvailability.READY, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_SUCCESS))
        assertEquals(BiometricAvailability.NONE_ENROLLED, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED))
        assertEquals(BiometricAvailability.NO_HARDWARE, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE))
        assertEquals(BiometricAvailability.HARDWARE_UNAVAILABLE, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE))
        assertEquals(BiometricAvailability.SECURITY_UPDATE_REQUIRED, BiometricAuthHelper.mapBiometricResult(BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED))
    }

    @Test
    fun dexRepairEngine_fixesCorruptedFileSizeSha1AndAdler32() {
        val dex = ByteArray(160) { idx -> (idx % 127).toByte() }
        "dex\n035\u0000".toByteArray(Charsets.US_ASCII).copyInto(dex, 0)
        // Intentionally corrupt file_size, SHA-1, and Adler32
        ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(8, 0x12345678)
            putInt(32, 999)
        }
        dex[12] = 0x7F

        val before = DexRepairAndInfoEngine.inspectDexBytes("classes.dex", dex)
        assertFalse(before.checksumValid)
        assertFalse(before.signatureValid)
        assertFalse(before.fileSizeValid)

        val repair = DexRepairAndInfoEngine.repairDexBytes("classes.dex", dex)
        assertTrue(repair.fixedFileSize)
        assertTrue(repair.fixedSha1)
        assertTrue(repair.fixedAdler32)
        assertNotNull(repair.repairedBytes)

        val after = DexRepairAndInfoEngine.inspectDexBytes("classes.dex", repair.repairedBytes!!)
        assertTrue(after.checksumValid)
        assertTrue(after.signatureValid)
        assertTrue(after.fileSizeValid)
    }

    @Test
    fun catalogs_haveExpandedAnimationsThemesLogosFontsAndLanguages() {
        assertTrue("Expected >=10 animation styles", ProgressbarAnimationStyle.entries.size >= 10)
        assertTrue("Expected >=42 themes", ThemeCatalog.allThemes.size >= 42)
        assertTrue("Expected >=22 logo designs", LauncherIconCatalog.logos.size >= 22)
        assertTrue("Expected >=100 fonts", NFontCatalog.allFonts.size >= 100)

        val expectedLangs = listOf("en", "id", "ms", "ar", "es", "fr")
        expectedLangs.forEach { code ->
            val strings = NLocalization.stringsFor(code)
            assertTrue("Missing settings translation for $code", strings.settings.isNotBlank())
            assertTrue("Missing files translation for $code", strings.files.isNotBlank())
        }
        assertEquals(LayoutDirection.Rtl, NLocalization.layoutDirectionFor("ar"))
        assertEquals(LayoutDirection.Ltr, NLocalization.layoutDirectionFor("en"))
    }

    @Test
    fun javaBuilderEngine_createsValidatesPreviewsAndExportsZip() {
        val tempRoot = kotlin.io.path.createTempDirectory("n_java_builder_test").toFile()
        try {
            val cfg = JavaBuilderProjectConfig(
                id = "demo_1",
                appName = "DemoApp",
                packageName = "com.example.demoapp"
            )
            val proj = JavaBuilderEngine.createProject(tempRoot, cfg)
            assertTrue(proj.files.size >= 9)

            val issues = JavaBuilderEngine.validateProject(proj)
            assertTrue("Template project should have zero errors: $issues", issues.none { it.isError })

            val layoutFile = proj.files.first { it.displayName == "activity_main.xml" }.file
            val parsedLayout = parseXmlForLayoutPreview(layoutFile.readText(Charsets.UTF_8))
            assertTrue(parsedLayout.isSuccess)
            assertEquals("LinearLayout", parsedLayout.getOrNull()?.tag)

            val outZip = File(tempRoot, "demo_export.zip")
            val zipRes = JavaBuilderEngine.exportProjectZip(proj, outZip)
            assertTrue(zipRes.isSuccess && outZip.exists())
            ZipFile(outZip).use { zf ->
                assertTrue(zf.entries().asSequence().any { it.name.endsWith("MainActivity.java") })
                assertTrue(zf.entries().asSequence().any { it.name.endsWith("AndroidManifest.xml") })
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
