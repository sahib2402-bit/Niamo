package com.niamo.nmanager.security

import android.content.Context
import android.util.Base64
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.SigningSchemePreset
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class ApkComponentEntry(
    val path: String,
    val sizeBytes: Long,
    val crc: Long,
    val sha256: String = ""
)

data class ApkProtectionAnalysis(
    val apkFile: File,
    val packageName: String,
    val versionName: String,
    val versionCode: Long?,
    val targetSdk: Int?,
    val dexFiles: List<ApkComponentEntry>,
    val assetFiles: List<ApkComponentEntry>,
    val resourceCount: Int,
    val nativeLibs: List<ApkComponentEntry>,
    val hasManifest: Boolean,
    val hasResourcesArsc: Boolean,
    val otherEntriesCount: Int,
    val totalSizeBytes: Long
)

data class ProtectionItemResult(
    val entryPath: String,
    val status: String, // PROTECTED, VAULTED, OPTIMIZED, PRESERVED, FAILED, UNSUPPORTED
    val detail: String,
    val originalBytes: Long = 0L,
    val outputBytes: Long = 0L
)

data class ProtectionProgress(
    val stage: String,
    val processed: Int,
    val total: Int,
    val isFinished: Boolean = false,
    val report: ProtectionReport? = null,
    val error: String? = null
)

data class ProtectionReport(
    val modeName: String,
    val sourceApk: File,
    val outputFile: File,
    val secondaryVaultFile: File? = null,
    val helperSnippetFile: File? = null,
    val keyFingerprintSha256: String,
    val saltBase64: String,
    val integrityVerified: Boolean,
    val signatureVerified: Boolean,
    val itemResults: List<ProtectionItemResult>,
    val notes: List<String>
)

object AppProtectionEngine {
    private const val MAGIC_HEADER = "NENC1"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERS = 10_000

    private val random = SecureRandom()

    fun keyDir(context: Context): File =
        File(context.filesDir, "protection_keys").apply { mkdirs() }

    fun generateRandomPassphrase(): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
    }

    fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val raw = factory.generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    fun keyFingerprint(key: SecretKey): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.encoded)
        return hash.joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun encryptAesGcm(plainBytes: ByteArray, key: SecretKey): ByteArray {
        val iv = ByteArray(GCM_IV_LEN).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherText = cipher.doFinal(plainBytes)
        val out = ByteArrayOutputStream(MAGIC_HEADER.length + iv.size + cipherText.size)
        out.write(MAGIC_HEADER.toByteArray(Charsets.US_ASCII))
        out.write(iv)
        out.write(cipherText)
        return out.toByteArray()
    }

    fun decryptAesGcm(payload: ByteArray, key: SecretKey): ByteArray {
        val magicBytes = MAGIC_HEADER.toByteArray(Charsets.US_ASCII)
        require(payload.size > magicBytes.size + GCM_IV_LEN) { "Encrypted payload is truncated." }
        for (i in magicBytes.indices) {
            require(payload[i] == magicBytes[i]) { "Invalid NENC1 container header." }
        }
        val ivStart = magicBytes.size
        val iv = payload.copyOfRange(ivStart, ivStart + GCM_IV_LEN)
        val cipherText = payload.copyOfRange(ivStart + GCM_IV_LEN, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    suspend fun analyzeApk(apkFile: File): Result<ApkProtectionAnalysis> = withContext(Dispatchers.IO) {
        runCatching {
            require(apkFile.exists()) { "APK file not found." }
            val dexList = mutableListOf<ApkComponentEntry>()
            val assetList = mutableListOf<ApkComponentEntry>()
            val nativeList = mutableListOf<ApkComponentEntry>()
            var resCount = 0
            var otherCount = 0
            var hasManifest = false
            var hasArsc = false
            var pkg = "unknown.package"
            var verName = "—"
            var verCode: Long? = null
            var targetSdk: Int? = null

            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    val name = e.name
                    val size = e.size.coerceAtLeast(0L)
                    when {
                        name == "AndroidManifest.xml" -> {
                            hasManifest = true
                            val raw = zip.getInputStream(e).readBytes()
                            AxmlParser.parseManifest(raw).getOrNull()?.let { m ->
                                pkg = m.packageName
                                verName = m.versionName
                                verCode = m.versionCode
                                targetSdk = m.targetSdk
                            }
                        }
                        name == "resources.arsc" -> hasArsc = true
                        name.endsWith(".dex") && !name.contains('/') -> {
                            dexList += ApkComponentEntry(name, size, e.crc)
                        }
                        name.startsWith("assets/") -> {
                            assetList += ApkComponentEntry(name, size, e.crc)
                        }
                        name.startsWith("lib/") && name.endsWith(".so") -> {
                            nativeList += ApkComponentEntry(name, size, e.crc)
                        }
                        name.startsWith("res/") -> resCount++
                        else -> otherCount++
                    }
                }
            }

            ApkProtectionAnalysis(
                apkFile = apkFile,
                packageName = pkg,
                versionName = verName,
                versionCode = verCode,
                targetSdk = targetSdk,
                dexFiles = dexList.sortedBy { it.path },
                assetFiles = assetList.sortedBy { it.path },
                resourceCount = resCount,
                nativeLibs = nativeList.sortedBy { it.path },
                hasManifest = hasManifest,
                hasResourcesArsc = hasArsc,
                otherEntriesCount = otherCount,
                totalSizeBytes = apkFile.length()
            )
        }
    }

    /**
     * Encrypts selected DEX files with AES-256-GCM into a standalone authenticated vault (.ndexenc)
     * with SHA-256 integrity manifest and round-trip verification.
     * Note: Does NOT inject dynamic DEX loaders (DCL) into APKs (Google Play policy compliant).
     */
    fun encryptDexVault(
        context: Context,
        sourceApk: File,
        selectedDexPaths: Set<String>,
        passphrase: String,
        outputVaultFile: File
    ): Flow<ProtectionProgress> = flow {
        try {
            require(sourceApk.exists()) { "Source APK not found." }
            require(selectedDexPaths.isNotEmpty()) { "Select at least one DEX file." }
            require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }

            val salt = ByteArray(16).also { random.nextBytes(it) }
            val key = deriveAesKey(passphrase, salt)
            val keyFp = keyFingerprint(key)
            val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)

            outputVaultFile.parentFile?.mkdirs()
            val results = mutableListOf<ProtectionItemResult>()
            val manifestEntries = JSONArray()
            var integrityOk = true

            ZipFile(sourceApk).use { zip ->
                val list = selectedDexPaths.sorted()
                val total = list.size
                ZipOutputStream(FileOutputStream(outputVaultFile)).use { zos ->
                    list.forEachIndexed { idx, path ->
                        emit(ProtectionProgress("Encrypting $path…", idx, total))
                        val entry = zip.getEntry(path)
                        if (entry == null) {
                            results += ProtectionItemResult(path, "FAILED", "Entry missing from source APK")
                            return@forEachIndexed
                        }
                        val plain = zip.getInputStream(entry).readBytes()
                        val plainHash = sha256Hex(plain)
                        val encrypted = encryptAesGcm(plain, key)
                        // Verify round-trip integrity immediately
                        val checkHash = sha256Hex(decryptAesGcm(encrypted, key))
                        if (checkHash != plainHash) integrityOk = false

                        val encEntryName = "vault/${path}.nenc"
                        zos.putNextEntry(ZipEntry(encEntryName))
                        zos.write(encrypted)
                        zos.closeEntry()

                        manifestEntries.put(JSONObject().apply {
                            put("originalPath", path)
                            put("encryptedPath", encEntryName)
                            put("originalSize", plain.size)
                            put("encryptedSize", encrypted.size)
                            put("sha256", plainHash)
                        })
                        results += ProtectionItemResult(
                            entryPath = path,
                            status = if (checkHash == plainHash) "VAULTED" else "FAILED",
                            detail = "AES-256-GCM encrypted & round-trip verified",
                            originalBytes = plain.size.toLong(),
                            outputBytes = encrypted.size.toLong()
                        )
                    }
                    val manifestJson = JSONObject().apply {
                        put("format", "NENC_DEX_VAULT_V1")
                        put("cipher", "AES/GCM/NoPadding")
                        put("kdf", "PBKDF2WithHmacSHA256")
                        put("iterations", PBKDF2_ITERS)
                        put("saltBase64", saltB64)
                        put("keyFingerprintSha256", keyFp)
                        put("sourceApk", sourceApk.name)
                        put("entries", manifestEntries)
                    }
                    zos.putNextEntry(ZipEntry("manifest.json"))
                    zos.write(manifestJson.toString(2).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }

            // Persist non-secret key metadata record locally
            saveKeyRecord(context, outputVaultFile.name, saltB64, keyFp, "DEX_VAULT")

            emit(
                ProtectionProgress(
                    stage = "DEX vault encryption complete",
                    processed = selectedDexPaths.size,
                    total = selectedDexPaths.size,
                    isFinished = true,
                    report = ProtectionReport(
                        modeName = "DEX Vault Encryption (AES-256-GCM)",
                        sourceApk = sourceApk,
                        outputFile = outputVaultFile,
                        keyFingerprintSha256 = keyFp,
                        saltBase64 = saltB64,
                        integrityVerified = integrityOk,
                        signatureVerified = false,
                        itemResults = results,
                        notes = listOf(
                            "Original APK was preserved untouched.",
                            "Selected DEX entries were encrypted with AES-256-GCM and verified by round-trip decryption.",
                            "Google Play policy note: automatic runtime DEX bytecode loader injection (DCL) into APKs is intentionally not performed. Use this encrypted vault for authorized archival, backup, or build-time tooling."
                        )
                    )
                )
            )
        } catch (t: Throwable) {
            emit(ProtectionProgress("DEX encryption failed", 0, 1, isFinished = true, error = t.message ?: "Failed"))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Encrypts selected assets inside a separately rebuilt & signed APK using AES-256-GCM,
     * preserves all other entries and the original APK, and writes a companion Kotlin decryptor helper.
     */
    fun encryptApkAssets(
        context: Context,
        sourceApk: File,
        selectedAssetPaths: Set<String>,
        passphrase: String,
        outputApk: File,
        autoSign: Boolean = true,
        schemePreset: SigningSchemePreset = SigningSchemePreset.V1_V2_V3
    ): Flow<ProtectionProgress> = flow {
        try {
            require(sourceApk.exists()) { "Source APK not found." }
            require(sourceApk.canonicalPath != outputApk.canonicalPath) { "Output APK must be separate from original." }
            require(selectedAssetPaths.isNotEmpty()) { "Select at least one asset file." }
            require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }

            val salt = ByteArray(16).also { random.nextBytes(it) }
            val key = deriveAesKey(passphrase, salt)
            val keyFp = keyFingerprint(key)
            val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)

            outputApk.parentFile?.mkdirs()
            val tempApk = File(outputApk.parentFile, ".aenc_tmp_${System.currentTimeMillis()}_${outputApk.name}")
            val results = mutableListOf<ProtectionItemResult>()
            val manifestEntries = JSONArray()
            var integrityOk = true

            try {
                ZipFile(sourceApk).use { zip ->
                    val allEntries = zip.entries().toList().filter { !it.isDirectory }
                    val total = allEntries.size.coerceAtLeast(1)
                    ZipOutputStream(FileOutputStream(tempApk)).use { zos ->
                        allEntries.forEachIndexed { idx, e ->
                            val name = e.name
                            val upper = name.uppercase()
                            if (upper.startsWith("META-INF/") && (
                                    upper.endsWith(".SF") || upper.endsWith(".RSA") ||
                                        upper.endsWith(".DSA") || upper.endsWith(".EC") ||
                                        upper == "META-INF/MANIFEST.MF"
                                    )
                            ) {
                                return@forEachIndexed
                            }

                            if (name in selectedAssetPaths) {
                                val plain = zip.getInputStream(e).readBytes()
                                val plainHash = sha256Hex(plain)
                                val encrypted = encryptAesGcm(plain, key)
                                val checkHash = sha256Hex(decryptAesGcm(encrypted, key))
                                if (checkHash != plainHash) integrityOk = false

                                val outEntry = ZipEntry(name).apply { method = ZipEntry.STORED }
                                val crc = CRC32().apply { update(encrypted) }.value
                                outEntry.size = encrypted.size.toLong()
                                outEntry.compressedSize = encrypted.size.toLong()
                                outEntry.crc = crc
                                zos.putNextEntry(outEntry)
                                zos.write(encrypted)
                                zos.closeEntry()

                                manifestEntries.put(JSONObject().apply {
                                    put("path", name)
                                    put("originalSize", plain.size)
                                    put("encryptedSize", encrypted.size)
                                    put("sha256", plainHash)
                                })
                                results += ProtectionItemResult(
                                    entryPath = name,
                                    status = if (checkHash == plainHash) "PROTECTED" else "FAILED",
                                    detail = "AES-256-GCM encrypted inside APK",
                                    originalBytes = plain.size.toLong(),
                                    outputBytes = encrypted.size.toLong()
                                )
                            } else {
                                val copyEntry = ZipEntry(name)
                                if (e.method == ZipEntry.STORED && e.size >= 0 && e.crc >= 0) {
                                    copyEntry.method = ZipEntry.STORED
                                    copyEntry.size = e.size
                                    copyEntry.compressedSize = e.size
                                    copyEntry.crc = e.crc
                                }
                                zos.putNextEntry(copyEntry)
                                zip.getInputStream(e).use { it.copyTo(zos) }
                                zos.closeEntry()
                            }

                            if (idx % 12 == 0 || idx == total - 1) {
                                emit(ProtectionProgress("Processing assets (${idx + 1}/$total)…", idx + 1, total))
                            }
                        }

                        val meta = JSONObject().apply {
                            put("format", "NENC_ASSETS_V1")
                            put("cipher", "AES/GCM/NoPadding")
                            put("kdf", "PBKDF2WithHmacSHA256")
                            put("iterations", PBKDF2_ITERS)
                            put("saltBase64", saltB64)
                            put("keyFingerprintSha256", keyFp)
                            put("assets", manifestEntries)
                        }
                        zos.putNextEntry(ZipEntry("assets/nenc_manifest.json"))
                        zos.write(meta.toString(2).toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                }

                var sigVerified = false
                if (autoSign) {
                    emit(ProtectionProgress("Signing & verifying rebuilt APK…", 1, 1))
                    val devKs = ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
                    val signRes = ApkSigningEngine.signApk(
                        inputApk = tempApk,
                        outputApk = outputApk,
                        keystoreFile = devKs,
                        storePassword = "android",
                        alias = "nmanager_dev",
                        keyPassword = "android",
                        v1Enabled = schemePreset.v1,
                        v2Enabled = schemePreset.v2,
                        v3Enabled = schemePreset.v3
                    ).getOrThrow()
                    sigVerified = signRes.verification.isVerified
                } else {
                    tempApk.copyTo(outputApk, overwrite = true)
                }

                val helperFile = File(outputApk.parentFile, "NAssetDecryptor.kt")
                helperFile.writeText(buildKotlinAssetDecryptorHelper(saltB64, keyFp))
                saveKeyRecord(context, outputApk.name, saltB64, keyFp, "ASSETS_APK")

                emit(
                    ProtectionProgress(
                        stage = if (sigVerified) "Assets encrypted & APK signed" else "Assets encrypted (unsigned)",
                        processed = 1,
                        total = 1,
                        isFinished = true,
                        report = ProtectionReport(
                            modeName = "Assets Encryption (AES-256-GCM)",
                            sourceApk = sourceApk,
                            outputFile = outputApk,
                            helperSnippetFile = helperFile,
                            keyFingerprintSha256 = keyFp,
                            saltBase64 = saltB64,
                            integrityVerified = integrityOk,
                            signatureVerified = sigVerified,
                            itemResults = results,
                            notes = listOf(
                                "Original APK was preserved untouched.",
                                "Companion Kotlin helper written to ${helperFile.name} for apps you own and compile from source.",
                                "Unmodified assets and DEX/resources remain intact. Apps not updated to call NAssetDecryptor cannot read encrypted asset files."
                            )
                        )
                    )
                )
            } finally {
                tempApk.delete()
            }
        } catch (t: Throwable) {
            emit(ProtectionProgress("Asset encryption failed", 0, 1, isFinished = true, error = t.message ?: "Failed"))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * N Encryption combined suite: analyzes APK, encrypts selected assets inside a rebuilt APK,
     * vaults selected DEX files in an encrypted archive, optionally optimizes resources, computes
     * integrity hashes, and legitimately signs the output APK.
     */
    fun runNEncryptionSuite(
        context: Context,
        sourceApk: File,
        outputApk: File,
        passphrase: String,
        encryptAssets: Boolean,
        vaultDexFiles: Boolean,
        optimizeResources: Boolean,
        autoSign: Boolean
    ): Flow<ProtectionProgress> = flow {
        try {
            val analysis = analyzeApk(sourceApk).getOrThrow()
            require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }
            require(sourceApk.canonicalPath != outputApk.canonicalPath) { "Output APK must be separate from original." }

            val itemResults = mutableListOf<ProtectionItemResult>()
            var currentApk = sourceApk
            var createdVault: File? = null
            var helperFile: File? = null
            val salt = ByteArray(16).also { random.nextBytes(it) }
            val key = deriveAesKey(passphrase, salt)
            var keyFp = keyFingerprint(key)
            var saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
            var integrityOk = true
            var sigVerified = false

            // Step 1: DEX encrypted backup vault (non-DCL)
            if (vaultDexFiles && analysis.dexFiles.isNotEmpty()) {
                emit(ProtectionProgress("Vaulting ${analysis.dexFiles.size} DEX file(s)…", 1, 4))
                val vaultOut = File(outputApk.parentFile, "${sourceApk.nameWithoutExtension}_dex_vault.ndexenc")
                encryptDexVault(
                    context = context,
                    sourceApk = sourceApk,
                    selectedDexPaths = analysis.dexFiles.map { it.path }.toSet(),
                    passphrase = passphrase,
                    outputVaultFile = vaultOut
                ).collect { p ->
                    if (p.isFinished) {
                        if (p.error != null) throw IllegalStateException(p.error)
                        p.report?.let { r ->
                            createdVault = vaultOut
                            keyFp = r.keyFingerprintSha256
                            saltB64 = r.saltBase64
                            integrityOk = integrityOk && r.integrityVerified
                            itemResults.addAll(r.itemResults)
                        }
                    }
                }
            } else if (analysis.dexFiles.isNotEmpty()) {
                analysis.dexFiles.forEach { d ->
                    itemResults += ProtectionItemResult(d.path, "PRESERVED", "DEX kept runnable (no DCL injection)", d.sizeBytes, d.sizeBytes)
                }
            }

            val tmpAssetApk = File(outputApk.parentFile, ".nenc_step_${System.currentTimeMillis()}.apk")
            try {
                // Step 2: Asset encryption
                if (encryptAssets && analysis.assetFiles.isNotEmpty()) {
                    emit(ProtectionProgress("Encrypting ${analysis.assetFiles.size} asset(s)…", 2, 4))
                    encryptApkAssets(
                        context = context,
                        sourceApk = currentApk,
                        selectedAssetPaths = analysis.assetFiles.map { it.path }.toSet(),
                        passphrase = passphrase,
                        outputApk = tmpAssetApk,
                        autoSign = false
                    ).collect { p ->
                        if (p.isFinished) {
                            if (p.error != null) throw IllegalStateException(p.error)
                            p.report?.let { r ->
                                helperFile = r.helperSnippetFile
                                integrityOk = integrityOk && r.integrityVerified
                                itemResults.addAll(r.itemResults)
                            }
                        }
                    }
                    currentApk = tmpAssetApk
                } else {
                    analysis.assetFiles.forEach { a ->
                        itemResults += ProtectionItemResult(a.path, "PRESERVED", "Asset left unencrypted", a.sizeBytes, a.sizeBytes)
                    }
                }

                // Step 3: Resource optimization + signing
                emit(ProtectionProgress("Optimizing & signing protected APK…", 3, 4))
                if (optimizeResources) {
                    ApkSigningEngine.optimizeApkWithOptions(
                        context = context,
                        inputApk = currentApk,
                        outputApk = outputApk,
                        options = com.niamo.nmanager.apk.ApkOptimizeOptions(
                            performancePriority = false,
                            fileSizePriority = true,
                            ultraRecompression = false,
                            autoSign = autoSign
                        )
                    ).collect { p ->
                        if (p.isFinished) {
                            if (p.error != null) throw IllegalStateException(p.error)
                            sigVerified = p.result?.signedAndVerified == true
                            itemResults += ProtectionItemResult(
                                "resources.arsc / res/*",
                                "OPTIMIZED",
                                "Deflated level 9 (ARSC aligned for API 30+)",
                                p.result?.beforeBytes ?: 0L,
                                p.result?.afterBytes ?: 0L
                            )
                        }
                    }
                } else if (autoSign) {
                    val devKs = ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
                    val signRes = ApkSigningEngine.signApk(
                        inputApk = currentApk,
                        outputApk = outputApk,
                        keystoreFile = devKs,
                        storePassword = "android",
                        alias = "nmanager_dev",
                        keyPassword = "android",
                        v1Enabled = true,
                        v2Enabled = true,
                        v3Enabled = true
                    ).getOrThrow()
                    sigVerified = signRes.verification.isVerified
                } else {
                    currentApk.copyTo(outputApk, overwrite = true)
                }

                analysis.nativeLibs.forEach { lib ->
                    itemResults += ProtectionItemResult(lib.path, "PRESERVED", "Native .so library kept intact", lib.sizeBytes, lib.sizeBytes)
                }

                val notes = listOf(
                    "Original APK was preserved untouched.",
                    "Code obfuscation (R8/ProGuard) requires source build configuration and cannot be safely applied to pre-compiled APKs without breaking reflection.",
                    "Runtime DEX loader injection (DCL) is intentionally omitted to comply with Google Play System Integrity rules.",
                    "Asset encryption includes NAssetDecryptor.kt for apps you own and rebuild from source."
                )

                emit(
                    ProtectionProgress(
                        stage = "N Encryption workflow complete",
                        processed = 4,
                        total = 4,
                        isFinished = true,
                        report = ProtectionReport(
                            modeName = "N Encryption — Full Packaging Suite",
                            sourceApk = sourceApk,
                            outputFile = outputApk,
                            secondaryVaultFile = createdVault,
                            helperSnippetFile = helperFile,
                            keyFingerprintSha256 = keyFp,
                            saltBase64 = saltB64,
                            integrityVerified = integrityOk,
                            signatureVerified = sigVerified,
                            itemResults = itemResults,
                            notes = notes
                        )
                    )
                )
            } finally {
                tmpAssetApk.delete()
            }
        } catch (t: Throwable) {
            emit(ProtectionProgress("N Encryption failed", 0, 1, isFinished = true, error = t.message ?: "Failed"))
        }
    }.flowOn(Dispatchers.IO)

    private fun saveKeyRecord(
        context: Context,
        outputName: String,
        saltB64: String,
        keyFp: String,
        kind: String
    ) {
        runCatching {
            val file = File(keyDir(context), "key_registry.json")
            val arr = if (file.exists()) JSONArray(file.readText()) else JSONArray()
            arr.put(JSONObject().apply {
                put("output", outputName)
                put("kind", kind)
                put("saltBase64", saltB64)
                put("keyFingerprintSha256", keyFp)
                put("createdAtMs", System.currentTimeMillis())
            })
            file.writeText(arr.toString(2))
        }
    }

    fun listKeyRegistry(context: Context): List<String> {
        val file = File(keyDir(context), "key_registry.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                "${o.optString("kind")} • ${o.optString("output")} • ${o.optString("keyFingerprintSha256").take(12)}…"
            }.reversed()
        }.getOrDefault(emptyList())
    }

    private fun buildKotlinAssetDecryptorHelper(saltB64: String, keyFp: String): String = """
        // Companion build-time helper generated by N Manager (AES-256-GCM)
        // Key Fingerprint (SHA-256): $keyFp
        // Salt (Base64): $saltB64
        package com.example.security

        import android.content.Context
        import android.util.Base64
        import javax.crypto.Cipher
        import javax.crypto.SecretKey
        import javax.crypto.SecretKeyFactory
        import javax.crypto.spec.GCMParameterSpec
        import javax.crypto.spec.PBEKeySpec
        import javax.crypto.spec.SecretKeySpec

        object NAssetDecryptor {
            private const val MAGIC = "NENC1"
            private const val IV_LEN = 12
            private const val SALT_B64 = "$saltB64"

            fun deriveKey(passphrase: String): SecretKey {
                val salt = Base64.decode(SALT_B64, Base64.NO_WRAP)
                val spec = PBEKeySpec(passphrase.toCharArray(), salt, $PBKDF2_ITERS, 256)
                val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
                return SecretKeySpec(raw, "AES")
            }

            fun openDecryptedAsset(context: Context, assetPath: String, key: SecretKey): ByteArray {
                val payload = context.assets.open(assetPath).use { it.readBytes() }
                val magicLen = MAGIC.length
                val header = payload.copyOfRange(0, magicLen).decodeToString()
                require(header == MAGIC) { "Asset is not NENC1 encrypted: ${'$'}assetPath" }
                val iv = payload.copyOfRange(magicLen, magicLen + IV_LEN)
                val cipherText = payload.copyOfRange(magicLen + IV_LEN, payload.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                return cipher.doFinal(cipherText)
            }
        }
    """.trimIndent()
}
