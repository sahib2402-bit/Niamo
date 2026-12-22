package com.niamo.nmanager.apk

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import com.niamo.nmanager.resources.ArscIconAndLabelPatcher
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.io.StringWriter
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

enum class VerificationStatus { PASS, FAIL, WARN }

data class NApkVerificationItem(
    val field: String,
    val status: VerificationStatus,
    val expected: String,
    val actual: String,
    val detail: String? = null
)

data class NApkMetadata(
    val sourceFile: File,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?,
    val dexCount: Int,
    val isSplitApk: Boolean,
    val hasNativeLibs: Boolean,
    val hasGoogleServices: Boolean,
    val iconEntryPaths: List<String>,
    val iconResourceCount: Int,
    val iconBitmap: Bitmap?,
    val compatibilityNotes: List<String>
)

data class NApkEditOptions(
    val newAppName: String,
    val newPackageName: String,
    val newVersionName: String,
    val newVersionCode: Long,
    val customIconFile: File? = null,
    val autoSign: Boolean = true,
    val renameProviderAuthorities: Boolean = true,
    val renameCustomPermissions: Boolean = true,
    val schemePreset: SigningSchemePreset = SigningSchemePreset.V1_V2_V3
)

data class NApkEditProgress(
    val stage: String,
    val current: Int,
    val total: Int,
    val isFinished: Boolean = false,
    val result: NApkEditResult? = null,
    val error: String? = null
)

data class NApkEditResult(
    val outputApk: File,
    val originalPackage: String,
    val newPackage: String,
    val newAppName: String,
    val newVersionName: String,
    val newVersionCode: Long,
    val replacedIconEntries: Int,
    val arscIconIdsPatched: Int,
    val arscLabelIdsPatched: Int,
    val signedAndVerified: Boolean,
    val signatureReport: ApkSignatureReport?,
    val verificationChecks: List<NApkVerificationItem>,
    val allEditsVerified: Boolean,
    val verifiedIconBitmap: Bitmap?,
    val warnings: List<String>,
    val iconSimilarityPercent: Double? = null,
    val adaptiveXmlEntriesFound: List<String> = emptyList(),
    val extractedIconSource: String? = null
)

object NApkEditorEngine {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private val RASTER_EXTS = setOf("png", "webp", "jpg", "jpeg")

    private const val NEW_ICON_NAME = "n_mgr_ic.png"
    private val DENSITY_ICON_SPECS = listOf(
        "mdpi" to 48,
        "hdpi" to 72,
        "xhdpi" to 96,
        "xxhdpi" to 144,
        "xxxhdpi" to 192
    )

    fun validateEdits(
        originalPackage: String,
        newAppName: String,
        newPackageName: String,
        newVersionName: String,
        newVersionCodeRaw: String
    ): String? {
        if (newAppName.trim().isEmpty()) return "Application name cannot be empty."
        if (newPackageName.trim() != originalPackage.trim()) {
            ApkCloneEngine.validatePackageName(newPackageName.trim(), originalPackage.trim())?.let { return it }
        } else {
            ApkCloneEngine.validatePackageName(newPackageName.trim(), null)?.let { return it }
        }
        if (newVersionName.trim().isEmpty()) return "Version name cannot be empty."
        val code = newVersionCodeRaw.trim().toLongOrNull()
            ?: return "Version code must be a valid positive number."
        if (code < 1L || code > 2_100_000_000L) {
            return "Version code must be between 1 and 2,100,000,000."
        }
        return null
    }

    /**
     * Verifies the launcher icon reported by Android PackageManager for an installed app against
     * the user's selected custom icon image file.
     */
    fun verifyInstalledAppIcon(
        context: Context,
        packageName: String,
        expectedIconFile: File
    ): NApkVerificationItem {
        if (!expectedIconFile.exists()) {
            return NApkVerificationItem(
                field = "Installed App Icon",
                status = VerificationStatus.FAIL,
                expected = "Custom icon file",
                actual = "Expected icon file missing"
            )
        }
        val expected = BitmapFactory.decodeFile(expectedIconFile.absolutePath)
            ?: return NApkVerificationItem(
                field = "Installed App Icon",
                status = VerificationStatus.FAIL,
                expected = "Valid custom icon image",
                actual = "Could not decode expected icon"
            )
        val installed = ApkLauncherIconResolver.loadInstalledAppIcon(context, packageName)
        return try {
            if (installed == null) {
                NApkVerificationItem(
                    field = "Installed App Icon",
                    status = VerificationStatus.WARN,
                    expected = "PackageManager icon for $packageName",
                    actual = "App not currently installed or icon unavailable"
                )
            } else {
                val sim = ApkLauncherIconResolver.compareBitmapsSimilarity(expected, installed)
                NApkVerificationItem(
                    field = "Installed App Icon",
                    status = if (sim.matches) VerificationStatus.PASS else VerificationStatus.FAIL,
                    expected = "Matches selected icon",
                    actual = "${sim.summary} (${sim.actualSize})",
                    detail = if (sim.matches) "Verified via PackageManager.getApplicationIcon" else "Installed launcher icon differs from selected image."
                )
            }
        } finally {
            expected.recycle()
            installed?.recycle()
        }
    }

    suspend fun inspectApk(context: Context, apkFile: File): Result<NApkMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            require(apkFile.exists() && apkFile.isFile) { "APK file does not exist or cannot be read." }
            val pm = context.packageManager
            val archiveInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
                }
            }.getOrNull()
            archiveInfo?.applicationInfo?.apply {
                sourceDir = apkFile.absolutePath
                publicSourceDir = apkFile.absolutePath
            }

            var pkg = archiveInfo?.packageName.orEmpty()
            var label = archiveInfo?.applicationInfo?.let {
                runCatching { it.loadLabel(pm).toString() }.getOrNull()
            }.orEmpty()
            var versionName = archiveInfo?.versionName.orEmpty()
            var versionCode = if (archiveInfo != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archiveInfo.longVersionCode
                else @Suppress("DEPRECATION") archiveInfo.versionCode.toLong()
            } else 1L
            var minSdk: Int? = null
            var targetSdk: Int? = null
            var dexCount = 0
            var isSplit = false
            var hasNative = false
            var hasGms = false
            var hasArsc = false
            var iconResCount = 0
            val iconEntries = linkedSetOf<String>()
            var iconRefNames = emptySet<String>()

            ZipFile(apkFile).use { zip ->
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                var idToRef: Map<Int, String> = emptyMap()
                val rawArsc = zip.getEntry("resources.arsc")?.let { arsc ->
                    hasArsc = true
                    zip.getInputStream(arsc).use { it.readBytes() }
                }
                if (rawArsc != null) {
                    ArscParser.parse(rawArsc, maxEntries = Int.MAX_VALUE).getOrNull()?.let {
                        idToRef = it.idToRefMap
                    }
                }
                if (manifestEntry != null) {
                    val raw = zip.getInputStream(manifestEntry).use { it.readBytes() }
                    val targets = ArscIconAndLabelPatcher.extractManifestTargetResources(raw)
                    iconResCount = targets.allIconResIds.size
                    targets.appIconRawPaths.forEach { p ->
                        if (p.substringAfterLast('.', "").lowercase(Locale.ROOT) in RASTER_EXTS && zip.getEntry(p) != null) {
                            iconEntries += p
                        }
                    }

                    if (rawArsc != null && targets.allIconResIds.isNotEmpty()) {
                        val resolved = ArscIconAndLabelPatcher.resolveEntriesForResIds(rawArsc, targets.allIconResIds)
                        resolved.values.flatten().forEach { snap ->
                            val path = snap.stringValue ?: return@forEach
                            val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
                            if (ext in RASTER_EXTS && zip.getEntry(path) != null) {
                                iconEntries += path
                            }
                        }
                    }
                    if (rawArsc != null && label.isBlank() && targets.appLabelResIds.isNotEmpty()) {
                        val resolvedLabel = ArscIconAndLabelPatcher.resolveBestStringForResId(
                            rawArsc,
                            targets.appLabelResIds.first(),
                            preferFilePath = false
                        )
                        if (!resolvedLabel.isNullOrBlank()) label = resolvedLabel
                    }

                    AxmlParser.parseManifest(raw, idToRef).getOrNull()?.let { m ->
                        if (pkg.isBlank()) pkg = m.packageName
                        if (versionName.isBlank()) versionName = m.versionName
                        if (versionCode <= 0L && m.versionCode != null) versionCode = m.versionCode
                        minSdk = m.minSdk
                        targetSdk = m.targetSdk
                        if (label.isBlank() && !m.applicationInfo.label.isNullOrBlank() && !m.applicationInfo.label.startsWith("@")) {
                            label = m.applicationInfo.label
                        }
                        iconRefNames = listOfNotNull(m.applicationInfo.icon, m.applicationInfo.roundIcon)
                            .mapNotNull {
                                it.substringAfterLast('/').substringBeforeLast('.').lowercase(Locale.ROOT).takeIf(String::isNotBlank)
                            }
                            .toSet()
                    }
                    val xml = AxmlParser.decodeXml(raw, idToRef).getOrNull().orEmpty()
                    if (xml.contains("isSplitRequired") || xml.contains("splitTypes") || xml.contains("android:split=")) {
                        isSplit = true
                    }
                }

                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    val name = e.name
                    val lower = name.lowercase(Locale.ROOT)
                    when {
                        lower.endsWith(".dex") && !lower.contains('/') -> dexCount++
                        lower.startsWith("lib/") && lower.endsWith(".so") -> hasNative = true
                        lower.contains("firebase") || lower.contains("google-services") || lower.contains("gms") -> hasGms = true
                    }
                    val ext = lower.substringAfterLast('.', "")
                    if (ext in RASTER_EXTS && (lower.startsWith("res/mipmap") || lower.startsWith("res/drawable"))) {
                        val fileStem = lower.substringAfterLast('/').substringBeforeLast('.')
                        val matchesManifest = iconRefNames.any { ref ->
                            fileStem == ref ||
                                fileStem.startsWith("${ref}_") ||
                                fileStem == "${ref}_foreground" ||
                                fileStem == "${ref}_round"
                        }
                        val matchesLauncher = fileStem == "ic_launcher" ||
                            fileStem == "ic_launcher_round" ||
                            fileStem == "ic_launcher_foreground" ||
                            fileStem == "app_icon" ||
                            fileStem == "icon"
                        if (matchesManifest || (iconEntries.isEmpty() && iconRefNames.isEmpty() && matchesLauncher)) {
                            iconEntries += name
                        }
                    }
                }
            }

            val resolvedIcon = ApkLauncherIconResolver.extractBestIconFromApk(context, apkFile, preferDirectRaster = true)
            val iconBmp = resolvedIcon.bitmap ?: decodeFirstRasterEntry(apkFile, iconEntries.toList())

            val notes = mutableListOf<String>()
            if (isSplit) {
                notes += "Split APK detected: modifying the base APK alone may fail to install without matching split config APKs."
            }
            if (dexCount > 1) {
                notes += "Multi-DEX detected ($dexCount DEX files): all DEX files are preserved untouched during rebuilding."
            }
            if (hasNative) {
                notes += "Contains native libraries (.so): apps verifying their package name or signature in native code may fail after editing."
            }
            if (hasGms) {
                notes += "Google / Firebase libraries detected: sign-in, Play Integrity, and push services are tied to the original package name and signature."
            }
            if (hasArsc && iconResCount > 0) {
                notes += "Icon replacement patches resources.arsc directly (replaces adaptive XML, roundIcon, launcher activity icons, and obfuscated paths with density-scaled PNGs)."
            } else if (iconEntries.isEmpty()) {
                notes += "No launcher icon resource IDs or raster icon files were detected in this APK."
            }
            notes += "Re-signing with a different key prevents installing as an update over the original installed app. Uninstall the original first if installing a modified copy."

            NApkMetadata(
                sourceFile = apkFile,
                appName = label.ifBlank { apkFile.nameWithoutExtension },
                packageName = pkg.ifBlank { "unknown.package" },
                versionName = versionName.ifBlank { "1.0" },
                versionCode = versionCode.coerceAtLeast(1L),
                minSdk = minSdk,
                targetSdk = targetSdk,
                dexCount = dexCount,
                isSplitApk = isSplit,
                hasNativeLibs = hasNative,
                hasGoogleServices = hasGms,
                iconEntryPaths = iconEntries.sorted(),
                iconResourceCount = iconResCount,
                iconBitmap = iconBmp,
                compatibilityNotes = notes
            )
        }
    }

    fun copyPickedIconToCache(context: Context, uri: Uri): Result<File> = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected image.")
        val decoded = ApkLauncherIconResolver.decodeNormalizedImageBytes(raw)
        val dir = File(context.cacheDir, "n_apk_editor_icons").apply { mkdirs() }
        val out = File(dir, "custom_icon_${System.currentTimeMillis()}.png")
        FileOutputStream(out).use { fos -> decoded.compress(Bitmap.CompressFormat.PNG, 100, fos) }
        decoded.recycle()
        out
    }

    fun rebuildApk(
        context: Context,
        metadata: NApkMetadata,
        outputApk: File,
        options: NApkEditOptions
    ): Flow<NApkEditProgress> = flow {
        try {
            val validationError = validateEdits(
                originalPackage = metadata.packageName,
                newAppName = options.newAppName,
                newPackageName = options.newPackageName,
                newVersionName = options.newVersionName,
                newVersionCodeRaw = options.newVersionCode.toString()
            )
            if (validationError != null) throw IllegalArgumentException(validationError)
            if (!metadata.sourceFile.exists()) throw IllegalArgumentException("Source APK file was not found.")
            if (metadata.sourceFile.canonicalPath == outputApk.canonicalPath) {
                throw IllegalArgumentException("Output APK must be saved separately from the source APK.")
            }

            emit(NApkEditProgress("Reading APK manifest & resources.arsc…", 0, 1))
            val customIconBitmap = options.customIconFile?.takeIf { it.exists() }?.let {
                val raw = it.readBytes()
                ApkLauncherIconResolver.decodeNormalizedImageBytes(raw)
            }

            try {
            var rawManifest: ByteArray? = null
            var rawArsc: ByteArray? = null
            var arscIdToRef: Map<Int, String> = emptyMap()
            var totalEntries = 0
            val adaptiveXmlEntries = linkedSetOf<String>()

            ZipFile(metadata.sourceFile).use { zip ->
                totalEntries = zip.entries().toList().count { !it.isDirectory }
                val mEntry = zip.getEntry("AndroidManifest.xml")
                    ?: throw IllegalStateException("APK is missing AndroidManifest.xml.")
                rawManifest = zip.getInputStream(mEntry).use { it.readBytes() }
                zip.getEntry("resources.arsc")?.let { arsc ->
                    rawArsc = zip.getInputStream(arsc).use { it.readBytes() }
                    ArscParser.parse(rawArsc!!, maxEntries = Int.MAX_VALUE).getOrNull()?.let { table ->
                        arscIdToRef = table.idToRefMap
                    }
                }
            }

            // Use only unambiguous resource names when decoding/encoding XML so obfuscated duplicate names stay as exact @0x... IDs
            val refCounts = arscIdToRef.values.groupingBy { it }.eachCount()
            val uniqueIdToRef = arscIdToRef.filterValues { (refCounts[it] ?: 0) == 1 }
            val uniqueRefToId = uniqueIdToRef.entries.associate { (id, ref) -> ref to id }

            val manifestTargets = ArscIconAndLabelPatcher.extractManifestTargetResources(rawManifest!!)
            val warnings = metadata.compatibilityNotes.toMutableList()
            val abiReport = AbiCompatibilityAnalyzer.analyzeApk(metadata.sourceFile)
            warnings += abiReport.warnings
            val forceStoreNativeLibs = abiReport.extractNativeLibsFalse

            // Prepare density-scaled lossless PNGs (aspect ratio preserved, zero cropping/tinting/overlays)
            val densityIconPaths = linkedMapOf<String, String>()
            val densityIconBytes = linkedMapOf<String, ByteArray>()
            if (customIconBitmap != null) {
                emit(NApkEditProgress("Generating lossless density-scaled launcher icons…", 0, totalEntries.coerceAtLeast(1)))
                val hiResSize = maxOf(customIconBitmap.width, customIconBitmap.height).coerceIn(192, 512)
                // Only emit standard concrete density buckets + nodpi; never write raster PNGs into mipmap-anydpi
                val fullDensitySpecs = DENSITY_ICON_SPECS + listOf(
                    "nodpi" to hiResSize
                )
                for ((bucket, px) in fullDensitySpecs) {
                    val path = "res/mipmap-$bucket/$NEW_ICON_NAME"
                    densityIconPaths[bucket] = path
                    densityIconBytes[path] = ApkLauncherIconResolver.encodeSquarePngBytes(customIconBitmap, px)
                }
            }

            // Patch resources.arsc for icons (handles adaptive XMLs, roundIcon, launcher activities, obfuscated paths) & label strings
            var finalArsc: ByteArray? = rawArsc
            var arscIconIdsPatched = 0
            var arscLabelIdsPatched = 0
            var arscAllIconConfigsVerified = true
            val discoveredIconRasterPaths = linkedSetOf<String>()
            discoveredIconRasterPaths += metadata.iconEntryPaths
            discoveredIconRasterPaths += manifestTargets.appIconRawPaths.filter {
                ApkLauncherIconResolver.isRasterPath(it)
            }

            val wantsIconPatch = customIconBitmap != null && manifestTargets.allIconResIds.isNotEmpty()
            val wantsLabelPatch = manifestTargets.allLabelResIds.isNotEmpty() && options.newAppName.trim().isNotEmpty()

            if (wantsIconPatch && rawArsc == null) {
                throw IllegalStateException(
                    "Icon replacement failed: this APK declares resource icon IDs in AndroidManifest.xml, but resources.arsc is missing. Original APK was preserved untouched."
                )
            }

            if (rawArsc != null && (wantsIconPatch || wantsLabelPatch)) {
                emit(NApkEditProgress("Patching resources.arsc icon & label entries…", 0, totalEntries.coerceAtLeast(1)))
                val patchResult = ArscIconAndLabelPatcher.patchArsc(
                    arscBytes = rawArsc!!,
                    iconResIds = if (wantsIconPatch) manifestTargets.allIconResIds else emptySet(),
                    labelResIds = if (wantsLabelPatch) manifestTargets.allLabelResIds else emptySet(),
                    newAppName = if (wantsLabelPatch) options.newAppName.trim() else null,
                    iconPathsByDensity = if (wantsIconPatch) densityIconPaths else emptyMap()
                ).getOrThrow()

                finalArsc = patchResult.patchedBytes
                arscIconIdsPatched = patchResult.iconResIdsPatched.size
                arscLabelIdsPatched = patchResult.labelResIdsPatched.size
                arscAllIconConfigsVerified = patchResult.verifiedAllIconConfigs
                patchResult.originalIconPaths.forEach { p ->
                    val norm = p.replace('\\', '/')
                    if (ApkLauncherIconResolver.isRasterPath(norm)) {
                        discoveredIconRasterPaths += norm
                    } else if (norm.lowercase(Locale.ROOT).endsWith(".xml")) {
                        adaptiveXmlEntries += norm
                    }
                }
                warnings += patchResult.warnings
            }

            // Inspect any referenced adaptive-icon XML files for diagnostic visibility
            if (adaptiveXmlEntries.isNotEmpty()) {
                ZipFile(metadata.sourceFile).use { zip ->
                    for (xmlPath in adaptiveXmlEntries) {
                        val entry = zip.getEntry(xmlPath) ?: continue
                        val xmlBytes = zip.getInputStream(entry).use { it.readBytes() }
                        val refs = ApkLauncherIconResolver.inspectAdaptiveIconXml(xmlBytes)
                        if (refs.isNotEmpty()) {
                            warnings += "Replaced adaptive icon XML ($xmlPath) referencing ${refs.joinToString()} with direct lossless PNGs."
                        }
                    }
                }
            }

            val decodedXml = AxmlParser.decodeXml(rawManifest!!, uniqueIdToRef).getOrThrow()
            val updatedXml = rewriteManifestForEdit(decodedXml, metadata.packageName, options)

            emit(NApkEditProgress("Compiling updated AndroidManifest.xml…", 0, totalEntries.coerceAtLeast(1)))
            val compiledManifest = AxmlEncoder.compileXmlToBinary(updatedXml, uniqueRefToId).getOrThrow()

            // Round-trip sanity verification of compiled manifest before repacking
            val check = AxmlParser.parseManifest(compiledManifest, uniqueIdToRef).getOrThrow()
            if (check.packageName != options.newPackageName.trim()) {
                throw IllegalStateException("Manifest check failed: package mismatch (${check.packageName}).")
            }

            val targetIconSet = if (customIconBitmap != null) discoveredIconRasterPaths else emptySet()
            var replacedIcons = 0
            if (customIconBitmap != null && arscIconIdsPatched == 0 && targetIconSet.isEmpty()) {
                throw IllegalStateException(
                    "Icon replacement failed: no supported launcher icon resource IDs or raster icon entries were found in this APK. Original APK was preserved untouched."
                )
            }

            outputApk.parentFile?.mkdirs()
            val tempUnsigned = File(outputApk.parentFile, ".nedited_tmp_${System.currentTimeMillis()}.apk")
            val writtenEntries = HashSet<String>()
            try {
                ZipFile(metadata.sourceFile).use { zip ->
                    ApkZipAligner.AlignedZipWriter(FileOutputStream(tempUnsigned)).use { writer ->
                        val entries = zip.entries()
                        var count = 0
                        while (entries.hasMoreElements()) {
                            val e = entries.nextElement()
                            if (e.isDirectory) continue
                            count++
                            val name = e.name
                            if (ApkZipAligner.isLegacySignatureEntry(name)) continue
                            if (!writtenEntries.add(name)) continue

                            val lower = name.lowercase(Locale.ROOT)
                            val isNativeSo = lower.startsWith("lib/") && lower.endsWith(".so")

                            when {
                                name == "AndroidManifest.xml" -> {
                                    writer.writeEntry(name, compiledManifest, stored = false)
                                }
                                name == "resources.arsc" && finalArsc != null -> {
                                    // Android 11+ (targetSdk >= 30) REQUIRES resources.arsc STORED & 4-byte aligned
                                    writer.writeEntry(name, finalArsc!!, stored = true, alignment = 4)
                                }
                                customIconBitmap != null && name in densityIconBytes -> {
                                    writer.writeEntry(name, densityIconBytes.getValue(name), stored = true, alignment = 4)
                                    replacedIcons++
                                }
                                customIconBitmap != null && name in targetIconSet -> {
                                    val origBytes = zip.getInputStream(e).use { it.readBytes() }
                                    val replacement = ApkLauncherIconResolver.encodeMatchingFormatBytes(customIconBitmap, origBytes, name)
                                    writer.writeEntry(name, replacement, stored = true, alignment = 4)
                                    replacedIcons++
                                }
                                isNativeSo && (e.method == ZipEntry.STORED || forceStoreNativeLibs) -> {
                                    val soBytes = zip.getInputStream(e).use { it.readBytes() }
                                    val align = if (ApkZipAligner.requires16KbAlignment(soBytes)) 16384 else 4096
                                    writer.writeEntry(name, soBytes, stored = true, alignment = align)
                                }
                                e.method == ZipEntry.STORED && e.size >= 0 && e.crc >= 0 -> {
                                    writer.writeStoredFromStream(name, e.size, e.crc, alignment = 4) { out ->
                                        zip.getInputStream(e).use { it.copyTo(out) }
                                    }
                                }
                                else -> {
                                    writer.writeDeflatedFromStream(name) { out ->
                                        zip.getInputStream(e).use { it.copyTo(out) }
                                    }
                                }
                            }

                            if (count % 15 == 0 || count == totalEntries) {
                                emit(
                                    NApkEditProgress(
                                        stage = "Rebuilding APK entries ($count/$totalEntries)…",
                                        current = count,
                                        total = totalEntries.coerceAtLeast(1)
                                    )
                                )
                            }
                        }

                        // Inject new density-scaled icon PNGs referenced by patched resources.arsc (STORED & 4-byte aligned)
                        if (customIconBitmap != null && arscIconIdsPatched > 0) {
                            for ((path, pngBytes) in densityIconBytes) {
                                if (writtenEntries.add(path)) {
                                    writer.writeEntry(path, pngBytes, stored = true, alignment = 4)
                                    replacedIcons++
                                }
                            }
                        }
                    }
                }

                var signedOk = false
                var report: ApkSignatureReport? = null
                if (options.autoSign) {
                    emit(NApkEditProgress("Signing & verifying APK (V1/V2/V3)…", totalEntries, totalEntries.coerceAtLeast(1)))
                    val ksFile = ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
                    val signRes = ApkSigningEngine.signApk(
                        inputApk = tempUnsigned,
                        outputApk = outputApk,
                        keystoreFile = ksFile,
                        storePassword = "android",
                        alias = "nmanager_dev",
                        keyPassword = "android",
                        v1Enabled = options.schemePreset.v1,
                        v2Enabled = options.schemePreset.v2,
                        v3Enabled = options.schemePreset.v3
                    ).getOrThrow()
                    report = signRes.verification
                    signedOk = report.isVerified
                    if (!signedOk) {
                        warnings += "Signing ran, but ApkVerifier reported verification errors. Do not treat this APK as validly signed."
                    }
                } else {
                    if (outputApk.exists()) outputApk.delete()
                    tempUnsigned.copyTo(outputApk, overwrite = true)
                    warnings += "APK exported UNSIGNED. Android requires a valid signature before installation."
                }

                // Post-export verification directly against the actual output APK on disk
                emit(NApkEditProgress("Verifying exported APK & icon pixels on disk…", totalEntries, totalEntries.coerceAtLeast(1)))
                val verification = verifyExportedApk(
                    context = context,
                    sourceApk = metadata.sourceFile,
                    outputApk = outputApk,
                    options = options,
                    expectedIconBitmap = customIconBitmap,
                    expectedDensityIconPaths = if (arscIconIdsPatched > 0) densityIconBytes.keys else emptySet(),
                    replacedIconEntries = replacedIcons,
                    arscAllIconConfigsVerified = arscAllIconConfigsVerified,
                    signatureReport = report,
                    signedOk = signedOk
                )

                // Invalidate File Manager / dialog icon cache for the exported path
                ApkIconCache.invalidate(outputApk.absolutePath)

                // Never silently export an APK whose selected custom icon failed real verification
                val iconCheckFailed = customIconBitmap != null &&
                    verification.checks.any {
                        (it.field == "App Icon" || it.field == "Icon Pixel Match" || it.field == "Installer Icon Compat") &&
                            it.status == VerificationStatus.FAIL
                    }
                if (iconCheckFailed) {
                    val reasons = verification.checks
                        .filter { it.status == VerificationStatus.FAIL }
                        .joinToString("; ") { "${it.field}: ${it.actual}" }
                    runCatching { if (outputApk.exists()) outputApk.delete() }
                    throw IllegalStateException(
                        "Icon verification failed ($reasons). Export aborted so a wrong-icon APK is not saved. Original APK was preserved untouched."
                    )
                }

                val res = NApkEditResult(
                    outputApk = outputApk,
                    originalPackage = metadata.packageName,
                    newPackage = options.newPackageName.trim(),
                    newAppName = options.newAppName.trim(),
                    newVersionName = options.newVersionName.trim(),
                    newVersionCode = options.newVersionCode,
                    replacedIconEntries = replacedIcons,
                    arscIconIdsPatched = arscIconIdsPatched,
                    arscLabelIdsPatched = arscLabelIdsPatched,
                    signedAndVerified = signedOk,
                    signatureReport = report,
                    verificationChecks = verification.checks,
                    allEditsVerified = verification.allEditsPassed,
                    verifiedIconBitmap = verification.decodedIconBitmap,
                    warnings = warnings.distinct(),
                    iconSimilarityPercent = verification.iconSimilarityPercent,
                    adaptiveXmlEntriesFound = adaptiveXmlEntries.toList(),
                    extractedIconSource = verification.extractedIconSource
                )
                val finalStage = when {
                    !verification.allEditsPassed -> "Verification reported failed changes"
                    options.autoSign && !signedOk -> "Changes verified, signature verification failed"
                    options.autoSign -> "All edits verified & APK signed"
                    else -> "All edits verified (exported unsigned)"
                }
                emit(
                    NApkEditProgress(
                        stage = finalStage,
                        current = totalEntries.coerceAtLeast(1),
                        total = totalEntries.coerceAtLeast(1),
                        isFinished = true,
                        result = res
                    )
                )
            } finally {
                tempUnsigned.delete()
            }
            } finally {
                customIconBitmap?.recycle()
            }
        } catch (t: Throwable) {
            emit(
                NApkEditProgress(
                    stage = "Rebuild failed",
                    current = 0,
                    total = 1,
                    isFinished = true,
                    error = t.message ?: "Failed to rebuild APK."
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private data class ExportVerificationSummary(
        val checks: List<NApkVerificationItem>,
        val allEditsPassed: Boolean,
        val decodedIconBitmap: Bitmap?,
        val iconSimilarityPercent: Double? = null,
        val extractedIconSource: String? = null
    )

    private fun verifyExportedApk(
        context: Context,
        sourceApk: File,
        outputApk: File,
        options: NApkEditOptions,
        expectedIconBitmap: Bitmap?,
        expectedDensityIconPaths: Set<String>,
        replacedIconEntries: Int,
        arscAllIconConfigsVerified: Boolean,
        signatureReport: ApkSignatureReport?,
        signedOk: Boolean
    ): ExportVerificationSummary {
        val checks = mutableListOf<NApkVerificationItem>()
        val expectedAppName = options.newAppName.trim()
        val expectedPkg = options.newPackageName.trim()
        val expectedVerName = options.newVersionName.trim()
        val expectedVerCode = options.newVersionCode
        val customIconRequested = expectedIconBitmap != null

        var decodedIcon: Bitmap? = null
        var iconSimilarity: Double? = null
        var extractedSource: String? = null

        ZipFile(outputApk).use { zip ->
            val manifestEntry = zip.getEntry("AndroidManifest.xml")
            val arscEntry = zip.getEntry("resources.arsc")
            val manifestBytes = manifestEntry?.let { zip.getInputStream(it).use { s -> s.readBytes() } }
            val arscBytes = arscEntry?.let { zip.getInputStream(it).use { s -> s.readBytes() } }

            if (manifestBytes == null) {
                checks += NApkVerificationItem("Manifest", VerificationStatus.FAIL, "Valid AndroidManifest.xml", "Missing")
                return ExportVerificationSummary(checks, allEditsPassed = false, decodedIconBitmap = null)
            }

            val idToRef = arscBytes?.let { ArscParser.parse(it, maxEntries = Int.MAX_VALUE).getOrNull()?.idToRefMap }.orEmpty()
            val parsed = AxmlParser.parseManifest(manifestBytes, idToRef).getOrNull()
            val targets = ArscIconAndLabelPatcher.extractManifestTargetResources(manifestBytes)

            // Cross-check with Android PackageManager archive parser when available
            val pm = context.packageManager
            val archiveInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(outputApk.absolutePath, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(outputApk.absolutePath, 0)
                }
            }.getOrNull()
            archiveInfo?.applicationInfo?.apply {
                sourceDir = outputApk.absolutePath
                publicSourceDir = outputApk.absolutePath
            }

            // 1. App Name
            val manifestLabel = parsed?.applicationInfo?.label
                ?.let { raw ->
                    if (raw.startsWith("@") && arscBytes != null && targets.appLabelResIds.isNotEmpty()) {
                        ArscIconAndLabelPatcher.resolveBestStringForResId(arscBytes, targets.appLabelResIds.first()) ?: raw
                    } else raw
                }
                ?.trim()
                .orEmpty()
            val pmLabel = archiveInfo?.applicationInfo?.let {
                runCatching { it.loadLabel(pm).toString() }.getOrNull()?.trim()
            }
            val arscLabelMatches = if (arscBytes != null && targets.appLabelResIds.isNotEmpty()) {
                targets.appLabelResIds.all { id ->
                    ArscIconAndLabelPatcher.resolveBestStringForResId(arscBytes, id)?.trim() == expectedAppName
                }
            } else true
            val appNameOk = (manifestLabel == expectedAppName || pmLabel == expectedAppName) && arscLabelMatches
            checks += NApkVerificationItem(
                field = "App Name",
                status = if (appNameOk) VerificationStatus.PASS else VerificationStatus.FAIL,
                expected = expectedAppName,
                actual = manifestLabel.ifBlank { pmLabel ?: "(missing)" },
                detail = if (pmLabel != null && pmLabel != expectedAppName) "System parser read: $pmLabel" else null
            )

            // 2. Package Name
            val actualPkg = parsed?.packageName.orEmpty()
            val pmPkg = archiveInfo?.packageName
            val pkgOk = actualPkg == expectedPkg && (pmPkg == null || pmPkg == expectedPkg)
            checks += NApkVerificationItem(
                field = "Package Name",
                status = if (pkgOk) VerificationStatus.PASS else VerificationStatus.FAIL,
                expected = expectedPkg,
                actual = actualPkg.ifBlank { "(missing)" },
                detail = if (pmPkg != null && pmPkg != expectedPkg) "System parser read: $pmPkg" else null
            )

            // 3. Version Name
            val actualVerName = parsed?.versionName.orEmpty()
            val pmVerName = archiveInfo?.versionName
            val verNameOk = actualVerName == expectedVerName && (pmVerName == null || pmVerName == expectedVerName)
            checks += NApkVerificationItem(
                field = "Version Name",
                status = if (verNameOk) VerificationStatus.PASS else VerificationStatus.FAIL,
                expected = expectedVerName,
                actual = actualVerName.ifBlank { "(missing)" }
            )

            // 4. Version Code
            val actualVerCode = parsed?.versionCode
            val pmVerCode = archiveInfo?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
                else @Suppress("DEPRECATION") it.versionCode.toLong()
            }
            val verCodeOk = actualVerCode == expectedVerCode && (pmVerCode == null || pmVerCode == expectedVerCode)
            checks += NApkVerificationItem(
                field = "Version Code",
                status = if (verCodeOk) VerificationStatus.PASS else VerificationStatus.FAIL,
                expected = expectedVerCode.toString(),
                actual = actualVerCode?.toString() ?: "(missing)"
            )

            // 5. App Icon (ALL ARSC configs + injected ZIP integrity + actual pixel comparison + PackageManager cross-check)
            if (customIconRequested && expectedIconBitmap != null) {
                var allConfigsOk = arscAllIconConfigsVerified
                val staleXmlPaths = linkedSetOf<String>()
                var actualDesc = "Not applied"
                var iconDetail: String? = null

                if (arscBytes != null && targets.allIconResIds.isNotEmpty()) {
                    val allSnaps = ArscIconAndLabelPatcher.resolveEntriesForResIds(arscBytes, targets.allIconResIds)
                    val allResolved = allSnaps.values.flatten()
                    if (allResolved.isEmpty()) {
                        allConfigsOk = false
                        actualDesc = "No icon entries resolved from resources.arsc"
                    } else {
                        for (snap in allResolved) {
                            val p = snap.stringValue?.replace('\\', '/')
                            val isValidInjectedRaster = p != null &&
                                ApkLauncherIconResolver.isRasterPath(p) &&
                                zip.getEntry(p) != null &&
                                (expectedDensityIconPaths.isEmpty() || p in expectedDensityIconPaths)
                            if (!isValidInjectedRaster) {
                                allConfigsOk = false
                                if (p != null && p.lowercase(Locale.ROOT).endsWith(".xml")) {
                                    staleXmlPaths += p
                                }
                            }
                        }
                        actualDesc = if (allConfigsOk) {
                            "${allResolved.size} ARSC config slot(s) verified ($replacedIconEntries PNG entries)"
                        } else if (staleXmlPaths.isNotEmpty()) {
                            "Stale adaptive/XML ref(s): ${staleXmlPaths.take(2).joinToString()}"
                        } else {
                            "One or more icon configs do not point to injected PNGs"
                        }
                    }
                    // Verify every injected density PNG exists in ZIP & decodes cleanly
                    for (p in expectedDensityIconPaths) {
                        val e = zip.getEntry(p)
                        if (e == null) {
                            allConfigsOk = false
                            iconDetail = "Missing injected icon entry: $p"
                            break
                        }
                        val bytes = zip.getInputStream(e).use { it.readBytes() }
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp == null) {
                            allConfigsOk = false
                            iconDetail = "Corrupt injected icon entry: $p"
                            break
                        }
                        bmp.recycle()
                    }
                } else if (replacedIconEntries > 0) {
                    actualDesc = "$replacedIconEntries raster entries replaced"
                } else {
                    allConfigsOk = false
                }

                // Extract the actual launcher icon from the exported APK on disk
                val extracted = ApkLauncherIconResolver.extractBestIconFromApk(
                    context = context,
                    apkFile = outputApk,
                    preferDirectRaster = true
                )
                decodedIcon = extracted.bitmap
                extractedSource = extracted.entryPath ?: extracted.sourceKind.name

                checks += NApkVerificationItem(
                    field = "App Icon",
                    status = if (allConfigsOk && decodedIcon != null) VerificationStatus.PASS else VerificationStatus.FAIL,
                    expected = "All manifest icon configs & density PNGs replaced",
                    actual = actualDesc,
                    detail = iconDetail ?: extracted.entryPath?.let { "Extracted from: $it" }
                )

                // Pixel-level comparison against the exact selected custom image
                if (decodedIcon != null) {
                    val sim = ApkLauncherIconResolver.compareBitmapsSimilarity(expectedIconBitmap, decodedIcon)
                    iconSimilarity = sim.similarityPercent
                    checks += NApkVerificationItem(
                        field = "Icon Pixel Match",
                        status = if (sim.matches) VerificationStatus.PASS else VerificationStatus.FAIL,
                        expected = "Matches selected custom icon (>= 82%)",
                        actual = "${sim.summary} (actual ${sim.actualSize})",
                        detail = if (sim.matches) {
                            "Compared exported APK icon pixels directly against selected image."
                        } else {
                            "Extracted icon from rebuilt APK does not visually match the selected image."
                        }
                    )
                } else {
                    checks += NApkVerificationItem(
                        field = "Icon Pixel Match",
                        status = VerificationStatus.FAIL,
                        expected = "Decodable launcher icon from exported APK",
                        actual = "Could not extract launcher icon for comparison"
                    )
                }

                // Cross-check PackageInstaller-critical binary manifest icon references, ARSC densities & 4-byte alignment
                val installerIssues = mutableListOf<String>()
                val manifestIconAttrs = ArscIconAndLabelPatcher.inspectManifestIconAttributes(manifestBytes)
                if (manifestIconAttrs.isEmpty() && targets.allIconResIds.isNotEmpty()) {
                    installerIssues += "Compiled manifest lost icon attribute references"
                } else {
                    val brokenAttr = manifestIconAttrs.firstOrNull {
                        (it.attrResId != 0x01010002 && it.attrResId != 0x0101052c) ||
                            (it.valueType != 0x01 && it.valueType != 0x03) ||
                            (it.valueType == 0x01 && it.valueData == 0)
                    }
                    if (brokenAttr != null) {
                        installerIssues += "Invalid ${brokenAttr.tagName} ${brokenAttr.attrName} attr (resId=0x${Integer.toHexString(brokenAttr.attrResId)}, type=0x${Integer.toHexString(brokenAttr.valueType)})"
                    }
                }
                if (arscBytes != null && targets.allIconResIds.isNotEmpty()) {
                    val postSnaps = ArscIconAndLabelPatcher.resolveEntriesForResIds(arscBytes, targets.allIconResIds)
                    val badAnyDpi = postSnaps.values.flatten().firstOrNull { snap ->
                        val p = snap.stringValue?.lowercase(Locale.ROOT).orEmpty()
                        snap.density == ArscIconAndLabelPatcher.DENSITY_ANY || p.contains("/mipmap-anydpi/")
                    }
                    if (badAnyDpi != null) {
                        installerIssues += "Raster icon mapped to DENSITY_ANY (0xFFFE): ${badAnyDpi.stringValue}"
                    }
                }
                for (p in expectedDensityIconPaths) {
                    val offset = ApkZipAligner.inspectEntryDataOffset(outputApk, p)
                    if (offset == null || offset < 0L || offset % 4L != 0L) {
                        installerIssues += "Icon entry not STORED 4-byte aligned: $p"
                        break
                    }
                }
                checks += NApkVerificationItem(
                    field = "Installer Icon Compat",
                    status = if (installerIssues.isEmpty()) VerificationStatus.PASS else VerificationStatus.FAIL,
                    expected = "Valid binary manifest refs, concrete/nodpi ARSC configs & 4-byte aligned STORED PNGs",
                    actual = if (installerIssues.isEmpty()) "Compatible with Android Package Installer" else installerIssues.first(),
                    detail = if (installerIssues.size > 1) installerIssues.joinToString("; ") else null
                )

                // Cross-check what Android PackageManager renders when parsing the archive
                val pmIcon = ApkLauncherIconResolver.loadViaPackageManager(context, outputApk)
                if (pmIcon != null) {
                    try {
                        val pmSim = ApkLauncherIconResolver.compareBitmapsSimilarity(expectedIconBitmap, pmIcon)
                        checks += NApkVerificationItem(
                            field = "System Icon Preview",
                            status = if (pmSim.matches) VerificationStatus.PASS else VerificationStatus.WARN,
                            expected = "PackageManager renders selected icon",
                            actual = "${pmSim.summary} (${pmSim.actualSize})",
                            detail = if (pmSim.matches) {
                                "Verified via PackageManager.getPackageArchiveInfo."
                            } else {
                                "System archive preview differed; verify APK icon directly on device after uninstalling any older copy."
                            }
                        )
                    } finally {
                        pmIcon.recycle()
                    }
                }
            } else {
                // Still decode the actual crisp icon from output APK for preview
                val extracted = ApkLauncherIconResolver.extractBestIconFromApk(
                    context = context,
                    apkFile = outputApk,
                    preferDirectRaster = true
                )
                decodedIcon = extracted.bitmap
                extractedSource = extracted.entryPath ?: extracted.sourceKind.name
                checks += NApkVerificationItem(
                    field = "App Icon",
                    status = VerificationStatus.PASS,
                    expected = "Unchanged",
                    actual = "Original icon preserved"
                )
            }

            // 6. resources.arsc integrity, STORED requirement & 4-byte offset alignment
            if (arscEntry != null && arscBytes != null) {
                val arscStored = arscEntry.method == ZipEntry.STORED
                val arscValid = ArscIconAndLabelPatcher.verifyArscStructure(arscBytes)
                val arscOff = ApkZipAligner.inspectEntryDataOffset(outputApk, "resources.arsc")
                val arscAligned = arscOff != null && arscOff >= 0L && arscOff % 4L == 0L
                checks += NApkVerificationItem(
                    field = "resources.arsc",
                    status = if (arscStored && arscValid && arscAligned) VerificationStatus.PASS else VerificationStatus.FAIL,
                    expected = "Uncompressed (STORED), 4-byte aligned & valid structure",
                    actual = "${if (arscStored) "STORED" else "DEFLATED"} • ${if (arscAligned) "4B-aligned" else "unaligned"} • ${if (arscValid) "Valid" else "Invalid"}"
                )
            }
        }

        // 6b. Native libraries SHA-256 preservation & ABI alignment check
        val libDiff = AbiCompatibilityAnalyzer.compareNativeLibraries(sourceApk, outputApk)
        if (libDiff.originalCount > 0) {
            checks += NApkVerificationItem(
                field = "Native Libraries",
                status = if (libDiff.allPreserved && libDiff.libMainPreserved) VerificationStatus.PASS else VerificationStatus.FAIL,
                expected = "${libDiff.originalCount} original .so lib(s) preserved verbatim & aligned",
                actual = libDiff.summary,
                detail = if (!libDiff.allPreserved) {
                    (libDiff.missingEntries + libDiff.modifiedShaEntries + libDiff.unalignedStoredEntries)
                        .take(4).joinToString("; ")
                } else null
            )
        }
        val postAbi = AbiCompatibilityAnalyzer.analyzeApk(outputApk)
        if (postAbi.apkAbis.isNotEmpty()) {
            checks += NApkVerificationItem(
                field = "ABI Compatibility",
                status = if (postAbi.isCompatibleWithDevice) VerificationStatus.PASS else VerificationStatus.WARN,
                expected = "Matches device ABI (${postAbi.deviceAbis.joinToString()})",
                actual = postAbi.summaryLine(),
                detail = postAbi.warnings.firstOrNull()
            )
        }

        // 7. Startup & Splash Screen Validation
        val startupReport = ApkStartupValidator.validate(outputApk, sourceApk)
        val startupFails = startupReport.checks.filter { it.severity == StartupCheckSeverity.FAIL }
        checks += NApkVerificationItem(
            field = "Startup Integrity",
            status = when {
                startupFails.isNotEmpty() -> VerificationStatus.FAIL
                startupReport.signatureBoundHints.isNotEmpty() -> VerificationStatus.WARN
                else -> VerificationStatus.PASS
            },
            expected = "App/Launcher/Providers/DEX/ARSC valid",
            actual = startupReport.summaryLine(),
            detail = (startupFails.map { "${it.title}: ${it.detail}" } + startupReport.signatureBoundHints).joinToString(" | ").ifBlank { null }
        )

        // 8. Signature
        if (options.autoSign) {
            val schemes = signatureReport?.let { sig ->
                buildList {
                    if (sig.v1Scheme) add("V1")
                    if (sig.v2Scheme) add("V2")
                    if (sig.v3Scheme) add("V3")
                }.joinToString("/").ifBlank { "None" }
            } ?: "None"
            checks += NApkVerificationItem(
                field = "Signature",
                status = if (signedOk) VerificationStatus.PASS else VerificationStatus.FAIL,
                expected = "Signed & verified",
                actual = if (signedOk) "Verified ($schemes)" else "Invalid / unverified"
            )
        } else {
            checks += NApkVerificationItem(
                field = "Signature",
                status = VerificationStatus.WARN,
                expected = "Unsigned export",
                actual = "UNSIGNED (sign before installing)"
            )
        }

        val allEditsPassed = checks.filter { it.field != "Signature" && it.field != "System Icon Preview" }.all { it.status == VerificationStatus.PASS }
        return ExportVerificationSummary(checks, allEditsPassed, decodedIcon, iconSimilarity, extractedSource)
    }

    internal fun rewriteManifestForEdit(
        xmlText: String,
        originalPackage: String,
        options: NApkEditOptions
    ): String {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
        val root = doc.documentElement ?: throw IllegalArgumentException("Missing <manifest> element.")
        if (!root.hasAttribute("xmlns:android")) root.setAttribute("xmlns:android", ANDROID_NS)

        val oldPkg = root.getAttribute("package").trim().ifBlank { originalPackage.trim() }
        val newPkg = options.newPackageName.trim()
        val pkgChanged = oldPkg.isNotBlank() && newPkg != oldPkg

        root.setAttribute("package", newPkg)
        setAndroidAttr(root, "versionName", options.newVersionName.trim())
        setAndroidAttr(root, "versionCode", options.newVersionCode.toString())

        fun expandClassName(rawName: String): String {
            if (rawName.isBlank() || oldPkg.isBlank()) return rawName
            return when {
                rawName.startsWith(".") -> oldPkg + rawName
                !rawName.contains(".") -> "$oldPkg.$rawName"
                else -> rawName
            }
        }

        val renamedPermMap = mutableMapOf<String, String>()
        if (pkgChanged && options.renameCustomPermissions) {
            val perms = root.getElementsByTagName("permission")
            for (i in 0 until perms.length) {
                val el = perms.item(i) as? Element ?: continue
                val n = getAndroidAttr(el, "name")
                if (n.startsWith("$oldPkg.")) {
                    val mapped = newPkg + n.removePrefix(oldPkg)
                    setAndroidAttr(el, "name", mapped)
                    renamedPermMap[n] = mapped
                }
            }
            if (renamedPermMap.isNotEmpty()) {
                val usesPerms = root.getElementsByTagName("uses-permission")
                for (i in 0 until usesPerms.length) {
                    val el = usesPerms.item(i) as? Element ?: continue
                    renamedPermMap[getAndroidAttr(el, "name")]?.let { setAndroidAttr(el, "name", it) }
                }
            }
        }

        val appNodes = root.getElementsByTagName("application")
        if (appNodes.length > 0) {
            val appEl = appNodes.item(0) as Element
            val trimmedLabel = options.newAppName.trim()
            if (trimmedLabel.isNotEmpty()) {
                setAndroidAttr(appEl, "label", trimmedLabel)
            }

            // Update android:label on any MAIN+LAUNCHER / LEANBACK_LAUNCHER activity or activity-alias that overrides it
            listOf("activity", "activity-alias").forEach { tag ->
                val nodes = appEl.getElementsByTagName(tag)
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    if (trimmedLabel.isNotEmpty() && isLauncherElement(el) && getAndroidAttr(el, "label").isNotBlank()) {
                        setAndroidAttr(el, "label", trimmedLabel)
                    }
                }
            }

            if (pkgChanged) {
                val appCls = getAndroidAttr(appEl, "name")
                if (appCls.isNotBlank()) setAndroidAttr(appEl, "name", expandClassName(appCls))

                listOf("activity", "activity-alias", "service", "receiver", "provider").forEach { tag ->
                    val nodes = appEl.getElementsByTagName(tag)
                    for (i in 0 until nodes.length) {
                        val el = nodes.item(i) as? Element ?: continue
                        val cName = getAndroidAttr(el, "name")
                        if (cName.isNotBlank()) setAndroidAttr(el, "name", expandClassName(cName))
                        if (tag == "activity-alias") {
                            val target = getAndroidAttr(el, "targetActivity")
                            if (target.isNotBlank()) setAndroidAttr(el, "targetActivity", expandClassName(target))
                        }
                        if (tag == "provider" && options.renameProviderAuthorities) {
                            val auth = getAndroidAttr(el, "authorities")
                            if (auth.isNotBlank()) {
                                val updated = auth.split(';').joinToString(";") { part ->
                                    val p = part.trim()
                                    when {
                                        p == oldPkg -> newPkg
                                        p.startsWith("$oldPkg.") -> newPkg + p.removePrefix(oldPkg)
                                        p.contains(oldPkg) -> p.replace(oldPkg, newPkg)
                                        else -> "$newPkg.edited.$p"
                                    }
                                }
                                setAndroidAttr(el, "authorities", updated)
                            }
                        }
                        if (renamedPermMap.isNotEmpty()) {
                            renamedPermMap[getAndroidAttr(el, "permission")]?.let { setAndroidAttr(el, "permission", it) }
                        }
                    }
                }
            }
        }
        return serializeDoc(doc)
    }

    private fun isLauncherElement(el: Element): Boolean {
        val filters = el.getElementsByTagName("intent-filter")
        for (i in 0 until filters.length) {
            val filter = filters.item(i) as? Element ?: continue
            var hasMain = false
            var hasLauncher = false
            val actions = filter.getElementsByTagName("action")
            for (a in 0 until actions.length) {
                val actionEl = actions.item(a) as? Element ?: continue
                if (getAndroidAttr(actionEl, "name") == "android.intent.action.MAIN") hasMain = true
            }
            val cats = filter.getElementsByTagName("category")
            for (c in 0 until cats.length) {
                val catEl = cats.item(c) as? Element ?: continue
                val name = getAndroidAttr(catEl, "name")
                if (name == "android.intent.category.LAUNCHER" || name == "android.intent.category.LEANBACK_LAUNCHER") {
                    hasLauncher = true
                }
            }
            if (hasMain && hasLauncher) return true
        }
        return false
    }

    private fun writeStoredAlignedEntry(zos: ZipOutputStream, name: String, data: ByteArray, alignment: Int) {
        val crc = CRC32().apply { update(data) }.value
        val outEntry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            this.crc = crc
            val estimatedHeaderLen = 30 + name.toByteArray(Charsets.UTF_8).size
            if (alignment > 1 && estimatedHeaderLen % alignment != 0) {
                extra = ByteArray(alignment - (estimatedHeaderLen % alignment))
            }
        }
        zos.putNextEntry(outEntry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun encodeSquarePngBytes(source: Bitmap, sizePx: Int): ByteArray {
        val scaled = Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)
        if (scaled != source) scaled.recycle()
        return baos.toByteArray()
    }

    private fun encodeResizedIconBytes(source: Bitmap, origEntryBytes: ByteArray, entryName: String): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(origEntryBytes, 0, origEntryBytes.size, bounds)
        val w = bounds.outWidth.takeIf { it > 0 } ?: 192
        val h = bounds.outHeight.takeIf { it > 0 } ?: 192
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        val baos = ByteArrayOutputStream()
        val ext = entryName.substringAfterLast('.', "png").lowercase(Locale.ROOT)
        when (ext) {
            "jpg", "jpeg" -> scaled.compress(Bitmap.CompressFormat.JPEG, 92, baos)
            "webp" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    scaled.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 92, baos)
                } else {
                    @Suppress("DEPRECATION")
                    scaled.compress(Bitmap.CompressFormat.WEBP, 92, baos)
                }
            }
            else -> scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)
        }
        if (scaled != source) scaled.recycle()
        return baos.toByteArray()
    }

    private fun decodeFirstRasterEntry(apkFile: File, entries: List<String>): Bitmap? {
        if (entries.isEmpty()) return null
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val e = zip.getEntry(entries.last()) ?: return@use null
                val bytes = zip.getInputStream(e).use { it.readBytes() }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) return drawable.bitmap
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return bmp
    }

    private fun getAndroidAttr(el: Element, name: String): String =
        el.getAttributeNS(ANDROID_NS, name).ifEmpty { el.getAttribute("android:$name") }

    private fun setAndroidAttr(el: Element, name: String, value: String) {
        el.setAttributeNS(ANDROID_NS, "android:$name", value)
    }

    private fun serializeDoc(doc: Document): String {
        val tf = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "utf-8")
        }
        val sw = StringWriter()
        tf.transform(DOMSource(doc), StreamResult(sw))
        return sw.toString()
    }
}
