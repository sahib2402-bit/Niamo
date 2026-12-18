package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.security.AppProtectionEngine
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.settings.ThemeCatalog
import com.niamo.nmanager.settings.colorToHexString
import com.niamo.nmanager.settings.colorToHsl
import com.niamo.nmanager.settings.hslToColor
import com.niamo.nmanager.settings.parseHexColor
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NManagerSettingsAndProtectionTests {

    @Test
    fun themeCatalogHasAtLeast30UniqueThemes() {
        val themes = ThemeCatalog.allThemes
        assertTrue("Expected at least 30 themes, got ${themes.size}", themes.size >= 30)
        assertEquals(themes.size, themes.map { it.id }.toSet().size)
        assertNotNull(themes.firstOrNull { it.id == "arctic_white" })
        assertNotNull(themes.firstOrNull { it.id == "amoled_black" })
        assertNotNull(themes.firstOrNull { it.id == "dark_carbon" })
    }

    @Test
    fun launcherIconCatalogHas12UniqueLogosAndAliases() {
        val logos = LauncherIconCatalog.logos
        assertTrue("Expected at least 12 logos, got ${logos.size}", logos.size >= 12)
        assertEquals(logos.size, logos.map { it.id }.toSet().size)
        assertEquals(logos.size, logos.map { it.aliasClassName }.toSet().size)
        assertEquals(logos.size, logos.map { it.drawableRes }.toSet().size)
    }

    @Test
    fun colorHexAndHslRoundTripWorks() {
        val parsed = parseHexColor("#FFF000")
        assertNotNull(parsed)
        assertEquals("#FFF000", colorToHexString(parsed!!))
        val (h, s, l) = colorToHsl(parsed)
        val back = hslToColor(h, s, l)
        assertEquals("#FFF000", colorToHexString(back))
    }

    @Test
    fun pinHashIsDeterministicAndNonPlaintext() {
        val pin = "482910"
        val h1 = SettingsPreferencesRepository.hashPin(pin)
        val h2 = SettingsPreferencesRepository.hashPin(pin)
        assertEquals(h1, h2)
        assertNotEquals(pin, h1)
        assertEquals(64, h1.length)
        assertNotEquals(h1, SettingsPreferencesRepository.hashPin("482911"))
    }

    @Test
    fun aesGcmEncryptionRoundTripAndWrongKeyRejection() {
        val salt = ByteArray(16) { it.toByte() }
        val key = AppProtectionEngine.deriveAesKey("StrongPass123!", salt)
        val wrongKey = AppProtectionEngine.deriveAesKey("WrongPass999!", salt)
        val payload = "N Manager Secret Asset Content".toByteArray(Charsets.UTF_8)

        val encrypted = AppProtectionEngine.encryptAesGcm(payload, key)
        assertFalse(payload.contentEquals(encrypted))

        val decrypted = AppProtectionEngine.decryptAesGcm(encrypted, key)
        assertArrayEquals(payload, decrypted)

        val failed = runCatching { AppProtectionEngine.decryptAesGcm(encrypted, wrongKey) }
        assertTrue(failed.isFailure)
    }

    @Test
    fun dexVaultAssetsEncryptionAndNEncryptionSuiteWork() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = kotlin.io.path.createTempDirectory("nmanager_protect").toFile()
        try {
            val sampleApk = createSampleApk(File(dir, "sample.apk"))
            val origBytes = sampleApk.readBytes()

            val analysis = AppProtectionEngine.analyzeApk(sampleApk).getOrThrow()
            assertEquals("com.niamo.protectsample", analysis.packageName)
            assertEquals(1, analysis.dexFiles.size)
            assertEquals(2, analysis.assetFiles.size)

            // 1. DEX Vault
            val vaultOut = File(dir, "sample_dex.ndexenc")
            val dexFinal = AppProtectionEngine.encryptDexVault(
                context = context,
                sourceApk = sampleApk,
                selectedDexPaths = setOf("classes.dex"),
                passphrase = "VaultPassword42",
                outputVaultFile = vaultOut
            ).toList().last()
            assertTrue(dexFinal.error == null)
            assertTrue(dexFinal.report?.integrityVerified == true)
            assertTrue(vaultOut.exists())
            ZipFile(vaultOut).use { z ->
                assertNotNull(z.getEntry("manifest.json"))
                assertNotNull(z.getEntry("vault/classes.dex.nenc"))
            }

            // 2. Assets Encryption inside rebuilt signed APK
            val assetApkOut = File(dir, "sample_assets_protected.apk")
            val assetFinal = AppProtectionEngine.encryptApkAssets(
                context = context,
                sourceApk = sampleApk,
                selectedAssetPaths = setOf("assets/config.json"),
                passphrase = "AssetPassword42",
                outputApk = assetApkOut,
                autoSign = true
            ).toList().last()
            assertTrue("Asset encryption failed: ${assetFinal.error}", assetFinal.error == null)
            assertTrue(assetFinal.report?.integrityVerified == true)
            assertTrue(assetFinal.report?.signatureVerified == true)
            assertTrue(assetApkOut.exists())
            assertTrue(assetFinal.report?.helperSnippetFile?.exists() == true)
            val verifyRes = ApkSigningEngine.verifyApkDetailed(assetApkOut)
            assertTrue("Rebuilt APK signature must verify", verifyRes.isVerified)

            // 3. N Encryption suite
            val suiteOut = File(dir, "sample_nprotected.apk")
            val suiteFinal = AppProtectionEngine.runNEncryptionSuite(
                context = context,
                sourceApk = sampleApk,
                outputApk = suiteOut,
                passphrase = "SuitePassword42",
                encryptAssets = true,
                vaultDexFiles = true,
                optimizeResources = true,
                autoSign = true
            ).toList().last()
            assertTrue("N Encryption failed: ${suiteFinal.error}", suiteFinal.error == null)
            assertTrue(suiteFinal.report?.integrityVerified == true)
            assertTrue(suiteFinal.report?.signatureVerified == true)
            assertTrue(suiteFinal.report?.secondaryVaultFile?.exists() == true)
            assertTrue(suiteOut.exists())

            // Original APK must stay byte-for-byte intact
            assertArrayEquals(origBytes, sampleApk.readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun createSampleApk(outFile: File): File {
        val manifestXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.niamo.protectsample"
                android:versionCode="1"
                android:versionName="1.0">
                <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                <application android:label="ProtectSample" />
            </manifest>
        """.trimIndent()
        val compiledManifest = AxmlEncoder.compileXmlToBinary(manifestXml).getOrThrow()
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(compiledManifest)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("dex\n035\u0000SAMPLE_DEX_BYTES_1234567890".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("assets/config.json"))
            zos.write("{\"api\":\"local\",\"mode\":\"offline\"}".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("assets/notes.txt"))
            zos.write("Plaintext asset preserved when unselected.".toByteArray())
            zos.closeEntry()
        }
        return outFile
    }
}
