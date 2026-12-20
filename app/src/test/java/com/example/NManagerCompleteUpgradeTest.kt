package com.example

import android.content.Context
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.apk.ApkValidationAndDiagnosticsEngine
import com.niamo.nmanager.apk.ApkZipAligner
import com.niamo.nmanager.apk.SelfSignedCertGenerator
import com.niamo.nmanager.builder.NBuilderEngine
import com.niamo.nmanager.builder.NBuilderOutputKind
import com.niamo.nmanager.ocr.OfflineOcrEngine
import com.niamo.nmanager.performance.PerformanceMonitor
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NManagerCompleteUpgradeTest {

    @Test
    fun selfSignedCertUsesGeneralizedTimeForYear2050Plus() {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val cert = SelfSignedCertGenerator.generate("CN=NManagerTest,O=Niamo,C=US", kpg.generateKeyPair())
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = cert.notAfter }
        // Must be ~25 years in the future (2050+), NOT misinterpreted as 1950/1951!
        assertTrue("Expected expiry year >= 2049, got ${cal.get(Calendar.YEAR)}", cal.get(Calendar.YEAR) >= 2049)
        cert.checkValidity()
    }

    @Test
    fun alignedZipWriterAlignsResourcesArscAndStripsLegacyMetaInf() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val raw = File(ctx.cacheDir, "align_src.apk")
        val aligned = File(ctx.cacheDir, "align_out.apk")
        try {
            ZipOutputStream(FileOutputStream(raw)).use { zos ->
                zos.putNextEntry(ZipEntry("META-INF/CERT.SF"))
                zos.write("legacy".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("META-INF/CERT.RSA"))
                zos.write("legacy-sig".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(ByteArray(37) { 1 })
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("resources.arsc"))
                zos.write(ByteArray(128) { 2 })
                zos.closeEntry()
            }

            ApkZipAligner.copyAlignedStrippedApk(raw, aligned)

            ZipFile(aligned).use { z ->
                assertNull("Legacy CERT.SF must be stripped", z.getEntry("META-INF/CERT.SF"))
                assertNull("Legacy CERT.RSA must be stripped", z.getEntry("META-INF/CERT.RSA"))
                val arsc = z.getEntry("resources.arsc")
                assertNotNull(arsc)
                assertEquals(ZipEntry.STORED, arsc!!.method)
            }
            val offset = ApkZipAligner.inspectEntryDataOffset(aligned, "resources.arsc")
            assertNotNull("Expected valid data offset for resources.arsc", offset)
            assertEquals("resources.arsc must be 4-byte aligned", 0L, offset!! % 4L)
        } finally {
            raw.delete()
            aligned.delete()
        }
    }

    @Test
    fun elf16KbAlignmentDetectionWorksForArm64PtLoad() {
        val buf = ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN)
        // ELF64 magic + class=2 (64-bit) + data=1 (LE)
        buf.put(0, 0x7F)
        buf.put(1, 'E'.code.toByte())
        buf.put(2, 'L'.code.toByte())
        buf.put(3, 'F'.code.toByte())
        buf.put(4, 2)
        buf.put(5, 1)
        buf.putLong(32, 64L) // e_phoff
        buf.putShort(54, 56) // e_phentsize
        buf.putShort(56, 1) // e_phnum
        // Program header at offset 64: PT_LOAD (1), p_align = 16384
        buf.putInt(64, 1)
        buf.putLong(64 + 48, 16384L)
        assertTrue(ApkZipAligner.requires16KbAlignment(buf.array()))

        // Change p_align to 4096
        buf.putLong(64 + 48, 4096L)
        assertFalse(ApkZipAligner.requires16KbAlignment(buf.array()))
    }

    @Test
    fun installStatusExplainerReturnsActionableErrorSolutions() {
        val conflict = ApkValidationAndDiagnosticsEngine.explainInstallStatus(
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            "INSTALL_FAILED_UPDATE_INCOMPATIBLE"
        )
        assertFalse(conflict.success)
        assertNotNull(conflict.solution)
        assertTrue(conflict.androidErrorCode.contains("INCOMPATIBLE") || conflict.message.contains("conflict", ignoreCase = true))

        val incompat = ApkValidationAndDiagnosticsEngine.explainInstallStatus(
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            "INSTALL_FAILED_NO_MATCHING_ABIS"
        )
        assertFalse(incompat.success)
        assertNotNull(incompat.solution)
    }

    @Test
    fun offlineOcrBengaliModelReportsHonestUnavailableState() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val status = OfflineOcrEngine.inspectBengaliModel(ctx)
        assertFalse("ben.traineddata should not be falsely reported as installed", status.isPresent)
        assertFalse("Native Tesseract runtime is not bundled in this build", status.runtimeAvailable)
        assertTrue(status.note.contains("ML Kit", ignoreCase = true))
    }

    @Test
    fun nBuilderBlocksZipSlipAndExportsValidGradleProjectZip() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()

        // Package validation
        assertNotNull(NBuilderEngine.validatePackageName("invalid"))
        assertNotNull(NBuilderEngine.validatePackageName("com.class.app"))
        assertNull(NBuilderEngine.validatePackageName("com.niamo.webapp"))

        // Zip-Slip attack archive must be rejected
        val maliciousZip = File(ctx.cacheDir, "evil_slip.zip")
        try {
            ZipOutputStream(FileOutputStream(maliciousZip)).use { zos ->
                zos.putNextEntry(ZipEntry("../escape.txt"))
                zos.write("nope".toByteArray())
                zos.closeEntry()
            }
            val slipRes = NBuilderEngine.importZipFile(ctx, maliciousZip, "Evil", "com.test.evil")
            assertTrue("Zip-Slip entry must fail import", slipRes.isFailure)
        } finally {
            maliciousZip.delete()
        }

        // Create & build project in honest source-export mode (no fake APK!)
        val proj = NBuilderEngine.createNewProject(
            context = ctx,
            appName = "Sample Web App",
            packageName = "com.niamo.sampleweb",
            versionName = "1.2.0",
            versionCode = 3
        ).getOrThrow()

        try {
            val finalProgress = NBuilderEngine.buildProject(ctx, proj).last()
            assertTrue(finalProgress.isFinished)
            val result = finalProgress.result
            assertNotNull(result)
            assertEquals(NBuilderOutputKind.GRADLE_PROJECT_ZIP, result!!.outputKind)
            assertTrue(result.outputFile.exists())
            assertTrue(result.outputFile.name.endsWith(".zip"))
            assertTrue(result.verified)

            ZipFile(result.outputFile).use { z ->
                assertNotNull(z.getEntry("app/src/main/AndroidManifest.xml"))
                assertNotNull(z.getEntry("app/src/main/assets/www/index.html"))
                assertNotNull(z.getEntry(".github/workflows/build.yml"))
                val manifest = z.getInputStream(z.getEntry("app/src/main/AndroidManifest.xml")).bufferedReader().readText()
                assertFalse("Offline-only app should not request INTERNET permission", manifest.contains("android.permission.INTERNET"))
            }
        } finally {
            NBuilderEngine.deleteProject(proj)
        }
    }

    @Test
    fun performanceMonitorTracksScreenAndBuildFlagCleanly() {
        PerformanceMonitor.resetStatistics()
        PerformanceMonitor.resetHistory()
        PerformanceMonitor.onScreenChanged("N Builder")
        assertEquals("N Builder", PerformanceMonitor.snapshot.value.activeScreen)
        PerformanceMonitor.setBuildingApk(true)
        assertTrue(PerformanceMonitor.isBuildingApk())
        PerformanceMonitor.setBuildingApk(false)
        assertFalse(PerformanceMonitor.isBuildingApk())
    }
}
