package com.niamo.nmanager.apk

import android.content.Context
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlEncoder
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.io.StringWriter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Native MT Manager-style APK Cloning Engine for N Manager.
 *
 * Supports two modes:
 * - **Modern Cloning Method** (`useLegacyMethod = false`): Updates `package`, expands relative
 *   component names, remaps `taskAffinity`, `process`, provider authorities, custom permissions
 *   (`permission`, `readPermission`, `writePermission`, `uses-permission`), patches safe `res/xml`
 *   package/authority references, performs real `dexlib2` DEX package/authority/URI string rewriting
 *   (preserving class descriptors & JNI symbols), enforces exact ZIP alignment via [ApkZipAligner],
 *   performs V1/V2/V3 signing & verification, and executes full post-clone structural validation.
 * - **Old Cloning Method** (`useLegacyMethod = true`): Retains the legacy manifest-only rewrite
 *   workflow while still preserving resources, verifying output integrity, and saving cleanly to
 *   the main APK directory (`/storage/emulated/0/N Manager/APK/`).
 */
object ApkCloneEngine {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    private val RESERVED_KEYWORDS = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
        "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
        "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
        "interface", "long", "native", "new", "package", "private", "protected", "public",
        "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
        "throw", "throws", "transient", "try", "void", "volatile", "while"
    )

    fun validatePackageName(pkg: String, originalPackage: String? = null): String? {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return "Package name cannot be empty."
        if (!trimmed.contains('.')) return "Package name must contain at least two dot-separated segments (e.g. com.example.clone)."
        if (trimmed.length > 200) return "Package name is too long (max 200 characters)."
        if (!PACKAGE_REGEX.matches(trimmed)) {
            return "Each segment must start with a letter and contain only letters, digits, or underscores."
        }
        val badSeg = trimmed.split('.').firstOrNull { it in RESERVED_KEYWORDS }
        if (badSeg != null) return "Package segment '$badSeg' is a reserved Java keyword."
        if (originalPackage != null && trimmed == originalPackage.trim()) {
            return "New package ID must be different from the original ($originalPackage)."
        }
        return null
    }

    fun suggestClonedPackageName(originalPackage: String): String {
        val clean = originalPackage.trim().takeIf { it.isNotBlank() && it != "unknown.package" }
            ?: "com.nmanager.app"
        return if (clean.endsWith(".clone")) "${clean}2" else "$clean.clone"
    }

    /**
     * Resolves the single authoritative output directory for all cloned APKs:
     * `/storage/emulated/0/N Manager/APK/` (or safe private fallback if public storage isn't writable).
     * Never creates a separate `Cloned APK`, `Temp`, or `Downloads` directory.
     */
    fun getCloneOutputDir(context: Context): File = NManagerStorage.apkDir(context)

    /**
     * Builds a unique, non-overwriting output APK file directly inside [getCloneOutputDir],
     * e.g. `/storage/emulated/0/N Manager/APK/InShot_Clone.apk`.
     */
    fun buildCloneOutputFile(
        context: Context,
        sourceApk: File,
        appLabel: String? = null
    ): File {
        val outDir = getCloneOutputDir(context)
        val rawBase = appLabel
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.startsWith("@") }
            ?: sourceApk.nameWithoutExtension
        val cleanBase = rawBase
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_', '.', '-')
            .removeSuffix("_Clone")
            .removeSuffix("_clone")
            .ifBlank { "App" }
            .take(64)

        val srcCanonical = runCatching { sourceApk.canonicalPath }.getOrDefault(sourceApk.absolutePath)
        var candidate = File(outDir, "${cleanBase}_Clone.apk")
        var idx = 2
        while (candidate.exists() || runCatching { candidate.canonicalPath }.getOrDefault(candidate.absolutePath) == srcCanonical) {
            candidate = File(outDir, "${cleanBase}_Clone_${idx}.apk")
            idx++
        }
        return candidate
    }

    fun analyzeCloneCompatibility(apkFile: File): List<String> =
        analyzeCloneCompatibilityDetailed(apkFile).warnings

    fun analyzeCloneCompatibilityDetailed(apkFile: File): CloneCompatibilityReport {
        if (!apkFile.exists() || !apkFile.isFile) {
            return CloneCompatibilityReport(
                packageName = "unknown.package",
                appLabel = apkFile.nameWithoutExtension,
                versionName = "",
                versionCode = null,
                minSdk = null,
                targetSdk = null,
                dexCount = 0,
                hasNativeLibs = false,
                jniPackageSymbols = emptyList(),
                isSplitApk = false,
                siblingSplitApks = emptyList(),
                sharedUserId = null,
                hasGoogleOrFirebase = false,
                hasBilling = false,
                hasDeviceAdminOrAuthenticator = false,
                providerAuthorities = emptyList(),
                customPermissions = emptyList(),
                relativeComponentCount = 0,
                warnings = listOf("Source APK file was not found."),
                blockingIssue = "Source APK file does not exist."
            )
        }

        val warnings = mutableListOf<String>()
        var pkg = "unknown.package"
        var label = apkFile.nameWithoutExtension
        var verName = ""
        var verCode: Long? = null
        var minSdk: Int? = null
        var targetSdk: Int? = null
        var dexCount = 0
        var hasNativeLibs = false
        var hasGoogle = false
        var hasBilling = false
        var hasDeviceAdminOrAuth = false
        var isSplit = false
        var sharedUid: String? = null
        val jniSymbols = LinkedHashSet<String>()
        val authorities = LinkedHashSet<String>()
        val customPerms = LinkedHashSet<String>()
        var relativeCount = 0
        var blocking: String? = null

        runCatching {
            ZipFile(apkFile).use { zip ->
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                if (manifestEntry == null) {
                    blocking = "APK is missing AndroidManifest.xml and cannot be cloned."
                    return@use
                }
                val arscIdToRef = zip.getEntry("resources.arsc")?.let { arscEntry ->
                    val arscBytes = zip.getInputStream(arscEntry).use { it.readBytes() }
                    ArscParser.parse(arscBytes).getOrNull()?.idToRefMap
                } ?: emptyMap()

                val rawManifest = zip.getInputStream(manifestEntry).use { it.readBytes() }
                val decodedXml = AxmlParser.decodeXml(rawManifest, arscIdToRef).getOrNull().orEmpty()
                val parsed = AxmlParser.parseManifest(rawManifest, arscIdToRef).getOrNull()
                if (parsed != null) {
                    pkg = parsed.packageName.ifBlank { "unknown.package" }
                    verName = parsed.versionName
                    verCode = parsed.versionCode
                    minSdk = parsed.minSdk
                    targetSdk = parsed.targetSdk
                    parsed.applicationInfo.label?.let { l ->
                        if (l.isNotBlank() && !l.startsWith("@")) label = l
                    }
                }

                if (decodedXml.isNotBlank()) {
                    val doc = parseXmlDocument(decodedXml)
                    if (doc != null) {
                        val root = doc.documentElement
                        sharedUid = getAndroidAttr(root, "sharedUserId").takeIf { it.isNotBlank() }
                        if (root.hasAttribute("split") ||
                            getAndroidAttr(root, "splitTypes").isNotBlank() ||
                            decodedXml.contains("isSplitRequired") ||
                            decodedXml.contains("com.android.vending.splits")
                        ) {
                            isSplit = true
                        }
                        val permNodes = root.getElementsByTagName("permission")
                        for (i in 0 until permNodes.length) {
                            val el = permNodes.item(i) as? Element ?: continue
                            val n = getAndroidAttr(el, "name")
                            if (pkg.isNotBlank() && n.startsWith("$pkg.")) customPerms.add(n)
                        }
                        val appNodes = root.getElementsByTagName("application")
                        if (appNodes.length > 0) {
                            val appEl = appNodes.item(0) as Element
                            val appNameAttr = getAndroidAttr(appEl, "name")
                            if (isRelativeClassName(appNameAttr)) relativeCount++
                            listOf("activity", "activity-alias", "service", "receiver", "provider").forEach { tag ->
                                val nodes = appEl.getElementsByTagName(tag)
                                for (i in 0 until nodes.length) {
                                    val el = nodes.item(i) as? Element ?: continue
                                    val compName = getAndroidAttr(el, "name")
                                    if (isRelativeClassName(compName)) relativeCount++
                                    if (tag == "provider") {
                                        val auth = getAndroidAttr(el, "authorities")
                                        auth.split(';').map { it.trim() }.filter { it.isNotBlank() }.forEach {
                                            authorities.add(it)
                                        }
                                    }
                                    val perm = getAndroidAttr(el, "permission")
                                    if (perm.contains("BIND_DEVICE_ADMIN") || perm.contains("ACCOUNT_AUTHENTICATOR")) {
                                        hasDeviceAdminOrAuth = true
                                    }
                                }
                            }
                        }
                        if (decodedXml.contains("com.android.vending.BILLING") || decodedXml.contains("billingclient")) {
                            hasBilling = true
                        }
                        if (decodedXml.contains("firebase") || decodedXml.contains("com.google.android.gms")) {
                            hasGoogle = true
                        }
                    }
                }

                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    val name = e.name
                    val lower = name.lowercase(Locale.ROOT)
                    when {
                        lower.endsWith(".dex") && !name.contains('/') -> dexCount++
                        lower.startsWith("lib/") && lower.endsWith(".so") -> {
                            hasNativeLibs = true
                            if (jniSymbols.size < 8 && pkg != "unknown.package" && e.size in 1..25_000_000L) {
                                val bytes = zip.getInputStream(e).use { it.readBytes() }
                                jniSymbols.addAll(DexPackageRewriter.findJniPackageSymbols(bytes, pkg, 8 - jniSymbols.size))
                            }
                        }
                        lower.contains("firebase") || lower.contains("google-services") -> hasGoogle = true
                        lower.contains("billingclient") -> hasBilling = true
                    }
                }
            }
        }.onFailure { err ->
            blocking = "Failed to inspect APK archive: ${err.message}"
        }

        val siblings = findSiblingSplitApks(apkFile)
        if (siblings.isNotEmpty()) isSplit = true

        if (sharedUid != null) {
            warnings += "Shared UID detected (android:sharedUserId=\"$sharedUid\"): Android blocks apps sharing a UID when signed with different keys (INSTALL_FAILED_SHARED_USER_INCOMPATIBLE)."
        }
        if (isSplit) {
            val siblingNote = if (siblings.isNotEmpty()) " (${siblings.size} sibling split APK(s) found in folder)." else "."
            warnings += "Split APK detected$siblingNote Single base APK alone may fail to install or run if required split config APKs are missing."
        }
        if (jniSymbols.isNotEmpty()) {
            warnings += "Native JNI symbols bound to original package detected (${jniSymbols.first()}): Modern mode keeps DEX class descriptors intact so JNI links continue working."
        } else if (hasNativeLibs) {
            warnings += "Contains native libraries (.so): apps verifying their package name or signature inside native code may fail after cloning."
        }
        if (hasGoogle) {
            warnings += "Google / Firebase services detected: Google Sign-In, Play Integrity, and FCM push depend on the original package name and signing certificate."
        }
        if (hasBilling) {
            warnings += "Play Billing detected: in-app purchases require the original Play-registered package and signature."
        }
        if (hasDeviceAdminOrAuth) {
            warnings += "Device Admin or Account Authenticator component detected: system binding permissions may restrict cloned behavior."
        }
        if (authorities.isNotEmpty()) {
            warnings += "${authorities.size} ContentProvider authority(ies) detected — Modern mode automatically remaps them to prevent INSTALL_FAILED_CONFLICTING_PROVIDER."
        }
        if (customPerms.isNotEmpty()) {
            warnings += "${customPerms.size} custom app-scoped permission(s) detected — Modern mode remaps them to prevent duplicate-permission install conflicts."
        }

        return CloneCompatibilityReport(
            packageName = pkg,
            appLabel = label,
            versionName = verName,
            versionCode = verCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            dexCount = dexCount,
            hasNativeLibs = hasNativeLibs,
            jniPackageSymbols = jniSymbols.toList(),
            isSplitApk = isSplit,
            siblingSplitApks = siblings,
            sharedUserId = sharedUid,
            hasGoogleOrFirebase = hasGoogle,
            hasBilling = hasBilling,
            hasDeviceAdminOrAuthenticator = hasDeviceAdminOrAuth,
            providerAuthorities = authorities.toList(),
            customPermissions = customPerms.toList(),
            relativeComponentCount = relativeCount,
            warnings = warnings,
            blockingIssue = blocking
        )
    }

    private fun findSiblingSplitApks(baseApk: File): List<File> {
        val parent = baseApk.parentFile ?: return emptyList()
        val files = parent.listFiles()?.filter { it.isFile && it.extension.equals("apk", ignoreCase = true) }.orEmpty()
        return files.filter { f ->
            if (f.absolutePath == baseApk.absolutePath) return@filter false
            val l = f.name.lowercase(Locale.ROOT)
            l.startsWith("split_") || l.startsWith("config.") || l.contains(".split.")
        }.sortedBy { it.name }
    }

    fun cloneApk(
        context: Context,
        sourceApk: File,
        outputApk: File,
        options: ApkCloneOptions
    ): Flow<ApkCloneProgress> = flow {
        val tempRoot = File(context.cacheDir, "clone_tmp/${System.currentTimeMillis()}_${System.nanoTime()}")
        var stagedOutput: File? = null
        try {
            if (!sourceApk.exists() || !sourceApk.isFile) {
                throw IllegalArgumentException("Source APK does not exist.")
            }
            if (sourceApk.canonicalPath == outputApk.canonicalPath) {
                throw IllegalArgumentException("Output APK must be saved separately from the original APK.")
            }
            tempRoot.mkdirs()

            emit(ApkCloneProgress("Inspecting source APK…", 0, 1))
            val compat = analyzeCloneCompatibilityDetailed(sourceApk)
            compat.blockingIssue?.let { throw IllegalStateException(it) }

            val newPkg = options.newPackageName.trim()
            val pkgErr = validatePackageName(newPkg, compat.packageName)
            if (pkgErr != null) throw IllegalArgumentException(pkgErr)

            val compatibilityWarnings = compat.warnings.toMutableList()
            val methodLabel = if (options.useLegacyMethod) "Old (Legacy)" else "Modern"

            var rawManifest: ByteArray? = null
            var arscIdToRef: Map<Int, String> = emptyMap()
            var arscRefToId: Map<String, Int> = emptyMap()
            var totalEntries = 0
            val origDexClassCounts = linkedMapOf<String, Int>()
            val origDexBytes = linkedMapOf<String, ByteArray>()

            ZipFile(sourceApk).use { zip ->
                val list = zip.entries().toList().filter { !it.isDirectory }
                totalEntries = list.size.coerceAtLeast(1)
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                    ?: throw IllegalStateException("APK is missing AndroidManifest.xml.")
                rawManifest = zip.getInputStream(manifestEntry).use { it.readBytes() }
                zip.getEntry("resources.arsc")?.let { arscEntry ->
                    val arscBytes = zip.getInputStream(arscEntry).use { it.readBytes() }
                    ArscParser.parse(arscBytes).getOrNull()?.let { table ->
                        arscIdToRef = table.idToRefMap
                        arscRefToId = table.idToRefMap.entries.associate { (id, ref) -> ref to id }
                    }
                }
                if (!options.useLegacyMethod && options.rewriteDexReferences) {
                    for (entry in list) {
                        if (entry.name.endsWith(".dex") && !entry.name.contains('/')) {
                            val bytes = zip.getInputStream(entry).use { it.readBytes() }
                            origDexBytes[entry.name] = bytes
                            DexPackageRewriter.verifyDexBytes(bytes).getOrNull()?.let { c ->
                                origDexClassCounts[entry.name] = c
                            }
                        }
                    }
                }
            }

            emit(ApkCloneProgress("Rewriting AndroidManifest.xml ($methodLabel)…", 0, totalEntries))
            val decodedXml = AxmlParser.decodeXml(rawManifest!!, arscIdToRef).getOrThrow()
            val transform = rewriteManifestForClone(decodedXml, options)
            val compiledManifest = AxmlEncoder.compileXmlToBinary(
                xmlText = transform.updatedXml,
                resourceRefToId = arscRefToId
            ).getOrThrow()

            // Immediate manifest round-trip check
            val verifyParsed = AxmlParser.parseManifest(compiledManifest, arscIdToRef).getOrThrow()
            if (verifyParsed.packageName != newPkg) {
                throw IllegalStateException("Manifest verification failed: resulting package '${verifyParsed.packageName}' does not match '$newPkg'.")
            }

            // Modern mode: real bytecode-safe DEX package/authority/permission/URI string rewriting
            val rewrittenDexMap = linkedMapOf<String, ByteArray>()
            var dexStats: DexPackageRewriteStats? = null
            if (!options.useLegacyMethod && options.rewriteDexReferences && origDexBytes.isNotEmpty()) {
                val knownClassNames = DexPackageRewriter.collectClassNames(origDexBytes)
                var dexModified = 0
                var totalRewritten = 0
                var totalPreserved = 0
                val unresolvedAll = LinkedHashSet<String>()
                val failedDex = mutableListOf<String>()

                origDexBytes.entries.forEachIndexed { idx, (dexName, rawDex) ->
                    emit(
                        ApkCloneProgress(
                            stage = "Rewriting DEX references ($dexName, ${idx + 1}/${origDexBytes.size})…",
                            processedEntries = idx,
                            totalEntries = totalEntries
                        )
                    )
                    val outcome = DexPackageRewriter.rewriteDexBytes(
                        dexName = dexName,
                        originalBytes = rawDex,
                        oldPkg = transform.originalPackage,
                        newPkg = newPkg,
                        authorityMap = transform.authorityMap,
                        permissionMap = transform.permissionMap,
                        knownClassNames = knownClassNames,
                        tempDir = tempRoot
                    )
                    rewrittenDexMap[dexName] = outcome.bytes
                    if (outcome.modified) dexModified++
                    totalRewritten += outcome.stringsRewritten
                    totalPreserved += outcome.preservedClassRefs
                    if (unresolvedAll.size < 40) unresolvedAll.addAll(outcome.unresolvedRefs)
                    outcome.error?.let { err ->
                        failedDex += dexName
                        compatibilityWarnings += err
                    }
                }
                dexStats = DexPackageRewriteStats(
                    dexFilesScanned = origDexBytes.size,
                    dexFilesModified = dexModified,
                    stringsRewritten = totalRewritten,
                    preservedClassReferences = totalPreserved,
                    unresolvedPackageStrings = unresolvedAll.toList(),
                    failedDexFiles = failedDex
                )
            }

            // Pack aligned APK strictly inside private cacheDir
            val tempUnsigned = File(tempRoot, "clone_unsigned.apk")
            var resourceXmlPatchedCount = 0
            ZipFile(sourceApk).use { zip ->
                ApkZipAligner.AlignedZipWriter(FileOutputStream(tempUnsigned)).use { writer ->
                    val entries = zip.entries()
                    var count = 0
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        if (e.isDirectory) continue
                        count++
                        val name = e.name
                        if (ApkZipAligner.isLegacySignatureEntry(name)) continue

                        val lower = name.lowercase(Locale.ROOT)
                        when {
                            name == "AndroidManifest.xml" -> {
                                writer.writeEntry(name, compiledManifest, stored = false)
                            }
                            rewrittenDexMap.containsKey(name) -> {
                                val dexBytes = rewrittenDexMap[name]!!
                                writer.writeEntry(name, dexBytes, stored = (e.method == ZipEntry.STORED))
                            }
                            lower == "resources.arsc" -> {
                                val arscBytes = zip.getInputStream(e).use { it.readBytes() }
                                writer.writeEntry(name, arscBytes, stored = true, alignment = 4)
                            }
                            lower.startsWith("lib/") && lower.endsWith(".so") -> {
                                val soBytes = zip.getInputStream(e).use { it.readBytes() }
                                if (e.method == ZipEntry.STORED) {
                                    val align = if (ApkZipAligner.requires16KbAlignment(soBytes)) 16384 else 4096
                                    writer.writeEntry(name, soBytes, stored = true, alignment = align)
                                } else {
                                    writer.writeEntry(name, soBytes, stored = false)
                                }
                            }
                            !options.useLegacyMethod && options.rewriteResourceXmlReferences &&
                                lower.startsWith("res/xml/") && lower.endsWith(".xml") && e.size in 1..256_000L -> {
                                val rawXmlBytes = zip.getInputStream(e).use { it.readBytes() }
                                val patched = tryPatchResourceXml(
                                    rawBytes = rawXmlBytes,
                                    oldPkg = transform.originalPackage,
                                    newPkg = newPkg,
                                    authorityMap = transform.authorityMap,
                                    permissionMap = transform.permissionMap,
                                    arscIdToRef = arscIdToRef,
                                    arscRefToId = arscRefToId
                                )
                                if (patched != null) {
                                    resourceXmlPatchedCount++
                                    writer.writeEntry(name, patched, stored = false)
                                } else {
                                    writer.writeEntry(name, rawXmlBytes, stored = (e.method == ZipEntry.STORED))
                                }
                            }
                            e.method == ZipEntry.STORED && e.size >= 0 && e.crc >= 0 -> {
                                writer.writeStoredFromStream(
                                    name = name,
                                    size = e.size,
                                    crc = e.crc,
                                    alignment = 4
                                ) { out ->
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
                                ApkCloneProgress(
                                    stage = "Packing & aligning entries ($count/$totalEntries)…",
                                    processedEntries = count,
                                    totalEntries = totalEntries
                                )
                            )
                        }
                    }
                }
            }

            // Sign strictly inside private tempRoot first
            var signedOk = false
            var sigReport: ApkSignatureReport? = null
            val candidateFile = File(tempRoot, "clone_final.apk")
            if (options.autoSign) {
                emit(ApkCloneProgress("Signing & verifying cloned APK…", totalEntries, totalEntries))
                val ksFile = options.keystoreFile?.takeIf { it.exists() }
                    ?: ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
                val signRes = ApkSigningEngine.signApk(
                    inputApk = tempUnsigned,
                    outputApk = candidateFile,
                    keystoreFile = ksFile,
                    storePassword = options.storePassword,
                    alias = options.keyAlias,
                    keyPassword = options.keyPassword,
                    v1Enabled = options.schemePreset.v1,
                    v2Enabled = options.schemePreset.v2,
                    v3Enabled = options.schemePreset.v3
                ).getOrThrow()
                sigReport = signRes.verification
                signedOk = signRes.verification.isVerified
            } else {
                tempUnsigned.copyTo(candidateFile, overwrite = true)
                compatibilityWarnings += "Output APK is UNSIGNED because Auto Sign was disabled. Sign it via Sign APK before installing."
            }
            stagedOutput = candidateFile

            // Comprehensive post-clone validation
            emit(ApkCloneProgress("Validating cloned APK…", totalEntries, totalEntries))
            val validation = validateClonedApk(
                outputApk = candidateFile,
                originalPackage = transform.originalPackage,
                expectedNewPackage = newPkg,
                expectedDexCounts = origDexClassCounts,
                arscIdToRef = arscIdToRef,
                autoSign = options.autoSign,
                signatureReport = sigReport,
                dexStats = dexStats,
                compat = compat
            )
            if (validation.hasBlockingErrors) {
                val reasons = validation.checks
                    .filter { it.status == CloneCheckStatus.FAIL }
                    .joinToString(" | ") { "${it.title}: ${it.detail}" }
                throw IllegalStateException("Cloned APK failed validation — $reasons")
            }

            // Atomic commit into `/storage/emulated/0/N Manager/APK/` (never leaves partial/broken APKs)
            outputApk.parentFile?.mkdirs()
            val finalTmp = File(outputApk.parentFile, ".pending_${System.nanoTime()}_${outputApk.name}")
            try {
                candidateFile.copyTo(finalTmp, overwrite = true)
                if (outputApk.exists()) {
                    throw IllegalStateException("Output file already exists: ${outputApk.name}")
                }
                if (!finalTmp.renameTo(outputApk)) {
                    finalTmp.copyTo(outputApk, overwrite = true)
                    finalTmp.delete()
                }
            } finally {
                if (finalTmp.exists()) finalTmp.delete()
            }

            val result = ApkCloneResult(
                sourceApk = sourceApk,
                outputApk = outputApk,
                originalPackage = transform.originalPackage,
                newPackage = newPkg,
                newAppName = options.newAppName.trim(),
                expandedComponentsCount = transform.expandedComponentsCount,
                renamedAuthoritiesCount = transform.renamedAuthoritiesCount,
                renamedPermissionsCount = transform.renamedPermissionsCount,
                signedAndVerified = signedOk,
                signatureReport = sigReport,
                warnings = compatibilityWarnings,
                methodLabel = methodLabel,
                dexStats = dexStats,
                resourceXmlPatchedCount = resourceXmlPatchedCount,
                validationReport = validation,
                isSplitApk = compat.isSplitApk
            )
            emit(
                ApkCloneProgress(
                    stage = if (signedOk) "Cloned, signed & verified" else "Cloned & validated (unsigned)",
                    processedEntries = totalEntries,
                    totalEntries = totalEntries,
                    isFinished = true,
                    result = result
                )
            )
        } catch (t: Throwable) {
            emit(
                ApkCloneProgress(
                    stage = "Clone failed",
                    processedEntries = 0,
                    totalEntries = 1,
                    isFinished = true,
                    error = t.message ?: "Failed to clone APK"
                )
            )
        } finally {
            stagedOutput?.delete()
            tempRoot.deleteRecursively()
        }
    }.flowOn(Dispatchers.IO)

    private fun validateClonedApk(
        outputApk: File,
        originalPackage: String,
        expectedNewPackage: String,
        expectedDexCounts: Map<String, Int>,
        arscIdToRef: Map<Int, String>,
        autoSign: Boolean,
        signatureReport: ApkSignatureReport?,
        dexStats: DexPackageRewriteStats?,
        compat: CloneCompatibilityReport
    ): CloneValidationReport {
        val checks = mutableListOf<CloneValidationCheck>()

        var hasManifest = false
        var hasArsc = false
        var arscStored: Boolean? = null
        var arscValid = false
        var arscAligned4: Boolean? = null
        var zipValid = false
        var pkgNameActual = ""
        var targetSdk: Int? = null
        var danglingRelative = 0
        var dexErrors = 0
        var dexCountActual = 0
        val seenNames = HashSet<String>()
        var dupEntries = 0

        runCatching {
            ZipFile(outputApk).use { zip ->
                zipValid = true
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    if (!seenNames.add(e.name)) dupEntries++
                    when {
                        e.name == "AndroidManifest.xml" -> {
                            hasManifest = true
                            val raw = zip.getInputStream(e).use { it.readBytes() }
                            val parsed = AxmlParser.parseManifest(raw, arscIdToRef).getOrNull()
                            if (parsed != null) {
                                pkgNameActual = parsed.packageName
                                targetSdk = parsed.targetSdk
                                val allComps = buildList {
                                    parsed.applicationInfo.name?.let(::add)
                                    addAll(parsed.activities)
                                    addAll(parsed.services)
                                    addAll(parsed.receivers)
                                    addAll(parsed.providers)
                                }
                                danglingRelative = allComps.count { isRelativeClassName(it) }
                            }
                        }
                        e.name == "resources.arsc" -> {
                            hasArsc = true
                            arscStored = (e.method == ZipEntry.STORED)
                            val raw = zip.getInputStream(e).use { it.readBytes() }
                            arscValid = ArscParser.parse(raw).isSuccess
                            val off = ApkZipAligner.inspectEntryDataOffset(outputApk, "resources.arsc")
                            if (off != null && off > 0L) {
                                arscAligned4 = (off % 4L == 0L)
                            }
                        }
                        e.name.endsWith(".dex") && !e.name.contains('/') -> {
                            dexCountActual++
                            val raw = zip.getInputStream(e).use { it.readBytes() }
                            val verifiedCount = DexPackageRewriter.verifyDexBytes(raw).getOrNull()
                            if (verifiedCount == null) {
                                dexErrors++
                            } else {
                                val expected = expectedDexCounts[e.name]
                                if (expected != null && verifiedCount != expected) dexErrors++
                            }
                        }
                    }
                }
            }
        }

        // 1. Package identity changed
        checks += when {
            !hasManifest || pkgNameActual.isBlank() -> CloneValidationCheck(
                "PKG_ID", "Package Identity", CloneCheckStatus.FAIL, "AndroidManifest.xml missing or unreadable."
            )
            pkgNameActual == expectedNewPackage && pkgNameActual != originalPackage -> CloneValidationCheck(
                "PKG_ID", "Package Identity", CloneCheckStatus.PASS, "$originalPackage → $pkgNameActual"
            )
            else -> CloneValidationCheck(
                "PKG_ID", "Package Identity", CloneCheckStatus.FAIL, "Expected '$expectedNewPackage', found '$pkgNameActual'."
            )
        }

        // 2. Manifest references
        checks += when {
            !hasManifest -> CloneValidationCheck("MANIFEST", "Manifest References", CloneCheckStatus.FAIL, "Manifest missing.")
            danglingRelative > 0 -> CloneValidationCheck(
                "MANIFEST", "Manifest References", CloneCheckStatus.WARN, "$danglingRelative relative component name(s) remain unexpanded."
            )
            else -> CloneValidationCheck(
                "MANIFEST", "Manifest References", CloneCheckStatus.PASS, "All component names are fully qualified."
            )
        }

        // 3. DEX consistency
        checks += when {
            dexErrors > 0 -> CloneValidationCheck(
                "DEX", "DEX References & Structure", CloneCheckStatus.FAIL, "$dexErrors DEX file(s) failed header/class-count verification."
            )
            dexStats != null && dexStats.failedDexFiles.isNotEmpty() -> CloneValidationCheck(
                "DEX", "DEX References & Structure", CloneCheckStatus.WARN,
                "$dexCountActual DEX valid; ${dexStats.stringsRewritten} strings rewritten; skipped ${dexStats.failedDexFiles.joinToString()}."
            )
            dexStats != null && dexStats.unresolvedPackageStrings.isNotEmpty() -> CloneValidationCheck(
                "DEX", "DEX References & Structure", CloneCheckStatus.WARN,
                "$dexCountActual DEX valid; ${dexStats.stringsRewritten} rewritten, ${dexStats.preservedClassReferences} class refs kept, ${dexStats.unresolvedPackageStrings.size} hardcoded string(s) noted."
            )
            dexStats != null -> CloneValidationCheck(
                "DEX", "DEX References & Structure", CloneCheckStatus.PASS,
                "$dexCountActual DEX valid; ${dexStats.stringsRewritten} strings rewritten, ${dexStats.preservedClassReferences} class refs preserved."
            )
            else -> CloneValidationCheck(
                "DEX", "DEX References & Structure", CloneCheckStatus.PASS,
                "$dexCountActual DEX file(s) valid (preserved untouched)."
            )
        }

        // 4. Resources preserved & aligned
        val mustAlignArsc = targetSdk == null || targetSdk!! >= 30
        checks += when {
            !hasArsc -> CloneValidationCheck(
                "RES", "Resources Preserved", CloneCheckStatus.INFO, "No resources.arsc present in source APK."
            )
            !arscValid -> CloneValidationCheck(
                "RES", "Resources Preserved", CloneCheckStatus.FAIL, "resources.arsc failed integrity check."
            )
            mustAlignArsc && (arscStored != true || arscAligned4 == false) -> CloneValidationCheck(
                "RES", "Resources Preserved", CloneCheckStatus.WARN, "resources.arsc parsed OK, but alignment check reported stored=$arscStored aligned4=$arscAligned4."
            )
            else -> CloneValidationCheck(
                "RES", "Resources Preserved", CloneCheckStatus.PASS, "resources.arsc valid, STORED & 4-byte aligned."
            )
        }

        // 5. APK ZIP structure
        checks += when {
            !zipValid || dupEntries > 0 -> CloneValidationCheck(
                "ZIP", "APK Structure", CloneCheckStatus.FAIL, if (!zipValid) "Invalid ZIP archive." else "$dupEntries duplicate entry(ies) found."
            )
            else -> CloneValidationCheck(
                "ZIP", "APK Structure", CloneCheckStatus.PASS, "${seenNames.size} entries verified, original untouched."
            )
        }

        // 6. Signature
        checks += when {
            !autoSign -> CloneValidationCheck(
                "SIG", "Signature", CloneCheckStatus.WARN, "Unsigned by choice — sign via Sign APK before installing."
            )
            signatureReport?.isVerified == true -> {
                val schemes = buildList {
                    if (signatureReport.v1Scheme) add("V1")
                    if (signatureReport.v2Scheme) add("V2")
                    if (signatureReport.v3Scheme) add("V3")
                }.joinToString("+").ifEmpty { "Verified" }
                CloneValidationCheck("SIG", "Signature", CloneCheckStatus.PASS, "Valid ($schemes).")
            }
            else -> CloneValidationCheck(
                "SIG", "Signature", CloneCheckStatus.FAIL, signatureReport?.errors?.firstOrNull() ?: "Auto-signature verification failed."
            )
        }

        // 7. Install compatibility
        checks += when {
            compat.sharedUserId != null -> CloneValidationCheck(
                "COMPAT", "Install Compatibility", CloneCheckStatus.WARN, "sharedUserId='${compat.sharedUserId}' may block install with different signature."
            )
            compat.isSplitApk -> CloneValidationCheck(
                "COMPAT", "Install Compatibility", CloneCheckStatus.WARN, "Split APK detected — base APK alone may require matching splits."
            )
            else -> CloneValidationCheck(
                "COMPAT", "Install Compatibility", CloneCheckStatus.PASS, "Standard single APK (API ${compat.minSdk ?: "?"}+)."
            )
        }

        val hasBlocking = checks.any { it.status == CloneCheckStatus.FAIL }
        val passCount = checks.count { it.status == CloneCheckStatus.PASS }
        val warnCount = checks.count { it.status == CloneCheckStatus.WARN }
        val failCount = checks.count { it.status == CloneCheckStatus.FAIL }
        val summary = "$passCount passed • $warnCount warning(s) • $failCount failed"
        return CloneValidationReport(checks = checks, hasBlockingErrors = hasBlocking, summary = summary)
    }

    private fun tryPatchResourceXml(
        rawBytes: ByteArray,
        oldPkg: String,
        newPkg: String,
        authorityMap: Map<String, String>,
        permissionMap: Map<String, String>,
        arscIdToRef: Map<Int, String>,
        arscRefToId: Map<String, Int>
    ): ByteArray? {
        if (oldPkg.isBlank() || oldPkg == newPkg) return null
        val decoded = AxmlParser.decodeXml(rawBytes, arscIdToRef).getOrNull() ?: return null
        if (!decoded.contains(oldPkg) && authorityMap.keys.none { decoded.contains(it) }) return null
        return runCatching {
            val doc = parseXmlDocument(decoded) ?: return null
            var changed = false
            val allNodes = doc.getElementsByTagName("*")
            for (i in 0 until allNodes.length) {
                val el = allNodes.item(i) as? Element ?: continue
                val targetPkg = getAndroidAttr(el, "targetPackage")
                if (targetPkg == oldPkg) {
                    setAndroidAttr(el, "targetPackage", newPkg)
                    changed = true
                }
                val contentAuth = getAndroidAttr(el, "contentAuthority")
                if (contentAuth.isNotBlank()) {
                    val mapped = authorityMap[contentAuth]
                        ?: if (contentAuth == oldPkg) newPkg
                        else if (contentAuth.startsWith("$oldPkg.")) newPkg + contentAuth.removePrefix(oldPkg)
                        else null
                    if (mapped != null && mapped != contentAuth) {
                        setAndroidAttr(el, "contentAuthority", mapped)
                        changed = true
                    }
                }
                val valueAttr = getAndroidAttr(el, "value")
                if (valueAttr.isNotBlank()) {
                    val mapped = authorityMap[valueAttr] ?: permissionMap[valueAttr]
                    if (mapped != null && mapped != valueAttr) {
                        setAndroidAttr(el, "value", mapped)
                        changed = true
                    }
                }
            }
            if (!changed) return null
            AxmlEncoder.compileXmlToBinary(serializeDoc(doc), arscRefToId).getOrNull()
        }.getOrNull()
    }

    private data class ManifestTransformResult(
        val updatedXml: String,
        val originalPackage: String,
        val expandedComponentsCount: Int,
        val renamedAuthoritiesCount: Int,
        val renamedPermissionsCount: Int,
        val authorityMap: Map<String, String>,
        val permissionMap: Map<String, String>
    )

    private fun rewriteManifestForClone(
        xmlText: String,
        options: ApkCloneOptions
    ): ManifestTransformResult {
        val doc = parseXmlDocument(xmlText)
            ?: throw IllegalArgumentException("Failed to parse decoded AndroidManifest.xml.")
        val root = doc.documentElement ?: throw IllegalArgumentException("Missing <manifest> root element.")
        if (!root.hasAttribute("xmlns:android")) {
            root.setAttribute("xmlns:android", ANDROID_NS)
        }

        val oldPkg = root.getAttribute("package").trim()
        val newPkg = options.newPackageName.trim()
        val pkgError = validatePackageName(newPkg, oldPkg)
        if (pkgError != null) throw IllegalArgumentException(pkgError)

        root.setAttribute("package", newPkg)

        var expandedCount = 0
        var renamedAuthorities = 0
        var renamedPermissions = 0
        val authorityMap = LinkedHashMap<String, String>()
        val renamedPermMap = LinkedHashMap<String, String>()

        fun expandClassName(rawName: String): String {
            if (rawName.isBlank() || oldPkg.isBlank()) return rawName
            return when {
                rawName.startsWith(".") -> {
                    expandedCount++
                    oldPkg + rawName
                }
                !rawName.contains(".") -> {
                    expandedCount++
                    "$oldPkg.$rawName"
                }
                else -> rawName
            }
        }

        fun rewriteScopedProcess(proc: String): String {
            return when {
                proc.isBlank() || proc.startsWith(":") || oldPkg.isBlank() -> proc
                proc == oldPkg -> newPkg
                proc.startsWith("$oldPkg:") -> newPkg + proc.removePrefix(oldPkg)
                proc.startsWith("$oldPkg.") -> newPkg + proc.removePrefix(oldPkg)
                else -> proc
            }
        }

        fun rewriteTaskAffinity(affinity: String): String {
            return when {
                affinity.isBlank() || oldPkg.isBlank() -> affinity
                affinity == oldPkg -> newPkg
                affinity.startsWith("$oldPkg.") -> newPkg + affinity.removePrefix(oldPkg)
                else -> affinity
            }
        }

        // Rename custom <permission>, <permission-group>, and matching <uses-permission*> declarations in Modern mode
        if (!options.useLegacyMethod && options.renameCustomPermissions && oldPkg.isNotBlank()) {
            listOf("permission", "permission-group").forEach { tag ->
                val permNodes = root.getElementsByTagName(tag)
                for (i in 0 until permNodes.length) {
                    val el = permNodes.item(i) as? Element ?: continue
                    val permName = getAndroidAttr(el, "name")
                    if (permName.startsWith("$oldPkg.")) {
                        val updated = newPkg + permName.removePrefix(oldPkg)
                        setAndroidAttr(el, "name", updated)
                        renamedPermMap[permName] = updated
                        renamedPermissions++
                    }
                }
            }
            if (renamedPermMap.isNotEmpty()) {
                listOf("uses-permission", "uses-permission-sdk-23").forEach { tag ->
                    val usesPermNodes = root.getElementsByTagName(tag)
                    for (i in 0 until usesPermNodes.length) {
                        val el = usesPermNodes.item(i) as? Element ?: continue
                        val permName = getAndroidAttr(el, "name")
                        renamedPermMap[permName]?.let { mapped ->
                            setAndroidAttr(el, "name", mapped)
                        }
                    }
                }
            }
        }

        // Update <application> and expand relative class names
        val appNodes = root.getElementsByTagName("application")
        if (appNodes.length > 0) {
            val appEl = appNodes.item(0) as Element
            if (options.newAppName.isNotBlank()) {
                setAndroidAttr(appEl, "label", options.newAppName.trim())
            }
            listOf("name", "manageSpaceActivity", "backupAgent", "appComponentFactory").forEach { attr ->
                val cls = getAndroidAttr(appEl, attr)
                if (cls.isNotBlank()) {
                    setAndroidAttr(appEl, attr, expandClassName(cls))
                }
            }
            if (!options.useLegacyMethod) {
                val appProc = getAndroidAttr(appEl, "process")
                if (appProc.isNotBlank()) setAndroidAttr(appEl, "process", rewriteScopedProcess(appProc))
                val appAffinity = getAndroidAttr(appEl, "taskAffinity")
                if (appAffinity.isNotBlank()) setAndroidAttr(appEl, "taskAffinity", rewriteTaskAffinity(appAffinity))
                val appPerm = getAndroidAttr(appEl, "permission")
                renamedPermMap[appPerm]?.let { setAndroidAttr(appEl, "permission", it) }
            }

            // Expand component names & rename conflicting provider authorities / permissions / process / affinity
            listOf("activity", "activity-alias", "service", "receiver", "provider").forEach { tag ->
                val nodes = appEl.getElementsByTagName(tag)
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    val compName = getAndroidAttr(el, "name")
                    if (compName.isNotBlank()) {
                        setAndroidAttr(el, "name", expandClassName(compName))
                    }
                    if (tag == "activity-alias") {
                        val targetAct = getAndroidAttr(el, "targetActivity")
                        if (targetAct.isNotBlank()) {
                            setAndroidAttr(el, "targetActivity", expandClassName(targetAct))
                        }
                    }
                    if (!options.useLegacyMethod) {
                        val proc = getAndroidAttr(el, "process")
                        if (proc.isNotBlank()) setAndroidAttr(el, "process", rewriteScopedProcess(proc))
                        if (tag == "activity" || tag == "activity-alias") {
                            val aff = getAndroidAttr(el, "taskAffinity")
                            if (aff.isNotBlank()) setAndroidAttr(el, "taskAffinity", rewriteTaskAffinity(aff))
                        }
                        if (tag == "provider" && options.renameProviderAuthorities) {
                            val auth = getAndroidAttr(el, "authorities")
                            if (auth.isNotBlank()) {
                                val updatedAuth = auth.split(';').joinToString(";") { part ->
                                    val trimmedPart = part.trim()
                                    val mapped = when {
                                        oldPkg.isNotBlank() && trimmedPart == oldPkg -> newPkg
                                        oldPkg.isNotBlank() && trimmedPart.startsWith("$oldPkg.") -> {
                                            newPkg + trimmedPart.removePrefix(oldPkg)
                                        }
                                        oldPkg.isNotBlank() && trimmedPart.contains(oldPkg) -> {
                                            trimmedPart.replace(oldPkg, newPkg)
                                        }
                                        else -> "$newPkg.clone.$trimmedPart"
                                    }
                                    if (mapped != trimmedPart) authorityMap[trimmedPart] = mapped
                                    mapped
                                }
                                if (updatedAuth != auth) {
                                    setAndroidAttr(el, "authorities", updatedAuth)
                                    renamedAuthorities++
                                }
                            }
                        }
                        if (renamedPermMap.isNotEmpty()) {
                            listOf("permission", "readPermission", "writePermission").forEach { attr ->
                                val permAttr = getAndroidAttr(el, attr)
                                renamedPermMap[permAttr]?.let { mapped ->
                                    setAndroidAttr(el, attr, mapped)
                                }
                            }
                        }
                    }
                }
            }

            // Remap <meta-data android:value> only when it exactly matches a renamed authority or permission
            if (!options.useLegacyMethod && (authorityMap.isNotEmpty() || renamedPermMap.isNotEmpty())) {
                val metaNodes = appEl.getElementsByTagName("meta-data")
                for (i in 0 until metaNodes.length) {
                    val el = metaNodes.item(i) as? Element ?: continue
                    val value = getAndroidAttr(el, "value")
                    val mapped = authorityMap[value] ?: renamedPermMap[value]
                    if (mapped != null && mapped != value) {
                        setAndroidAttr(el, "value", mapped)
                    }
                }
            }
        }

        return ManifestTransformResult(
            updatedXml = serializeDoc(doc),
            originalPackage = oldPkg,
            expandedComponentsCount = expandedCount,
            renamedAuthoritiesCount = renamedAuthorities,
            renamedPermissionsCount = renamedPermissions,
            authorityMap = authorityMap,
            permissionMap = renamedPermMap
        )
    }

    private fun isRelativeClassName(name: String): Boolean {
        return name.isNotBlank() && (name.startsWith(".") || !name.contains("."))
    }

    private fun parseXmlDocument(xmlText: String): Document? {
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
        }.getOrNull()
    }

    private fun getAndroidAttr(el: Element, localName: String): String {
        return el.getAttributeNS(ANDROID_NS, localName).ifEmpty {
            el.getAttribute("android:$localName")
        }
    }

    private fun setAndroidAttr(el: Element, localName: String, value: String) {
        el.setAttributeNS(ANDROID_NS, "android:$localName", value)
    }

    private fun serializeDoc(doc: Document): String {
        val tf = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "utf-8")
            runCatching { setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4") }
        }
        val writer = StringWriter()
        tf.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString()
    }
}
