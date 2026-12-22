package com.niamo.nmanager.apk

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

enum class ApkUpdateMode(val displayName: String, val description: String) {
    REPLACE_ALL(
        "Replace All",
        "Add new files and overwrite any matching paths inside the APK."
    ),
    REPLACE_EXISTING(
        "Replace Existing",
        "Overwrite only entries that already exist in the APK; ignore brand-new files."
    ),
    SKIP_EXISTING(
        "Skip Existing",
        "Add only new files; leave any matching entries untouched."
    ),
    KEEP_BOTH(
        "Keep Both / Rename Conflicts",
        "Add new files and rename conflicts (e.g. file_2.ext) so both are kept."
    ),
}

data class ApkAddResult(
    val outputApk: File,
    val addedCount: Int,
    val replacedCount: Int,
    val skippedCount: Int,
    val renamedCount: Int,
    val preservedEntryCount: Int,
    val signedAndVerified: Boolean,
    val signatureReport: ApkSignatureReport?,
    val nativeLibDiffSummary: String,
    val warnings: List<String>,
    val logs: List<String>,
)

data class ApkAddProgress(
    val stage: String,
    val current: Int,
    val total: Int,
    val isFinished: Boolean = false,
    val result: ApkAddResult? = null,
    val error: String? = null,
)

/**
 * Real MT Manager-style APK Add / Replace engine.
 * - Always writes to a safe copy (never corrupts or overwrites the original APK unless caller moves it explicitly).
 * - Supports single files, multiple files, and recursive directories.
 * - Preserves all unrelated APK entries verbatim.
 * - Uses `ApkZipAligner.AlignedZipWriter` so `resources.arsc` stays 4-byte STORED aligned and
 *   native `.so` libraries stay 4KB/16KB page-aligned.
 * - Optionally signs with V1/V2/V3 and validates the output signature + native libs.
 */
object ApkAddReplaceEngine {

    private const val PREFS_NAME = "apk_add_replace_prefs"
    private const val KEY_RECENT_PATHS = "recent_dest_paths"

    fun loadRecentDestinations(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_PATHS, "")
            .orEmpty()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8)
    }

    fun recordRecentDestination(context: Context, path: String) {
        val clean = normalizeZipDir(path)
        val current = loadRecentDestinations(context).toMutableList()
        current.remove(clean)
        current.add(0, clean)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_PATHS, current.take(8).joinToString("\n"))
            .apply()
    }

    fun resolveSafeOutputApk(targetApk: File): File {
        val dir = targetApk.parentFile ?: error("Target APK has no parent folder.")
        val base = targetApk.nameWithoutExtension
        var candidate = File(dir, "${base}_modified.apk")
        var idx = 2
        while (candidate.exists()) {
            candidate = File(dir, "${base}_modified_$idx.apk")
            idx++
        }
        return candidate
    }

    fun normalizeZipDir(raw: String): String {
        val trimmed = raw.trim().replace('\\', '/').trim('/')
        if (trimmed.isEmpty()) return ""
        val parts = trimmed.split('/').filter { it.isNotEmpty() && it != "." }
        require(parts.none { it == ".." }) { "Invalid destination path: parent traversal ('..') is not allowed." }
        return parts.joinToString("/") + "/"
    }

    fun addOrReplace(
        context: Context,
        targetApk: File,
        sources: List<File>,
        destinationPathInApk: String,
        updateMode: ApkUpdateMode,
        autoSign: Boolean,
        outputApk: File = resolveSafeOutputApk(targetApk),
    ): Flow<ApkAddProgress> = flow {
        try {
            require(targetApk.isFile) { "Target APK not found: ${targetApk.name}" }
            require(sources.isNotEmpty()) { "No files or folders selected to add." }
            require(targetApk.canonicalPath != outputApk.canonicalPath) {
                "Output APK must be written to a separate safe copy (cannot overwrite original in place)."
            }

            val destDir = normalizeZipDir(destinationPathInApk)
            val logs = mutableListOf<String>()
            val warnings = mutableListOf<String>()

            // Expand files & recursive directories into (zipEntryPath -> sourceFile)
            val incoming = linkedMapOf<String, File>()
            for (src in sources) {
                if (!src.exists()) {
                    warnings += "Missing source ignored: ${src.name}"
                    continue
                }
                if (src.isFile) {
                    val zipPath = destDir + src.name
                    incoming[zipPath] = src
                } else if (src.isDirectory) {
                    val rootName = src.name
                    src.walkTopDown().filter { it.isFile }.forEach { child ->
                        val rel = child.relativeTo(src).path.replace('\\', '/')
                        val zipPath = "$destDir$rootName/$rel"
                        incoming[zipPath] = child
                    }
                }
            }
            require(incoming.isNotEmpty()) { "Selected source(s) contain no files to add." }

            if (incoming.keys.any { it.startsWith("res/") }) {
                warnings += "Note: Adding files under res/ does not register new Android resource IDs in resources.arsc."
            }
            if (incoming.keys.any { it == "AndroidManifest.xml" }) {
                warnings += "Note: Replacing AndroidManifest.xml directly requires valid compiled binary AXML."
            }

            val abiBefore = AbiCompatibilityAnalyzer.analyzeApk(targetApk)
            val forceStoreSo = abiBefore.extractNativeLibsFalse

            emit(ApkAddProgress("Scanning target APK entries…", 0, incoming.size))

            outputApk.parentFile?.mkdirs()
            val tempUnsigned = File(outputApk.parentFile, ".nadd_tmp_${System.currentTimeMillis()}.apk")

            var added = 0
            var replaced = 0
            var skipped = 0
            var renamed = 0
            var preserved = 0

            try {
                ZipFile(targetApk).use { zip ->
                    val existingNames = HashSet<String>()
                    val origEntries = zip.entries().toList().filter { !it.isDirectory }
                    origEntries.forEach { existingNames.add(it.name.replace('\\', '/')) }

                    // Plan exact actions per incoming file
                    val toReplace = linkedMapOf<String, File>()
                    val toAdd = linkedMapOf<String, File>()
                    val occupiedNames = existingNames.toMutableSet()

                    for ((zipPath, file) in incoming) {
                        val exists = zipPath in existingNames
                        when (updateMode) {
                            ApkUpdateMode.REPLACE_ALL -> {
                                if (exists) {
                                    toReplace[zipPath] = file
                                    logs += "REPLACE: $zipPath"
                                } else {
                                    toAdd[zipPath] = file
                                    occupiedNames.add(zipPath)
                                    logs += "ADD: $zipPath"
                                }
                            }
                            ApkUpdateMode.REPLACE_EXISTING -> {
                                if (exists) {
                                    toReplace[zipPath] = file
                                    logs += "REPLACE: $zipPath"
                                } else {
                                    skipped++
                                    logs += "SKIP (new): $zipPath"
                                }
                            }
                            ApkUpdateMode.SKIP_EXISTING -> {
                                if (exists) {
                                    skipped++
                                    logs += "SKIP (exists): $zipPath"
                                } else {
                                    toAdd[zipPath] = file
                                    occupiedNames.add(zipPath)
                                    logs += "ADD: $zipPath"
                                }
                            }
                            ApkUpdateMode.KEEP_BOTH -> {
                                if (!exists) {
                                    toAdd[zipPath] = file
                                    occupiedNames.add(zipPath)
                                    logs += "ADD: $zipPath"
                                } else {
                                    val uniquePath = nextUniqueZipPath(zipPath, occupiedNames)
                                    toAdd[uniquePath] = file
                                    occupiedNames.add(uniquePath)
                                    renamed++
                                    logs += "KEEP BOTH: $zipPath -> $uniquePath"
                                }
                            }
                        }
                    }

                    val totalWork = (origEntries.size + toAdd.size).coerceAtLeast(1)
                    var done = 0

                    ApkZipAligner.AlignedZipWriter(FileOutputStream(tempUnsigned)).use { writer ->
                        for (entry in origEntries) {
                            done++
                            val name = entry.name.replace('\\', '/')
                            if (ApkZipAligner.isLegacySignatureEntry(name)) continue

                            val replacement = toReplace[name]
                            if (replacement != null) {
                                writeFileEntry(writer, name, replacement, forceStoreSo)
                                replaced++
                            } else {
                                writeExistingEntry(zip, entry, writer, forceStoreSo)
                                preserved++
                            }
                            if (done % 25 == 0 || done == totalWork) {
                                emit(ApkAddProgress("Updating APK entries ($done/$totalWork)…", done, totalWork))
                            }
                        }

                        for ((zipPath, file) in toAdd) {
                            done++
                            writeFileEntry(writer, zipPath, file, forceStoreSo)
                            added++
                            if (done % 25 == 0 || done == totalWork) {
                                emit(ApkAddProgress("Adding new files ($done/$totalWork)…", done, totalWork))
                            }
                        }
                    }
                }

                var signedOk = false
                var sigReport: ApkSignatureReport? = null
                if (autoSign) {
                    emit(ApkAddProgress("Signing APK (V1/V2/V3)…", 95, 100))
                    val ks = ApkSigningEngine.ensureDevKeystore(context).getOrThrow()
                    val signRes = ApkSigningEngine.signApk(
                        inputApk = tempUnsigned,
                        outputApk = outputApk,
                        keystoreFile = ks,
                        storePassword = "android",
                        alias = "nmanager_dev",
                        keyPassword = "android",
                        v1Enabled = true,
                        v2Enabled = true,
                        v3Enabled = true,
                    ).getOrThrow()
                    sigReport = signRes.verification
                    signedOk = sigReport.isVerified
                    if (!signedOk) {
                        warnings += "Signing completed, but ApkVerifier reported signature errors."
                    }
                } else {
                    if (outputApk.exists()) outputApk.delete()
                    tempUnsigned.copyTo(outputApk, overwrite = true)
                    warnings += "APK saved UNSIGNED. Enable AUTO SIGN to install directly on Android."
                }

                val libDiff = AbiCompatibilityAnalyzer.compareNativeLibraries(targetApk, outputApk)
                if (!libDiff.allPreserved && !libDiff.missingEntries.isEmpty()) {
                    warnings += "Native library warning: ${libDiff.summary}"
                }

                recordRecentDestination(context, destDir)

                val res = ApkAddResult(
                    outputApk = outputApk,
                    addedCount = added,
                    replacedCount = replaced,
                    skippedCount = skipped,
                    renamedCount = renamed,
                    preservedEntryCount = preserved,
                    signedAndVerified = signedOk,
                    signatureReport = sigReport,
                    nativeLibDiffSummary = libDiff.summary,
                    warnings = warnings,
                    logs = logs,
                )
                emit(
                    ApkAddProgress(
                        stage = if (autoSign && signedOk) "Done — Updated & Signed" else "Done — Updated",
                        current = 100,
                        total = 100,
                        isFinished = true,
                        result = res,
                    )
                )
            } finally {
                tempUnsigned.delete()
            }
        } catch (t: Throwable) {
            emit(
                ApkAddProgress(
                    stage = "Failed",
                    current = 0,
                    total = 1,
                    isFinished = true,
                    error = t.message ?: "Failed to add/replace files in APK.",
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun writeFileEntry(
        writer: ApkZipAligner.AlignedZipWriter,
        zipPath: String,
        file: File,
        forceStoreSo: Boolean,
    ) {
        val bytes = file.readBytes()
        val lower = zipPath.lowercase(Locale.ROOT)
        val isArsc = lower == "resources.arsc"
        val isSo = lower.startsWith("lib/") && lower.endsWith(".so")
        when {
            isArsc -> writer.writeEntry(zipPath, bytes, stored = true, alignment = 4)
            isSo && forceStoreSo -> {
                val align = if (ApkZipAligner.requires16KbAlignment(bytes)) 16384 else 4096
                writer.writeEntry(zipPath, bytes, stored = true, alignment = align)
            }
            isSo -> writer.writeEntry(zipPath, bytes, stored = false)
            else -> writer.writeEntry(zipPath, bytes, stored = false)
        }
    }

    private fun writeExistingEntry(
        zip: ZipFile,
        entry: ZipEntry,
        writer: ApkZipAligner.AlignedZipWriter,
        forceStoreSo: Boolean,
    ) {
        val name = entry.name.replace('\\', '/')
        val lower = name.lowercase(Locale.ROOT)
        val isArsc = lower == "resources.arsc"
        val isSo = lower.startsWith("lib/") && lower.endsWith(".so")
        when {
            isArsc -> {
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                writer.writeEntry(name, bytes, stored = true, alignment = 4)
            }
            isSo && (entry.method == ZipEntry.STORED || forceStoreSo) -> {
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val align = if (ApkZipAligner.requires16KbAlignment(bytes)) 16384 else 4096
                writer.writeEntry(name, bytes, stored = true, alignment = align)
            }
            entry.method == ZipEntry.STORED && entry.size >= 0 && entry.crc >= 0 -> {
                writer.writeStoredFromStream(name, entry.size, entry.crc, alignment = 4) { out ->
                    zip.getInputStream(entry).use { it.copyTo(out) }
                }
            }
            else -> {
                writer.writeDeflatedFromStream(name) { out ->
                    zip.getInputStream(entry).use { it.copyTo(out) }
                }
            }
        }
    }

    private fun nextUniqueZipPath(path: String, occupied: Set<String>): String {
        val slash = path.lastIndexOf('/')
        val dir = if (slash >= 0) path.substring(0, slash + 1) else ""
        val leaf = if (slash >= 0) path.substring(slash + 1) else path
        val dot = leaf.lastIndexOf('.')
        val stem = if (dot > 0) leaf.substring(0, dot) else leaf
        val ext = if (dot > 0) leaf.substring(dot) else ""
        var i = 2
        while (true) {
            val candidate = "${dir}${stem}_$i$ext"
            if (candidate !in occupied) return candidate
            i++
        }
    }
}
