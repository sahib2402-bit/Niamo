package com.niamo.nmanager.protection

import com.niamo.nmanager.apk.ApkSignatureReport
import com.niamo.nmanager.security.SensitiveFinding

fun ApkSignatureReport.verifiedSchemesLabel(): String = buildList {
    if (v1Scheme) add("v1")
    if (v2Scheme) add("v2")
    if (v3Scheme) add("v3")
    if (v4Scheme) add("v4")
}.joinToString("+").ifBlank { "none" }

/**
 * Honest implementation statuses surfaced on every N Protection module.
 * Never claims 100% protection or marks unavailable/external features as Working.
 */
enum class ProtectionFeatureStatus(val label: String) {
    WORKING("Working"),
    PARTIALLY_SUPPORTED("Partially Supported"),
    REQUIRES_EXTERNAL_TOOLCHAIN("Requires External Toolchain"),
    EXPERIMENTAL("Experimental"),
    NOT_AVAILABLE("Not Available"),
}

enum class NProtectionModuleId(
    val number: Int,
    val title: String,
    val shortDescription: String,
    val status: ProtectionFeatureStatus,
    val statusDetail: String,
) {
    OBFUSCATOR(
        number = 1,
        title = "N Obfuscator",
        shortDescription = "Android R8 config, keep rules, mapping.txt verification & compatibility checks",
        status = ProtectionFeatureStatus.PARTIALLY_SUPPORTED,
        statusDetail = "Config, keep rules, reflection/JNI checks & mapping.txt verification work on-device. Running the R8 compiler requires Gradle/JDK source build.",
    ),
    DEX2C(
        number = 2,
        title = "N DEX2C",
        shortDescription = "Native C++/CMake/JNI eligibility scanner, ABI check & NDK bridge generator",
        status = ProtectionFeatureStatus.REQUIRES_EXTERNAL_TOOLCHAIN,
        statusDetail = "Method eligibility scan, ELF/ABI inspection & JNI CMake scaffolds work on-device. Compiling .cpp to real .so requires Android NDK, CMake & LLVM.",
    ),
    VMP(
        number = 3,
        title = "N VMP",
        shortDescription = "Virtualization SDK integration interface, detection & compatibility checks",
        status = ProtectionFeatureStatus.NOT_AVAILABLE,
        statusDetail = "VMP Engine Not Installed. Integration-ready adapter interface is present, but no licensed compatible virtualization engine is bundled.",
    ),
    STRING_PROTECTION(
        number = 4,
        title = "N String Protection",
        shortDescription = "Sensitive string scan & AES-256-GCM authenticated config vault (Keystore)",
        status = ProtectionFeatureStatus.WORKING,
        statusDetail = "Scans hardcoded secrets/URLs and encrypts app-owned config values with AES-256-GCM + Android Keystore (never Base64).",
    ),
    RESOURCE_PROTECTION(
        number = 5,
        title = "N Resource Protection",
        shortDescription = "Unused resource scan, duplicate check, sensitive assets & SHA-256 manifest",
        status = ProtectionFeatureStatus.WORKING,
        statusDetail = "Analyzes res/ & assets/, detects duplicates/sensitive configs, generates & verifies SHA-256 asset integrity manifests.",
    ),
    APP_INTEGRITY(
        number = 6,
        title = "N App Integrity",
        shortDescription = "v1/v2/v3 signature verification, certificate details & APK/SO SHA-256 checks",
        status = ProtectionFeatureStatus.WORKING,
        statusDetail = "Uses apksig to inspect signing certificates and verify APK, DEX & native library integrity accurately.",
    ),
    NATIVE_LIBRARY_MANAGER(
        number = 7,
        title = "N Native Library Manager",
        shortDescription = "ELF header parser, ABI mismatch check & 16KB page-size alignment check",
        status = ProtectionFeatureStatus.WORKING,
        statusDetail = "Inspects real ELF32/ELF64 .so headers, verifies arm64-v8a/armeabi-v7a placement, and checks PT_LOAD 16KB alignment.",
    ),
    PROTECTION_ANALYZER(
        number = 8,
        title = "N Protection Analyzer",
        shortDescription = "Unified APK audit showing applied, skipped & external-required protections",
        status = ProtectionFeatureStatus.WORKING,
        statusDetail = "Combines DEX, Manifest, ELF, resource, string & signature audits into a single honest readiness report.",
    ),
    PROTECTION_REPORT(
        number = 9,
        title = "N Protection Report",
        shortDescription = "Persistent build history, Before/After comparison & .txt/.json export",
        status = ProtectionFeatureStatus.WORKING,
        statusDetail = "Saves real protection run metrics and exports Before/After diffs to N Manager/Protected APK/.",
    ),
}

enum class NProtectionMode(
    val title: String,
    val subtitle: String,
    val badge: String,
    val includesDebugStrip: Boolean,
    val includesStringVault: Boolean,
    val includesAssetManifest: Boolean,
    val includesAssetEncryption: Boolean,
    val includesDex2cAnalysis: Boolean,
    val includesVmpCheck: Boolean,
) {
    BASIC(
        title = "Basic Protection",
        subtitle = "R8 config & keep rules, asset integrity manifest, APK verification & signing",
        badge = "Recommended",
        includesDebugStrip = false,
        includesStringVault = false,
        includesAssetManifest = true,
        includesAssetEncryption = false,
        includesDex2cAnalysis = false,
        includesVmpCheck = false,
    ),
    ADVANCED(
        title = "Advanced Protection",
        subtitle = "Basic + DEX debug-info strip, sensitive string scan, native ELF validation & asset encryption",
        badge = "Balanced",
        includesDebugStrip = true,
        includesStringVault = true,
        includesAssetManifest = true,
        includesAssetEncryption = true,
        includesDex2cAnalysis = false,
        includesVmpCheck = false,
    ),
    EXPERIMENTAL(
        title = "Experimental Protection",
        subtitle = "Advanced + DEX2C native eligibility/CMake scaffold & VMP engine probe (external SDKs required)",
        badge = "Experimental",
        includesDebugStrip = true,
        includesStringVault = true,
        includesAssetManifest = true,
        includesAssetEncryption = true,
        includesDex2cAnalysis = true,
        includesVmpCheck = true,
    ),
}

enum class BuildStepStatus(val label: String) {
    PASS("PASS"),
    WARN("WARN"),
    SKIPPED("SKIPPED"),
    EXTERNAL_REQUIRED("EXTERNAL"),
    FAIL("FAIL"),
}

data class ProtectionStepOutcome(
    val stepName: String,
    val status: BuildStepStatus,
    val detail: String,
)

data class R8ObfuscatorConfig(
    val profileName: String = "Basic", // Basic, Advanced, Custom
    val minifyEnabled: Boolean = true,
    val shrinkResources: Boolean = true,
    val obfuscateClasses: Boolean = true,
    val repackageClasses: Boolean = false,
    val removeAndroidLog: Boolean = true,
    val preserveReflection: Boolean = true,
    val preserveJni: Boolean = true,
    val preserveSerialization: Boolean = true,
    val customKeepRules: String = "",
)

data class NativeLibraryReport(
    val entryPath: String,
    val declaredAbi: String,
    val detectedArch: String,
    val elfBits: Int,
    val isValidElf: Boolean,
    val abiMatchesFolder: Boolean,
    val pageAligned16Kb: Boolean,
    val minLoadAlignBytes: Long,
    val sizeBytes: Long,
    val sha256: String,
    val warning: String? = null,
)

data class ResourceEntryReport(
    val path: String,
    val category: String, // res, assets
    val sizeBytes: Long,
    val sha256: String,
    val isSensitiveHint: Boolean = false,
)

data class ResourceAnalysisReport(
    val totalResCount: Int,
    val totalResBytes: Long,
    val totalAssetCount: Int,
    val totalAssetBytes: Long,
    val duplicateGroups: List<List<String>>,
    val sensitiveAssets: List<ResourceEntryReport>,
    val potentiallyUnusedResNames: List<String>,
    val integrityManifestJson: String,
    val warnings: List<String>,
)

data class R8MappingSummary(
    val totalClasses: Int,
    val obfuscatedClasses: Int,
    val totalMembers: Int,
    val obfuscatedMembers: Int,
    val mappingFileName: String,
) {
    val classObfuscationPercent: Int
        get() = if (totalClasses == 0) 0 else ((obfuscatedClasses * 100f) / totalClasses).toInt()
}

data class Dex2cMethodEligibility(
    val totalMethods: Int,
    val eligibleCandidateMethods: Int,
    val reflectionOrFrameworkMethods: Int,
    val exceptionHandlerMethods: Int,
    val synchronizedMethods: Int,
    val nativeAlreadyMethods: Int,
    val sampleEligibleSignatures: List<String>,
)

data class UnifiedProtectionAnalysis(
    val apkPath: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val apkSha256: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val debuggable: Boolean,
    val dexCount: Int,
    val classCount: Int,
    val methodCount: Int,
    val sourceFileExposedCount: Int,
    val obfuscatedLikeClassPercent: Int,
    val sensitiveFindings: List<SensitiveFinding>,
    val reflectionHints: List<String>,
    val jniNativeClassCount: Int,
    val nativeLibraries: List<NativeLibraryReport>,
    val resourceAnalysis: ResourceAnalysisReport,
    val signatureReport: ApkSignatureReport,
    val dex2cEligibility: Dex2cMethodEligibility,
    val vmpEngineInstalled: Boolean,
    val vmpStatusMessage: String,
    val generatedProguardRules: String,
    val compatibilityWarnings: List<String>,
    val appliedFeatures: List<String>,
    val skippedOrExternalFeatures: List<String>,
    val analyzedAtMillis: Long = System.currentTimeMillis(),
)

data class NProtectionHistoryRecord(
    val id: String,
    val timestampMillis: Long,
    val modeName: String,
    val sourceApkName: String,
    val outputApkName: String,
    val outputApkPath: String,
    val originalSizeBytes: Long,
    val protectedSizeBytes: Long,
    val originalDexCount: Int,
    val protectedDexCount: Int,
    val originalDebugClasses: Int,
    val protectedDebugClasses: Int,
    val nativeLibCount: Int,
    val signatureVerified: Boolean,
    val signatureSchemes: String,
    val overallSuccess: Boolean,
    val steps: List<ProtectionStepOutcome>,
    val reportFilePath: String,
    val buildDurationMs: Long = 0L,
    val outputFolderPath: String = "",
    val nativeLibVerificationSummary: String = "",
)
