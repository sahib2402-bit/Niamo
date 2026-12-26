package com.niamo.nmanager.smali

import java.io.File
import java.util.UUID

data class SmaliPatchPattern(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val originalPattern: String,
    val replacementPattern: String,
    val enabled: Boolean = true,
    val description: String = "",
    val isBuiltInSample: Boolean = false
)

data class SmaliPatchSafetyResult(
    val allowed: Boolean,
    val reason: String? = null,
    val warnings: List<String> = emptyList()
)

data class SmaliMatchLocation(
    val patternId: String,
    val patternName: String,
    val dexName: String,
    val classDescriptor: String,
    val readableClass: String,
    val matchCountInClass: Int,
    val firstLineNumber: Int,
    val beforePreview: String,
    val afterPreview: String,
    val eligible: Boolean,
    val skipReason: String? = null
)

data class SmaliPatternScanSummary(
    val patternId: String,
    val patternName: String,
    val matchCount: Int,
    val affectedClasses: Int,
    val affectedDexFiles: Int,
    val safetyResult: SmaliPatchSafetyResult
)

data class SmaliPatchPlan(
    val apkFile: File,
    val apkDisplayName: String,
    val packageName: String?,
    val dexNames: List<String>,
    val totalClassesScanned: Int,
    val totalClassesDisassembled: Int,
    val patternSummaries: List<SmaliPatternScanSummary>,
    val matches: List<SmaliMatchLocation>,
    val blockedPatternCount: Int,
    val logs: List<String>
) {
    val totalMatchCount: Int get() = matches.sumOf { it.matchCountInClass }
    val eligibleMatchCount: Int get() = matches.filter { it.eligible }.sumOf { it.matchCountInClass }
    val eligibleClassCount: Int get() = matches.filter { it.eligible }.map { it.dexName to it.classDescriptor }.distinct().size
}

data class SmaliPatchProgress(
    val stage: String,
    val current: Int,
    val total: Int,
    val fraction: Float = if (total > 0) (current.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
)

data class SmaliPatchResult(
    val originalApkFile: File,
    val outputApkFile: File,
    val savedDisplayPath: String,
    val usedPrivateFallbackStorage: Boolean,
    val totalReplaced: Int,
    val modifiedDexNames: List<String>,
    val modifiedClassCount: Int,
    val syntaxValidated: Boolean,
    val signatureVerified: Boolean,
    val signingAlias: String,
    val validationSummary: String,
    val logs: List<String>
)
