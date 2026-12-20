package com.niamo.nmanager.apk

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.content.FileProvider
import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import com.niamo.nmanager.database.ApkProjectEntity
import com.niamo.nmanager.database.NManagerDatabase
import com.niamo.nmanager.filesystem.HashAndCryptoUtils.toHexString
import com.niamo.nmanager.resources.ArscParser
import com.niamo.nmanager.resources.ArscTableResult
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.resources.ManifestParsedInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ApkCertificateInfo(
    val subject: String,
    val issuer: String,
    val serialNumber: String,
    val algorithm: String,
    val sha1: String,
    val sha256: String,
    val validFrom: Date,
    val validUntil: Date
)

data class ApkSignatureReport(
    val isVerified: Boolean,
    val v1Scheme: Boolean,
    val v2Scheme: Boolean,
    val v3Scheme: Boolean,
    val v4Scheme: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val certificates: List<ApkCertificateInfo>
)

data class ApkEntrySummary(
    val path: String,
    val compressedSize: Long,
    val uncompressedSize: Long
)

data class ApkInspectionReport(
    val apkFile: File,
    val appLabel: String,
    val appIcon: Bitmap?,
    val fileSizeBytes: Long,
    val manifest: ManifestParsedInfo,
    val signature: ApkSignatureReport,
    val arscTable: ArscTableResult?,
    val dexFiles: List<ApkEntrySummary>,
    val nativeAbis: List<String>,
    val allEntries: List<ApkEntrySummary>
)

class ApkAnalyzerEngine(
    private val context: Context,
    private val db: NManagerDatabase
) {
    private val projectsRoot: File by lazy {
        File(context.filesDir, "apk_projects").apply { mkdirs() }
    }

    suspend fun inspectApk(apkFile: File): Result<ApkInspectionReport> = withContext(Dispatchers.IO) {
        runCatching {
            if (!apkFile.exists()) throw IllegalArgumentException("APK file not found")

            var arscResult: ArscTableResult? = null
            var manifestBytes: ByteArray? = null
            val dexList = mutableListOf<ApkEntrySummary>()
            val allEntries = mutableListOf<ApkEntrySummary>()
            val abis = linkedSetOf<String>()

            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory) continue
                    val summary = ApkEntrySummary(e.name, e.compressedSize, e.size)
                    allEntries += summary

                    when {
                        e.name == "AndroidManifest.xml" -> {
                            manifestBytes = zip.getInputStream(e).readBytes()
                        }
                        e.name == "resources.arsc" -> {
                            val arscBytes = zip.getInputStream(e).readBytes()
                            arscResult = ArscParser.parse(arscBytes).getOrNull()
                        }
                        e.name.endsWith(".dex") && !e.name.contains('/') -> {
                            dexList += summary
                        }
                        e.name.startsWith("lib/") && e.name.endsWith(".so") -> {
                            val abi = e.name.removePrefix("lib/").substringBefore('/')
                            if (abi.isNotBlank()) abis += abi
                        }
                    }
                }
            }

            val idMap = arscResult?.idToRefMap ?: emptyMap()
            val manifestInfo = if (manifestBytes != null) {
                AxmlParser.parseManifest(manifestBytes!!, idMap).getOrElse { err ->
                    ManifestParsedInfo(
                        packageName = "Parse error",
                        versionCode = null,
                        versionName = "—",
                        minSdk = null,
                        targetSdk = null,
                        permissions = emptyList(),
                        activities = emptyList(),
                        services = emptyList(),
                        receivers = emptyList(),
                        providers = emptyList(),
                        xmlText = "Failed to decode binary AndroidManifest.xml: ${err.message}"
                    )
                }
            } else {
                throw IllegalStateException("Missing AndroidManifest.xml in APK")
            }

            val (pmLabel, pmIcon, pmPkgInfo) = readPackageManagerMetadata(apkFile)
            val resolvedManifest = manifestInfo.copy(
                packageName = if (manifestInfo.packageName == "unknown.package" && pmPkgInfo != null) {
                    pmPkgInfo.packageName
                } else manifestInfo.packageName,
                versionName = if (manifestInfo.versionName == "—" && pmPkgInfo?.versionName != null) {
                    pmPkgInfo.versionName!!
                } else manifestInfo.versionName
            )

            val signature = verifyApkSignature(apkFile)

            ApkInspectionReport(
                apkFile = apkFile,
                appLabel = pmLabel ?: resolvedManifest.packageName,
                appIcon = pmIcon,
                fileSizeBytes = apkFile.length(),
                manifest = resolvedManifest,
                signature = signature,
                arscTable = arscResult,
                dexFiles = dexList.sortedBy { it.path },
                nativeAbis = abis.sorted(),
                allEntries = allEntries.sortedBy { it.path }
            )
        }
    }

    private fun readPackageManagerMetadata(apkFile: File): Triple<String?, Bitmap?, android.content.pm.PackageInfo?> {
        return runCatching {
            val pm = context.packageManager
            val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_PERMISSIONS
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }
            val appInfo = pkgInfo?.applicationInfo?.apply {
                sourceDir = apkFile.absolutePath
                publicSourceDir = apkFile.absolutePath
            }
            val label = appInfo?.loadLabel(pm)?.toString()
            val iconDrawable = appInfo?.loadIcon(pm)
            val bmp = iconDrawable?.let { drawableToBitmap(it) }
            Triple(label, bmp, pkgInfo)
        }.getOrDefault(Triple(null, null, null))
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) return drawable.bitmap
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun verifyApkSignature(apkFile: File): ApkSignatureReport {
        return runCatching {
            val verifier = ApkVerifier.Builder(apkFile).build()
            val result = verifier.verify()
            val certs = result.signerCertificates.map { cert ->
                val encoded = cert.encoded
                val sha1 = MessageDigest.getInstance("SHA-1").digest(encoded).toHexString()
                val sha256 = MessageDigest.getInstance("SHA-256").digest(encoded).toHexString()
                ApkCertificateInfo(
                    subject = cert.subjectX500Principal.name,
                    issuer = cert.issuerX500Principal.name,
                    serialNumber = cert.serialNumber.toString(16),
                    algorithm = cert.sigAlgName,
                    sha1 = sha1,
                    sha256 = sha256,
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

    suspend fun importAuthorizedProject(
        apkFile: File,
        customProjectName: String? = null
    ): Result<ApkProjectEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val report = inspectApk(apkFile).getOrThrow()
            val stamp = System.currentTimeMillis()
            val dir = File(projectsRoot, "${report.manifest.packageName}_$stamp").apply { mkdirs() }
            val backupApk = File(dir, "original_backup.apk")
            apkFile.copyTo(backupApk, overwrite = true)

            // Unpack workspace files safely
            val unpackedDir = File(dir, "unpacked").apply { mkdirs() }
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val out = File(unpackedDir, e.name)
                    if (!out.canonicalPath.startsWith(unpackedDir.canonicalPath)) continue
                    if (e.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        zip.getInputStream(e).use { src ->
                            FileOutputStream(out).use { dst -> src.copyTo(dst) }
                        }
                    }
                }
            }

            // Save decoded manifest copy for readable inspection
            File(dir, "decoded_AndroidManifest.xml").writeText(report.manifest.xmlText)

            val entity = ApkProjectEntity(
                name = customProjectName?.takeIf { it.isNotBlank() } ?: report.appLabel,
                packageName = report.manifest.packageName,
                versionName = report.manifest.versionName,
                versionCode = report.manifest.versionCode ?: 0L,
                originalApkPath = apkFile.absolutePath,
                backupApkPath = backupApk.absolutePath,
                workspaceDir = dir.absolutePath,
                notes = "Imported authorized workspace on ${Date()}. Original APK backed up safely.",
                buildStatus = "Workspace Ready",
                signingStatus = if (report.signature.isVerified) "Original Signature Valid" else "Unsigned / Modified",
                validationStatus = if (report.signature.isVerified) "Verified" else "Needs Signing",
                lastLog = "Unpacked ${report.allEntries.size} entries; ${report.dexFiles.size} DEX file(s)."
            )
            val id = db.apkProjectDao().insert(entity)
            entity.copy(id = id)
        }
    }

    suspend fun saveAndCompileManifest(
        project: ApkProjectEntity,
        xmlText: String,
        resourceRefToId: Map<String, Int> = emptyMap()
    ): Result<Pair<ApkProjectEntity, ManifestParsedInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val workspace = File(project.workspaceDir)
            val unpacked = File(workspace, "unpacked")
            if (!unpacked.exists()) throw IllegalStateException("Project unpacked directory missing")

            val binaryBytes = com.niamo.nmanager.resources.AxmlEncoder.compileXmlToBinary(xmlText, resourceRefToId).getOrThrow()
            val manifestOut = File(unpacked, "AndroidManifest.xml")
            val backupManifest = File(workspace, "AndroidManifest.xml.orig")
            if (manifestOut.exists() && !backupManifest.exists()) {
                manifestOut.copyTo(backupManifest, overwrite = false)
            }
            manifestOut.writeBytes(binaryBytes)
            File(workspace, "decoded_AndroidManifest.xml").writeText(xmlText)

            val verifiedParsed = AxmlParser.parseManifest(binaryBytes).getOrThrow()
            val updated = project.copy(
                packageName = verifiedParsed.packageName,
                versionName = verifiedParsed.versionName,
                versionCode = verifiedParsed.versionCode ?: project.versionCode,
                buildStatus = "Manifest Compiled (Needs Rebuild)",
                validationStatus = "Binary AXML Validated",
                lastLog = "${project.lastLog}\n[${Date()}] Compiled binary AndroidManifest.xml (${binaryBytes.size} bytes).",
                updatedAt = System.currentTimeMillis()
            )
            db.apkProjectDao().update(updated)
            updated to verifiedParsed
        }
    }

    suspend fun cloneProjectWorkspace(
        source: ApkProjectEntity,
        newProjectName: String
    ): Result<ApkProjectEntity> = withContext(Dispatchers.IO) {
        runCatching {
            require(newProjectName.isNotBlank()) { "New project name cannot be empty" }
            val srcDir = File(source.workspaceDir)
            if (!srcDir.exists()) throw IllegalStateException("Source project workspace missing")
            val stamp = System.currentTimeMillis()
            val dstDir = File(projectsRoot, "${source.packageName}_clone_$stamp").apply { mkdirs() }
            srcDir.copyRecursively(dstDir, overwrite = true)

            val clonedBackup = File(dstDir, "original_backup.apk").absolutePath
            val entity = ApkProjectEntity(
                name = newProjectName.trim(),
                packageName = source.packageName,
                versionName = source.versionName,
                versionCode = source.versionCode,
                originalApkPath = source.originalApkPath,
                backupApkPath = clonedBackup,
                workspaceDir = dstDir.absolutePath,
                notes = "Duplicated from project '${source.name}' on ${Date()}. Original backup preserved.",
                buildStatus = "Cloned Workspace Ready",
                signingStatus = "Needs Signing",
                validationStatus = "Copied Resources & Manifest",
                lastLog = "Cloned workspace from ${source.workspaceDir} -> ${dstDir.absolutePath}",
                updatedAt = System.currentTimeMillis()
            )
            val id = db.apkProjectDao().insert(entity)
            entity.copy(id = id)
        }
    }

    suspend fun exportProjectZip(project: ApkProjectEntity, destZip: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val srcDir = File(project.workspaceDir)
                if (!srcDir.exists()) throw IllegalStateException("Project workspace directory missing")
                destZip.parentFile?.mkdirs()
                ZipOutputStream(FileOutputStream(destZip)).use { zos ->
                    srcDir.walkTopDown().filter { it.isFile }.forEach { f ->
                        val rel = f.relativeTo(srcDir).path.replace('\\', '/')
                        zos.putNextEntry(ZipEntry(rel))
                        FileInputStream(f).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                destZip
            }
        }

    suspend fun rebuildAndSignProject(
        project: ApkProjectEntity,
        keystoreFile: File? = null,
        keystorePassword: String = "android",
        keyAlias: String = "nmanager_dev",
        keyPassword: String = "android",
        v1Enabled: Boolean = true,
        v2Enabled: Boolean = true,
        v3Enabled: Boolean = true
    ): Result<ApkProjectEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val workspace = File(project.workspaceDir)
            val unpacked = File(workspace, "unpacked")
            if (!unpacked.exists()) throw IllegalStateException("Project unpacked directory missing")

            val unsignedApk = File(workspace, "rebuilt_unsigned.apk")
            val signedApk = File(workspace, "${project.packageName}_signed.apk")
            val log = StringBuilder()
            log.appendLine("Repackaging unpacked workspace (${unpacked.absolutePath})...")

            // Repackage all non-signature entries cleanly with exact alignment
            ApkZipAligner.AlignedZipWriter(FileOutputStream(unsignedApk)).use { writer ->
                unpacked.walkTopDown().filter { it.isFile }.forEach { file ->
                    val rel = file.relativeTo(unpacked).path.replace('\\', '/')
                    if (ApkZipAligner.isLegacySignatureEntry(rel)) return@forEach
                    val lower = rel.lowercase()
                    when {
                        lower == "resources.arsc" -> {
                            writer.writeEntry(rel, file.readBytes(), stored = true, alignment = 4)
                        }
                        lower.startsWith("lib/") && lower.endsWith(".so") -> {
                            val bytes = file.readBytes()
                            val align = if (ApkZipAligner.requires16KbAlignment(bytes)) 16384 else 4096
                            writer.writeEntry(rel, bytes, stored = true, alignment = align)
                        }
                        else -> {
                            writer.writeDeflatedFromStream(rel) { out ->
                                FileInputStream(file).use { it.copyTo(out) }
                            }
                        }
                    }
                }
            }
            log.appendLine("Unsigned aligned APK built: ${unsignedApk.length()} bytes")

            val apkMinSdk = runCatching {
                val manifestFile = File(unpacked, "AndroidManifest.xml")
                if (manifestFile.exists()) {
                    AxmlParser.parseManifest(manifestFile.readBytes()).getOrNull()?.minSdk
                } else null
            }.getOrNull()

            val (privKey, cert) = loadOrCreateSigningKey(keystoreFile, keystorePassword, keyAlias, keyPassword)
            val signerConfig = ApkSigner.SignerConfig.Builder(keyAlias, privKey, listOf(cert)).build()
            val builder = ApkSigner.Builder(listOf(signerConfig))
                .setInputApk(unsignedApk)
                .setOutputApk(signedApk)
                .setV1SigningEnabled(v1Enabled)
                .setV2SigningEnabled(v2Enabled)
                .setV3SigningEnabled(v3Enabled)
                .setAlignmentPreserved(true)
            if (apkMinSdk != null && apkMinSdk > 0) {
                builder.setMinSdkVersion(apkMinSdk)
            }
            builder.build().sign()

            val verify = verifyApkSignature(signedApk)
            log.appendLine("Signed APK output: ${signedApk.absolutePath}")
            log.appendLine("ApkVerifier result: verified=${verify.isVerified}, v1=${verify.v1Scheme}, v2=${verify.v2Scheme}, v3=${verify.v3Scheme}")

            val updated = project.copy(
                buildStatus = if (verify.isVerified) "Built & Verified: ${signedApk.name}" else "Verification Failed: ${signedApk.name}",
                signingStatus = if (verify.isVerified) "Signed (v1=$v1Enabled, v2=$v2Enabled, v3=$v3Enabled)" else "Signature Invalid",
                validationStatus = if (verify.isVerified) "Verified" else "Verification Failed",
                lastLog = log.toString(),
                updatedAt = System.currentTimeMillis()
            )
            db.apkProjectDao().update(updated)
            updated
        }
    }

    private fun loadOrCreateSigningKey(
        keystoreFile: File?,
        storePassword: String,
        alias: String,
        keyPassword: String
    ): Pair<PrivateKey, X509Certificate> {
        if (keystoreFile != null && keystoreFile.exists()) {
            val ks = KeyStore.getInstance("PKCS12")
            FileInputStream(keystoreFile).use { ks.load(it, storePassword.toCharArray()) }
            val key = ks.getKey(alias, keyPassword.toCharArray()) as PrivateKey
            val cert = ks.getCertificate(alias) as X509Certificate
            return key to cert
        }
        // Generate or load local N Manager self-signed test/dev PKCS12 keystore
        val devKsFile = File(context.filesDir, "nmanager_dev_keystore.p12")
        val ks = KeyStore.getInstance("PKCS12")
        if (devKsFile.exists()) {
            val existing = runCatching {
                FileInputStream(devKsFile).use { ks.load(it, storePassword.toCharArray()) }
                val key = ks.getKey(alias, keyPassword.toCharArray()) as? PrivateKey
                val cert = ks.getCertificate(alias) as? X509Certificate
                val now = System.currentTimeMillis()
                if (key != null && cert != null && cert.notBefore.time <= now && cert.notAfter.time > now + 86_400_000L) {
                    key to cert
                } else null
            }.getOrNull()
            if (existing != null) return existing
            devKsFile.delete()
        }
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val pair = kpg.generateKeyPair()
        val cert = SelfSignedCertGenerator.generate("CN=NManagerLocalDev, O=Niamo", pair)
        ks.load(null, null)
        ks.setKeyEntry(alias, pair.private, keyPassword.toCharArray(), arrayOf(cert))
        FileOutputStream(devKsFile).use { ks.store(it, storePassword.toCharArray()) }
        return pair.private to cert
    }

    fun buildInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(context, "com.niamo.nmanager.fileprovider", apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
