package com.niamo.nmanager.apk

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import com.niamo.nmanager.filesystem.HashAndCryptoUtils.toHexString
import com.niamo.nmanager.resources.ArscIconAndLabelPatcher
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

enum class DiagSeverity { PASS, INFO, WARN, ERROR }

data class ApkDiagnosticItem(
    val code: String,
    val title: String,
    val severity: DiagSeverity,
    val detail: String,
    val solution: String? = null
)

data class ApkValidationReport(
    val apkFile: File,
    val packageName: String,
    val versionName: String,
    val versionCode: Long?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val dexCount: Int,
    val nativeAbis: List<String>,
    val isSplitApk: Boolean,
    val resourcesArscStored: Boolean?,
    val resourcesArscAligned4: Boolean?,
    val signatureReport: ApkSignatureReport,
    val sha256FileHash: String,
    val diagnostics: List<ApkDiagnosticItem>,
    val hasBlockingErrors: Boolean,
    val installReady: Boolean
)

data class CertificateComparisonReport(
    val apkA: File,
    val apkB: File,
    val reportA: ApkSignatureReport,
    val reportB: ApkSignatureReport,
    val matchingFingerprints: Boolean,
    val summary: String,
    val details: List<ApkDiagnosticItem>
)

data class InstallSessionResult(
    val success: Boolean,
    val statusCode: Int,
    val androidErrorCode: String,
    val message: String,
    val solution: String? = null
)

/**
 * Real APK structural validator, installation compatibility diagnostic engine,
 * certificate comparator, and Android PackageInstaller result interpreter.
 */
object ApkValidationAndDiagnosticsEngine {

    private val DEX_MAGIC = byteArrayOf('d'.code.toByte(), 'e'.code.toByte(), 'x'.code.toByte(), '\n'.code.toByte())

    suspend fun validateAndDiagnose(context: Context, apkFile: File): ApkValidationReport =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<ApkDiagnosticItem>()
            if (!apkFile.exists() || apkFile.length() == 0L) {
                return@withContext ApkValidationReport(
                    apkFile = apkFile,
                    packageName = "missing",
                    versionName = "—",
                    versionCode = null,
                    minSdk = null,
                    targetSdk = null,
                    dexCount = 0,
                    nativeAbis = emptyList(),
                    isSplitApk = false,
                    resourcesArscStored = null,
                    resourcesArscAligned4 = null,
                    signatureReport = ApkSignatureReport(false, false, false, false, false, listOf("File missing or empty"), emptyList(), emptyList()),
                    sha256FileHash = "",
                    diagnostics = listOf(
                        ApkDiagnosticItem(
                            "APK_MISSING",
                            "APK file missing or empty",
                            DiagSeverity.ERROR,
                            "File '${apkFile.name}' does not exist or is 0 bytes.",
                            "Re-select a valid APK or rebuild it before installing."
                        )
                    ),
                    hasBlockingErrors = true,
                    installReady = false
                )
            }

            val fileHash = sha256OfFile(apkFile)
            var pkg = ""
            var verName = ""
            var verCode: Long? = null
            var minSdk: Int? = null
            var targetSdk: Int? = null
            var dexCount = 0
            var corruptDexCount = 0
            var isSplit = false
            val abis = linkedSetOf<String>()
            var hasManifest = false
            var manifestValid = false
            var hasArsc = false
            var arscStored: Boolean? = null
            var arscAligned4: Boolean? = null
            var arscValid = true
            var zipEntryCount = 0
            var zipReadError: String? = null
            val misalignedSoList = mutableListOf<String>()

            runCatching {
                ZipFile(apkFile).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        if (e.isDirectory) continue
                        zipEntryCount++
                        val name = e.name
                        val lower = name.lowercase(Locale.ROOT)
                        when {
                            name == "AndroidManifest.xml" -> {
                                hasManifest = true
                                val bytes = zip.getInputStream(e).use { it.readBytes() }
                                val parsed = AxmlParser.parseManifest(bytes).getOrNull()
                                if (parsed != null && parsed.packageName.isNotBlank()) {
                                    manifestValid = true
                                    pkg = parsed.packageName
                                    verName = parsed.versionName
                                    verCode = parsed.versionCode
                                    minSdk = parsed.minSdk
                                    targetSdk = parsed.targetSdk
                                    val xml = parsed.xmlText
                                    if (xml.contains("isSplitRequired") || xml.contains("splitTypes") || xml.contains("android:split=")) {
                                        isSplit = true
                                    }
                                }
                            }
                            name == "resources.arsc" -> {
                                hasArsc = true
                                arscStored = (e.method == ZipEntry.STORED)
                                val bytes = zip.getInputStream(e).use { it.readBytes() }
                                arscValid = ArscIconAndLabelPatcher.verifyArscStructure(bytes)
                            }
                            lower.endsWith(".dex") && !lower.contains('/') -> {
                                dexCount++
                                val header = ByteArray(8)
                                val n = zip.getInputStream(e).use { it.read(header) }
                                if (n < 8 || !header.copyOfRange(0, 4).contentEquals(DEX_MAGIC)) {
                                    corruptDexCount++
                                }
                            }
                            lower.startsWith("lib/") && lower.endsWith(".so") -> {
                                val abi = name.removePrefix("lib/").substringBefore('/')
                                if (abi.isNotBlank()) abis += abi
                                if (e.method == ZipEntry.STORED) {
                                    val offset = ApkZipAligner.inspectEntryDataOffset(apkFile, name)
                                    if (offset != null && offset > 0L && (offset % 4096L) != 0L) {
                                        misalignedSoList += name
                                    }
                                }
                            }
                        }
                    }
                }
            }.onFailure { err ->
                zipReadError = err.message ?: "Corrupted ZIP archive"
            }

            // 1. ZIP Integrity
            if (zipReadError != null) {
                items += ApkDiagnosticItem(
                    "INSTALL_PARSE_FAILED_NOT_APK",
                    "ZIP integrity failed",
                    DiagSeverity.ERROR,
                    "Unable to read APK archive: $zipReadError",
                    "The APK is truncated or corrupted. Rebuild or re-export the file."
                )
            } else {
                items += ApkDiagnosticItem(
                    "ZIP_OK",
                    "ZIP archive structure valid",
                    DiagSeverity.PASS,
                    "$zipEntryCount entries verified cleanly."
                )
            }

            // 2. AndroidManifest.xml
            if (!hasManifest) {
                items += ApkDiagnosticItem(
                    "INSTALL_PARSE_FAILED_MANIFEST_MALFORMED",
                    "Missing AndroidManifest.xml",
                    DiagSeverity.ERROR,
                    "APK does not contain AndroidManifest.xml.",
                    "Ensure the APK rebuild includes a valid binary AndroidManifest.xml."
                )
            } else if (!manifestValid) {
                items += ApkDiagnosticItem(
                    "INSTALL_PARSE_FAILED_MANIFEST_MALFORMED",
                    "Corrupted binary AndroidManifest.xml",
                    DiagSeverity.ERROR,
                    "Failed to parse AndroidManifest.xml as valid binary AXML.",
                    "Revert invalid manifest edits and rebuild cleanly."
                )
            } else {
                items += ApkDiagnosticItem(
                    "MANIFEST_OK",
                    "AndroidManifest.xml valid",
                    DiagSeverity.PASS,
                    "Package: $pkg • v$verName (code ${verCode ?: "—"}) • minSdk ${minSdk ?: "—"} / targetSdk ${targetSdk ?: "—"}"
                )
            }

            // 3. DEX files
            if (dexCount == 0) {
                items += ApkDiagnosticItem(
                    "NO_DEX",
                    "No DEX bytecode found",
                    DiagSeverity.WARN,
                    "No root classes*.dex file was detected (may be a resource-only split APK)."
                )
            } else if (corruptDexCount > 0) {
                items += ApkDiagnosticItem(
                    "INSTALL_FAILED_DEXOPT",
                    "Corrupted DEX file(s)",
                    DiagSeverity.ERROR,
                    "$corruptDexCount of $dexCount root DEX file(s) failed header magic validation.",
                    "Restore original DEX file(s) before rebuilding."
                )
            } else {
                items += ApkDiagnosticItem(
                    "DEX_OK",
                    "DEX header validation passed",
                    DiagSeverity.PASS,
                    "$dexCount root DEX file(s) verified with valid DEX magic."
                )
            }

            // 4. resources.arsc alignment & structure
            if (hasArsc) {
                val offset = ApkZipAligner.inspectEntryDataOffset(apkFile, "resources.arsc")
                arscAligned4 = if (offset != null && offset > 0L) (offset % 4L) == 0L else null
                val needsStored = targetSdk == null || targetSdk!! >= 30
                when {
                    !arscValid -> items += ApkDiagnosticItem(
                        "INSTALL_FAILED_INVALID_APK",
                        "Invalid resources.arsc table",
                        DiagSeverity.ERROR,
                        "resources.arsc chunk structure failed validation.",
                        "Rebuild from the original APK without corrupting resource chunks."
                    )
                    needsStored && arscStored == false -> items += ApkDiagnosticItem(
                        "INSTALL_FAILED_INVALID_APK",
                        "resources.arsc is compressed (DEFLATED)",
                        DiagSeverity.ERROR,
                        "Android 11+ (targetSdk ${targetSdk ?: "30+"}) rejects compressed resources.arsc with 'App not installed'.",
                        "Re-sign this APK in Sign APK — N Manager automatically stores and 4-byte aligns resources.arsc."
                    )
                    needsStored && arscAligned4 == false -> items += ApkDiagnosticItem(
                        "INSTALL_FAILED_INVALID_APK",
                        "resources.arsc is NOT 4-byte aligned",
                        DiagSeverity.ERROR,
                        "Android 11+ requires resources.arsc data offset to be divisible by 4 (actual offset: $offset).",
                        "Re-sign this APK using the fixed Sign APK tool to align it properly."
                    )
                    else -> items += ApkDiagnosticItem(
                        "ARSC_OK",
                        "resources.arsc valid & aligned",
                        DiagSeverity.PASS,
                        "Method: ${if (arscStored == true) "STORED" else "DEFLATED"} • Valid ResTable • ${if (arscAligned4 == true) "4-byte aligned" else "offset checked"}"
                    )
                }
            }

            // 5. Native library alignment & ABI compatibility
            if (misalignedSoList.isNotEmpty()) {
                items += ApkDiagnosticItem(
                    "SO_ALIGNMENT",
                    "Native library alignment issue",
                    DiagSeverity.WARN,
                    "${misalignedSoList.size} STORED .so file(s) are not 4KB-aligned (e.g. ${misalignedSoList.first()}).",
                    "Re-sign with N Manager to realign native libraries on 4KB/16KB boundaries."
                )
            }
            if (abis.isNotEmpty()) {
                val deviceAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
                val compatible = deviceAbis.isEmpty() || abis.any { it in deviceAbis }
                if (!compatible) {
                    items += ApkDiagnosticItem(
                        "INSTALL_FAILED_NO_MATCHING_ABIS",
                        "ABI incompatibility detected",
                        DiagSeverity.ERROR,
                        "APK ships [${abis.joinToString()}] but this device supports [${deviceAbis.joinToString()}].",
                        "Install a universal APK or a build containing your device's CPU ABI."
                    )
                } else {
                    items += ApkDiagnosticItem(
                        "ABI_OK",
                        "Native ABI compatible",
                        DiagSeverity.PASS,
                        "ABIs: ${abis.joinToString()}"
                    )
                }
            }

            // 6. SDK & Split APK checks
            if (minSdk != null && minSdk!! > Build.VERSION.SDK_INT) {
                items += ApkDiagnosticItem(
                    "INSTALL_FAILED_OLDER_SDK",
                    "Unsupported Android version",
                    DiagSeverity.ERROR,
                    "APK requires Android API $minSdk+, but this device is running API ${Build.VERSION.SDK_INT}.",
                    "Use a device running Android API $minSdk or newer."
                )
            }
            if (isSplit) {
                items += ApkDiagnosticItem(
                    "INSTALL_FAILED_MISSING_SPLIT",
                    "Split APK base detected",
                    DiagSeverity.WARN,
                    "Manifest indicates split APKs (isSplitRequired / splitTypes). Installing base APK alone often fails.",
                    "Install the full split APK set (APKS/XAPK/bundle) together or use a universal standalone APK."
                )
            }

            // 7. Signature verification
            val sigReport = ApkSigningEngine.verifyApkDetailed(apkFile)
            if (!sigReport.isVerified) {
                items += ApkDiagnosticItem(
                    "INSTALL_PARSE_FAILED_NO_CERTIFICATES",
                    "APK signature missing or invalid",
                    DiagSeverity.ERROR,
                    sigReport.errors.firstOrNull() ?: "ApkVerifier could not verify any valid signature scheme.",
                    "Sign this APK using V1 + V2 + V3 before attempting installation."
                )
            } else {
                val nowMs = System.currentTimeMillis()
                val expiredCert = sigReport.certificates.firstOrNull { it.validUntil.time < nowMs }
                val notYetValid = sigReport.certificates.firstOrNull { it.validFrom.time > nowMs }
                val schemes = buildList {
                    if (sigReport.v1Scheme) add("V1")
                    if (sigReport.v2Scheme) add("V2")
                    if (sigReport.v3Scheme) add("V3")
                    if (sigReport.v4Scheme) add("V4")
                }.joinToString("+").ifBlank { "Verified" }

                if (expiredCert != null || notYetValid != null) {
                    items += ApkDiagnosticItem(
                        "CERT_DATE_INVALID",
                        "Certificate validity date issue",
                        DiagSeverity.WARN,
                        if (expiredCert != null) "Signer certificate expired on ${expiredCert.validUntil}."
                        else "Signer certificate is not yet valid until ${notYetValid?.validFrom}.",
                        "Re-sign with a fresh keystore whose validity dates cover today."
                    )
                } else {
                    items += ApkDiagnosticItem(
                        "SIGNATURE_OK",
                        "Signature verified ($schemes)",
                        DiagSeverity.PASS,
                        "SHA-256: ${sigReport.certificates.firstOrNull()?.sha256?.take(24) ?: "—"}…"
                    )
                }
            }

            // 8. Check against currently installed package on device (conflict / mismatch / downgrade)
            if (pkg.isNotBlank()) {
                val installedInfo = getInstalledPackageWithSignatures(context, pkg)
                if (installedInfo != null) {
                    val installedCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        installedInfo.longVersionCode
                    } else {
                        @Suppress("DEPRECATION")
                        installedInfo.versionCode.toLong()
                    }
                    if (verCode != null && verCode!! < installedCode) {
                        items += ApkDiagnosticItem(
                            "INSTALL_FAILED_VERSION_DOWNGRADE",
                            "Version downgrade conflict",
                            DiagSeverity.ERROR,
                            "APK versionCode ($verCode) is lower than installed versionCode ($installedCode).",
                            "Increase versionCode above $installedCode or uninstall the installed app first."
                        )
                    }
                    val installedCerts = extractCertSha256Set(installedInfo)
                    val apkCerts = sigReport.certificates.map { it.sha256.uppercase(Locale.US) }.toSet()
                    if (installedCerts.isNotEmpty() && apkCerts.isNotEmpty() && installedCerts.intersect(apkCerts).isEmpty()) {
                        items += ApkDiagnosticItem(
                            "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
                            "Certificate mismatch with installed app",
                            DiagSeverity.ERROR,
                            "'$pkg' is already installed with a different signing certificate.",
                            "To install as an update, sign with the original keystore. For your own test build, uninstall the existing app first (backs up data? back up first)."
                        )
                    }
                }
            }

            val hasErrors = items.any { it.severity == DiagSeverity.ERROR }
            ApkValidationReport(
                apkFile = apkFile,
                packageName = pkg.ifBlank { "unknown.package" },
                versionName = verName.ifBlank { "—" },
                versionCode = verCode,
                minSdk = minSdk,
                targetSdk = targetSdk,
                dexCount = dexCount,
                nativeAbis = abis.toList(),
                isSplitApk = isSplit,
                resourcesArscStored = arscStored,
                resourcesArscAligned4 = arscAligned4,
                signatureReport = sigReport,
                sha256FileHash = fileHash,
                diagnostics = items,
                hasBlockingErrors = hasErrors,
                installReady = !hasErrors && sigReport.isVerified
            )
        }

    suspend fun compareCertificates(apkA: File, apkB: File): CertificateComparisonReport =
        withContext(Dispatchers.IO) {
            val reportA = ApkSigningEngine.verifyApkDetailed(apkA)
            val reportB = ApkSigningEngine.verifyApkDetailed(apkB)
            val fpsA = reportA.certificates.map { it.sha256.uppercase(Locale.US) }.toSet()
            val fpsB = reportB.certificates.map { it.sha256.uppercase(Locale.US) }.toSet()
            val matched = fpsA.isNotEmpty() && fpsB.isNotEmpty() && fpsA == fpsB

            val details = mutableListOf<ApkDiagnosticItem>()
            when {
                fpsA.isEmpty() || fpsB.isEmpty() -> {
                    details += ApkDiagnosticItem(
                        "UNSIGNED",
                        "One or both APKs are unsigned or unverifiable",
                        DiagSeverity.ERROR,
                        "Original certs: ${fpsA.size} • Compared certs: ${fpsB.size}",
                        "Sign unsigned APKs before comparing update compatibility."
                    )
                }
                matched -> {
                    details += ApkDiagnosticItem(
                        "MATCH",
                        "Certificates match exactly",
                        DiagSeverity.PASS,
                        "Both APKs share SHA-256 fingerprint(s). Over-the-top updates are compatible if versionCode >= installed."
                    )
                }
                else -> {
                    details += ApkDiagnosticItem(
                        "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
                        "Signature mismatch detected",
                        DiagSeverity.ERROR,
                        "The two APKs were signed with different certificates. Android blocks updating across mismatched keys.",
                        "Use the original keystore to update an existing installation, or uninstall the previous copy before installing your authorized test build."
                    )
                }
            }

            if (reportA.v1Scheme != reportB.v1Scheme || reportA.v2Scheme != reportB.v2Scheme || reportA.v3Scheme != reportB.v3Scheme) {
                details += ApkDiagnosticItem(
                    "SCHEME_DIFF",
                    "Signature scheme difference",
                    DiagSeverity.INFO,
                    "APK A: V1=${reportA.v1Scheme} V2=${reportA.v2Scheme} V3=${reportA.v3Scheme} • APK B: V1=${reportB.v1Scheme} V2=${reportB.v2Scheme} V3=${reportB.v3Scheme}"
                )
            }

            CertificateComparisonReport(
                apkA = apkA,
                apkB = apkB,
                reportA = reportA,
                reportB = reportB,
                matchingFingerprints = matched,
                summary = if (matched) "MATCHING CERTIFICATES" else if (fpsA.isEmpty() || fpsB.isEmpty()) "MISSING SIGNATURE" else "SIGNATURE MISMATCH",
                details = details
            )
        }

    fun explainInstallStatus(statusCode: Int, statusMessage: String?): InstallSessionResult {
        val rawMsg = statusMessage?.trim().orEmpty()
        return when (statusCode) {
            PackageInstaller.STATUS_SUCCESS -> InstallSessionResult(
                success = true,
                statusCode = statusCode,
                androidErrorCode = "STATUS_SUCCESS",
                message = "Android confirmed the APK was installed successfully."
            )
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallSessionResult(
                success = false,
                statusCode = statusCode,
                androidErrorCode = "INSTALL_FAILED_ABORTED",
                message = rawMsg.ifBlank { "Installation was cancelled by the user or system." },
                solution = "Retry installation and tap Install when prompted."
            )
            PackageInstaller.STATUS_FAILURE_BLOCKED -> InstallSessionResult(
                success = false,
                statusCode = statusCode,
                androidErrorCode = "INSTALL_FAILED_BLOCKED",
                message = rawMsg.ifBlank { "Installation was blocked by device policy or unknown-sources setting." },
                solution = "Allow 'Install unknown apps' for N Manager in Android Settings if you trust this APK."
            )
            PackageInstaller.STATUS_FAILURE_CONFLICT -> InstallSessionResult(
                success = false,
                statusCode = statusCode,
                androidErrorCode = "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
                message = rawMsg.ifBlank { "Conflicts with an already installed package (different signature or shared user)." },
                solution = "Sign with the original keystore for updates, or uninstall the existing app first."
            )
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> InstallSessionResult(
                success = false,
                statusCode = statusCode,
                androidErrorCode = "INSTALL_FAILED_NO_MATCHING_ABIS / OLDER_SDK",
                message = rawMsg.ifBlank { "APK is incompatible with this device's Android version or CPU architecture." },
                solution = "Check minSdk and native ABIs in Installation Diagnostics."
            )
            PackageInstaller.STATUS_FAILURE_INVALID -> InstallSessionResult(
                success = false,
                statusCode = statusCode,
                androidErrorCode = "INSTALL_FAILED_INVALID_APK",
                message = rawMsg.ifBlank { "APK is malformed, unsigned, misaligned, or missing required split APKs." },
                solution = "Run Sign APK to realign resources.arsc / native libs and apply valid V1+V2+V3 signatures."
            )
            PackageInstaller.STATUS_FAILURE_STORAGE -> InstallSessionResult(
                success = false,
                statusCode = statusCode,
                androidErrorCode = "INSTALL_FAILED_INSUFFICIENT_STORAGE",
                message = rawMsg.ifBlank { "Insufficient free storage space to install this APK." },
                solution = "Free up space using N Cleaner and try again."
            )
            else -> InstallSessionResult(
                success = false,
                statusCode = statusCode,
                androidErrorCode = "STATUS_FAILURE ($statusCode)",
                message = rawMsg.ifBlank { "Android package installer rejected the APK." },
                solution = "Review the validation report above to check signatures, alignment, and installed conflicts."
            )
        }
    }

    /**
     * Streams the APK into an official Android [PackageInstaller.Session], commits it to the system
     * installer UI, and invokes [onResult] only when Android delivers the real install outcome.
     */
    fun installViaPackageInstaller(
        context: Context,
        apkFile: File,
        onResult: (InstallSessionResult) -> Unit
    ) {
        val action = "com.niamo.nmanager.INSTALL_RESULT_${System.currentTimeMillis()}"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    }
                    if (confirmIntent != null) {
                        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { ctx.startActivity(confirmIntent) }
                    }
                    return
                }
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                runCatching { ctx.applicationContext.unregisterReceiver(this) }
                onResult(explainInstallStatus(status, msg))
            }
        }

        val appCtx = context.applicationContext
        val filter = IntentFilter(action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appCtx.registerReceiver(receiver, filter)
        }

        runCatching {
            val pi = appCtx.packageManager.packageInstaller
            val archiveInfo = runCatching {
                val pm = appCtx.packageManager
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
            val sessionIcon = runCatching {
                ApkLauncherIconResolver.extractBestIconFromApk(appCtx, apkFile, preferDirectRaster = true).bitmap
            }.getOrNull()
            val sessionLabel = runCatching {
                archiveInfo?.applicationInfo?.loadLabel(appCtx.packageManager)?.toString()?.takeIf { it.isNotBlank() }
            }.getOrNull()
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setSize(apkFile.length())
                archiveInfo?.packageName?.takeIf { it.isNotBlank() }?.let { setAppPackageName(it) }
                sessionLabel?.let { setAppLabel(it) }
                sessionIcon?.let { setAppIcon(it) }
            }
            val sessionId = pi.createSession(params)
            val session = pi.openSession(sessionId)
            session.use { s ->
                s.openWrite("base.apk", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { inp -> inp.copyTo(out) }
                    s.fsync(out)
                }
                val callbackIntent = Intent(action).apply { setPackage(appCtx.packageName) }
                val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pending = PendingIntent.getBroadcast(appCtx, sessionId, callbackIntent, pendingFlags)
                s.commit(pending.intentSender)
            }
        }.onFailure { err ->
            runCatching { appCtx.unregisterReceiver(receiver) }
            onResult(
                InstallSessionResult(
                    success = false,
                    statusCode = PackageInstaller.STATUS_FAILURE,
                    androidErrorCode = "SESSION_CREATE_FAILED",
                    message = err.message ?: "Could not open PackageInstaller session.",
                    solution = "Check 'Install unknown apps' permission or try the standard installer intent."
                )
            )
        }
    }

    private fun getInstalledPackageWithSignatures(context: Context, packageName: String): PackageInfo? {
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull()
    }

    private fun extractCertSha256Set(info: PackageInfo): Set<String> {
        val rawSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners ?: info.signingInfo?.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()
        return rawSigs.mapNotNull { sig ->
            runCatching {
                MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).toHexString().uppercase(Locale.US)
            }.getOrNull()
        }.toSet()
    }

    private fun sha256OfFile(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (fis.read(buf).also { n = it } > 0) {
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHexString()
    }
}
