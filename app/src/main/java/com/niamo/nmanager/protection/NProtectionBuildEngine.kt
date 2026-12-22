package com.niamo.nmanager.protection

import android.content.Context
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.niamo.nmanager.apk.AbiCompatibilityAnalyzer
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.ApkZipAligner
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.security.AppProtectionEngine
import com.niamo.nmanager.security.DexProtectionAuditor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class NProtectionBuildRequest(
    val sourceApk: File,
    val mode: NProtectionMode,
    val r8Config: R8ObfuscatorConfig,
    val stripDebugInfo: Boolean = mode.includesDebugStrip,
    val exportAssetManifest: Boolean = mode.includesAssetManifest,
    val encryptAssets: Boolean = mode.includesAssetEncryption,
    val assetPassphrase: String = AppProtectionEngine.generateRandomPassphrase(),
)

data class NProtectionBuildState(
    val progressPercent: Int,
    val currentStep: String,
    val logs: List<String>,
    val isRunning: Boolean,
    val record: NProtectionHistoryRecord? = null,
    val error: String? = null,
)

/**
 * Real, cancellable 10-step N Protection build & export pipeline.
 * - Never fakes DEX encryption, DEX2C C++ compilation, or VMP virtualization.
 * - Always backs up the original APK before touching anything.
 * - Verifies rewritten DEX files, native ELF headers, APK signature, and final export.
 * - Cleans up all temporary files in `finally`.
 */
object NProtectionBuildEngine {

    suspend fun runPipeline(
        context: Context,
        request: NProtectionBuildRequest,
        onUpdate: (NProtectionBuildState) -> Unit,
    ): Result<NProtectionHistoryRecord> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val logs = mutableListOf<String>()
        val steps = mutableListOf<ProtectionStepOutcome>()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val workDir = File(context.cacheDir, "nprot_build_$stamp").apply { mkdirs() }

        fun log(msg: String) {
            val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            logs.add("[$time] $msg")
        }

        fun emit(pct: Int, step: String, running: Boolean = true, record: NProtectionHistoryRecord? = null, error: String? = null) {
            onUpdate(
                NProtectionBuildState(
                    progressPercent = pct.coerceIn(0, 100),
                    currentStep = step,
                    logs = logs.toList(),
                    isRunning = running,
                    record = record,
                    error = error,
                ),
            )
        }

        try {
            val src = request.sourceApk
            require(src.isFile) { "Source APK not found: ${src.name}" }
            val baseName = src.nameWithoutExtension.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val outDir = NManagerStorage.protectedApkDir(context)
            val backupDir = NManagerStorage.backupsDir(context)

            // Step 1: Backup original APK
            currentCoroutineContext().ensureActive()
            emit(8, "Backing up original APK…")
            val backupFile = File(backupDir, "${baseName}_orig_$stamp.apk")
            src.copyTo(backupFile, overwrite = true)
            log("Backup created: ${backupFile.name} (${src.length()} bytes)")
            steps.add(ProtectionStepOutcome("Original APK Backup", BuildStepStatus.PASS, backupFile.name))

            // Step 2: Analyze compatibility
            currentCoroutineContext().ensureActive()
            emit(20, "Analyzing DEX, Manifest, ELF & resources…")
            val beforeAnalysis = NProtectionAnalyzer.analyzeApk(src, workDir, request.r8Config).getOrThrow()
            val beforeAbi = AbiCompatibilityAnalyzer.analyzeApk(src)
            val forceStoreNativeLibs = beforeAbi.extractNativeLibsFalse
            log("Analyzed ${beforeAnalysis.packageName}: DEX=${beforeAnalysis.dexCount}, Classes=${beforeAnalysis.classCount}, SO=${beforeAnalysis.nativeLibraries.size}, ABIs=${beforeAbi.apkAbis.joinToString().ifBlank { "none" }}, Debug=${beforeAnalysis.sourceFileExposedCount}")
            if (beforeAbi.warnings.isNotEmpty()) {
                beforeAbi.warnings.forEach { log("ABI/Split notice: $it") }
            }
            steps.add(
                ProtectionStepOutcome(
                    "Compatibility Analysis",
                    if (beforeAnalysis.compatibilityWarnings.isEmpty() && beforeAbi.warnings.isEmpty()) BuildStepStatus.PASS else BuildStepStatus.WARN,
                    "DEX=${beforeAnalysis.dexCount}, SO=${beforeAnalysis.nativeLibraries.size}, ABIs=${beforeAbi.apkAbis.size}, Warnings=${beforeAnalysis.compatibilityWarnings.size + beforeAbi.warnings.size}",
                ),
            )

            // Step 3: Export R8/ProGuard config
            currentCoroutineContext().ensureActive()
            emit(30, "Generating tailored R8/ProGuard configuration…")
            val rulesDir = File(outDir, "r8_configs").apply { mkdirs() }
            val rulesFile = File(rulesDir, "${baseName}_proguard-rules_$stamp.pro")
            rulesFile.writeText(beforeAnalysis.generatedProguardRules, Charsets.UTF_8)
            val gradleFile = File(rulesDir, "${baseName}_r8_snippet_$stamp.gradle.kts")
            gradleFile.writeText(R8ObfuscatorEngine.generateGradleBuildSnippet(request.r8Config), Charsets.UTF_8)
            log("Exported R8 rules: ${rulesFile.name}")
            steps.add(
                ProtectionStepOutcome(
                    "R8 Obfuscator Configuration",
                    BuildStepStatus.EXTERNAL_REQUIRED,
                    "Exported ${rulesFile.name}. Run Gradle release build to execute R8 bytecode shrinking/obfuscation.",
                ),
            )

            // Step 4: DEX2C / VMP honest status checks
            if (request.mode.includesDex2cAnalysis) {
                currentCoroutineContext().ensureActive()
                emit(38, "Exporting N DEX2C native scaffold & eligibility report…")
                val scaffold = NDex2CEngine.generateScaffold(beforeAnalysis.packageName.ifBlank { "com.example.app" })
                val scaffoldDir = File(outDir, "dex2c_scaffold_$stamp").apply { mkdirs() }
                File(scaffoldDir, "CMakeLists.txt").writeText(scaffold.cmakeLists, Charsets.UTF_8)
                File(scaffoldDir, "n_dex2c_bridge.cpp").writeText(scaffold.cppBridge, Charsets.UTF_8)
                File(scaffoldDir, "NDex2CBridge.kt").writeText(scaffold.kotlinBridge, Charsets.UTF_8)
                log("DEX2C eligibility: ${beforeAnalysis.dex2cEligibility.eligibleCandidateMethods}/${beforeAnalysis.dex2cEligibility.totalMethods} methods candidate; scaffold saved.")
                steps.add(
                    ProtectionStepOutcome(
                        "N DEX2C Native Compilation",
                        BuildStepStatus.EXTERNAL_REQUIRED,
                        "${beforeAnalysis.dex2cEligibility.eligibleCandidateMethods} candidate methods; requires Android NDK + CMake + LLVM to compile .so.",
                    ),
                )
            }
            if (request.mode.includesVmpCheck) {
                val vmp = NVmpEngineRegistry.inspectCompatibility(src)
                log("N VMP check: ${vmp.statusMessage}")
                steps.add(
                    ProtectionStepOutcome(
                        "N VMP Virtualization",
                        if (vmp.engineInstalled) BuildStepStatus.WARN else BuildStepStatus.SKIPPED,
                        vmp.statusMessage,
                    ),
                )
            }

            // Step 5: Asset Integrity Manifest
            var workingApk = src
            if (request.exportAssetManifest) {
                currentCoroutineContext().ensureActive()
                emit(46, "Generating asset SHA-256 integrity manifest…")
                val manifestDir = File(outDir, "manifests").apply { mkdirs() }
                val manifestFile = File(manifestDir, "${baseName}_asset_integrity_$stamp.json")
                manifestFile.writeText(beforeAnalysis.resourceAnalysis.integrityManifestJson, Charsets.UTF_8)
                log("Asset manifest exported (${beforeAnalysis.resourceAnalysis.totalAssetCount} assets): ${manifestFile.name}")
                steps.add(
                    ProtectionStepOutcome(
                        "Resource & Asset Integrity Manifest",
                        BuildStepStatus.PASS,
                        "Hashed ${beforeAnalysis.resourceAnalysis.totalAssetCount} asset(s) to ${manifestFile.name}",
                    ),
                )
            }

            // Step 6: Optional real dexlib2 debug-info stripping
            if (request.stripDebugInfo) {
                currentCoroutineContext().ensureActive()
                emit(58, "Stripping DEX SourceFile & debug line metadata (dexlib2)…")
                val strippedApk = File(workDir, "${baseName}_stripped.apk")
                val strippedCount = rebuildApkStrippingDexDebug(workingApk, strippedApk, workDir, forceStoreNativeLibs)
                workingApk = strippedApk
                log("Stripped debug metadata from $strippedCount class(es); DEX bytecode verified readable.")
                steps.add(
                    ProtectionStepOutcome(
                        "DEX Debug Metadata Strip (dexlib2)",
                        BuildStepStatus.PASS,
                        "Removed SourceFile/line metadata from $strippedCount class(es). Bytecode verified; NOT encryption.",
                    ),
                )
            } else {
                steps.add(ProtectionStepOutcome("DEX Debug Metadata Strip", BuildStepStatus.SKIPPED, "Disabled in ${request.mode.title}"))
            }

            // Step 7: Optional real AES-256-GCM asset encryption (reusing AppProtectionEngine)
            val finalUnsignedApk = File(workDir, "${baseName}_unsigned.apk")
            if (request.encryptAssets && beforeAnalysis.resourceAnalysis.totalAssetCount > 0) {
                currentCoroutineContext().ensureActive()
                emit(70, "Encrypting APK assets with AES-256-GCM…")
                val assetPaths = ZipFile(workingApk).use { zip ->
                    zip.entries().asSequence()
                        .filter { !it.isDirectory && it.name.startsWith("assets/") }
                        .map { it.name }
                        .toSet()
                }
                val assetOutApk = File(workDir, "${baseName}_assets_enc.apk")
                var assetErr: String? = null
                AppProtectionEngine.encryptApkAssets(
                    context = context,
                    sourceApk = workingApk,
                    selectedAssetPaths = assetPaths,
                    passphrase = request.assetPassphrase,
                    outputApk = assetOutApk,
                    autoSign = false,
                ).collect { progress ->
                    if (progress.isFinished && progress.error != null) {
                        assetErr = progress.error
                    }
                }
                if (assetErr != null) {
                    throw IllegalStateException("Asset encryption failed: $assetErr")
                }
                workingApk = assetOutApk
                log("Encrypted ${assetPaths.size} asset(s) using AES-256-GCM.")
                steps.add(
                    ProtectionStepOutcome(
                        "Asset AES-256-GCM Encryption",
                        BuildStepStatus.PASS,
                        "Encrypted ${assetPaths.size} asset(s). Kotlin decryption helper saved separately.",
                    ),
                )
            } else if (request.encryptAssets) {
                steps.add(ProtectionStepOutcome("Asset AES-256-GCM Encryption", BuildStepStatus.SKIPPED, "APK contains no files under assets/."))
            }

            // Step 8: Ensure exact 4-byte aligned STORED resources.arsc & 4KB/16KB aligned native .so libs
            currentCoroutineContext().ensureActive()
            emit(80, "Rebuilding & page-aligning APK container…")
            rebuildAlignedApkCopy(workingApk, finalUnsignedApk, forceStoreNativeLibs)
            log("Container rebuilt with 4-byte aligned STORED resources.arsc and page-aligned native .so libraries.")
            steps.add(ProtectionStepOutcome("APK Container Rebuild & Alignment", BuildStepStatus.PASS, "${finalUnsignedApk.length()} bytes (4B arsc + 4KB/16KB .so)"))

            // Step 9: Sign final APK with real v1/v2/v3 signatures (collision-safe unique filename)
            currentCoroutineContext().ensureActive()
            emit(88, "Signing APK (v1 + v2 + v3)…")
            val outApk = resolveUniqueApkFile(outDir, "${baseName}_${request.mode.name.lowercase()}_$stamp")
            val ks = ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
            ApkSigningEngine.signApk(
                inputApk = finalUnsignedApk,
                outputApk = outApk,
                keystoreFile = ks,
                storePassword = "android",
                alias = "nmanager_dev",
                keyPassword = "android",
                v1Enabled = true,
                v2Enabled = true,
                v3Enabled = true,
            ).getOrThrow()
            log("Signed APK written: ${outApk.absolutePath}")

            // Step 10: Real post-export verification (apksig + ELF + DEX + SHA-256 native libs + alignment)
            currentCoroutineContext().ensureActive()
            emit(95, "Verifying signed APK, DEX, alignment & native .so SHA-256…")
            val afterAnalysis = NProtectionAnalyzer.analyzeApk(outApk, workDir, request.r8Config).getOrThrow()
            val libDiff = AbiCompatibilityAnalyzer.compareNativeLibraries(src, outApk)
            val arscOff = ApkZipAligner.inspectEntryDataOffset(outApk, "resources.arsc")
            val arscOk = arscOff == null || (arscOff >= 0L && arscOff % 4L == 0L)
            val sigOk = afterAnalysis.signatureReport.isVerified
            val schemesLabel = afterAnalysis.signatureReport.verifiedSchemesLabel()
            val elfOk = afterAnalysis.nativeLibraries.all { it.isValidElf && it.abiMatchesFolder }
            val libsOk = libDiff.allPreserved && libDiff.libMainPreserved
            val overallOk = sigOk && elfOk && libsOk && arscOk && afterAnalysis.dexCount == beforeAnalysis.dexCount
            log("Verification: sig=$sigOk ($schemesLabel), elf=$elfOk, libs=${libDiff.summary}, arsc4B=$arscOk, dex=${afterAnalysis.dexCount}/${beforeAnalysis.dexCount}")
            steps.add(
                ProtectionStepOutcome(
                    "Native Library SHA-256 & Alignment Check",
                    if (libsOk && arscOk) BuildStepStatus.PASS else BuildStepStatus.FAIL,
                    "${libDiff.summary}; resources.arsc 4B=${if (arscOk) "OK" else "UNALIGNED"}",
                ),
            )
            steps.add(
                ProtectionStepOutcome(
                    "Post-Export Verification (apksig + ELF + DEX)",
                    if (overallOk) BuildStepStatus.PASS else BuildStepStatus.FAIL,
                    "Signature=${if (sigOk) "VALID" else "INVALID"} ($schemesLabel), ELF=${if (elfOk) "OK" else "MISMATCH"}, DEX=${afterAnalysis.dexCount}/${beforeAnalysis.dexCount}",
                ),
            )

            val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val tempRec = NProtectionHistoryRecord(
                id = UUID.randomUUID().toString(),
                timestampMillis = System.currentTimeMillis(),
                modeName = request.mode.title,
                sourceApkName = src.name,
                outputApkName = outApk.name,
                outputApkPath = outApk.absolutePath,
                originalSizeBytes = beforeAnalysis.apkSizeBytes,
                protectedSizeBytes = afterAnalysis.apkSizeBytes,
                originalDexCount = beforeAnalysis.dexCount,
                protectedDexCount = afterAnalysis.dexCount,
                originalDebugClasses = beforeAnalysis.sourceFileExposedCount,
                protectedDebugClasses = afterAnalysis.sourceFileExposedCount,
                nativeLibCount = afterAnalysis.nativeLibraries.size,
                signatureVerified = sigOk,
                signatureSchemes = schemesLabel,
                overallSuccess = overallOk,
                steps = steps,
                reportFilePath = "",
                buildDurationMs = durationMs,
                outputFolderPath = outDir.absolutePath,
                nativeLibVerificationSummary = libDiff.summary,
            )
            val (txtReport, _) = NProtectionHistoryStore.exportReportFiles(context, tempRec)
            val finalRecord = tempRec.copy(reportFilePath = txtReport.absolutePath)
            NProtectionHistoryStore.appendRecord(context, finalRecord)
            log("Exported Before/After report: ${txtReport.name} (${durationMs}ms)")

            emit(
                pct = 100,
                step = if (overallOk) "Complete — Verified & Exported" else "Completed with verification failures",
                running = false,
                record = finalRecord,
                error = if (overallOk) null else "Post-export verification reported failures.",
            )
            Result.success(finalRecord)
        } catch (ce: CancellationException) {
            log("Operation cancelled by user.")
            emit(0, "Cancelled", running = false, error = "Build cancelled.")
            throw ce
        } catch (t: Throwable) {
            log("ERROR: ${t.message ?: t::class.java.simpleName}")
            emit(0, "Failed", running = false, error = t.message ?: "Build failed.")
            Result.failure(t)
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun resolveUniqueApkFile(dir: File, baseName: String): File {
        dir.mkdirs()
        var candidate = File(dir, "$baseName.apk")
        var idx = 2
        while (candidate.exists()) {
            candidate = File(dir, "${baseName}_$idx.apk")
            idx++
        }
        return candidate
    }

    private fun rebuildApkStrippingDexDebug(
        sourceApk: File,
        outApk: File,
        workDir: File,
        forceStoreNativeLibs: Boolean,
    ): Int {
        var totalStripped = 0
        val dexWork = File(workDir, "strip_${System.nanoTime()}").apply { mkdirs() }
        try {
            ZipFile(sourceApk).use { zip ->
                ApkZipAligner.AlignedZipWriter(FileOutputStream(outApk)).use { writer ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || ApkZipAligner.isLegacySignatureEntry(entry.name)) continue
                        val name = entry.name
                        if (name.matches(Regex("""classes\d*\.dex"""))) {
                            val inDex = File(dexWork, "in_${name}")
                            val outDex = File(dexWork, "out_${name}")
                            zip.getInputStream(entry).use { inp -> inDex.outputStream().use { inp.copyTo(it) } }
                            val stripped = DexProtectionAuditor.stripDexDebugInfo(inDex, outDex).getOrThrow()
                            totalStripped += stripped
                            // Verify written DEX loads cleanly
                            DexFileFactory.loadDexFile(outDex, Opcodes.getDefault())
                            writer.writeEntry(name, outDex.readBytes(), stored = false)
                        } else {
                            writeAlignedEntry(zip, entry, writer, forceStoreNativeLibs)
                        }
                    }
                }
            }
        } finally {
            dexWork.deleteRecursively()
        }
        return totalStripped
    }

    private fun rebuildAlignedApkCopy(
        sourceApk: File,
        outApk: File,
        forceStoreNativeLibs: Boolean,
    ) {
        ApkZipAligner.copyAlignedStrippedApk(sourceApk, outApk, forceStoreNativeLibs = forceStoreNativeLibs)
    }

    private fun writeAlignedEntry(
        zip: ZipFile,
        entry: ZipEntry,
        writer: ApkZipAligner.AlignedZipWriter,
        forceStoreNativeLibs: Boolean,
    ) {
        val name = entry.name
        val lower = name.lowercase(Locale.ROOT)
        val isArsc = lower == "resources.arsc"
        val isNative = lower.startsWith("lib/") && lower.endsWith(".so")

        when {
            isArsc -> {
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                writer.writeEntry(name, bytes, stored = true, alignment = 4)
            }
            isNative && (entry.method == ZipEntry.STORED || forceStoreNativeLibs) -> {
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val align = if (ApkZipAligner.requires16KbAlignment(bytes)) 16384 else 4096
                writer.writeEntry(name, bytes, stored = true, alignment = align)
            }
            entry.method == ZipEntry.STORED && entry.size >= 0 && entry.crc >= 0 -> {
                writer.writeStoredFromStream(name, entry.size, entry.crc, alignment = 4) { out ->
                    zip.getInputStream(entry).use { it.copyTo(out) }
                }
            }
            else -> {
                writer.writeDeflatedFromStream(name) { out ->
                    zip.getInputStream(entry).use { it.copyTo(out) }
                }
            }
        }
    }
}
