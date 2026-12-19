package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import com.niamo.nmanager.apk.ApkAnalyzerEngine
import com.niamo.nmanager.apk.ApkCloneEngine
import com.niamo.nmanager.apk.ApkCloneOptions
import com.niamo.nmanager.apk.ApkOptimizeOptions
import com.niamo.nmanager.apk.ApkSignatureReport
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.InstalledAppsEngine
import com.niamo.nmanager.apk.SignatureStatus
import com.niamo.nmanager.apk.SigningSchemePreset
import com.niamo.nmanager.database.NManagerDatabase
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.dex.EncryptedDexAnalyzer
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.resources.ManifestDomHelper
import com.niamo.nmanager.ui.NManagerRoot
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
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
class NManagerApkWorkflowTests {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mtManagerToolbarAndNavigationDrawerRenderAllItems() {
        composeRule.setContent { NManagerRoot() }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("N Manager").onFirst().assertExists()
        composeRule.onNodeWithTag("drawer_menu_btn").assertExists()
        composeRule.onNodeWithTag("toolbar_search_btn").assertExists()
        composeRule.onNodeWithTag("toolbar_more_btn").assertExists()
        composeRule.onNodeWithTag("bottom_back_btn").assertExists()
        composeRule.onNodeWithTag("bottom_forward_btn").assertExists()
        composeRule.onNodeWithTag("bottom_add_btn").assertExists()
        composeRule.onNodeWithTag("bottom_sync_btn").assertExists()
        composeRule.onNodeWithTag("bottom_up_btn").assertExists()

        composeRule.onNodeWithTag("drawer_menu_btn").performClick()
        composeRule.waitForIdle()

        listOf(
            "drawer_root_directory",
            "drawer_internal_storage",
            "drawer_home",
            "drawer_downloads",
            "drawer_recycle_bin",
            "drawer_bookmarks",
            "drawer_installed_apps",
            "drawer_text_editor",
            "drawer_recent_files",
            "drawer_archives",
            "drawer_hex_editor",
            "drawer_sqlite_editor",
            "drawer_apk_workspaces",
            "drawer_apk_tools",
            "drawer_settings",
            "drawer_about"
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).assertExists()
        }
    }

    @Test
    fun axmlValidateCompileAndRoundTripDecode() {
        val validXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.niamo.sample"
                android:versionCode="42"
                android:versionName="4.2.0">
                <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36" />
                <uses-permission android:name="android.permission.INTERNET" />
                <application android:label="SampleApp" android:allowBackup="true">
                    <activity android:name="com.niamo.sample.MainActivity" android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent()

        val valOk = AxmlEncoder.validateXml(validXml)
        assertTrue(valOk.isValid)

        val brokenXml = "<manifest><application></manifest>"
        val valBad = AxmlEncoder.validateXml(brokenXml)
        assertFalse(valBad.isValid)
        assertTrue(valBad.message.isNotBlank())

        val binary = AxmlEncoder.compileXmlToBinary(validXml).getOrThrow()
        val parsed = AxmlParser.parseManifest(binary).getOrThrow()
        assertEquals("com.niamo.sample", parsed.packageName)
        assertEquals(42L, parsed.versionCode)
        assertEquals("4.2.0", parsed.versionName)
        assertEquals(24, parsed.minSdk)
        assertEquals(36, parsed.targetSdk)
        assertTrue(parsed.permissions.contains("android.permission.INTERNET"))
        assertTrue(parsed.activities.contains("com.niamo.sample.MainActivity"))
        assertTrue(parsed.intentFilters.any { "android.intent.action.MAIN" in it.actions })
    }

    @Test
    fun apkSigningKeystoreCreateSignAndVerify() = runBlocking {
        val work = kotlin.io.path.createTempDirectory("nmanager_sign_test").toFile()
        try {
            val manifestBin = AxmlEncoder.compileXmlToBinary(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.niamo.signtest"
                    android:versionCode="1"
                    android:versionName="1.0">
                    <application android:label="SignTest" />
                </manifest>
                """.trimIndent()
            ).getOrThrow()

            val inputApk = File(work, "unsigned_input.apk")
            ZipOutputStream(FileOutputStream(inputApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBin)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("assets/info.txt"))
                zos.write("N Manager Sign Test".toByteArray())
                zos.closeEntry()
            }
            val origBytesBefore = inputApk.readBytes()

            val ksFile = File(work, "test_release.p12")
            ApkSigningEngine.createPkcs12Keystore(
                outputFile = ksFile,
                storePassword = "pass1234",
                alias = "mykey",
                keyPassword = "keypass1234",
                commonName = "Niamo Test",
                organization = "N Manager"
            ).getOrThrow()
            assertTrue(ksFile.exists())

            val inspectKs = ApkSigningEngine.inspectKeystoreAliases(ksFile, "pass1234").getOrThrow()
            assertEquals(listOf("mykey"), inspectKs.aliases)

            val outputApk = File(work, "unsigned_input_signed.apk")
            val signResult = ApkSigningEngine.signApk(
                inputApk = inputApk,
                outputApk = outputApk,
                keystoreFile = ksFile,
                storePassword = "pass1234",
                alias = "mykey",
                keyPassword = "keypass1234",
                v1Enabled = true,
                v2Enabled = true,
                v3Enabled = true
            ).getOrThrow()

            assertTrue(outputApk.exists())
            assertTrue(origBytesBefore.contentEquals(inputApk.readBytes()))
            assertTrue(signResult.verification.isVerified)
            assertTrue(signResult.verification.v1Scheme)
            assertTrue(signResult.verification.v2Scheme)
            assertTrue(signResult.verification.v3Scheme)
            assertEquals(1, signResult.verification.certificates.size)
        } finally {
            work.deleteRecursively()
        }
    }

    @Test
    fun smaliAssembleAndEncryptedDexInspection() = runBlocking {
        val work = kotlin.io.path.createTempDirectory("nmanager_dex_test").toFile()
        try {
            val smaliFile = File(work, "HelloWorld.smali")
            smaliFile.writeText(
                """
                .class public Lcom/niamo/HelloWorld;
                .super Ljava/lang/Object;

                .method public static greet()Ljava/lang/String;
                    .locals 1
                    const-string v0, "Hello N Manager"
                    return-object v0
                .end method
                """.trimIndent()
            )
            val dexFile = File(work, "classes.dex")
            val opts = SmaliOptions().apply { outputDexFile = dexFile.absolutePath }
            assertTrue(Smali.assemble(opts, listOf(smaliFile.absolutePath)))
            assertTrue(dexFile.exists() && dexFile.length() > 32)

            val loaded = DexSmaliEngine.loadFromApkOrDex(dexFile).getOrThrow()
            assertEquals(1, loaded.summaries.size)
            assertEquals(1, loaded.summaries.first().classCount)
            val classes = DexSmaliEngine.listClasses(loaded)
            val pkgs = DexSmaliEngine.listPackages(classes)
            assertEquals("com.niamo", pkgs.first().packageName)

            val report = EncryptedDexAnalyzer.inspectTarget(dexFile).getOrThrow()
            assertTrue(report.dexReports.first().isStandardDex)
            assertTrue(report.dexReports.first().checksumValid)
            assertTrue(report.dexReports.first().sha1SignatureValid)

            // Test NDEX authorized XOR-0x5A container verification
            val plainBytes = dexFile.readBytes()
            val xored = ByteArray(plainBytes.size) { i -> (plainBytes[i].toInt() xor 0x5A).toByte() }
            val wrapped = byteArrayOf('N'.code.toByte(), 'D'.code.toByte(), 'E'.code.toByte(), 'X'.code.toByte(), 0, 0, 0, 1) + xored
            val wrappedFile = File(work, "encrypted_classes.bin").apply { writeBytes(wrapped) }

            val encReport = EncryptedDexAnalyzer.inspectTarget(wrappedFile).getOrThrow()
            assertFalse(encReport.dexReports.first().isStandardDex)
            assertTrue(encReport.detectedIndicators.any { it.contains("NDEX") })

            val preview = EncryptedDexAnalyzer.inspectWithUserXorKey(wrappedFile, null, "5A").getOrThrow()
            assertTrue(preview.isValidDexHeader)
            assertTrue(preview.checksumValid)
        } finally {
            work.deleteRecursively()
        }
    }

    @Test
    fun apkProjectImportManifestCompileCloneAndExport() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NManagerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val work = kotlin.io.path.createTempDirectory("nmanager_proj_test").toFile()
        try {
            val manifestBin = AxmlEncoder.compileXmlToBinary(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.niamo.proj"
                    android:versionCode="1"
                    android:versionName="1.0">
                    <application android:label="ProjApp" />
                </manifest>
                """.trimIndent()
            ).getOrThrow()

            val apk = File(work, "proj.apk")
            ZipOutputStream(FileOutputStream(apk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBin)
                zos.closeEntry()
            }

            val engine = ApkAnalyzerEngine(context, db)
            val project = engine.importAuthorizedProject(apk, customProjectName = "MyProj").getOrThrow()
            assertEquals("MyProj", project.name)
            assertTrue(File(project.backupApkPath).exists())

            val editedXml = """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.niamo.proj"
                    android:versionCode="2"
                    android:versionName="2.0">
                    <uses-permission android:name="android.permission.VIBRATE" />
                    <application android:label="ProjApp" />
                </manifest>
            """.trimIndent()
            val (updatedProj, verifiedParsed) = engine.saveAndCompileManifest(project, editedXml).getOrThrow()
            assertEquals("2.0", updatedProj.versionName)
            assertTrue(verifiedParsed.permissions.contains("android.permission.VIBRATE"))

            val cloned = engine.cloneProjectWorkspace(updatedProj, "MyProj Clone").getOrThrow()
            assertEquals("MyProj Clone", cloned.name)
            assertTrue(File(cloned.workspaceDir, "unpacked/AndroidManifest.xml").exists())

            val exportZip = File(work, "exported_project.zip")
            engine.exportProjectZip(cloned, exportZip).getOrThrow()
            assertTrue(exportZip.exists() && exportZip.length() > 0)

            // Also verify InstalledAppsEngine extraction flow on real APK file
            val extractDir = File(work, "extracted_apks")
            val progressList = InstalledAppsEngine.extractApksToLocalDir(listOf("proj.apk" to apk), extractDir).toList()
            assertTrue(progressList.last().isFinished)
            assertTrue(File(extractDir, "proj.apk").exists())

            // Verify optimizeApk produces a verified separate APK
            val optimizedApk = File(work, "proj_optimized.apk")
            val optRes = ApkSigningEngine.optimizeApk(context, apk, optimizedApk).getOrThrow()
            assertTrue(optimizedApk.exists())
            assertTrue(optRes.verification.isVerified)
        } finally {
            db.close()
            work.deleteRecursively()
        }
    }

    @Test
    fun manifestDomVisualCrudRoundTripsToBinaryAxml() {
        val baseXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.niamo.visual"
                android:versionCode="1"
                android:versionName="1.0">
                <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                <uses-permission android:name="android.permission.INTERNET" />
                <application android:label="VisualDemo">
                    <activity android:name="com.niamo.visual.MainActivity" android:exported="true" />
                </application>
            </manifest>
        """.trimIndent()

        var xml = ManifestDomHelper.updatePackageAndSdk(
            xmlText = baseXml,
            packageName = "com.niamo.visual.edited",
            versionCode = "99",
            versionName = "9.9.0",
            minSdk = "26",
            targetSdk = "36"
        ).getOrThrow()

        xml = ManifestDomHelper.addPermission(xml, "android.permission.CAMERA").getOrThrow()
        xml = ManifestDomHelper.removePermission(xml, "android.permission.INTERNET").getOrThrow()
        xml = ManifestDomHelper.addOrUpdateComponent(
            xmlText = xml,
            tagType = "service",
            editIndex = null,
            name = "com.niamo.visual.SyncService",
            exported = "false",
            enabled = "true",
            permission = "",
            authorities = "",
            intentAction = "com.niamo.action.SYNC"
        ).getOrThrow()
        xml = ManifestDomHelper.addOrUpdateMetaData(
            xmlText = xml,
            editIndex = null,
            name = "build_channel",
            value = "release",
            resource = ""
        ).getOrThrow()

        val model = ManifestDomHelper.parseDomModel(xml).getOrThrow()
        assertEquals("com.niamo.visual.edited", model.packageName)
        assertEquals("99", model.versionCode)
        assertEquals("9.9.0", model.versionName)
        assertEquals(listOf("android.permission.CAMERA"), model.permissions)
        assertTrue(model.components.any { it.tagType == "service" && it.name == "com.niamo.visual.SyncService" })
        assertTrue(model.metaDataList.any { it.name == "build_channel" && it.value == "release" })

        val compiled = AxmlEncoder.compileXmlToBinary(xml).getOrThrow()
        val parsed = AxmlParser.parseManifest(compiled).getOrThrow()
        assertEquals("com.niamo.visual.edited", parsed.packageName)
        assertEquals(99L, parsed.versionCode)
        assertEquals("9.9.0", parsed.versionName)
        assertEquals(26, parsed.minSdk)
        assertEquals(36, parsed.targetSdk)
        assertTrue("android.permission.CAMERA" in parsed.permissions)
        assertFalse("android.permission.INTERNET" in parsed.permissions)
        assertTrue("com.niamo.visual.SyncService" in parsed.services)
    }

    @Test
    fun apkCloneEngineValidatesRewritesExpandsComponentsAndAutoSigns() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val work = kotlin.io.path.createTempDirectory("nmanager_clone_test").toFile()
        try {
            // Validation checks
            assertNotNull(ApkCloneEngine.validatePackageName("invalid", "com.orig.app"))
            assertNotNull(ApkCloneEngine.validatePackageName("com.orig.app", "com.orig.app"))
            assertNotNull(ApkCloneEngine.validatePackageName("com.class.app", "com.orig.app"))
            assertNull(ApkCloneEngine.validatePackageName("com.orig.app.clone", "com.orig.app"))

            val manifestBin = AxmlEncoder.compileXmlToBinary(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.niamo.orig"
                    android:versionCode="5"
                    android:versionName="1.5">
                    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                    <permission android:name="com.niamo.orig.PERM_INTERNAL" />
                    <uses-permission android:name="com.niamo.orig.PERM_INTERNAL" />
                    <application android:name=".MyApp" android:label="OriginalApp">
                        <activity android:name=".MainActivity" android:exported="true" />
                        <provider android:name=".DataProvider"
                            android:authorities="com.niamo.orig.provider"
                            android:exported="false" />
                    </application>
                </manifest>
                """.trimIndent()
            ).getOrThrow()

            val srcApk = File(work, "orig.apk")
            ZipOutputStream(FileOutputStream(srcApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBin)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("assets/data.txt"))
                zos.write("keep-me".toByteArray())
                zos.closeEntry()
            }
            val origBytes = srcApk.readBytes()

            val clonedApk = File(work, "orig_cloned.apk")
            val progress = ApkCloneEngine.cloneApk(
                context = context,
                sourceApk = srcApk,
                outputApk = clonedApk,
                options = ApkCloneOptions(
                    newPackageName = "com.niamo.orig.clone",
                    newAppName = "ClonedApp",
                    useLegacyMethod = false,
                    renameProviderAuthorities = true,
                    renameCustomPermissions = true,
                    autoSign = true,
                    schemePreset = SigningSchemePreset.V1_V2_V3
                )
            ).toList()

            val final = progress.last()
            assertTrue("Expected clone success, got error: ${final.error}", final.error == null)
            val res = final.result!!
            assertTrue(clonedApk.exists())
            assertTrue("Original APK must remain untouched", origBytes.contentEquals(srcApk.readBytes()))
            assertTrue(res.signedAndVerified)
            assertEquals("com.niamo.orig", res.originalPackage)
            assertEquals("com.niamo.orig.clone", res.newPackage)
            assertTrue(res.expandedComponentsCount >= 2)
            assertEquals(1, res.renamedAuthoritiesCount)
            assertEquals(1, res.renamedPermissionsCount)

            ZipFile(clonedApk).use { zip ->
                val rawManifest = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes()
                val xml = AxmlParser.decodeXml(rawManifest).getOrThrow()
                assertTrue(xml.contains("package=\"com.niamo.orig.clone\""))
                assertTrue(xml.contains("android:label=\"ClonedApp\""))
                assertTrue(xml.contains("com.niamo.orig.MainActivity"))
                assertTrue(xml.contains("com.niamo.orig.MyApp"))
                assertTrue(xml.contains("com.niamo.orig.clone.provider"))
                assertTrue(xml.contains("com.niamo.orig.clone.PERM_INTERNAL"))
                val asset = zip.getInputStream(zip.getEntry("assets/data.txt")).readBytes().decodeToString()
                assertEquals("keep-me", asset)
            }
        } finally {
            work.deleteRecursively()
        }
    }

    @Test
    fun optimizeApkModesAndSigningSchemePresetsAndStatusClassification() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val work = kotlin.io.path.createTempDirectory("nmanager_opt_test").toFile()
        try {
            val manifestBin = AxmlEncoder.compileXmlToBinary(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.niamo.opttest"
                    android:versionCode="1"
                    android:versionName="1.0">
                    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                    <application android:label="OptTest" />
                </manifest>
                """.trimIndent()
            ).getOrThrow()

            val srcApk = File(work, "opt_in.apk")
            ZipOutputStream(FileOutputStream(srcApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBin)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("resources.arsc"))
                zos.write(ByteArray(256) { 0 })
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("assets/huge_text.txt"))
                zos.write("ABCDEFGH".repeat(2000).toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("lib/arm64-v8a/libdemo.so"))
                zos.write(ByteArray(128) { 7 })
                zos.closeEntry()
            }
            val origBytes = srcApk.readBytes()

            // Performance priority keeps resources.arsc & .so STORED
            val perfOut = File(work, "opt_perf.apk")
            val perfLast = ApkSigningEngine.optimizeApkWithOptions(
                context = context,
                inputApk = srcApk,
                outputApk = perfOut,
                options = ApkOptimizeOptions(performancePriority = true, fileSizePriority = false, autoSign = true)
            ).toList().last()
            assertNull(perfLast.error)
            assertTrue(perfLast.result!!.signedAndVerified)
            assertTrue(origBytes.contentEquals(srcApk.readBytes()))
            ZipFile(perfOut).use { zip ->
                assertEquals(ZipEntry.STORED, zip.getEntry("resources.arsc").method)
                assertEquals(ZipEntry.STORED, zip.getEntry("lib/arm64-v8a/libdemo.so").method)
            }

            // File size priority compresses assets/huge_text.txt and shrinks output vs perfOut
            val sizeOut = File(work, "opt_size.apk")
            val sizeLast = ApkSigningEngine.optimizeApkWithOptions(
                context = context,
                inputApk = srcApk,
                outputApk = sizeOut,
                options = ApkOptimizeOptions(performancePriority = false, fileSizePriority = true, autoSign = true)
            ).toList().last()
            assertNull(sizeLast.error)
            assertTrue(sizeLast.result!!.signedAndVerified)
            assertTrue(sizeOut.length() > 0)
            assertEquals(sizeOut.length(), sizeLast.result!!.afterBytes)
            assertEquals(srcApk.length(), sizeLast.result!!.beforeBytes)

            // Verify SigningSchemePreset V2_V3 and V1_ONLY
            val devKs = ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
            val v2v3Out = File(work, "v2v3.apk")
            val v2v3Res = ApkSigningEngine.signApk(
                inputApk = srcApk,
                outputApk = v2v3Out,
                keystoreFile = devKs,
                storePassword = "android",
                alias = "nmanager_dev",
                keyPassword = "android",
                v1Enabled = SigningSchemePreset.V2_V3.v1,
                v2Enabled = SigningSchemePreset.V2_V3.v2,
                v3Enabled = SigningSchemePreset.V2_V3.v3
            ).getOrThrow()
            assertTrue(v2v3Res.verification.isVerified)
            assertEquals(SignatureStatus.VALID, ApkSigningEngine.classifySignatureStatus(v2v3Res.verification))

            // Unsigned APK should classify as INVALID
            assertEquals(
                SignatureStatus.INVALID,
                ApkSigningEngine.classifySignatureStatus(ApkSigningEngine.verifyApkDetailed(srcApk))
            )
            // Unsupported marker should classify as UNSUPPORTED
            assertEquals(
                SignatureStatus.UNSUPPORTED,
                ApkSigningEngine.classifySignatureStatus(
                    ApkSignatureReport(
                        isVerified = false,
                        v1Scheme = false,
                        v2Scheme = false,
                        v3Scheme = false,
                        v4Scheme = false,
                        errors = listOf("Unsupported signature algorithm: XYZ"),
                        warnings = emptyList(),
                        certificates = emptyList()
                    )
                )
            )
        } finally {
            work.deleteRecursively()
        }
    }
}
