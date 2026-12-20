package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.protection.BuildStepStatus
import com.niamo.nmanager.protection.ElfNativeLibraryInspector
import com.niamo.nmanager.protection.NDex2CEngine
import com.niamo.nmanager.protection.NProtectionHistoryRecord
import com.niamo.nmanager.protection.NProtectionHistoryStore
import com.niamo.nmanager.protection.NProtectionModuleId
import com.niamo.nmanager.protection.NResourceProtectionEngine
import com.niamo.nmanager.protection.NStringProtectionEngine
import com.niamo.nmanager.protection.NVmpEngineRegistry
import com.niamo.nmanager.protection.ProtectionFeatureStatus
import com.niamo.nmanager.protection.ProtectionStepOutcome
import com.niamo.nmanager.protection.R8ObfuscatorEngine
import com.niamo.nmanager.resources.ManifestApplicationInfo
import com.niamo.nmanager.resources.ManifestParsedInfo
import com.niamo.nmanager.security.VaultKeyProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NProtectionEngineUpgradeTest {

    private class TestKeyProvider : VaultKeyProvider {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        override fun getOrCreateKey(): SecretKey = key
    }

    private fun buildSyntheticElf64(eMachine: Int, ptLoadAlign: Long): ByteArray {
        val bytes = ByteArray(128)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // 64-bit
        bytes[5] = 1 // little-endian
        buf.putShort(18, eMachine.toShort())
        buf.putLong(32, 64L) // e_phoff
        buf.putShort(54, 56.toShort()) // e_phentsize
        buf.putShort(56, 1.toShort()) // e_phnum
        buf.putInt(64, 1) // PT_LOAD
        buf.putLong(64 + 48, ptLoadAlign) // p_align
        return bytes
    }

    @Test
    fun elfInspectorValidatesArchAbiMismatchAnd16KbAlignment() {
        val arm64Aligned = buildSyntheticElf64(eMachine = 183, ptLoadAlign = 16384L)
        val r1 = ElfNativeLibraryInspector.inspectBytes("lib/arm64-v8a/libcore.so", "arm64-v8a", arm64Aligned)
        assertTrue(r1.isValidElf)
        assertEquals(64, r1.elfBits)
        assertTrue(r1.abiMatchesFolder)
        assertTrue(r1.pageAligned16Kb)

        val arm64Unaligned = buildSyntheticElf64(eMachine = 183, ptLoadAlign = 4096L)
        val r2 = ElfNativeLibraryInspector.inspectBytes("lib/arm64-v8a/libold.so", "arm64-v8a", arm64Unaligned)
        assertTrue(r2.isValidElf)
        assertFalse(r2.pageAligned16Kb)
        assertTrue(r2.warning.orEmpty().contains("16KB"))

        val wrongFolder = ElfNativeLibraryInspector.inspectBytes("lib/armeabi-v7a/libcore.so", "armeabi-v7a", arm64Aligned)
        assertFalse(wrongFolder.abiMatchesFolder)
        assertTrue(wrongFolder.warning.orEmpty().contains("ABI mismatch"))

        val invalid = ElfNativeLibraryInspector.inspectBytes("lib/arm64-v8a/libfake.so", "arm64-v8a", "not-an-elf".toByteArray())
        assertFalse(invalid.isValidElf)
    }

    @Test
    fun resourceProtectionDetectsSensitiveDuplicatesAndVerifiesManifest() {
        val dir = createTempDirectory("nprot_res_test").toFile()
        try {
            val apk = File(dir, "sample.apk")
            val dupBytes = ByteArray(256) { 0x42 }
            ZipOutputStream(FileOutputStream(apk)).use { zos ->
                zos.putNextEntry(ZipEntry("assets/api_config.json"))
                zos.write("{\"env\":\"prod\"}".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("res/raw/dup_a.bin"))
                zos.write(dupBytes)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("res/raw/dup_b.bin"))
                zos.write(dupBytes)
                zos.closeEntry()
            }
            val report = NResourceProtectionEngine.analyzeApkResources(apk, emptySet())
            assertEquals(2, report.totalResCount)
            assertEquals(1, report.totalAssetCount)
            assertEquals(1, report.sensitiveAssets.size)
            assertEquals(1, report.duplicateGroups.size)

            val verifyOk = NResourceProtectionEngine.verifyAssetsAgainstManifest(apk, report.integrityManifestJson)
            assertTrue(verifyOk.isValid)

            val tamperedApk = File(dir, "tampered.apk")
            ZipOutputStream(FileOutputStream(tamperedApk)).use { zos ->
                zos.putNextEntry(ZipEntry("assets/api_config.json"))
                zos.write("{\"env\":\"evil\"}".toByteArray())
                zos.closeEntry()
            }
            val verifyFail = NResourceProtectionEngine.verifyAssetsAgainstManifest(tamperedApk, report.integrityManifestJson)
            assertFalse(verifyFail.isValid)
            assertEquals(1, verifyFail.mismatchedPaths.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun stringProtectionEncryptsWithGcmRoundTripsAndRejectsCorruption() {
        val dir = createTempDirectory("nprot_str_test").toFile()
        try {
            val file = File(dir, "secrets.nscfg")
            val engine = NStringProtectionEngine(TestKeyProvider())
            val res = engine.encryptAndVerify(file, mapOf("API_KEY" to "super-secret-value")).getOrThrow()
            assertTrue(res.roundTripVerified)
            val blob = file.readText()
            assertTrue(blob.startsWith("NSCFG1:") && !blob.contains("super-secret-value"))

            val decoded = engine.decryptAndValidate(file).getOrThrow()
            assertEquals("super-secret-value", decoded["API_KEY"])

            file.writeText(blob.dropLast(4) + "ZZZZ")
            assertTrue(engine.decryptAndValidate(file).isFailure)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun r8ObfuscatorParsesMappingFileAndGeneratesSafeKeepRules() {
        val dir = createTempDirectory("nprot_r8_test").toFile()
        try {
            val mapping = File(dir, "mapping.txt").apply {
                writeText(
                    """
                    # compiler: R8
                    com.demo.MainActivity -> com.demo.MainActivity:
                        void onCreate(android.os.Bundle) -> onCreate
                    com.demo.SecretHelper -> a.a:
                        int computeScore(int) -> a
                    """.trimIndent(),
                )
            }
            val parsed = R8ObfuscatorEngine.parseMappingFile(mapping).getOrThrow()
            assertEquals(2, parsed.totalClasses)
            assertEquals(1, parsed.obfuscatedClasses)
            assertEquals(50, parsed.classObfuscationPercent)
            assertEquals(2, parsed.totalMembers)
            assertEquals(1, parsed.obfuscatedMembers)

            val manifest = ManifestParsedInfo(
                packageName = "com.demo",
                versionCode = 2L,
                versionName = "2.0",
                minSdk = 24,
                targetSdk = 36,
                permissions = emptyList(),
                activities = listOf("com.demo.MainActivity"),
                services = emptyList(),
                receivers = emptyList(),
                providers = emptyList(),
                xmlText = "",
                applicationInfo = ManifestApplicationInfo(name = "com.demo.DemoApp"),
            )
            val rules = R8ObfuscatorEngine.generateProguardRules(R8ObfuscatorEngine.presetConfig("Advanced"), manifest, listOf("com.demo.ReflectTarget"))
            assertTrue(rules.contains("com.demo.DemoApp"))
            assertTrue(rules.contains("com.demo.MainActivity"))
            assertTrue(rules.contains("com.demo.ReflectTarget"))
            assertTrue(rules.contains("native <methods>"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun dex2cAndVmpReportHonestStatusesAndScaffold() {
        assertEquals(ProtectionFeatureStatus.REQUIRES_EXTERNAL_TOOLCHAIN, NProtectionModuleId.DEX2C.status)
        assertEquals(ProtectionFeatureStatus.NOT_AVAILABLE, NProtectionModuleId.VMP.status)
        assertEquals(9, NProtectionModuleId.entries.size)

        val scaffold = NDex2CEngine.generateScaffold("com.niamo.demo")
        assertTrue(scaffold.cmakeLists.contains("max-page-size=16384"))
        assertTrue(scaffold.cppBridge.contains("Java_com_niamo_demo_NDex2CBridge_nativeChecksum"))

        val vmp = NVmpEngineRegistry.inspectCompatibility(null)
        assertFalse(vmp.engineInstalled)
        assertEquals("VMP Engine Not Installed", vmp.statusMessage)
    }

    @Test
    fun historyStorePersistsAndExportsTxtAndJsonReports() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rec = NProtectionHistoryRecord(
            id = "rec-test-1",
            timestampMillis = System.currentTimeMillis(),
            modeName = "Basic Protection",
            sourceApkName = "demo.apk",
            outputApkName = "demo_basic.apk",
            outputApkPath = "/tmp/demo_basic.apk",
            originalSizeBytes = 1000L,
            protectedSizeBytes = 1050L,
            originalDexCount = 1,
            protectedDexCount = 1,
            originalDebugClasses = 10,
            protectedDebugClasses = 0,
            nativeLibCount = 2,
            signatureVerified = true,
            signatureSchemes = "v1+v2+v3",
            overallSuccess = true,
            steps = listOf(ProtectionStepOutcome("Verify", BuildStepStatus.PASS, "OK")),
            reportFilePath = "",
        )
        NProtectionHistoryStore.appendRecord(app, rec)
        val loaded = NProtectionHistoryStore.loadHistory(app)
        assertTrue(loaded.any { it.id == "rec-test-1" })

        val (txt, json) = NProtectionHistoryStore.exportReportFiles(app, rec)
        assertTrue(txt.isFile && txt.readText().contains("BEFORE / AFTER COMPARISON"))
        assertTrue(json.isFile && json.readText().contains("v1+v2+v3"))
    }
}
