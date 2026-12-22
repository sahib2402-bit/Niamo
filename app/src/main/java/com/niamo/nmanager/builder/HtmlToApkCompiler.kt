package com.niamo.nmanager.builder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.ApkZipAligner
import com.niamo.nmanager.apk.DexPackageRewriter
import com.niamo.nmanager.apk.SigningSchemePreset
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

/**
 * Genuine, PC-free on-device HTML/CSS/JS-to-Android-APK compiler.
 *
 * Compiles a project directly into an installable, aligned, signed Android APK:
 * 1. Preparing project
 * 2. Processing HTML assets
 * 3. Generating Android resources (`resources.arsc` + multi-density launcher PNGs)
 * 4. Generating manifest (binary AXML `AndroidManifest.xml`)
 * 5. Compiling Android application (Dalvik `classes.dex` via bundled `smali` assembler)
 * 6. Packaging APK (aligned `STORED` `resources.arsc` + icons + compressed `assets/www/`)
 * 7. Signing APK (V1/V2/V3 via `apksig`)
 * 8. APK validation (manifest, ARSC, DEX, alignment, signature verification)
 * 9. Build completed (committed to `/storage/emulated/0/N Manager/APK/<AppName>_<version>.apk`)
 *
 * Temporary artifacts live strictly inside `context.cacheDir/nbuilder_tmp/` and are always removed.
 */
object HtmlToApkCompiler {

    private const val TOTAL_STAGES = 9
    private val ICON_DENSITIES = listOf(
        "mdpi" to 48,
        "hdpi" to 72,
        "xhdpi" to 96,
        "xxhdpi" to 144,
        "xxxhdpi" to 192
    )

    fun buildOutputFile(context: Context, appName: String, versionName: String): File {
        val apkFolder = NManagerStorage.apkDir(context)
        val safeName = appName.trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "WebApp" }
        val safeVer = versionName.trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .take(20)
            .ifBlank { "1.0" }
        var candidate = File(apkFolder, "${safeName}_${safeVer}.apk")
        var suffix = 2
        while (candidate.exists()) {
            candidate = File(apkFolder, "${safeName}_${safeVer}_$suffix.apk")
            suffix++
        }
        return candidate
    }

    fun compile(
        context: Context,
        project: NBuilderProject,
        signingConfig: NBuilderSigningConfig = NBuilderSigningConfig(),
        onBuildCompleted: suspend (NBuilderProject, File, Boolean, String, Long) -> Unit = { _, _, _, _, _ -> }
    ): Flow<NBuilderBuildProgress> = flow {
        val logs = mutableListOf<NBuilderBuildStageLog>()
        val warnings = mutableListOf<String>()
        val tempDir = File(context.cacheDir, "nbuilder_tmp/${UUID.randomUUID().toString().take(10)}")
        PerformanceMonitor.setBuildingApk(true)

        try {
            suspend fun stage(num: Int, title: String, detail: String, warning: Boolean = false) {
                currentCoroutineContext().ensureActive()
                logs += NBuilderBuildStageLog(num, title, detail, completed = true, isWarning = warning)
                emit(NBuilderBuildProgress(num, TOTAL_STAGES, title, detail, logs.toList()))
            }

            // 1. Preparing project
            NBuilderEngine.validateProject(project)?.let { throw IllegalArgumentException(it) }
            val safeMinSdk = project.minSdk.coerceIn(24, 35)
            val safeTargetSdk = project.targetSdk.coerceIn(safeMinSdk, 36)
            tempDir.mkdirs()
            stage(
                1,
                "Preparing project",
                "${project.appName.trim()} (${project.packageName.trim()}) • v${project.versionName} (${project.versionCode}) • API $safeMinSdk–$safeTargetSdk"
            )

            // 2. Processing HTML assets
            val assets = NBuilderEngine.listWebAssets(project)
            if (assets.isEmpty()) {
                throw IllegalArgumentException("No web files found inside www/. Add index.html and try again.")
            }
            val entryClean = project.entryHtml.trim().trimStart('/').replace('\\', '/')
            if (assets.none { it.first.equals(entryClean, ignoreCase = true) }) {
                throw IllegalArgumentException("Entry HTML '$entryClean' was not found in project assets.")
            }
            val totalWebBytes = assets.sumOf { it.second.length() }
            stage(
                2,
                "Processing HTML assets",
                "Verified ${assets.size} file(s) (${(totalWebBytes / 1024L).coerceAtLeast(1)} KB) with entry '$entryClean'."
            )

            // 3. Generating Android resources
            val iconPngs = generateLauncherIcons(project)
            val iconPathsByDensity = iconPngs.keys.associateWith { "res/mipmap-$it/ic_launcher.png" }
            val splashCustomFile = project.customSplashImageFile?.takeIf {
                project.splash.enabled && project.splash.mode == NBuilderSplashMode.CUSTOM_IMAGE && it.exists()
            }
            val splashDrawablePath = if (splashCustomFile != null) "res/drawable/nbuilder_splash.png" else null

            val arsc = MiniArscBuilder.build(
                packageName = project.packageName.trim(),
                appName = project.appName.trim(),
                iconPathsByDensity = iconPathsByDensity,
                splashDrawablePath = splashDrawablePath
            )
            val splashIconLabel = if (splashCustomFile != null) ", custom splash image" else ""
            stage(
                3,
                "Generating Android resources",
                "Built resources.arsc (${arsc.bytes.size} bytes) with ${iconPngs.size} launcher icon densities$splashIconLabel."
            )

            // 4. Generating manifest
            val manifestXml = buildManifestXml(project, safeMinSdk, safeTargetSdk)
            val binaryManifest = AxmlEncoder.compileXmlToBinary(manifestXml, arsc.refToId).getOrThrow()
            val internetLabel = if (project.requireInternet) "INTERNET enabled" else "offline-only"
            stage(
                4,
                "Generating manifest",
                "Compiled binary AndroidManifest.xml ($internetLabel, ${project.orientation.label}, API $safeMinSdk–$safeTargetSdk)."
            )

            // 5. Compiling Android application
            val classesDexFile = File(tempDir, "classes.dex")
            val splashResId = if (splashCustomFile != null) {
                arsc.splashResId ?: MiniArscBuilder.ICON_RES_ID
            } else {
                MiniArscBuilder.ICON_RES_ID
            }
            WebViewSmaliGenerator.compileToDex(
                config = WebViewSmaliGenerator.WebViewCompileConfig(
                    packageName = project.packageName.trim(),
                    entryHtml = entryClean,
                    statusBarColorHex = project.statusBarColorHex,
                    navigationBarColorHex = project.navigationBarColorHex,
                    splashEnabled = project.splash.enabled && project.splash.mode != NBuilderSplashMode.NONE,
                    splashBgColorHex = project.splash.backgroundColorHex,
                    splashDurationMs = project.splash.durationMs,
                    splashDrawableResId = splashResId,
                    splashIsCustomImage = splashCustomFile != null,
                    fullscreen = project.fullscreen,
                    enableFilePicker = project.enableFilePicker,
                    enableZoom = project.enableZoom,
                    minSdk = safeMinSdk
                ),
                workDir = tempDir,
                outputDexFile = classesDexFile
            ).getOrThrow()
            val dexBytes = classesDexFile.readBytes()
            val dexClassCount = DexPackageRewriter.verifyDexBytes(dexBytes).getOrThrow()
            stage(
                5,
                "Compiling Android application",
                "Compiled classes.dex (${dexBytes.size / 1024} KB, $dexClassCount Dalvik class(es)) with WebView engine."
            )

            // 6. Packaging APK
            val unsignedApk = File(tempDir, "unsigned.apk")
            val signedTempApk = File(tempDir, "signed.apk")
            val writtenAssets = HashSet<String>()
            ApkZipAligner.AlignedZipWriter(FileOutputStream(unsignedApk), compressionLevel = 6).use { writer ->
                writer.writeEntry("AndroidManifest.xml", binaryManifest, stored = false)
                writer.writeEntry("resources.arsc", arsc.bytes, stored = true, alignment = 4)
                writer.writeEntry("classes.dex", dexBytes, stored = false)

                for ((bucket, pngBytes) in iconPngs) {
                    writer.writeEntry("res/mipmap-$bucket/ic_launcher.png", pngBytes, stored = true, alignment = 4)
                }
                if (splashCustomFile != null && splashDrawablePath != null) {
                    writer.writeEntry(splashDrawablePath, splashCustomFile.readBytes(), stored = true, alignment = 4)
                }
                for ((rel, file) in assets) {
                    currentCoroutineContext().ensureActive()
                    val normalizedRel = rel.replace('\\', '/').trimStart('/')
                    val entryName = "assets/www/$normalizedRel"
                    if (writtenAssets.add(entryName)) {
                        val lower = normalizedRel.lowercase(Locale.ROOT)
                        val shouldStore = lower.endsWith(".png") || lower.endsWith(".jpg") ||
                            lower.endsWith(".jpeg") || lower.endsWith(".webp") ||
                            lower.endsWith(".mp3") || lower.endsWith(".mp4") ||
                            lower.endsWith(".woff2")
                        writer.writeEntry(
                            name = entryName,
                            data = file.readBytes(),
                            stored = shouldStore,
                            alignment = if (shouldStore) 4 else 1
                        )
                    }
                }
            }
            stage(
                6,
                "Packaging APK",
                "Packaged & zip-aligned ${writtenAssets.size} web asset(s), resources.arsc, icons, manifest & classes.dex."
            )

            // 7. Signing APK
            val ksFile = if (signingConfig.useCustomKeystore && signingConfig.keystoreFile?.exists() == true) {
                signingConfig.keystoreFile
            } else {
                ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
            }
            val signRes = ApkSigningEngine.signApk(
                inputApk = unsignedApk,
                outputApk = signedTempApk,
                keystoreFile = ksFile,
                storePassword = if (signingConfig.useCustomKeystore) signingConfig.storePassword else "android",
                alias = if (signingConfig.useCustomKeystore) signingConfig.alias else "nmanager_dev",
                keyPassword = if (signingConfig.useCustomKeystore) signingConfig.keyPassword else "android",
                v1Enabled = SigningSchemePreset.V1_V2_V3.v1,
                v2Enabled = SigningSchemePreset.V1_V2_V3.v2,
                v3Enabled = SigningSchemePreset.V1_V2_V3.v3
            ).getOrThrow()
            stage(
                7,
                "Signing APK",
                "Signed with alias '${signRes.aliasUsed}' (V1/V2/V3)."
            )

            // 8. APK validation
            val validationErrors = validateCompiledApk(
                apkFile = signedTempApk,
                expectedPackage = project.packageName.trim(),
                expectedEntryAsset = "assets/www/$entryClean"
            )
            if (validationErrors.isNotEmpty()) {
                warnings += validationErrors
            }
            val sigReport = ApkSigningEngine.verifyApkDetailed(signedTempApk)
            val verified = validationErrors.isEmpty() && sigReport.isVerified
            val validationDetail = if (verified) {
                val schemes = buildList {
                    if (sigReport.v1Scheme) add("V1")
                    if (sigReport.v2Scheme) add("V2")
                    if (sigReport.v3Scheme) add("V3")
                }.joinToString("+")
                "Passed manifest, ARSC, DEX, alignment & signature checks ($schemes)."
            } else {
                val reason = (validationErrors + sigReport.errors).joinToString("; ")
                "Validation warning: $reason"
            }
            stage(8, "APK validation", validationDetail, warning = !verified)

            // 9. Commit final APK to /storage/emulated/0/N Manager/APK/
            val finalApk = buildOutputFile(context, project.appName, project.versionName)
            finalApk.parentFile?.mkdirs()
            signedTempApk.copyTo(finalApk, overwrite = true)
            if (!finalApk.exists() || finalApk.length() == 0L) {
                throw IllegalStateException("Failed to write final APK to ${finalApk.absolutePath}.")
            }

            val summary = if (verified) {
                "APK built and verified: ${finalApk.name} (${finalApk.length() / 1024} KB)"
            } else {
                "APK built with warnings: ${finalApk.name}"
            }
            stage(9, "Build completed", "Saved to ${finalApk.absolutePath}")

            onBuildCompleted(project, finalApk, verified, summary, finalApk.length())

            emit(
                NBuilderBuildProgress(
                    stageNumber = TOTAL_STAGES,
                    totalStages = TOTAL_STAGES,
                    stageTitle = "Build completed",
                    detail = summary,
                    logs = logs.toList(),
                    isFinished = true,
                    result = NBuilderBuildResult(
                        outputFile = finalApk,
                        outputKind = NBuilderOutputKind.SIGNED_APK,
                        verified = verified,
                        summary = summary,
                        warnings = warnings.distinct(),
                        logs = logs.toList()
                    )
                )
            )
        } catch (ce: CancellationException) {
            emit(
                NBuilderBuildProgress(
                    stageNumber = logs.size,
                    totalStages = TOTAL_STAGES,
                    stageTitle = "Build cancelled",
                    detail = "Build cancelled by user.",
                    logs = logs.toList(),
                    isFinished = true,
                    cancelled = true
                )
            )
            throw ce
        } catch (t: Throwable) {
            val err = t.message ?: "HTML-to-APK compilation failed."
            logs += NBuilderBuildStageLog(
                stageNumber = (logs.size + 1).coerceAtMost(TOTAL_STAGES),
                title = "Build failed",
                detail = err,
                completed = false,
                isError = true
            )
            emit(
                NBuilderBuildProgress(
                    stageNumber = logs.size,
                    totalStages = TOTAL_STAGES,
                    stageTitle = "Build failed",
                    detail = err,
                    logs = logs.toList(),
                    isFinished = true,
                    error = err
                )
            )
        } finally {
            tempDir.deleteRecursively()
            PerformanceMonitor.setBuildingApk(false)
        }
    }.flowOn(Dispatchers.IO)

    private fun buildManifestXml(
        project: NBuilderProject,
        minSdk: Int,
        targetSdk: Int
    ): String {
        val pkg = project.packageName.trim()
        val internetLine = if (project.requireInternet) {
            "<uses-permission android:name=\"android.permission.INTERNET\" />"
        } else ""
        val orientationAttr = if (project.orientation != NBuilderOrientation.AUTO) {
            "\n            android:screenOrientation=\"${project.orientation.manifestInt}\""
        } else ""
        // orientation|screenSize|keyboardHidden|smallestScreenSize|screenLayout = 0x0FA0
        val configChangesHex = "0x0fa0"
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="$pkg"
                android:versionCode="${project.versionCode.coerceAtLeast(1)}"
                android:versionName="${escapeXml(project.versionName.trim())}">
                <uses-sdk
                    android:minSdkVersion="$minSdk"
                    android:targetSdkVersion="$targetSdk" />
                $internetLine
                <application
                    android:label="@string/app_name"
                    android:icon="@mipmap/ic_launcher"
                    android:roundIcon="@mipmap/ic_launcher"
                    android:allowBackup="true"
                    android:hardwareAccelerated="true"
                    android:supportsRtl="true"
                    android:usesCleartextTraffic="true">
                    <activity
                        android:name="$pkg.MainActivity"
                        android:exported="true"
                        android:label="@string/app_name"
                        android:configChanges="$configChangesHex"
                        android:windowSoftInputMode="16"$orientationAttr>
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent()
    }

    private fun generateLauncherIcons(project: NBuilderProject): LinkedHashMap<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>(ICON_DENSITIES.size)
        val customFile = project.customIconFile
        val master: Bitmap = if (customFile != null) {
            BitmapFactory.decodeFile(customFile.absolutePath)?.let { decoded ->
                val sq = centerCropSquare(decoded, 512)
                if (sq != decoded) decoded.recycle()
                sq
            } ?: createMonogramIcon(project.appName, project.statusBarColorHex, 512)
        } else {
            createMonogramIcon(project.appName, project.statusBarColorHex, 512)
        }

        for ((bucket, px) in ICON_DENSITIES) {
            val scaled = Bitmap.createScaledBitmap(master, px, px, true)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)
            out[bucket] = baos.toByteArray()
            if (scaled != master) scaled.recycle()
        }
        master.recycle()
        return out
    }

    private fun createMonogramIcon(appName: String, colorHex: String, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgColor = WebViewSmaliGenerator.parseColorInt(colorHex, 0xFF6D28D9.toInt())
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        val r = sizePx * 0.22f
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), r, r, bgPaint)

        val letter = appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.50f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val baseline = (sizePx / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(letter, sizePx / 2f, baseline, textPaint)
        return bmp
    }

    private fun centerCropSquare(src: Bitmap, sizePx: Int): Bitmap {
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val cropped = Bitmap.createBitmap(src, x, y, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true)
        if (cropped != src && cropped != scaled) cropped.recycle()
        return scaled
    }

    private fun validateCompiledApk(
        apkFile: File,
        expectedPackage: String,
        expectedEntryAsset: String
    ): List<String> {
        val errors = mutableListOf<String>()
        runCatching {
            java.util.zip.ZipFile(apkFile).use { zip ->
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                if (manifestEntry == null) {
                    errors.add("Missing AndroidManifest.xml")
                    return@use
                }
                val arscEntry = zip.getEntry("resources.arsc")
                if (arscEntry == null) {
                    errors.add("Missing resources.arsc")
                    return@use
                }
                val dexEntry = zip.getEntry("classes.dex")
                if (dexEntry == null) {
                    errors.add("Missing classes.dex")
                    return@use
                }
                if (zip.getEntry(expectedEntryAsset) == null) {
                    errors.add("Missing entry asset: $expectedEntryAsset")
                }

                val arscBytes = zip.getInputStream(arscEntry).use { it.readBytes() }
                val arscTable = ArscParser.parse(arscBytes, maxEntries = 1000).getOrElse {
                    errors.add("Invalid resources.arsc: ${it.message}")
                    return@use
                }
                if (arscTable.entries.none { it.typeName == "string" && it.entryName == "app_name" }) {
                    errors.add("resources.arsc is missing string/app_name")
                }
                if (arscTable.entries.none { it.typeName == "mipmap" && it.entryName == "ic_launcher" }) {
                    errors.add("resources.arsc is missing mipmap/ic_launcher")
                }

                val manifestBytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                val parsed = AxmlParser.parseManifest(manifestBytes, arscTable.idToRefMap).getOrElse {
                    errors.add("Invalid binary manifest: ${it.message}")
                    return@use
                }
                if (parsed.packageName != expectedPackage) {
                    errors.add("Manifest package mismatch: expected $expectedPackage, found ${parsed.packageName}")
                }

                val dexBytes = zip.getInputStream(dexEntry).use { it.readBytes() }
                val clsCount = DexPackageRewriter.verifyDexBytes(dexBytes).getOrElse {
                    errors.add("Invalid classes.dex: ${it.message}")
                    return@use
                }
                if (clsCount < 1) {
                    errors.add("classes.dex has zero classes")
                }
            }
            val arscOffset = ApkZipAligner.inspectEntryDataOffset(apkFile, "resources.arsc")
            if (arscOffset != null && arscOffset % 4L != 0L) {
                errors.add("resources.arsc is not 4-byte aligned (offset=$arscOffset)")
            }
        }.onFailure {
            errors.add("APK validation failed: ${it.message}")
        }
        return errors
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
