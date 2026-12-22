package com.niamo.nmanager.filesystem

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.util.Locale

/**
 * Centralized, security-hardened storage layout for N Manager outputs.
 *
 * Uses `Internal Storage/N Manager/` when public storage is writable
 * (Android 11+ with All Files Access or Android 7–10 with storage permission),
 * and safely falls back to the app's private workspace (`filesDir/workspace/N Manager`)
 * otherwise.
 *
 * Root-cause protections against `Subfolder escapes storage root`:
 * 1. Canonicalizes root & target consistently (never mixes `canonicalFile` on one with `absoluteFile` on the other).
 * 2. Validates single-segment relative subfolder names strictly (rejects blank, null bytes, absolute paths,
 *    `.`, `..`, `/` and `\`).
 * 3. Uses API-24-safe normalized path-segment containment instead of fragile raw string-prefix checks.
 * 4. Checks real canonical symlink target ONLY when a child already exists, rejecting genuine symlink escapes
 *    while preventing Android FUSE / emulated-storage quirks on nonexistent directories.
 * 5. Handles per-subfolder creation errors cleanly and logs exact subfolder + rejection reason without
 *    exposing sensitive file contents.
 */
object NManagerStorage {
    private const val TAG = "NManagerStorage"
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
        val missingDirectories: List<String> = emptyList(),
        val rejectedDirectories: Map<String, String> = emptyMap(),
        val usedFallback: Boolean = false
    ) {
        val displayRootPath: String
            get() = if (isUsingPublicStorage) {
                "Internal Storage/$ROOT_FOLDER_NAME"
            } else {
                "App Storage/$ROOT_FOLDER_NAME"
            }

        fun displayPathFor(subfolder: Subfolder): String = "$displayRootPath/${subfolder.folderName}"
    }

    sealed interface StorageInitState {
        data object Initializing : StorageInitState
        data class Ready(val layout: StorageLayout) : StorageInitState
        data class Error(
            val title: String,
            val message: String,
            val invalidSubfolder: String? = null,
            val fallbackAvailable: Boolean = true
        ) : StorageInitState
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

    /**
     * Resolves a validated root directory, never throwing for inaccessible/invalid public storage.
     * Falls back to `filesDir/workspace/N Manager` without deleting any existing user files.
     */
    fun resolveRootDir(context: Context): Pair<File, Boolean> {
        if (hasPublicWriteAccess()) {
            val publicParent = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            if (publicParent != null) {
                val publicRoot = File(publicParent, ROOT_FOLDER_NAME)
                val created = runCatching { publicRoot.exists() || publicRoot.mkdirs() }.getOrDefault(false)
                if (created && publicRoot.isDirectory && publicRoot.canWrite()) {
                    val canonical = runCatching { publicRoot.canonicalFile }.getOrDefault(publicRoot.absoluteFile)
                    return canonical to true
                }
                logWarn("Public storage root not writable; falling back to private workspace (root=${publicRoot.path})")
            }
        }
        val workspaceParent = File(context.filesDir, "workspace")
        runCatching { workspaceParent.mkdirs() }
        val fallbackRoot = File(workspaceParent, ROOT_FOLDER_NAME)
        runCatching { fallbackRoot.mkdirs() }
        val canonicalFallback = runCatching { fallbackRoot.canonicalFile }.getOrDefault(fallbackRoot.absoluteFile)
        return canonicalFallback to false
    }

    /**
     * Validates a single-segment relative subfolder name.
     * Rejects blank values, null bytes, leading/trailing spaces, absolute paths,
     * `.`, `..`, Windows drive letters, and path separators.
     */
    internal fun validateSubfolderName(rawName: String): String {
        require(rawName.isNotEmpty()) { "Subfolder name cannot be empty" }
        require(rawName == rawName.trim()) { "Subfolder name cannot start or end with whitespace" }
        require(!rawName.contains('\u0000')) { "Subfolder name contains null byte" }
        require(!rawName.startsWith("/") && !rawName.startsWith("\\")) { "Absolute subfolder path rejected" }
        require(!Regex("^[A-Za-z]:").containsMatchIn(rawName)) { "Drive-qualified subfolder path rejected" }
        require(rawName != "." && rawName != "..") { "Relative traversal segment rejected" }
        require(!rawName.contains('/') && !rawName.contains('\\') && !rawName.contains("..")) {
            "Multi-segment or traversal subfolder path rejected"
        }
        return rawName
    }

    /**
     * API-24-compatible absolute path normalization into clean path segments.
     * Never relies on fragile string-prefix comparisons.
     */
    internal fun normalizeSegments(file: File): List<String> {
        val raw = file.absolutePath.replace('\\', '/')
        val parts = raw.split('/')
        val out = ArrayList<String>(parts.size)
        for (part in parts) {
            when {
                part.isEmpty() || part == "." -> continue
                part == ".." -> if (out.isNotEmpty()) out.removeAt(out.lastIndex)
                else -> out.add(part)
            }
        }
        return out
    }

    /**
     * True iff [candidate] is strictly contained inside [root] using normalized segment comparison
     * (never fooled by sibling names like `/root_other` matching prefix `/root`).
     */
    internal fun isContainedWithin(root: File, candidate: File, allowEqual: Boolean = false): Boolean {
        val rootSegs = normalizeSegments(root)
        val candSegs = normalizeSegments(candidate)
        if (candSegs.size < rootSegs.size) return false
        if (!allowEqual && candSegs.size == rootSegs.size) return false
        for (i in rootSegs.indices) {
            if (candSegs[i] != rootSegs[i]) return false
        }
        return true
    }

    /**
     * Resolves an allowlisted [subfolder] strictly within [baseRoot].
     * Preserves strict security validation while eliminating asymmetric canonical/absolute bugs.
     */
    fun resolveSafeSubdir(baseRoot: File, subfolder: Subfolder): File {
        return resolveSafeSubdirName(baseRoot, subfolder.folderName)
    }

    /**
     * Resolves a single validated relative folder name strictly within [baseRoot].
     * Throws [IllegalArgumentException] (and logs exact folder + reason) on any invalid or escaping path.
     */
    fun resolveSafeSubdirName(baseRoot: File, rawSubfolderName: String): File {
        val safeName = try {
            validateSubfolderName(rawSubfolderName)
        } catch (e: IllegalArgumentException) {
            logError("Rejected invalid subfolder '$rawSubfolderName': ${e.message}")
            throw IllegalArgumentException("Invalid subfolder '$rawSubfolderName': ${e.message}", e)
        }

        val rootAbs = baseRoot.absoluteFile
        require(rootAbs.path.isNotBlank()) { "Storage root path is empty" }

        // Resolve baseRoot canonical path ONCE; if canonicalization fails, stay consistently in absolute space.
        val rootCanonical: File? = runCatching { rootAbs.canonicalFile }.getOrNull()
        val effectiveRoot = rootCanonical ?: rootAbs

        val logicalTarget = File(effectiveRoot, safeName)
        if (!isContainedWithin(effectiveRoot, logicalTarget, allowEqual = false)) {
            val reason = "normalized target escapes storage root"
            logError("Rejected subfolder '$safeName': $reason (root=${effectiveRoot.path}, target=${logicalTarget.path})")
            throw IllegalArgumentException("Subfolder escapes storage root: '$safeName' ($reason)")
        }

        // Only canonicalize target if it already exists (prevents FUSE/mount alias mismatches on nonexistent children)
        // AND only when baseRoot canonicalization also succeeded so both paths are in the exact same namespace.
        if (rootCanonical != null && logicalTarget.exists()) {
            val targetCanonical = runCatching { logicalTarget.canonicalFile }.getOrNull()
            if (targetCanonical != null) {
                val containedExact = isContainedWithin(rootCanonical, targetCanonical, allowEqual = false)
                val containedAlias = containedExact || isEquivalentAndroidAliasChild(rootCanonical, targetCanonical, safeName)
                if (!containedAlias) {
                    val reason = "existing path resolves outside storage root (possible symlink escape)"
                    logError("Rejected subfolder '$safeName': $reason (root=${rootCanonical.path}, target=${targetCanonical.path})")
                    throw IllegalArgumentException("Subfolder escapes storage root: '$safeName' ($reason)")
                }
                return targetCanonical
            }
        }

        return logicalTarget
    }

    /**
     * Recognizes strictly matching Android OS mount aliases for the exact same app/storage folder
     * (e.g., `/data/user/0/<pkg>/files/...` vs `/data/data/<pkg>/files/...`, or `/sdcard/...` vs `/storage/emulated/0/...`),
     * while still strictly rejecting arbitrary symlink escapes!
     */
    private fun isEquivalentAndroidAliasChild(root: File, target: File, expectedChildName: String): Boolean {
        val normRoot = normalizeAndroidAliasPath(root)
        val normTarget = normalizeAndroidAliasPath(target)
        if (normTarget.size != normRoot.size + 1) return false
        for (i in normRoot.indices) {
            if (!normTarget[i].equals(normRoot[i], ignoreCase = false)) return false
        }
        return normTarget.last().equals(expectedChildName, ignoreCase = false)
    }

    private fun normalizeAndroidAliasPath(file: File): List<String> {
        val path = file.absolutePath.replace('\\', '/')
        val rewritten = when {
            path.startsWith("/data/user/0/") -> "/data/data/" + path.removePrefix("/data/user/0/")
            path.startsWith("/sdcard/") -> "/storage/emulated/0/" + path.removePrefix("/sdcard/")
            path == "/sdcard" -> "/storage/emulated/0"
            else -> path
        }
        val out = ArrayList<String>()
        for (seg in rewritten.split('/')) {
            when {
                seg.isEmpty() || seg == "." -> continue
                seg == ".." -> if (out.isNotEmpty()) out.removeAt(out.lastIndex)
                else -> out.add(seg)
            }
        }
        return out
    }

    /**
     * Idempotently ensures the N Manager folder tree exists inside [baseRoot].
     * Never crashes the entire app if a single subfolder fails; records exact failures in [StorageLayout].
     */
    fun ensureStructureAt(baseRoot: File, isPublic: Boolean, usedFallback: Boolean = false): StorageLayout {
        runCatching {
            if (!baseRoot.exists()) baseRoot.mkdirs()
        }.onFailure { err ->
            logError("Could not create storage root '${baseRoot.path}': ${err.message}")
        }
        val effectiveRoot = runCatching { baseRoot.canonicalFile }.getOrDefault(baseRoot.absoluteFile)
        val created = linkedMapOf<Subfolder, File>()
        val missing = mutableListOf<String>()
        val rejected = linkedMapOf<String, String>()

        for (sub in Subfolder.entries) {
            try {
                val candidate = resolveSafeSubdir(effectiveRoot, sub)
                val ok = runCatching { candidate.exists() || candidate.mkdirs() }.getOrDefault(false)
                if (!ok || (candidate.exists() && !candidate.isDirectory)) {
                    missing += sub.folderName
                    rejected[sub.folderName] = "Directory could not be created or path is not a folder"
                    logWarn("Subfolder unavailable '${sub.folderName}' at '${candidate.path}'")
                }
                created[sub] = candidate
            } catch (e: Exception) {
                missing += sub.folderName
                rejected[sub.folderName] = e.message ?: "Validation failed"
                logError("Skipping invalid subfolder '${sub.folderName}': ${e.message}")
            }
        }

        return StorageLayout(
            rootDir = effectiveRoot,
            isUsingPublicStorage = isPublic,
            subfolders = created,
            missingDirectories = missing,
            rejectedDirectories = rejected,
            usedFallback = usedFallback
        )
    }

    /**
     * Safely initializes storage with automatic fallback to private app storage if public storage
     * rejects structure validation. Never deletes existing user files.
     */
    fun ensureStructure(context: Context): StorageLayout {
        val (primaryRoot, isPublic) = resolveRootDir(context)
        val primaryLayout = ensureStructureAt(primaryRoot, isPublic, usedFallback = false)
        if (!isPublic || primaryLayout.rejectedDirectories.isEmpty()) {
            return primaryLayout
        }
        logWarn(
            "Public storage had ${primaryLayout.rejectedDirectories.size} rejected subfolder(s); " +
                "initializing private workspace fallback without modifying user files."
        )
        val fallbackRoot = File(File(context.filesDir, "workspace"), ROOT_FOLDER_NAME)
        return ensureStructureAt(fallbackRoot, isPublic = false, usedFallback = true)
    }

    /**
     * Non-throwing initializer returning a structured [StorageInitState] for UI recovery.
     */
    fun ensureStructureSafe(context: Context): StorageInitState {
        return try {
            val layout = ensureStructure(context)
            if (layout.subfolders.isEmpty()) {
                StorageInitState.Error(
                    title = "Storage initialization failed",
                    message = "No managed subfolders could be created inside '${layout.displayRootPath}'. Check available space or storage permissions.",
                    invalidSubfolder = layout.rejectedDirectories.keys.firstOrNull(),
                    fallbackAvailable = true
                )
            } else {
                StorageInitState.Ready(layout)
            }
        } catch (t: Throwable) {
            logError("Storage initialization error: ${t.message}")
            StorageInitState.Error(
                title = "Storage unavailable",
                message = t.message ?: "Unexpected error while preparing N Manager storage.",
                fallbackAvailable = true
            )
        }
    }

    fun rootDir(context: Context): File = ensureStructure(context).rootDir

    fun subdir(context: Context, subfolder: Subfolder): File {
        val (root, isPublic) = resolveRootDir(context)
        return try {
            resolveSafeSubdir(root, subfolder).also {
                runCatching { if (!it.exists()) it.mkdirs() }
            }
        } catch (e: Exception) {
            if (isPublic) {
                logWarn("Falling back to private workspace for '${subfolder.folderName}': ${e.message}")
                val fallbackRoot = File(File(context.filesDir, "workspace"), ROOT_FOLDER_NAME)
                runCatching { fallbackRoot.mkdirs() }
                resolveSafeSubdir(fallbackRoot, subfolder).also {
                    runCatching { if (!it.exists()) it.mkdirs() }
                }
            } else {
                throw e
            }
        }
    }

    fun apkDir(context: Context): File = subdir(context, Subfolder.APK)
    fun extractedApkDir(context: Context): File = subdir(context, Subfolder.EXTRACTED_APK)
    // All generated/modified APK outputs route to the unified Internal Storage/N Manager/APK/ folder.
    fun signedApkDir(context: Context): File = subdir(context, Subfolder.APK)
    fun clonedApkDir(context: Context): File = subdir(context, Subfolder.APK)
    fun optimizedApkDir(context: Context): File = subdir(context, Subfolder.APK)
    fun protectedApkDir(context: Context): File = subdir(context, Subfolder.APK)
    fun editedApkDir(context: Context): File = subdir(context, Subfolder.APK)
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

    private fun logWarn(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }

    private fun logError(msg: String) {
        runCatching { Log.e(TAG, msg) }
    }
}
