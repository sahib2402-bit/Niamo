package com.niamo.nmanager.apk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import com.niamo.nmanager.filesystem.HashAndCryptoUtils.toHexString
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class SigningSchemePreset(
    val displayName: String,
    val v1: Boolean,
    val v2: Boolean,
    val v3: Boolean,
    val minApiNote: String
) {
    V1_V2_V3("V1 + V2 + V3", true, true, true, "All Android versions (recommended)"),
    V1_V2("V1 + V2", true, true, false, "Android 4.0+ with v2 integrity"),
    V1_V3("V1 + V3", true, false, true, "Legacy JAR + key rotation"),
    V1_ONLY("V1", true, false, false, "Legacy JAR signing only"),
    V2_V3("V2 + V3 (Android 7.0+)", false, true, true, "Requires Android 7.0+"),
    V2_ONLY("V2 (Android 7.0+)", false, true, false, "Requires Android 7.0+"),
    V3_ONLY("V3 (Android 9.0+)", false, false, true, "Requires Android 9.0+");

    companion object {
        fun fromFlags(v1: Boolean, v2: Boolean, v3: Boolean): SigningSchemePreset? =
            entries.firstOrNull { it.v1 == v1 && it.v2 == v2 && it.v3 == v3 }
    }
}

enum class SignatureStatus(val label: String) {
    VALID("VALID"),
    INVALID("INVALID"),
    UNSUPPORTED("UNSUPPORTED")
}

data class KeystoreInspectResult(
    val keystoreFile: File,
    val storeType: String,
    val aliases: List<String>
)

data class ApkSignResult(
    val inputApk: File,
    val outputApk: File,
    val aliasUsed: String,
    val v1Enabled: Boolean,
    val v2Enabled: Boolean,
    val v3Enabled: Boolean,
    val verification: ApkSignatureReport
)

data class ApkOptimizeOptions(
    val performancePriority: Boolean = false,
    val fileSizePriority: Boolean = true,
    val ultraRecompression: Boolean = false,
    val autoSign: Boolean = true,
    val keystoreFile: File? = null,
    val storePassword: String = "android",
    val keyAlias: String = "nmanager_dev",
    val keyPassword: String = "android",
    val schemePreset: SigningSchemePreset = SigningSchemePreset.V1_V2_V3
)

data class ApkOptimizationCompatibility(
    val packageName: String,
    val targetSdk: Int?,
    val totalEntries: Int,
    val imageEntries: Int,
    val audioVideoEntries: Int,
    val nativeLibEntries: Int,
    val hasResourcesArsc: Boolean,
    val notes: List<String>
)

data class UnusedResourceCandidate(
    val entryPath: String,
    val sizeBytes: Long,
    val reason: String
)

data class ApkOptimizeResult(
    val inputApk: File,
    val outputApk: File,
    val beforeBytes: Long,
    val afterBytes: Long,
    val savedBytes: Long,
    val savedPercent: Double,
    val storedAlignedEntries: Int,
    val compressedEntries: Int,
    val recompressedImagesCount: Int,
    val imageBytesSaved: Long,
    val signedAndVerified: Boolean,
    val verification: ApkSignatureReport?,
    val warnings: List<String>
)

data class ApkOptimizeProgress(
    val stage: String,
    val processedEntries: Int,
    val totalEntries: Int,
    val isFinished: Boolean = false,
    val result: ApkOptimizeResult? = null,
    val error: String? = null
)

object ApkSigningEngine {

    private val IMAGE_EXTENSIONS = setOf(".png", ".jpg", ".jpeg", ".webp")
    private val MEDIA_EXTENSIONS = setOf(".ogg", ".mp3", ".mp4", ".wav", ".m4a", ".flac", ".aac")

    fun defaultDevKeystoreFile(context: Context): File =
        File(context.filesDir, "nmanager_dev_keystore.p12")

    fun customKeysDir(workspaceDir: File): File =
        File(workspaceDir, "keys").apply { mkdirs() }

    fun listSavedKeystores(workspaceDir: File): List<File> {
        val allowed = setOf("jks", "keystore", "p12", "pfx", "bks")
        val dirs = listOf(
            customKeysDir(workspaceDir),
            File(workspaceDir, "keystores")
        )
        return dirs
            .filter { it.exists() && it.isDirectory }
            .flatMap { dir -> dir.listFiles().orEmpty().toList() }
            .filter { it.isFile && it.extension.lowercase() in allowed }
            .distinctBy { it.canonicalPath }
            .sortedBy { it.name.lowercase() }
    }

    fun classifySignatureStatus(report: ApkSignatureReport): SignatureStatus {
        if (report.isVerified) return SignatureStatus.VALID
        val combined = (report.errors + report.warnings).joinToString(" ").lowercase()
        val unsupportedMarkers = listOf(
            "unsupported",
            "no supported",
            "unknown signature",
            "signature algorithm",
            "v4" // only when error specifically mentions unsupported v4 verification
        )
        val hasUnsupportedError = report.errors.any { err ->
            val l = err.lowercase()
            l.contains("unsupported") ||
                l.contains("unknown algorithm") ||
                l.contains("minsdkversion") && l.contains("not supported") ||
                (l.contains("v4") && l.contains("not supported"))
        }
        return if (hasUnsupportedError || (report.certificates.isEmpty() && unsupportedMarkers.take(3).any { it in combined })) {
            SignatureStatus.UNSUPPORTED
        } else {
            SignatureStatus.INVALID
        }
    }

    suspend fun ensureDevKeystore(
        context: Context,
        storePassword: String = "android",
        alias: String = "nmanager_dev",
        keyPassword: String = "android"
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val devKs = defaultDevKeystoreFile(context)
            if (devKs.exists()) {
                val existingValid = runCatching {
                    val ks = loadKeyStore(devKs, storePassword)
                    if (!ks.containsAlias(alias)) return@runCatching false
                    val cert = ks.getCertificate(alias) as? X509Certificate ?: return@runCatching false
                    val now = System.currentTimeMillis()
                    cert.notBefore.time <= now && cert.notAfter.time > now + (24L * 60L * 60L * 1000L)
                }.getOrDefault(false)
                if (existingValid) return@runCatching devKs
                devKs.delete()
            }
            createPkcs12Keystore(
                outputFile = devKs,
                storePassword = storePassword,
                alias = alias,
                keyPassword = keyPassword,
                commonName = "NManagerLocalDev",
                organization = "Niamo"
            ).getOrThrow()
            devKs
        }
    }

    suspend fun createPkcs12Keystore(
        outputFile: File,
        storePassword: String,
        alias: String,
        keyPassword: String,
        commonName: String,
        organization: String,
        orgUnit: String = "Mobile Engineering"
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(alias.isNotBlank()) { "Key alias cannot be empty" }
            require(storePassword.length >= 6) { "Keystore password must be at least 6 characters" }
            require(keyPassword.length >= 6) { "Key password must be at least 6 characters" }
            require(commonName.isNotBlank()) { "Common Name (CN) is required" }

            outputFile.parentFile?.mkdirs()
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            val pair = kpg.generateKeyPair()

            val cleanCn = commonName.replace(",", " ").trim()
            val cleanOrg = organization.ifBlank { "N Manager User" }.replace(",", " ").trim()
            val cleanOu = orgUnit.ifBlank { "Engineering" }.replace(",", " ").trim()
            val dn = "CN=$cleanCn, OU=$cleanOu, O=$cleanOrg"

            val cert = SelfSignedCertGenerator.generate(dn, pair)
            val ks = KeyStore.getInstance("PKCS12")
            ks.load(null, null)
            ks.setKeyEntry(alias.trim(), pair.private, keyPassword.toCharArray(), arrayOf(cert))
            FileOutputStream(outputFile).use { ks.store(it, storePassword.toCharArray()) }
            outputFile
        }
    }

    suspend fun inspectKeystoreAliases(
        keystoreFile: File,
        storePassword: String
    ): Result<KeystoreInspectResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!keystoreFile.exists()) throw IllegalArgumentException("Keystore file not found")
            val (ks, type) = loadKeyStoreWithType(keystoreFile, storePassword)
            val aliases = ks.aliases().toList().filter { ks.isKeyEntry(it) }
            if (aliases.isEmpty()) {
                throw IllegalStateException("No private key entries found in keystore")
            }
            KeystoreInspectResult(keystoreFile, type, aliases)
        }
    }

    suspend fun signApk(
        inputApk: File,
        outputApk: File,
        keystoreFile: File,
        storePassword: String,
        alias: String,
        keyPassword: String,
        v1Enabled: Boolean,
        v2Enabled: Boolean,
        v3Enabled: Boolean
    ): Result<ApkSignResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!inputApk.exists()) throw IllegalArgumentException("Input APK does not exist")
            if (!v1Enabled && !v2Enabled && !v3Enabled) {
                throw IllegalArgumentException("Enable at least one signature scheme (v1, v2, or v3)")
            }
            if (inputApk.canonicalPath == outputApk.canonicalPath) {
                throw IllegalArgumentException("Output APK must be a separate file so the original APK is preserved")
            }

            val ks = loadKeyStore(keystoreFile, storePassword)
            val resolvedAlias = alias.ifBlank {
                ks.aliases().toList().firstOrNull { ks.isKeyEntry(it) }
                    ?: throw IllegalStateException("No key entry found in keystore")
            }
            val privKey = ks.getKey(resolvedAlias, keyPassword.toCharArray()) as? PrivateKey
                ?: throw IllegalStateException("Alias '$resolvedAlias' has no private key or wrong key password")
            val certChain = ks.getCertificateChain(resolvedAlias)
                ?.mapNotNull { it as? X509Certificate }
                ?.takeIf { it.isNotEmpty() }
                ?: listOfNotNull(ks.getCertificate(resolvedAlias) as? X509Certificate)
            if (certChain.isEmpty()) {
                throw IllegalStateException("No X.509 certificate found for alias '$resolvedAlias'")
            }

            outputApk.parentFile?.mkdirs()
            val tempCleanApk = File(outputApk.parentFile, ".clean_${System.currentTimeMillis()}_${inputApk.name}")
            try {
                // Read minSdk from APK so ApkSigner embeds compatible v2/v3 signing metadata
                val apkMinSdk = runCatching {
                    ZipFile(inputApk).use { zip ->
                        zip.getEntry("AndroidManifest.xml")?.let { entry ->
                            val raw = zip.getInputStream(entry).use { it.readBytes() }
                            AxmlParser.parseManifest(raw).getOrNull()?.minSdk
                        }
                    }
                }.getOrNull()

                // Strip old signatures while enforcing exact 4-byte (resources.arsc) & 4KB/16KB (.so) alignment
                ApkZipAligner.copyAlignedStrippedApk(
                    srcApk = inputApk,
                    dstApk = tempCleanApk,
                    forceStoreNativeLibs = false
                )

                val signerConfig = ApkSigner.SignerConfig.Builder(resolvedAlias, privKey, certChain).build()
                val builder = ApkSigner.Builder(listOf(signerConfig))
                    .setInputApk(tempCleanApk)
                    .setOutputApk(outputApk)
                    .setV1SigningEnabled(v1Enabled)
                    .setV2SigningEnabled(v2Enabled)
                    .setV3SigningEnabled(v3Enabled)
                    .setAlignmentPreserved(true)
                if (apkMinSdk != null && apkMinSdk > 0) {
                    builder.setMinSdkVersion(apkMinSdk)
                }
                builder.build().sign()
            } finally {
                tempCleanApk.delete()
            }

            val verification = verifyApkDetailed(outputApk)
            ApkSignResult(
                inputApk = inputApk,
                outputApk = outputApk,
                aliasUsed = resolvedAlias,
                v1Enabled = v1Enabled,
                v2Enabled = v2Enabled,
                v3Enabled = v3Enabled,
                verification = verification
            )
        }
    }

    fun verifyApkDetailed(apkFile: File): ApkSignatureReport {
        return runCatching {
            val result = ApkVerifier.Builder(apkFile).build().verify()
            val certs = result.signerCertificates.map { cert ->
                val encoded = cert.encoded
                ApkCertificateInfo(
                    subject = cert.subjectX500Principal.name,
                    issuer = cert.issuerX500Principal.name,
                    serialNumber = cert.serialNumber.toString(16),
                    algorithm = cert.sigAlgName,
                    sha1 = MessageDigest.getInstance("SHA-1").digest(encoded).toHexString(),
                    sha256 = MessageDigest.getInstance("SHA-256").digest(encoded).toHexString(),
                    validFrom = cert.notBefore,
                    validUntil = cert.notAfter
                )
            }
            ApkSignatureReport(
                isVerified = result.isVerified,
                v1Scheme = result.isVerifiedUsingV1Scheme,
                v2Scheme = result.isVerifiedUsingV2Scheme,
                v3Scheme = result.isVerifiedUsingV3Scheme,
                v4Scheme = result.isVerifiedUsingV4Scheme,
                errors = result.allErrors.map { it.toString() },
                warnings = result.warnings.map { it.toString() },
                certificates = certs
            )
        }.getOrElse { err ->
            ApkSignatureReport(
                isVerified = false,
                v1Scheme = false,
                v2Scheme = false,
                v3Scheme = false,
                v4Scheme = false,
                errors = listOf("Verification error: ${err.message}"),
                warnings = emptyList(),
                certificates = emptyList()
            )
        }
    }

    suspend fun inspectOptimizationCompatibility(apkFile: File): Result<ApkOptimizationCompatibility> =
        withContext(Dispatchers.IO) {
            runCatching {
                var total = 0
                var images = 0
                var media = 0
                var nativeLibs = 0
                var hasArsc = false
                var targetSdk: Int? = null
                var pkg = "unknown.package"

                ZipFile(apkFile).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        if (e.isDirectory) continue
                        total++
                        val lower = e.name.lowercase()
                        when {
                            lower == "resources.arsc" -> hasArsc = true
                            IMAGE_EXTENSIONS.any { lower.endsWith(it) } -> images++
                            MEDIA_EXTENSIONS.any { lower.endsWith(it) } -> media++
                            lower.startsWith("lib/") && lower.endsWith(".so") -> nativeLibs++
                            lower == "androidmanifest.xml" -> {
                                val raw = zip.getInputStream(e).readBytes()
                                AxmlParser.parseManifest(raw).getOrNull()?.let { m ->
                                    targetSdk = m.targetSdk
                                    pkg = m.packageName
                                }
                            }
                        }
                    }
                }

                val notes = mutableListOf<String>()
                if (hasArsc && (targetSdk == null || targetSdk!! >= 30)) {
                    notes += "Android 11+ (targetSdk ${targetSdk ?: "30+"}) requires resources.arsc to stay uncompressed (STORED) and 4-byte aligned. N Manager preserves this automatically."
                }
                if (nativeLibs > 0) {
                    notes += "Contains $nativeLibs native library (.so) file(s). Performance priority stores and aligns them on 4KB boundaries for faster launch and Android 11+ compatibility."
                }
                if (images > 0) {
                    notes += "Contains $images image file(s). Ultra recompression performs safe lossless PNG/WebP checks and only replaces bytes when strictly smaller."
                }
                if (media > 0) {
                    notes += "Contains $media audio/video file(s). Already-compressed media is usually best stored uncompressed in Performance mode."
                }

                ApkOptimizationCompatibility(
                    packageName = pkg,
                    targetSdk = targetSdk,
                    totalEntries = total,
                    imageEntries = images,
                    audioVideoEntries = media,
                    nativeLibEntries = nativeLibs,
                    hasResourcesArsc = hasArsc,
                    notes = notes
                )
            }
        }

    /**
     * Read-only unused-resource analysis. Never auto-deletes files because apps can resolve
     * resources dynamically via Resources.getIdentifier().
     */
    suspend fun scanUnusedResourceCandidates(apkFile: File): Result<List<UnusedResourceCandidate>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resFiles = mutableListOf<Pair<String, Long>>()
                val referencedPaths = HashSet<String>()
                val referencedNames = HashSet<String>()
                val xmlAndDexBlobs = StringBuilder()

                ZipFile(apkFile).use { zip ->
                    val arscBytes = zip.getEntry("resources.arsc")?.let { zip.getInputStream(it).readBytes() }
                    val arsc = arscBytes?.let { ArscParser.parse(it).getOrNull() }
                    arsc?.entries?.forEach { entry ->
                        if (entry.valueText.startsWith("res/")) {
                            referencedPaths.add(entry.valueText)
                        }
                        referencedNames.add(entry.entryName)
                    }

                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        if (e.isDirectory) continue
                        val name = e.name
                        if (name.startsWith("res/")) {
                            resFiles += name to e.size.coerceAtLeast(0L)
                        }
                        if (name.endsWith(".xml") && e.size < 256_000) {
                            val bytes = zip.getInputStream(e).readBytes()
                            AxmlParser.decodeXml(bytes, arsc?.idToRefMap ?: emptyMap())
                                .getOrNull()
                                ?.let { xmlAndDexBlobs.append(it).append('\n') }
                        }
                    }
                }

                val xmlText = xmlAndDexBlobs.toString()
                resFiles.mapNotNull { (path, size) ->
                    val fileNameNoExt = path.substringAfterLast('/').substringBefore('.').substringBefore(".9")
                    val inArsc = path in referencedPaths || fileNameNoExt in referencedNames
                    val inXml = xmlText.contains(fileNameNoExt)
                    if (!inArsc && !inXml && !fileNameNoExt.startsWith("ic_launcher")) {
                        UnusedResourceCandidate(
                            entryPath = path,
                            sizeBytes = size,
                            reason = "Not referenced in ARSC table or decoded XML (may still be loaded dynamically)"
                        )
                    } else null
                }.sortedByDescending { it.sizeBytes }
            }
        }

    fun optimizeApkWithOptions(
        context: Context,
        inputApk: File,
        outputApk: File,
        options: ApkOptimizeOptions
    ): Flow<ApkOptimizeProgress> = flow {
        try {
            if (!inputApk.exists()) throw IllegalArgumentException("Input APK does not exist.")
            if (inputApk.canonicalPath == outputApk.canonicalPath) {
                throw IllegalArgumentException("Optimized output APK must be a separate file.")
            }
            if (!options.performancePriority && !options.fileSizePriority && !options.ultraRecompression) {
                throw IllegalArgumentException("Enable at least one optimization option.")
            }

            val beforeBytes = inputApk.length()
            val warnings = mutableListOf<String>()
            var targetSdk: Int? = null
            var storedAlignedCount = 0
            var compressedCount = 0
            var recompressedImages = 0
            var imageBytesSaved = 0L

            outputApk.parentFile?.mkdirs()
            val tempOptimized = File(outputApk.parentFile, ".opt_${System.currentTimeMillis()}_${inputApk.name}")

            try {
                ZipFile(inputApk).use { zip ->
                    val allEntries = zip.entries().toList().filter { !it.isDirectory }
                    val total = allEntries.size.coerceAtLeast(1)

                    zip.getEntry("AndroidManifest.xml")?.let { mEntry ->
                        val raw = zip.getInputStream(mEntry).readBytes()
                        targetSdk = AxmlParser.parseManifest(raw).getOrNull()?.targetSdk
                    }
                    val mustKeepArscStored = targetSdk == null || targetSdk!! >= 30
                    if (options.fileSizePriority && mustKeepArscStored) {
                        warnings += "resources.arsc was kept uncompressed & 4-byte aligned for Android 11+ (targetSdk ${targetSdk ?: "30+"}) compatibility."
                    }

                    val deflateLevel = if (options.fileSizePriority || options.ultraRecompression) 9 else 6
                    ZipOutputStream(FileOutputStream(tempOptimized)).apply {
                        setLevel(deflateLevel)
                    }.use { zos ->
                        var processed = 0
                        for (e in allEntries) {
                            processed++
                            val name = e.name
                            val upper = name.uppercase()
                            if (upper.startsWith("META-INF/") && (
                                    upper.endsWith(".SF") ||
                                        upper.endsWith(".RSA") ||
                                        upper.endsWith(".DSA") ||
                                        upper.endsWith(".EC") ||
                                        upper == "META-INF/MANIFEST.MF"
                                    )
                            ) {
                                continue
                            }

                            var data = zip.getInputStream(e).readBytes()
                            val lower = name.lowercase()
                            val isImage = IMAGE_EXTENSIONS.any { lower.endsWith(it) }
                            val isMedia = MEDIA_EXTENSIONS.any { lower.endsWith(it) }
                            val isNativeLib = lower.startsWith("lib/") && lower.endsWith(".so")
                            val isArsc = lower == "resources.arsc"
                            val isNinePatch = lower.endsWith(".9.png")

                            // Safe lossless recompression only when ultra mode is enabled and strictly smaller
                            if (options.ultraRecompression && isImage && !isNinePatch) {
                                val recompressed = tryLosslessImageRecompress(lower, data)
                                if (recompressed != null && recompressed.size < data.size) {
                                    imageBytesSaved += (data.size - recompressed.size)
                                    recompressedImages++
                                    data = recompressed
                                }
                            }

                            val keepStored = when {
                                isArsc && mustKeepArscStored -> true
                                isNativeLib && options.performancePriority -> true
                                isNativeLib && e.method == ZipEntry.STORED -> true
                                options.performancePriority && (isArsc || isImage || isMedia) -> true
                                options.fileSizePriority && !options.performancePriority -> false
                                else -> isArsc || isNativeLib || isImage || isMedia
                            }

                            val outEntry = ZipEntry(name)
                            if (keepStored) {
                                val crc = CRC32().apply { update(data) }.value
                                outEntry.method = ZipEntry.STORED
                                outEntry.size = data.size.toLong()
                                outEntry.compressedSize = data.size.toLong()
                                outEntry.crc = crc
                                // Preserve 4-byte / 4096-byte alignment marker hint via extra field when needed
                                val alignment = if (isNativeLib) 4096 else 4
                                val estimatedHeaderLen = 30 + name.toByteArray(Charsets.UTF_8).size
                                // Note: ApkSigner below enforces final exact zip alignment when autoSign is enabled.
                                if (alignment == 4 && estimatedHeaderLen % 4 != 0) {
                                    outEntry.extra = ByteArray(4 - (estimatedHeaderLen % 4))
                                }
                                storedAlignedCount++
                            } else {
                                outEntry.method = ZipEntry.DEFLATED
                                compressedCount++
                            }

                            zos.putNextEntry(outEntry)
                            zos.write(data)
                            zos.closeEntry()

                            if (processed % 12 == 0 || processed == total) {
                                emit(
                                    ApkOptimizeProgress(
                                        stage = if (options.ultraRecompression) {
                                            "Recompressing ($processed/$total)…"
                                        } else {
                                            "Optimizing ($processed/$total)…"
                                        },
                                        processedEntries = processed,
                                        totalEntries = total
                                    )
                                )
                            }
                        }
                    }

                    var signedVerified = false
                    var verification: ApkSignatureReport? = null
                    if (options.autoSign) {
                        emit(ApkOptimizeProgress("Aligning, signing & verifying…", total, total))
                        val ks = options.keystoreFile?.takeIf { it.exists() }
                            ?: ensureDevKeystore(context).getOrThrow()
                        val signRes = signApk(
                            inputApk = tempOptimized,
                            outputApk = outputApk,
                            keystoreFile = ks,
                            storePassword = options.storePassword,
                            alias = options.keyAlias,
                            keyPassword = options.keyPassword,
                            v1Enabled = options.schemePreset.v1,
                            v2Enabled = options.schemePreset.v2,
                            v3Enabled = options.schemePreset.v3
                        ).getOrThrow()
                        verification = signRes.verification
                        signedVerified = signRes.verification.isVerified
                        if (!signedVerified) {
                            warnings += "Signature verification reported issues on the optimized APK."
                        }
                    } else {
                        if (outputApk.exists()) outputApk.delete()
                        tempOptimized.copyTo(outputApk, overwrite = true)
                        warnings += "Optimized APK is UNSIGNED because Auto Sign was disabled."
                    }

                    val afterBytes = outputApk.length()
                    val savedBytes = beforeBytes - afterBytes
                    val savedPercent = if (beforeBytes > 0) (savedBytes.toDouble() / beforeBytes.toDouble()) * 100.0 else 0.0

                    if (savedBytes < 0 && options.performancePriority) {
                        warnings += "Performance priority stores resources uncompressed for faster runtime loading, which can increase APK file size."
                    }

                    emit(
                        ApkOptimizeProgress(
                            stage = "Optimization complete",
                            processedEntries = total,
                            totalEntries = total,
                            isFinished = true,
                            result = ApkOptimizeResult(
                                inputApk = inputApk,
                                outputApk = outputApk,
                                beforeBytes = beforeBytes,
                                afterBytes = afterBytes,
                                savedBytes = savedBytes,
                                savedPercent = savedPercent,
                                storedAlignedEntries = storedAlignedCount,
                                compressedEntries = compressedCount,
                                recompressedImagesCount = recompressedImages,
                                imageBytesSaved = imageBytesSaved,
                                signedAndVerified = signedVerified,
                                verification = verification,
                                warnings = warnings
                            )
                        )
                    )
                }
            } finally {
                tempOptimized.delete()
            }
        } catch (t: Throwable) {
            emit(
                ApkOptimizeProgress(
                    stage = "Optimization failed",
                    processedEntries = 0,
                    totalEntries = 1,
                    isFinished = true,
                    error = t.message ?: "Optimization failed"
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun tryLosslessImageRecompress(lowerName: String, originalBytes: ByteArray): ByteArray? {
        return runCatching {
            val bmp = BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size) ?: return null
            val out = ByteArrayOutputStream()
            val ok = when {
                lowerName.endsWith(".png") -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                lowerName.endsWith(".webp") -> {
                    val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSLESS
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        bmp.compress(fmt, 100, out)
                    } else {
                        false
                    }
                }
                else -> false
            }
            bmp.recycle()
            if (ok) out.toByteArray() else null
        }.getOrNull()
    }

    suspend fun optimizeApk(
        context: Context,
        inputApk: File,
        outputApk: File
    ): Result<ApkSignResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!inputApk.exists()) throw IllegalArgumentException("Input APK does not exist")
            if (inputApk.canonicalPath == outputApk.canonicalPath) {
                throw IllegalArgumentException("Optimized output APK must be a separate file")
            }
            var finalResult: ApkOptimizeResult? = null
            var finalError: String? = null
            optimizeApkWithOptions(
                context = context,
                inputApk = inputApk,
                outputApk = outputApk,
                options = ApkOptimizeOptions(
                    performancePriority = true,
                    fileSizePriority = false,
                    ultraRecompression = false,
                    autoSign = true
                )
            ).collect { p ->
                if (p.isFinished) {
                    finalResult = p.result
                    finalError = p.error
                }
            }
            if (finalError != null || finalResult == null) {
                throw IllegalStateException(finalError ?: "Optimization failed")
            }
            val verification = finalResult!!.verification ?: verifyApkDetailed(outputApk)
            ApkSignResult(
                inputApk = inputApk,
                outputApk = outputApk,
                aliasUsed = "nmanager_dev",
                v1Enabled = true,
                v2Enabled = true,
                v3Enabled = true,
                verification = verification
            )
        }
    }

    private fun stripExistingMetaInfSignatures(srcApk: File, dstApk: File) {
        ApkZipAligner.copyAlignedStrippedApk(srcApk, dstApk, forceStoreNativeLibs = false)
    }

    private fun loadKeyStore(file: File, password: String): KeyStore =
        loadKeyStoreWithType(file, password).first

    private fun loadKeyStoreWithType(file: File, password: String): Pair<KeyStore, String> {
        val candidates = listOf("PKCS12", "JKS", "BKS")
        var lastError: Throwable? = null
        for (type in candidates) {
            try {
                val ks = KeyStore.getInstance(type)
                FileInputStream(file).use { ks.load(it, password.toCharArray()) }
                return ks to type
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw IllegalStateException("Failed to open keystore (wrong password or unsupported format): ${lastError?.message}")
    }
}
