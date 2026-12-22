package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.ApkZipAligner
import com.niamo.nmanager.apk.DexPackageRewriter
import com.niamo.nmanager.builder.MiniArscBuilder
import com.niamo.nmanager.builder.NBuilderEngine
import com.niamo.nmanager.builder.NBuilderOrientation
import com.niamo.nmanager.builder.NBuilderOutputKind
import com.niamo.nmanager.builder.NBuilderSplashConfig
import com.niamo.nmanager.builder.NBuilderSplashMode
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.resources.ArscParser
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HtmlToApkCompilerTest {

    @Test
    fun miniArscBuilderRoundTripsThroughArscParser() {
        val iconPaths = mapOf(
            "mdpi" to "res/mipmap-mdpi/ic_launcher.png",
            "hdpi" to "res/mipmap-hdpi/ic_launcher.png",
            "xhdpi" to "res/mipmap-xhdpi/ic_launcher.png",
            "xxhdpi" to "res/mipmap-xxhdpi/ic_launcher.png",
            "xxxhdpi" to "res/mipmap-xxxhdpi/ic_launcher.png"
        )
        val built = MiniArscBuilder.build(
            packageName = "com.niamo.htmltest",
            appName = "My Web App",
            iconPathsByDensity = iconPaths,
            splashDrawablePath = "res/drawable/nbuilder_splash.png"
        )

        val parsed = ArscParser.parse(built.bytes, maxEntries = 500).getOrThrow()
        assertEquals(listOf("com.niamo.htmltest"), parsed.packageNames)
        assertTrue(parsed.entries.any { it.typeName == "string" && it.entryName == "app_name" && it.valueText == "My Web App" })
        assertTrue(parsed.entries.count { it.typeName == "mipmap" && it.entryName == "ic_launcher" } >= 6)
        assertTrue(parsed.entries.any { it.typeName == "drawable" && it.entryName == "nbuilder_splash" })
        assertEquals("string/app_name", parsed.idToRefMap[MiniArscBuilder.APP_NAME_RES_ID])
        assertEquals("mipmap/ic_launcher", parsed.idToRefMap[MiniArscBuilder.ICON_RES_ID])
        assertEquals("drawable/nbuilder_splash", parsed.idToRefMap[MiniArscBuilder.SPLASH_RES_ID])
    }

    @Test
    fun compileRealHtmlProjectProducesValidSignedAlignedApk() = runBlocking<Unit> {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val created = NBuilderEngine.createNewProject(
            context = ctx,
            appName = "Demo HTML App",
            packageName = "com.niamo.demohtml",
            versionName = "1.2.0",
            versionCode = 3,
            requireInternet = true
        ).getOrThrow()

        try {
            // Add extra nested asset (image + js subdir)
            val assetsSub = File(created.webDir, "assets").apply { mkdirs() }
            File(assetsSub, "extra.js").writeText("window.localStorage.setItem('ok','1');")
            val iconFile = File(created.iconsDir, "ic_launcher_master.png").apply { parentFile?.mkdirs() }
            val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.parseColor("#6D28D9"))
            FileOutputStream(iconFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()

            val configured = created.copy(
                customIconRelativePath = "icons/ic_launcher_master.png",
                minSdk = 24,
                targetSdk = 35,
                statusBarColorHex = "#4C1D95",
                navigationBarColorHex = "#FFFFFF",
                orientation = NBuilderOrientation.PORTRAIT,
                fullscreen = false,
                enableFilePicker = true,
                enableZoom = false,
                splash = NBuilderSplashConfig(
                    enabled = true,
                    mode = NBuilderSplashMode.APP_ICON,
                    backgroundColorHex = "#F5F3FF",
                    durationMs = 900
                )
            )
            NBuilderEngine.saveProject(configured).getOrThrow()

            val progressList = NBuilderEngine.buildRealApk(ctx, configured).toList()
            val finalProg = progressList.last()
            assertTrue("Expected build success, got error: ${finalProg.error}", finalProg.error == null)
            assertTrue("Expected 9-stage progress emissions, got ${progressList.size}", progressList.size >= 9)
            assertTrue(finalProg.isFinished)

            val result = finalProg.result
            assertNotNull(result)
            assertEquals(NBuilderOutputKind.SIGNED_APK, result!!.outputKind)
            assertTrue("Expected verified signed APK", result.verified)

            val apkFile = result.outputFile
            assertTrue(apkFile.exists() && apkFile.length() > 1024L)
            assertEquals(NManagerStorage.apkDir(ctx).canonicalPath, apkFile.parentFile?.canonicalPath)
            assertTrue(apkFile.name.startsWith("Demo_HTML_App_1.2.0"))
            assertTrue(apkFile.name.endsWith(".apk"))

            // Verify temp build directory was cleaned up
            val tmpRoot = File(ctx.cacheDir, "nbuilder_tmp")
            val leftover = tmpRoot.listFiles().orEmpty()
            assertTrue("Expected temp dirs cleaned up, found ${leftover.map { it.name }}", leftover.isEmpty())

            // Verify APK internal structure
            ZipFile(apkFile).use { zip ->
                val manifestBytes = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { it.readBytes() }
                val arscBytes = zip.getInputStream(zip.getEntry("resources.arsc")).use { it.readBytes() }
                val dexBytes = zip.getInputStream(zip.getEntry("classes.dex")).use { it.readBytes() }

                assertNotNull(zip.getEntry("assets/www/index.html"))
                assertNotNull(zip.getEntry("assets/www/style.css"))
                assertNotNull(zip.getEntry("assets/www/app.js"))
                assertNotNull(zip.getEntry("assets/www/assets/extra.js"))
                assertNotNull(zip.getEntry("res/mipmap-mdpi/ic_launcher.png"))
                assertNotNull(zip.getEntry("res/mipmap-hdpi/ic_launcher.png"))
                assertNotNull(zip.getEntry("res/mipmap-xhdpi/ic_launcher.png"))
                assertNotNull(zip.getEntry("res/mipmap-xxhdpi/ic_launcher.png"))
                assertNotNull(zip.getEntry("res/mipmap-xxxhdpi/ic_launcher.png"))

                // ARSC check
                val arsc = ArscParser.parse(arscBytes, maxEntries = 500).getOrThrow()
                assertTrue(arsc.entries.any { it.typeName == "string" && it.entryName == "app_name" && it.valueText == "Demo HTML App" })

                // Manifest check
                val manifest = AxmlParser.parseManifest(manifestBytes, arsc.idToRefMap).getOrThrow()
                assertEquals("com.niamo.demohtml", manifest.packageName)
                assertEquals("1.2.0", manifest.versionName)
                assertEquals(3L, manifest.versionCode)
                assertEquals(24, manifest.minSdk)
                assertEquals(35, manifest.targetSdk)
                assertTrue(manifest.permissions.contains("android.permission.INTERNET"))
                assertTrue(manifest.activities.any { it.contains("MainActivity") })

                // DEX check
                val classCount = DexPackageRewriter.verifyDexBytes(dexBytes).getOrThrow()
                assertEquals(4, classCount)
                val dex = DexBackedDexFile.fromInputStream(
                    Opcodes.forApi(24),
                    BufferedInputStream(ByteArrayInputStream(dexBytes))
                )
                val classTypes = dex.classes.map { it.type }.toSet()
                assertTrue("Lcom/niamo/demohtml/MainActivity;" in classTypes)
                assertTrue("Lcom/niamo/demohtml/MainActivity\$WebClient;" in classTypes)
                assertTrue("Lcom/niamo/demohtml/MainActivity\$ChromeClient;" in classTypes)
                assertTrue("Lcom/niamo/demohtml/MainActivity\$SplashRunnable;" in classTypes)
                assertTrue(dex.stringSection.any { it == "file:///android_asset/www/index.html" })
            }

            // Alignment check
            val arscOffset = ApkZipAligner.inspectEntryDataOffset(apkFile, "resources.arsc")
            assertNotNull(arscOffset)
            assertEquals(0L, arscOffset!! % 4L)

            // Signature check
            val sigReport = ApkSigningEngine.verifyApkDetailed(apkFile)
            assertTrue("Expected APK signature verification to pass: ${sigReport.errors}", sigReport.isVerified)
            assertTrue(sigReport.v2Scheme || sigReport.v3Scheme)

            // Collision avoidance check: building again creates _2.apk
            val secondBuild = NBuilderEngine.buildRealApk(ctx, configured).toList().last()
            assertNotNull(secondBuild.result)
            val secondApk = secondBuild.result!!.outputFile
            assertFalse("Expected unique collision-safe filename", secondApk.absolutePath == apkFile.absolutePath)
            assertTrue(secondApk.name.contains("_2.apk"))

            apkFile.delete()
            secondApk.delete()
        } finally {
            NBuilderEngine.deleteProject(created)
        }
    }

    @Test
    fun offlineProjectOmitsInternetPermission() = runBlocking<Unit> {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val created = NBuilderEngine.createNewProject(
            context = ctx,
            appName = "Offline Note",
            packageName = "com.niamo.offlinenote",
            versionName = "1.0",
            versionCode = 1,
            requireInternet = false
        ).getOrThrow()

        try {
            val finalProg = NBuilderEngine.buildRealApk(ctx, created.copy(orientation = NBuilderOrientation.LANDSCAPE)).toList().last()
            val apk = finalProg.result!!.outputFile
            ZipFile(apk).use { zip ->
                val manifestBytes = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { it.readBytes() }
                val manifest = AxmlParser.parseManifest(manifestBytes, emptyMap()).getOrThrow()
                assertFalse("Offline project must not declare INTERNET", manifest.permissions.contains("android.permission.INTERNET"))
                assertTrue("Expected landscape orientation attribute", manifest.xmlText.contains("screenOrientation"))
            }
            apk.delete()
        } finally {
            NBuilderEngine.deleteProject(created)
        }
    }
}
