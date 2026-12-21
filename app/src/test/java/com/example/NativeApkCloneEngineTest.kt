package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import com.niamo.nmanager.apk.ApkCloneEngine
import com.niamo.nmanager.apk.ApkCloneOptions
import com.niamo.nmanager.apk.ApkZipAligner
import com.niamo.nmanager.apk.CloneCheckStatus
import com.niamo.nmanager.apk.SigningSchemePreset
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NativeApkCloneEngineTest {

    private fun assembleSmaliToDex(workDir: File, smaliSource: String): ByteArray {
        val smaliDir = File(workDir, "smali_${System.nanoTime()}").apply { mkdirs() }
        val smaliFile = File(smaliDir, "MainActivity.smali").apply { writeText(smaliSource) }
        val outDex = File(workDir, "out_${System.nanoTime()}.dex")
        val opts = SmaliOptions().apply {
            outputDexFile = outDex.absolutePath
            apiLevel = 24
        }
        assertTrue("Smali assembly should succeed", Smali.assemble(opts, listOf(smaliFile.absolutePath)))
        return outDex.readBytes()
    }

    private fun buildRichSampleApk(workDir: File, name: String = "sample.apk"): File {
        val manifestBin = AxmlEncoder.compileXmlToBinary(
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.example.original"
                android:versionCode="10"
                android:versionName="2.1.0">
                <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
                <permission android:name="com.example.original.PERM_SYNC" />
                <uses-permission android:name="com.example.original.PERM_SYNC" />
                <application
                    android:name=".MyApp"
                    android:label="InShot"
                    android:process="com.example.original"
                    android:taskAffinity="com.example.original">
                    <activity android:name=".MainActivity" android:exported="true" android:taskAffinity="com.example.original.home" />
                    <activity-alias android:name=".LauncherAlias" android:targetActivity=".MainActivity" android:exported="true" />
                    <service android:name=".SyncService" android:process="com.example.original:sync" android:permission="com.example.original.PERM_SYNC" />
                    <receiver android:name=".BootReceiver" android:exported="false" />
                    <provider
                        android:name=".DataProvider"
                        android:authorities="com.example.original.provider;com.example.original.files"
                        android:readPermission="com.example.original.PERM_SYNC"
                        android:exported="false" />
                </application>
            </manifest>
            """.trimIndent()
        ).getOrThrow()

        val syncXmlBin = AxmlEncoder.compileXmlToBinary(
            """
            <sync-adapter xmlns:android="http://schemas.android.com/apk/res/android"
                android:contentAuthority="com.example.original.provider"
                android:accountType="com.example.original"
                android:userVisible="true" />
            """.trimIndent()
        ).getOrThrow()

        val dexBytes = assembleSmaliToDex(
            workDir,
            """
            .class public Lcom/example/original/MainActivity;
            .super Ljava/lang/Object;

            .method public constructor <init>()V
                .locals 0
                invoke-direct {p0}, Ljava/lang/Object;-><init>()V
                return-void
            .end method

            .method public getPkg()Ljava/lang/String;
                .locals 1
                const-string v0, "com.example.original"
                return-object v0
            .end method

            .method public getAuthUri()Ljava/lang/String;
                .locals 1
                const-string v0, "content://com.example.original.provider/items"
                return-object v0
            .end method

            .method public getPackageScheme()Ljava/lang/String;
                .locals 1
                const-string v0, "package:com.example.original"
                return-object v0
            .end method

            .method public getPerm()Ljava/lang/String;
                .locals 1
                const-string v0, "com.example.original.PERM_SYNC"
                return-object v0
            .end method

            .method public getClassName()Ljava/lang/String;
                .locals 1
                const-string v0, "com.example.original.MainActivity"
                return-object v0
            .end method

            .method public getHardcodedNote()Ljava/lang/String;
                .locals 1
                const-string v0, "https://api.example.com/check?app=com.example.original"
                return-object v0
            .end method
            """.trimIndent()
        )

        val fakeSo = "ELF\u0000Java_com_example_original_MainActivity_nativePing\u0000".toByteArray(Charsets.US_ASCII)

        val apk = File(workDir, name)
        ZipOutputStream(FileOutputStream(apk)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(manifestBin)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write(dexBytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("res/xml/sync_adapter.xml"))
            zos.write(syncXmlBin)
            zos.closeEntry()

            val soEntry = ZipEntry("lib/arm64-v8a/libnative.so").apply {
                method = ZipEntry.STORED
                size = fakeSo.size.toLong()
                compressedSize = fakeSo.size.toLong()
                crc = CRC32().apply { update(fakeSo) }.value
            }
            zos.putNextEntry(soEntry)
            zos.write(fakeSo)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("assets/keep.txt"))
            zos.write("asset-ok".toByteArray())
            zos.closeEntry()
        }
        return apk
    }

    @Test
    fun modernCloneRewritesManifestDexResXmlSignsAndValidates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val work = kotlin.io.path.createTempDirectory("nmanager_native_clone_modern").toFile()
        try {
            val srcApk = buildRichSampleApk(work)
            val originalBytes = srcApk.readBytes()
            val outApk = File(work, "InShot_Clone.apk")

            val events = ApkCloneEngine.cloneApk(
                context = context,
                sourceApk = srcApk,
                outputApk = outApk,
                options = ApkCloneOptions(
                    newPackageName = "com.niamomodder.clone",
                    useLegacyMethod = false,
                    autoSign = true,
                    schemePreset = SigningSchemePreset.V1_V2_V3
                )
            ).toList()

            val final = events.last()
            assertTrue("Expected clone success, got error: ${final.error}", final.error == null)
            val res = final.result!!
            assertEquals("Modern", res.methodLabel)
            assertEquals("com.example.original", res.originalPackage)
            assertEquals("com.niamomodder.clone", res.newPackage)
            assertTrue(res.signedAndVerified)
            assertTrue("Original APK must never be modified", originalBytes.contentEquals(srcApk.readBytes()))

            val dexStats = res.dexStats
            assertNotNull(dexStats)
            assertEquals(1, dexStats!!.dexFilesScanned)
            assertEquals(1, dexStats.dexFilesModified)
            assertTrue("Expected >= 4 rewritten DEX strings, got ${dexStats.stringsRewritten}", dexStats.stringsRewritten >= 4)
            assertTrue("Expected class ref preserved", dexStats.preservedClassReferences >= 1)
            assertTrue("Expected unresolved hardcoded URL string detected", dexStats.unresolvedPackageStrings.any { it.contains("api.example.com") })
            assertEquals(1, res.resourceXmlPatchedCount)

            val valRep = res.validationReport!!
            assertFalse(valRep.hasBlockingErrors)
            assertEquals(CloneCheckStatus.PASS, valRep.checks.first { it.code == "PKG_ID" }.status)
            assertEquals(CloneCheckStatus.PASS, valRep.checks.first { it.code == "MANIFEST" }.status)
            assertEquals(CloneCheckStatus.PASS, valRep.checks.first { it.code == "SIG" }.status)
            assertEquals(CloneCheckStatus.PASS, valRep.checks.first { it.code == "ZIP" }.status)

            ZipFile(outApk).use { zip ->
                val xml = AxmlParser.decodeXml(zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes()).getOrThrow()
                assertTrue(xml.contains("package=\"com.niamomodder.clone\""))
                assertTrue(xml.contains("com.example.original.MyApp"))
                assertTrue(xml.contains("com.example.original.MainActivity"))
                assertTrue(xml.contains("com.example.original.SyncService"))
                assertTrue(xml.contains("com.example.original.BootReceiver"))
                assertTrue(xml.contains("com.example.original.DataProvider"))
                assertTrue(xml.contains("com.niamomodder.clone.provider;com.niamomodder.clone.files"))
                assertTrue(xml.contains("com.niamomodder.clone.PERM_SYNC"))
                assertTrue(xml.contains("android:process=\"com.niamomodder.clone:sync\""))
                assertTrue(xml.contains("android:taskAffinity=\"com.niamomodder.clone.home\""))

                val resXml = AxmlParser.decodeXml(zip.getInputStream(zip.getEntry("res/xml/sync_adapter.xml")).readBytes()).getOrThrow()
                assertTrue(resXml.contains("android:contentAuthority=\"com.niamomodder.clone.provider\""))

                val dexBytes = zip.getInputStream(zip.getEntry("classes.dex")).readBytes()
                val dex = DexBackedDexFile.fromInputStream(Opcodes.forApi(24), BufferedInputStream(ByteArrayInputStream(dexBytes)))
                val strings = dex.stringSection.toSet()
                assertTrue("Lcom/example/original/MainActivity;" in dex.classes.map { it.type })
                assertTrue("com.example.original.MainActivity" in strings)
                assertTrue("com.niamomodder.clone" in strings)
                assertTrue("content://com.niamomodder.clone.provider/items" in strings)
                assertTrue("package:com.niamomodder.clone" in strings)
                assertTrue("com.niamomodder.clone.PERM_SYNC" in strings)
                assertFalse("Old exact package string should have been rewritten", "com.example.original" in strings)

                assertEquals("asset-ok", zip.getInputStream(zip.getEntry("assets/keep.txt")).readBytes().decodeToString())
            }
            val soOffset = ApkZipAligner.inspectEntryDataOffset(outApk, "lib/arm64-v8a/libnative.so")
            assertNotNull(soOffset)
            assertTrue("Stored .so must remain 4KB aligned (offset=$soOffset)", soOffset!! > 0L && soOffset % 4096L == 0L)
        } finally {
            work.deleteRecursively()
        }
    }

    @Test
    fun oldMethodSkipsDexAndAuthorityRewritingAndUnsignedModeReportsWarning() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val work = kotlin.io.path.createTempDirectory("nmanager_native_clone_old").toFile()
        try {
            val srcApk = buildRichSampleApk(work)
            val outApk = File(work, "InShot_Legacy_Clone.apk")

            val events = ApkCloneEngine.cloneApk(
                context = context,
                sourceApk = srcApk,
                outputApk = outApk,
                options = ApkCloneOptions(
                    newPackageName = "com.niamomodder.legacy",
                    useLegacyMethod = true,
                    autoSign = false
                )
            ).toList()

            val res = events.last().result!!
            assertEquals("Old (Legacy)", res.methodLabel)
            assertFalse(res.signedAndVerified)
            assertEquals(0, res.renamedAuthoritiesCount)
            assertEquals(0, res.renamedPermissionsCount)
            assertEquals(CloneCheckStatus.WARN, res.validationReport!!.checks.first { it.code == "SIG" }.status)

            ZipFile(outApk).use { zip ->
                val xml = AxmlParser.decodeXml(zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes()).getOrThrow()
                assertTrue(xml.contains("package=\"com.niamomodder.legacy\""))
                assertTrue(xml.contains("com.example.original.provider"))
                val dexBytes = zip.getInputStream(zip.getEntry("classes.dex")).readBytes()
                val dex = DexBackedDexFile.fromInputStream(Opcodes.forApi(24), BufferedInputStream(ByteArrayInputStream(dexBytes)))
                assertTrue("com.example.original" in dex.stringSection.toSet())
            }
        } finally {
            work.deleteRecursively()
        }
    }

    @Test
    fun detectsSplitApkSharedUidAndJniSymbolsAndSavesDirectlyIntoApkFolder() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val work = kotlin.io.path.createTempDirectory("nmanager_clone_compat").toFile()
        try {
            val manifestBin = AxmlEncoder.compileXmlToBinary(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="com.example.splitapp"
                    android:sharedUserId="com.example.shared"
                    android:isSplitRequired="true">
                    <application android:label="SplitDemo">
                        <activity android:name=".MainActivity" android:exported="true" />
                    </application>
                </manifest>
                """.trimIndent()
            ).getOrThrow()

            val baseApk = File(work, "base.apk")
            ZipOutputStream(FileOutputStream(baseApk)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(manifestBin)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("lib/arm64-v8a/libsplit.so"))
                zos.write("Java_com_example_splitapp_Bridge_init\u0000".toByteArray(Charsets.US_ASCII))
                zos.closeEntry()
            }
            // Add a sibling split APK to verify directory sibling detection
            File(work, "split_config.arm64_v8a.apk").writeBytes(byteArrayOf(1, 2, 3))

            val compat = ApkCloneEngine.analyzeCloneCompatibilityDetailed(baseApk)
            assertTrue(compat.isSplitApk)
            assertEquals(1, compat.siblingSplitApks.size)
            assertEquals("com.example.shared", compat.sharedUserId)
            assertTrue(compat.jniPackageSymbols.any { it.contains("Java_com_example_splitapp_") })
            assertTrue(compat.warnings.any { it.contains("Shared UID", ignoreCase = true) })
            assertTrue(compat.warnings.any { it.contains("Split APK", ignoreCase = true) })

            val out1 = ApkCloneEngine.buildCloneOutputFile(context, baseApk, "InShot")
            assertEquals("APK", out1.parentFile?.name)
            assertFalse(out1.absolutePath.contains("Cloned APK"))
            assertEquals("InShot_Clone.apk", out1.name)
            out1.writeBytes(byteArrayOf(0))
            try {
                val out2 = ApkCloneEngine.buildCloneOutputFile(context, baseApk, "InShot")
                assertEquals("InShot_Clone_2.apk", out2.name)
                assertEquals("APK", out2.parentFile?.name)
            } finally {
                out1.delete()
            }
        } finally {
            work.deleteRecursively()
        }
    }
}
