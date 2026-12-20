package com.niamo.nmanager.filesystem

import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File

/**
 * Centralized storage layout for N Manager outputs.
 *
 * Uses `Internal Storage/N Manager/` when public storage is writable
 * (Android 11+ with All Files Access or Android 7–10 with storage permission),
 * and safely falls back to the app's private workspace (`filesDir/workspace/N Manager`)
 * otherwise. All subfolder lookups are restricted to an explicit allowlist.
 */
object NManagerStorage {
    const val ROOT_FOLDER_NAME = "N Manager"

    enum class Subfolder(val folderName: String) {
        APK("APK"),
        EXTRACTED_APK("Extracted APK"),
        SIGNED_APK("Signed APK"),
        CLONED_APK("Cloned APK"),
        OPTIMIZED_APK("Optimized APK"),
        PROTECTED_APK("Protected APK"),
        EDITED_APK("Edited APK"),
        OCR_EXPORTS("OCR Exports"),
        WEB_PROJECTS("Web Projects"),
        BACKUPS("Backups"),
        EXPORTS("Exports"),
        LOGS("Logs"),
        TEMP("Temp")
    }

    data class StorageLayout(
        val rootDir: File,
        val isUsingPublicStorage: Boolean,
        val subfolders: Map<Subfolder, File>,
        val missingDirectories: List<String> = emptyList()
    ) {
        val displayRootPath: String
            get() = if (isUsingPublicStorage) {
                "Internal Storage/$ROOT_FOLDER_NAME"
            } else {
                "App Storage/$ROOT_FOLDER_NAME"
            }

        fun displayPathFor(subfolder: Subfolder): String = "$displayRootPath/${subfolder.folderName}"
    }

    fun hasPublicWriteAccess(): Boolean {
        val externalRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            ?: return false
        if (!externalRoot.exists() || !externalRoot.isDirectory) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false) && externalRoot.canWrite()
        } else {
            externalRoot.canWrite()
        }
    }

    fun resolveRootDir(context: Context): Pair<File, Boolean> {
        if (hasPublicWriteAccess()) {
            val publicRoot = File(Environment.getExternalStorageDirectory(), ROOT_FOLDER_NAME)
            val created = runCatching { publicRoot.exists() || publicRoot.mkdirs() }.getOrDefault(false)
            if (created && publicRoot.canWrite()) {
                return publicRoot to true
            }
        }
        val fallbackRoot = File(File(context.filesDir, "workspace"), ROOT_FOLDER_NAME)
        runCatching { fallbackRoot.mkdirs() }
        return fallbackRoot to false
    }

    /**
     * Resolves and ensures the entire N Manager folder tree exists inside [baseRoot].
     * Enforces canonical path confinement so subfolder resolution cannot escape [baseRoot].
     */
    fun ensureStructureAt(baseRoot: File, isPublic: Boolean): StorageLayout {
        runCatching { baseRoot.mkdirs() }
        val canonicalRoot = runCatching { baseRoot.canonicalFile }.getOrDefault(baseRoot.absoluteFile)
        val created = linkedMapOf<Subfolder, File>()
        val missing = mutableListOf<String>()
        for (sub in Subfolder.entries) {
            val candidate = resolveSafeSubdir(canonicalRoot, sub)
            val ok = runCatching { candidate.exists() || candidate.mkdirs() }.getOrDefault(false)
            if (!ok) {
                missing += sub.folderName
            }
            created[sub] = candidate
        }
        return StorageLayout(
            rootDir = canonicalRoot,
            isUsingPublicStorage = isPublic,
            subfolders = created,
            missingDirectories = missing
        )
    }

    /**
     * Resolves an allowlisted subfolder strictly within [baseRoot].
     */
    fun resolveSafeSubdir(baseRoot: File, subfolder: Subfolder): File {
        val canonicalRoot = runCatching { baseRoot.canonicalFile }.getOrDefault(baseRoot.absoluteFile)
        val safeName = subfolder.folderName
        require(!safeName.contains("..") && !safeName.contains('/') && !safeName.contains('\\')) {
            "Invalid subfolder name"
        }
        val target = File(canonicalRoot, safeName)
        val canonicalTarget = runCatching { target.canonicalFile }.getOrDefault(target.absoluteFile)
        val rootPath = canonicalRoot.path
        val targetPath = canonicalTarget.path
        val prefix = if (rootPath.endsWith(File.separator)) rootPath else rootPath + File.separator
        require(targetPath == rootPath || targetPath.startsWith(prefix)) {
            "Subfolder escapes storage root"
        }
        return canonicalTarget
    }

    fun ensureStructure(context: Context): StorageLayout {
        val (root, isPublic) = resolveRootDir(context)
        return ensureStructureAt(root, isPublic)
    }

    fun rootDir(context: Context): File = ensureStructure(context).rootDir

    fun subdir(context: Context, subfolder: Subfolder): File {
        val (root, _) = resolveRootDir(context)
        return resolveSafeSubdir(root, subfolder).also { runCatching { it.mkdirs() } }
    }

    fun apkDir(context: Context): File = subdir(context, Subfolder.APK)
    fun extractedApkDir(context: Context): File = subdir(context, Subfolder.EXTRACTED_APK)
    fun signedApkDir(context: Context): File = subdir(context, Subfolder.SIGNED_APK)
    fun clonedApkDir(context: Context): File = subdir(context, Subfolder.CLONED_APK)
    fun optimizedApkDir(context: Context): File = subdir(context, Subfolder.OPTIMIZED_APK)
    fun protectedApkDir(context: Context): File = subdir(context, Subfolder.PROTECTED_APK)
    fun editedApkDir(context: Context): File = subdir(context, Subfolder.EDITED_APK)
    fun ocrExportsDir(context: Context): File = subdir(context, Subfolder.OCR_EXPORTS)
    fun webProjectsDir(context: Context): File = subdir(context, Subfolder.WEB_PROJECTS)
    fun backupsDir(context: Context): File = subdir(context, Subfolder.BACKUPS)
    fun exportsDir(context: Context): File = subdir(context, Subfolder.EXPORTS)
    fun logsDir(context: Context): File = subdir(context, Subfolder.LOGS)
    fun tempDir(context: Context): File = subdir(context, Subfolder.TEMP)

    fun displayPath(context: Context, subfolder: Subfolder): String {
        val (_, isPublic) = resolveRootDir(context)
        val rootLabel = if (isPublic) "Internal Storage/$ROOT_FOLDER_NAME" else "App Storage/$ROOT_FOLDER_NAME"
        return "$rootLabel/${subfolder.folderName}"
    }
}
