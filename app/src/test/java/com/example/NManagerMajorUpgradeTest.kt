package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.niamo.nmanager.ocr.OcrScript
import com.niamo.nmanager.ocr.OfflineOcrEngine
import com.niamo.nmanager.resources.ManifestApplicationInfo
import com.niamo.nmanager.resources.ManifestParsedInfo
import com.niamo.nmanager.security.ArchivePasswordEntry
import com.niamo.nmanager.security.ArchivePasswordVault
import com.niamo.nmanager.security.DexProtectionAuditor
import com.niamo.nmanager.security.VaultKeyProvider
import com.niamo.nmanager.stability.CrashLogManager
import com.niamo.nmanager.ui.theme.NManagerMotion
import com.niamo.nmanager.web.SafeWebAssetHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NManagerMajorUpgradeTest {

    private class InMemoryKeyProvider : VaultKeyProvider {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        override fun getOrCreateKey(): SecretKey = key
    }

    @Test
    fun safeWebAssetHelperBlocksPathTraversalAndServesConfinedFiles() {
        val base = createTempDirectory("nmanager_web_test").toFile()
        try {
            val outside = File(base.parentFile, "secret_${System.nanoTime()}.txt").apply {
                writeText("top-secret")
            }
            val index = File(base, "index.html").apply {
                writeText("<!DOCTYPE html><html><body>OK</body></html>")
            }
            try {
                val allowed = SafeWebAssetHelper.resolveConfinedFile(base, "index.html")
                assertNotNull(allowed)
                assertEquals(index.canonicalPath, allowed!!.canonicalPath)

                val traversal = SafeWebAssetHelper.resolveConfinedFile(base, "../${outside.name}")
                assertNull("Path traversal must be blocked", traversal)

                val resp = SafeWebAssetHelper.interceptLocalAsset(
                    projectDir = base,
                    requestHost = SafeWebAssetHelper.VIRTUAL_ORIGIN_HOST,
                    requestPath = "/../${outside.name}",
                )
                assertNotNull(resp)
                assertEquals(404, resp!!.statusCode)
            } finally {
                outside.delete()
            }
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun safeWebAssetHelperValidatesHtmlAndCreatesStarterProject() {
        val issues = SafeWebAssetHelper.validateHtml("<div><span>missing close")
        assertTrue(issues.any { it.message.contains("DOCTYPE", ignoreCase = true) })
        assertTrue(issues.any { it.message.contains("span", ignoreCase = true) })

        val app = ApplicationProvider.getApplicationContext<Application>()
        val starter = SafeWebAssetHelper.ensureStarterProject(app)
        assertTrue(File(starter, "index.html").isFile)
        assertTrue(File(starter, "about.html").isFile)
        assertTrue(File(starter, "styles.css").isFile)
        assertTrue(File(starter, "app.js").isFile)
    }

    @Test
    fun offlineOcrExposesExactFiveBundledScriptsAndHonestUnsupportedList() {
        val bundled = OcrScript.entries.filter { it.isBundledMlKit }
        assertEquals(5, bundled.size)
        assertTrue(bundled.map { it.name }.containsAll(listOf("LATIN", "CHINESE", "DEVANAGARI", "JAPANESE", "KOREAN")))
        val bengali = OcrScript.entries.firstOrNull { it.name == "BENGALI" }
        assertTrue(bengali != null && !bengali.isBundledMlKit)
        assertTrue(OfflineOcrEngine.unsupportedOfflineScripts.any { it.contains("Arabic") })
    }

    @Test
    fun archivePasswordVaultEncryptsRoundTripsAndRejectsTampering() {
        val dir = createTempDirectory("nmanager_vault_test").toFile()
        try {
            val file = File(dir, "passwords.enc")
            val vault = ArchivePasswordVault(file, InMemoryKeyProvider())
            val entry = ArchivePasswordEntry(
                id = "e1",
                label = "Release Backup",
                archiveName = "backup_2026.7z",
                password = "S3cr3t!Password#42",
                notes = "Main archive",
            )
            val saved = vault.upsert(entry)
            assertTrue("upsert failed: ${saved.exceptionOrNull()}", saved.isSuccess)
            val raw = file.readText()
            assertTrue("Vault must be prefixed and not contain plaintext password", raw.startsWith("NMV1:") && !raw.contains("S3cr3t!Password"))

            val loaded = vault.loadEntries().getOrThrow()
            assertEquals(1, loaded.size)
            assertEquals("S3cr3t!Password#42", loaded.first().password)

            // Tampering must fail GCM authentication
            val tampered = raw.dropLast(4) + "AAAA"
            file.writeText(tampered)
            assertTrue("Tampered ciphertext must fail verification", vault.loadEntries().isFailure)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun dexProtectionAuditorGeneratesTailoredProguardRulesFromManifest() {
        val manifest = ManifestParsedInfo(
            packageName = "com.demo.sample",
            versionCode = 1L,
            versionName = "1.0",
            minSdk = 24,
            targetSdk = 36,
            permissions = listOf("android.permission.INTERNET"),
            activities = listOf("com.demo.sample.MainActivity"),
            services = listOf("com.demo.sample.SyncService"),
            receivers = emptyList(),
            providers = emptyList(),
            xmlText = "",
            applicationInfo = ManifestApplicationInfo(name = "com.demo.sample.SampleApp"),
        )
        val rules = DexProtectionAuditor.generateProguardRules(manifest)
        assertTrue(rules.contains("com.demo.sample.SampleApp"))
        assertTrue(rules.contains("com.demo.sample.MainActivity"))
        assertTrue(rules.contains("com.demo.sample.SyncService"))
        assertTrue(DexProtectionAuditor.generateGradleSnippet().contains("isMinifyEnabled = true"))
    }

    @Test
    fun crashLogManagerRecordsListsClearsAndCleansStaleTempFiles() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        CrashLogManager.clearAllLogs(app)

        val logFile = CrashLogManager.recordThrowableSync(
            app,
            tag = "UNIT_TEST",
            throwable = IllegalStateException("Sample diagnostic failure"),
        )
        assertNotNull(logFile)
        val logs = CrashLogManager.listLogs(app)
        assertEquals(1, logs.size)
        assertTrue(logs.first().title.contains("Sample diagnostic failure"))

        val mem = CrashLogManager.inspectMemory(app)
        assertTrue(mem.maxHeapMb >= 1L)

        val tmpDir = File(app.cacheDir, "picked_tools").apply { mkdirs() }
        val stale = File(tmpDir, "old.tmp").apply {
            writeText("stale")
            setLastModified(System.currentTimeMillis() - 48L * 60L * 60L * 1000L)
        }
        val removed = CrashLogManager.cleanupStaleTempFiles(app, maxAgeMs = 24L * 60L * 60L * 1000L)
        assertTrue(removed >= 1)
        assertTrue(!stale.exists())

        CrashLogManager.clearAllLogs(app)
        assertEquals(0, CrashLogManager.listLogs(app).size)
    }

    @Test
    fun motionHelperRespectsUserReduceSetting() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(NManagerMotion.shouldReduceAnimations(app, userReduceSetting = true))
        val zeroTween = NManagerMotion.fastTween<Float>(reduced = true)
        assertEquals(0, zeroTween.durationMillis)
    }
}
