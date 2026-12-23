package com.niamo.nmanager.builder

import java.io.File

enum class JavaProblemSeverity(val label: String) {
    ERROR("ERROR"),
    WARNING("WARNING"),
    INFO("INFO")
}

data class JavaBuilderProjectConfig(
    val id: String,
    val appName: String,
    val packageName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val minSdk: Int = 24,
    val targetSdk: Int = 35,
    val orientation: String = "unspecified", // unspecified, portrait, landscape
    val statusBarColorHex: String = "#7C3AED",
    val navBarColorHex: String = "#FFFFFF",
    val splashBgColorHex: String = "#7C3AED",
    val splashDurationMs: Int = 1200,
    val customIconPath: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class JavaBuilderProject(
    val config: JavaBuilderProjectConfig,
    val rootDir: File,
    val files: List<JavaProjectFile>
)

data class JavaProjectFile(
    val relativePath: String,
    val displayName: String,
    val file: File
)

data class JavaValidationIssue(
    val file: String,
    val line: Int,
    val column: Int = 1,
    val message: String,
    val isError: Boolean,
    val severity: JavaProblemSeverity = if (isError) JavaProblemSeverity.ERROR else JavaProblemSeverity.WARNING,
    val suggestion: String = ""
)

data class JavaBuildHistoryEntry(
    val timestampMs: Long,
    val projectName: String,
    val action: String,
    val success: Boolean,
    val outputPath: String,
    val summary: String
)

data class JavaToolchainStatus(
    val hasJavac: Boolean,
    val hasD8OrDx: Boolean,
    val hasAapt2: Boolean,
    val summary: String
)
