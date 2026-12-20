package com.niamo.nmanager.protection

import android.content.Context
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.resources.AxmlParser
import com.niamo.nmanager.resources.ManifestParsedInfo
import com.niamo.nmanager.security.AppProtectionEngine
import com.niamo.nmanager.security.DexProtectionAuditor
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Unified real N Protection Analyzer combining:
 * - AndroidManifest binary decoding (AxmlParser)
 * - DEX bytecode audit, reflection/JNI hints & debug info counts (dexlib2)
 * - Native ELF32/ELF64 ABI & 16KB page-size alignment inspection
 * - Resource/asset inventory, duplicates & SHA-256 manifest
 * - APK v1/v2/v3 signature verification (apksig)
 * - DEX2C eligibility & VMP engine availability check
 */
object NProtectionAnalyzer {

    fun analyzeApk(
        apkFile: File,
        tempDir: File,
        r8Config: R8ObfuscatorConfig = R8ObfuscatorEngine.presetConfig("Basic"),
    ): Result<UnifiedProtectionAnalysis> = runCatching {
        require(apkFile.isFile) { "APK file not found: ${apkFile.name}" }
        val apkBytesSha = computeFileSha256(apkFile)

        var manifest: ManifestParsedInfo? = null
        val extractDir = File(tempDir, "nprot_analyze_${System.currentTimeMillis()}").apply { mkdirs() }
        val reflectionHints = mutableSetOf<String>()
        val dexStrings = mutableSetOf<String>()
        var jniNativeClassCount = 0

        try {
            ZipFile(apkFile).use { zip ->
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                if (manifestEntry != null) {
                    val bytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                    manifest = AxmlParser.parseManifest(bytes).getOrNull()
                }
                zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.matches(Regex("""classes\d*\.dex""")) }
                    .forEach { entry ->
                        val out = File(extractDir, entry.name)
                        zip.getInputStream(entry).use { inp -> out.outputStream().use { inp.copyTo(it) } }
                        val dex = DexFileFactory.loadDexFile(out, Opcodes.getDefault())
                        for (cls in dex.classes) {
                            val fqcn = cls.type.removePrefix("L").removeSuffix(";").replace('/', '.')
                            val hasNative = cls.methods.any { AccessFlags.NATIVE.isSet(it.accessFlags) }
                            if (hasNative) jniNativeClassCount++
                            var usesReflection = false
                            for (method in cls.methods) {
                                val impl = method.implementation ?: continue
                                for (inst in impl.instructions) {
                                    val refInst = inst as? ReferenceInstruction ?: continue
                                    when (val ref = refInst.reference) {
                                        is MethodReference -> {
                                            if (ref.definingClass == "Ljava/lang/Class;" &&
                                                (ref.name == "forName" || ref.name == "getDeclaredMethod" || ref.name == "getMethod")
                                            ) {
                                                usesReflection = true
                                            }
                                        }
                                        is StringReference -> {
                                            if (dexStrings.size < 25_000 && ref.string.length in 4..80) {
                                                dexStrings.add(ref.string)
                                            }
                                        }
                                    }
                                }
                            }
                            if (usesReflection && reflectionHints.size < 40) {
                                reflectionHints.add(fqcn)
                            }
                        }
                    }
            }
        } finally {
            extractDir.deleteRecursively()
        }

        val dexAudit = DexProtectionAuditor.auditApk(apkFile, manifest, tempDir).getOrThrow()
        val nativeLibs = ElfNativeLibraryInspector.inspectApkLibraries(apkFile)
        val resAnalysis = NResourceProtectionEngine.analyzeApkResources(apkFile, dexStrings)
        val sigReport = ApkSigningEngine.verifyApkDetailed(apkFile)
        val dex2c = NDex2CEngine.analyzeApkEligibility(apkFile, tempDir)
        val vmpReport = NVmpEngineRegistry.inspectCompatibility(apkFile)

        val proguardRules = R8ObfuscatorEngine.generateProguardRules(
            config = r8Config,
            manifest = manifest,
            reflectionClassHints = reflectionHints.toList(),
        )

        val warnings = mutableListOf<String>()
        if (manifest?.applicationInfo?.debuggable == "true") {
            warnings.add("Application is marked android:debuggable=true. Disable before release.")
        }
        if (!sigReport.isVerified) {
            warnings.add("APK signature verification FAILED or APK is unsigned.")
        }
        if (dexAudit.classesWithSourceFile > 0) {
            warnings.add("${dexAudit.classesWithSourceFile} class(es) retain SourceFile debug metadata.")
        }
        nativeLibs.filter { !it.isValidElf || !it.abiMatchesFolder || !it.pageAligned16Kb }.forEach { lib ->
            lib.warning?.let { warnings.add("${lib.entryPath}: $it") }
        }
        warnings.addAll(resAnalysis.warnings)

        val applied = buildList {
            if (sigReport.isVerified) add("APK signature verified (${sigReport.verifiedSchemesLabel()})")
            if (dexAudit.obfuscatedLikeClassRatio >= 0.25f) {
                add("Short/obfuscated class naming present (~${(dexAudit.obfuscatedLikeClassRatio * 100).toInt()}%)")
            }
            if (nativeLibs.isNotEmpty() && nativeLibs.all { it.isValidElf && it.abiMatchesFolder }) {
                add("Native ELF libraries valid (${nativeLibs.size} .so)")
            }
            if (dexAudit.classesWithSourceFile == 0 && dexAudit.classCount > 0) {
                add("SourceFile debug metadata not exposed")
            }
        }

        val skippedOrExternal = buildList {
            add("R8 bytecode compilation: Requires External Toolchain (Gradle/JDK source build)")
            add("N DEX2C native compilation: Requires External Toolchain (Android NDK + CMake + LLVM)")
            if (!vmpReport.engineInstalled) add("N VMP virtualization: Not Available (VMP Engine Not Installed)")
            if (dexAudit.obfuscatedLikeClassRatio < 0.25f) add("Class obfuscation: Appears unobfuscated in current APK")
        }

        UnifiedProtectionAnalysis(
            apkPath = apkFile.absolutePath,
            apkName = apkFile.name,
            apkSizeBytes = apkFile.length(),
            apkSha256 = apkBytesSha,
            packageName = manifest?.packageName?.ifBlank { "unknown" } ?: "unknown",
            versionName = manifest?.versionName?.ifBlank { "—" } ?: "—",
            versionCode = manifest?.versionCode,
            minSdk = manifest?.minSdk,
            targetSdk = manifest?.targetSdk,
            debuggable = manifest?.applicationInfo?.debuggable == "true",
            dexCount = dexAudit.dexCount,
            classCount = dexAudit.classCount,
            methodCount = dexAudit.methodCount,
            sourceFileExposedCount = dexAudit.classesWithSourceFile,
            obfuscatedLikeClassPercent = (dexAudit.obfuscatedLikeClassRatio * 100).toInt(),
            sensitiveFindings = dexAudit.findings,
            reflectionHints = reflectionHints.toList().sorted(),
            jniNativeClassCount = jniNativeClassCount,
            nativeLibraries = nativeLibs,
            resourceAnalysis = resAnalysis,
            signatureReport = sigReport,
            dex2cEligibility = dex2c,
            vmpEngineInstalled = vmpReport.engineInstalled,
            vmpStatusMessage = vmpReport.statusMessage,
            generatedProguardRules = proguardRules,
            compatibilityWarnings = warnings,
            appliedFeatures = applied,
            skippedOrExternalFeatures = skippedOrExternal,
        )
    }

    private fun computeFileSha256(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { inp ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = inp.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * Local persistent history and .txt/.json report exporter for N Protection runs.
 */
object NProtectionHistoryStore {
    private const val HISTORY_DIR = "protection_history"
    private const val HISTORY_FILE = "history.json"
    private const val MAX_RECORDS = 40

    private fun historyFile(context: Context): File =
        File(File(context.filesDir, HISTORY_DIR).apply { mkdirs() }, HISTORY_FILE)

    fun loadHistory(context: Context): List<NProtectionHistoryRecord> {
        val f = historyFile(context)
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                val steps = List(stepsArr.length()) { s ->
                    val so = stepsArr.getJSONObject(s)
                    ProtectionStepOutcome(
                        stepName = so.optString("stepName"),
                        status = runCatching { BuildStepStatus.valueOf(so.optString("status")) }.getOrDefault(BuildStepStatus.SKIPPED),
                        detail = so.optString("detail"),
                    )
                }
                NProtectionHistoryRecord(
                    id = obj.optString("id"),
                    timestampMillis = obj.optLong("timestampMillis"),
                    modeName = obj.optString("modeName"),
                    sourceApkName = obj.optString("sourceApkName"),
                    outputApkName = obj.optString("outputApkName"),
                    outputApkPath = obj.optString("outputApkPath"),
                    originalSizeBytes = obj.optLong("originalSizeBytes"),
                    protectedSizeBytes = obj.optLong("protectedSizeBytes"),
                    originalDexCount = obj.optInt("originalDexCount"),
                    protectedDexCount = obj.optInt("protectedDexCount"),
                    originalDebugClasses = obj.optInt("originalDebugClasses"),
                    protectedDebugClasses = obj.optInt("protectedDebugClasses"),
                    nativeLibCount = obj.optInt("nativeLibCount"),
                    signatureVerified = obj.optBoolean("signatureVerified"),
                    signatureSchemes = obj.optString("signatureSchemes"),
                    overallSuccess = obj.optBoolean("overallSuccess"),
                    steps = steps,
                    reportFilePath = obj.optString("reportFilePath"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun appendRecord(context: Context, record: NProtectionHistoryRecord) {
        val updated = (listOf(record) + loadHistory(context)).take(MAX_RECORDS)
        val arr = JSONArray()
        updated.forEach { rec ->
            val stepsArr = JSONArray()
            rec.steps.forEach { st ->
                stepsArr.put(
                    JSONObject()
                        .put("stepName", st.stepName)
                        .put("status", st.status.name)
                        .put("detail", st.detail),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", rec.id)
                    .put("timestampMillis", rec.timestampMillis)
                    .put("modeName", rec.modeName)
                    .put("sourceApkName", rec.sourceApkName)
                    .put("outputApkName", rec.outputApkName)
                    .put("outputApkPath", rec.outputApkPath)
                    .put("originalSizeBytes", rec.originalSizeBytes)
                    .put("protectedSizeBytes", rec.protectedSizeBytes)
                    .put("originalDexCount", rec.originalDexCount)
                    .put("protectedDexCount", rec.protectedDexCount)
                    .put("originalDebugClasses", rec.originalDebugClasses)
                    .put("protectedDebugClasses", rec.protectedDebugClasses)
                    .put("nativeLibCount", rec.nativeLibCount)
                    .put("signatureVerified", rec.signatureVerified)
                    .put("signatureSchemes", rec.signatureSchemes)
                    .put("overallSuccess", rec.overallSuccess)
                    .put("steps", stepsArr)
                    .put("reportFilePath", rec.reportFilePath),
            )
        }
        historyFile(context).writeText(arr.toString(2), Charsets.UTF_8)
    }

    fun exportReportFiles(context: Context, record: NProtectionHistoryRecord): Pair<File, File> {
        val dir = File(NManagerStorage.protectedApkDir(context), "reports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(record.timestampMillis))
        val base = record.sourceApkName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val txtFile = File(dir, "${base}_protection_$stamp.txt")
        val jsonFile = File(dir, "${base}_protection_$stamp.json")

        val txt = buildString {
            appendLine("N MANAGER — N PROTECTION REPORT")
            appendLine("Timestamp: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(record.timestampMillis))}")
            appendLine("Mode: ${record.modeName}")
            appendLine("Source APK: ${record.sourceApkName} (${record.originalSizeBytes} bytes)")
            appendLine("Output APK: ${record.outputApkName} (${record.protectedSizeBytes} bytes)")
            appendLine("Overall Result: ${if (record.overallSuccess) "SUCCESS (Verified)" else "FAILED / INCOMPLETE"}")
            appendLine()
            appendLine("BEFORE / AFTER COMPARISON")
            appendLine("  DEX count: ${record.originalDexCount} -> ${record.protectedDexCount}")
            appendLine("  SourceFile debug classes: ${record.originalDebugClasses} -> ${record.protectedDebugClasses}")
            appendLine("  Native libraries (.so): ${record.nativeLibCount}")
            appendLine("  Signature verified: ${record.signatureVerified} (${record.signatureSchemes})")
            appendLine()
            appendLine("STEP OUTCOMES")
            record.steps.forEach { st ->
                appendLine("  [${st.status.label}] ${st.stepName}: ${st.detail}")
            }
            appendLine()
            appendLine("NOTE: Never claims 100% reverse-engineering protection. R8 compilation, DEX2C C++ compilation, and VMP require external toolchains/SDKs.")
        }
        txtFile.writeText(txt, Charsets.UTF_8)

        val stepsJson = JSONArray()
        record.steps.forEach { st ->
            stepsJson.put(JSONObject().put("step", st.stepName).put("status", st.status.label).put("detail", st.detail))
        }
        val json = JSONObject()
            .put("mode", record.modeName)
            .put("sourceApk", record.sourceApkName)
            .put("outputApk", record.outputApkName)
            .put("originalSizeBytes", record.originalSizeBytes)
            .put("protectedSizeBytes", record.protectedSizeBytes)
            .put("originalDexCount", record.originalDexCount)
            .put("protectedDexCount", record.protectedDexCount)
            .put("originalDebugClasses", record.originalDebugClasses)
            .put("protectedDebugClasses", record.protectedDebugClasses)
            .put("nativeLibCount", record.nativeLibCount)
            .put("signatureVerified", record.signatureVerified)
            .put("signatureSchemes", record.signatureSchemes)
            .put("overallSuccess", record.overallSuccess)
            .put("steps", stepsJson)
        jsonFile.writeText(json.toString(2), Charsets.UTF_8)

        return txtFile to jsonFile
    }
}
