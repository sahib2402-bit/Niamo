package com.niamo.nmanager.apk

import java.io.File

/**
 * Options for cloning an APK via [ApkCloneEngine].
 * Keeps full backward compatibility with earlier callers while adding native MT Manager-style options.
 */
data class ApkCloneOptions(
    val newPackageName: String,
    val newAppName: String = "",
    val useLegacyMethod: Boolean = false,
    val renameProviderAuthorities: Boolean = true,
    val renameCustomPermissions: Boolean = true,
    val rewriteDexReferences: Boolean = true,
    val rewriteResourceXmlReferences: Boolean = true,
    val autoSign: Boolean = true,
    val keystoreFile: File? = null,
    val storePassword: String = "android",
    val keyAlias: String = "nmanager_dev",
    val keyPassword: String = "android",
    val schemePreset: SigningSchemePreset = SigningSchemePreset.V1_V2_V3
)

enum class CloneCheckStatus(val badge: String) {
    PASS("PASS"),
    WARN("WARN"),
    FAIL("FAIL"),
    INFO("INFO")
}

data class CloneValidationCheck(
    val code: String,
    val title: String,
    val status: CloneCheckStatus,
    val detail: String
)

data class CloneValidationReport(
    val checks: List<CloneValidationCheck>,
    val hasBlockingErrors: Boolean,
    val summary: String
)

data class CloneCompatibilityReport(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val dexCount: Int,
    val hasNativeLibs: Boolean,
    val jniPackageSymbols: List<String>,
    val isSplitApk: Boolean,
    val siblingSplitApks: List<File>,
    val sharedUserId: String?,
    val hasGoogleOrFirebase: Boolean,
    val hasBilling: Boolean,
    val hasDeviceAdminOrAuthenticator: Boolean,
    val providerAuthorities: List<String>,
    val customPermissions: List<String>,
    val relativeComponentCount: Int,
    val warnings: List<String>,
    val blockingIssue: String? = null
)

data class DexPackageRewriteStats(
    val dexFilesScanned: Int,
    val dexFilesModified: Int,
    val stringsRewritten: Int,
    val preservedClassReferences: Int,
    val unresolvedPackageStrings: List<String>,
    val failedDexFiles: List<String>
)

data class ApkCloneProgress(
    val stage: String,
    val processedEntries: Int,
    val totalEntries: Int,
    val isFinished: Boolean = false,
    val result: ApkCloneResult? = null,
    val error: String? = null
)

data class ApkCloneResult(
    val sourceApk: File,
    val outputApk: File,
    val originalPackage: String,
    val newPackage: String,
    val newAppName: String,
    val expandedComponentsCount: Int,
    val renamedAuthoritiesCount: Int,
    val renamedPermissionsCount: Int,
    val signedAndVerified: Boolean,
    val signatureReport: ApkSignatureReport?,
    val warnings: List<String>,
    val methodLabel: String = "Modern",
    val dexStats: DexPackageRewriteStats? = null,
    val resourceXmlPatchedCount: Int = 0,
    val validationReport: CloneValidationReport? = null,
    val isSplitApk: Boolean = false
)
