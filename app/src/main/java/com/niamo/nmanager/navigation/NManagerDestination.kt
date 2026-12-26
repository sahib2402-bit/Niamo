package com.niamo.nmanager.navigation

import java.io.File

enum class TopSection(val label: String) {
    FILES("Files"),
    TOOLS("Tools"),
    WORKSPACE("Workspace"),
    SETTINGS("Settings")
}

sealed interface ActiveViewer {
    data object None : ActiveViewer
    data class TextEditor(val initialFile: File? = null) : ActiveViewer
    data class HexEditor(val file: File) : ActiveViewer
    data class ArchiveViewer(val file: File) : ActiveViewer
    data class ApkInspector(val file: File, val initialTab: Int = 0) : ActiveViewer
    data class DexAnalyzer(
        val file: File,
        val projectId: Long? = null,
        val initialDexNames: List<String> = emptyList()
    ) : ActiveViewer
    data class SqliteInspector(val file: File) : ActiveViewer
    data class MediaViewer(val file: File) : ActiveViewer
    data class CompareTool(val leftFile: File? = null, val rightFile: File? = null) : ActiveViewer
    data object NetworkBrowser : ActiveViewer
    data object RegexToolkit : ActiveViewer
    data object LocalTerminal : ActiveViewer
    data class ApkProjects(val initialProjectId: Long? = null, val initialTab: Int = 0) : ActiveViewer

    // MT Manager-style APK Management & Analysis Screens
    data object InstalledApps : ActiveViewer
    data class ApkActionWorkspace(val apkFile: File, val installedPackageName: String? = null) : ActiveViewer
    data class ManifestEditor(val apkFile: File, val projectId: Long? = null) : ActiveViewer
    data class SignatureViewer(val apkFile: File) : ActiveViewer
    data class ApkSignerTool(val initialApkFile: File? = null) : ActiveViewer
    data class CloneApkTool(val apkFile: File) : ActiveViewer
    data class OptimizeApkTool(val apkFile: File) : ActiveViewer
    data class EncryptedDexInspector(val targetFile: File) : ActiveViewer

    // Settings Studios & Policy-Compliant App Protection Suite
    data object AppIconStudio : ActiveViewer
    data object ThemeStudio : ActiveViewer
    data object CustomColorStudio : ActiveViewer
    data object SplashSettings : ActiveViewer
    data class AppProtectionStudio(
        val mode: ProtectionMode,
        val initialApkFile: File? = null
    ) : ActiveViewer

    // New Suite Modules: Cleaner, Threat Scanner, Offline Games, Music System
    data object NCleaner : ActiveViewer
    data class NThreatScanner(val initialTargetFile: File? = null) : ActiveViewer
    data object NGamesHub : ActiveViewer
    data object NMusicSettings : ActiveViewer

    // N APK Editor & N Tools (Modding Keywords + DeComPile P4IRiP Simulation)
    data class NApkEditor(val initialApkFile: File? = null) : ActiveViewer
    data object ModdingKeywords : ActiveViewer
    data object DecompileP4irip : ActiveViewer

    // New N Tools Hub Modules
    data class WebPreviewStudio(val initialProjectDir: File? = null, val initialHtmlFile: File? = null) : ActiveViewer
    data class HtmlViewer(val initialFile: File? = null) : ActiveViewer
    data class OfflineOcr(val initialImageFile: File? = null) : ActiveViewer
    data object DocumentsProviders : ActiveViewer
    data object RecycleBin : ActiveViewer
    data object ArchivePasswordManager : ActiveViewer
    data class NProtectionDashboard(val initialApkFile: File? = null) : ActiveViewer

    // Complete Upgrade Suite: Signature Verification Manager, Performance Diagnostics, N Builder, Show FPS
    data class SignatureVerificationManager(val initialApkFile: File? = null) : ActiveViewer
    data object PerformanceDiagnostics : ActiveViewer
    data object NBuilder : ActiveViewer
    data object ShowFps : ActiveViewer

    // N Converter & N Sleep (Digital Wellbeing)
    data object NConverter : ActiveViewer
    data object NSleep : ActiveViewer

    // Upgrade destinations: Multi-DEX 10-Action Hub, N Font Manager, Native Java Android Builder
    data class MultiDexActions(val apkFile: File, val selectedDexNames: List<String>) : ActiveViewer
    data object NFontManager : ActiveViewer
    data object JavaAndroidBuilder : ActiveViewer
    data object PurchaseVip : ActiveViewer
    data class AutoSmaliPatcher(val initialApkFile: File? = null) : ActiveViewer
}

enum class ProtectionMode(val title: String, val subtitle: String) {
    DEX_ENCRYPTION(
        "DEX Encryption",
        "AES-256-GCM encrypted DEX vault archive (.ndexenc) with SHA-256 integrity checks"
    ),
    ASSETS_ENCRYPTION(
        "Assets Encryption",
        "AES-256-GCM encrypted assets inside a rebuilt & signed APK + Kotlin helper"
    ),
    N_ENCRYPTION(
        "N Encryption",
        "Combined asset encryption, DEX vault backup, resource optimization & signing"
    )
}

