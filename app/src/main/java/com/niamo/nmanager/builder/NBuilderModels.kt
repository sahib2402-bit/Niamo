package com.niamo.nmanager.builder

import java.io.File

enum class NBuilderBuildType(val label: String) {
    DEBUG("Debug"),
    RELEASE("Release")
}

enum class NBuilderOutputKind {
    SIGNED_APK,
    GRADLE_PROJECT_ZIP
}

enum class NBuilderOrientation(val label: String, val manifestInt: Int) {
    AUTO("Auto", -1),
    PORTRAIT("Portrait", 1),
    LANDSCAPE("Landscape", 0)
}

enum class NBuilderSplashMode(val label: String) {
    NONE("Disabled"),
    APP_ICON("App Logo"),
    CUSTOM_IMAGE("Custom Image")
}

data class NBuilderSplashConfig(
    val enabled: Boolean = false,
    val mode: NBuilderSplashMode = NBuilderSplashMode.APP_ICON,
    val backgroundColorHex: String = "#FFFFFF",
    val durationMs: Int = 1200,
    val imageRelativePath: String? = null
)

data class NBuilderProject(
    val id: String,
    val appName: String,
    val packageName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val entryHtml: String = "index.html",
    val requireInternet: Boolean = false,
    val buildType: NBuilderBuildType = NBuilderBuildType.DEBUG,
    val customIconRelativePath: String? = null,
    val splash: NBuilderSplashConfig = NBuilderSplashConfig(),
    val projectDirPath: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val lastBuildOutputPath: String? = null,
    val lastBuildOutputKind: NBuilderOutputKind? = null,
    val minSdk: Int = 24,
    val targetSdk: Int = 35,
    val statusBarColorHex: String = "#6D28D9",
    val navigationBarColorHex: String = "#FFFFFF",
    val orientation: NBuilderOrientation = NBuilderOrientation.AUTO,
    val fullscreen: Boolean = false,
    val enableFilePicker: Boolean = true,
    val enableZoom: Boolean = false
) {
    val projectDir: File get() = File(projectDirPath)
    val webDir: File get() = File(projectDir, "www")
    val iconsDir: File get() = File(projectDir, "icons")
    val splashDir: File get() = File(projectDir, "splash")
    val outputDir: File get() = File(projectDir, "output")
    val entryHtmlFile: File get() = File(webDir, entryHtml)
    val customIconFile: File?
        get() = customIconRelativePath?.takeIf { it.isNotBlank() }?.let { File(projectDir, it) }?.takeIf { it.exists() }
    val customSplashImageFile: File?
        get() = splash.imageRelativePath?.takeIf { it.isNotBlank() }?.let { File(projectDir, it) }?.takeIf { it.exists() }
}

data class NBuilderBuildRecord(
    val id: String,
    val projectId: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val buildType: NBuilderBuildType,
    val outputKind: NBuilderOutputKind,
    val outputPath: String,
    val outputSizeBytes: Long,
    val success: Boolean,
    val verified: Boolean,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class NBuilderBuildStageLog(
    val stageNumber: Int,
    val title: String,
    val detail: String,
    val completed: Boolean = true,
    val isWarning: Boolean = false,
    val isError: Boolean = false
)

data class NBuilderBuildResult(
    val outputFile: File,
    val outputKind: NBuilderOutputKind,
    val verified: Boolean,
    val summary: String,
    val warnings: List<String> = emptyList(),
    val logs: List<NBuilderBuildStageLog> = emptyList()
)

data class NBuilderBuildProgress(
    val stageNumber: Int,
    val totalStages: Int = 11,
    val stageTitle: String,
    val detail: String = "",
    val logs: List<NBuilderBuildStageLog> = emptyList(),
    val isFinished: Boolean = false,
    val cancelled: Boolean = false,
    val result: NBuilderBuildResult? = null,
    val error: String? = null
)

data class NBuilderSigningConfig(
    val useCustomKeystore: Boolean = false,
    val keystoreFile: File? = null,
    val storePassword: String = "android",
    val alias: String = "nmanager_dev",
    val keyPassword: String = "android",
    val templateApkFile: File? = null
)
