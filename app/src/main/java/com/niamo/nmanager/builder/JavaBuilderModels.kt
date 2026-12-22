package com.niamo.nmanager.builder

import java.io.File

data class JavaBuilderProjectConfig(
    val id: String,
    val appName: String,
    val packageName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val minSdk: Int = 24,
    val targetSdk: Int = 35,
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
    val message: String,
    val isError: Boolean
)

data class JavaToolchainStatus(
    val hasJavac: Boolean,
    val hasD8OrDx: Boolean,
    val hasAapt2: Boolean,
    val summary: String
)
