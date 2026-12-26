package com.niamo.nmanager.smali

import android.content.Context
import com.android.tools.smali.baksmali.Adaptors.ClassDefinition
import com.android.tools.smali.baksmali.BaksmaliOptions
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.DexFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import com.niamo.nmanager.apk.ApkSigningEngine
import com.niamo.nmanager.apk.ApkZipAligner
import com.niamo.nmanager.dex.DexSmaliEngine
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.resources.AxmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Real native multi-DEX Auto Smali Search-and-Replace engine.
 *
 * Uses dexlib2 + baksmali + smali (Smali.assemble) + DexPool + ApkZipAligner + ApkSigningEngine
 * to inspect APKs, locate exact matches, validate syntax/registers/DEX compatibility, rebuild
 * preserving every non-DEX entry, sign, and save to `/storage/emulated/0/N Manager/APK/`.
 */
object NAutoSmaliPatcherEngine {

    private val baksmaliOptions = BaksmaliOptions().apply {
        parameterRegisters = true
        localsDirective = true
        sequentialLabels = true
        debugInfo = true
    }

    /**
     * Pure DEX-level exact search helper (also used by unit tests).
     * Counts exact non-overlapping occurrences and returns updated Smali text.
     */
    fun applyExactReplacement(
        smaliSource: String,
        originalPattern: String,
        replacementPattern: String
    ): Pair<String, Int> {
        if (originalPattern.isEmpty()) return smaliSource to 0
        var count = 0
        var searchFrom = 0
        while (true) {
            val found = smaliSource.indexOf(originalPattern, searchFrom)
            if (found < 0) break
            count++
            searchFrom = found + originalPattern.length
        }
        if (count == 0) return smaliSource to 0
        return smaliSource.replace(originalPattern, replacementPattern) to count
    }

    /**
     * Disassembles a single [ClassDef] into Smali text.
     */
    fun disassembleClass(cls: ClassDef): String {
        val sw = StringWriter()
        val writer = BaksmaliWriter(sw)
        ClassDefinition(baksmaliOptions, cls).writeTo(writer)
        writer.flush()
        return sw.toString()
    }

    /**
     * Compiles Smali source to a temporary DEX file to verify syntax, registers, directives,
     * and API compatibility before merging into the target APK.
     */
    fun assembleAndValidateSmali(
        smaliSources: List<Pair<String, String>>,
        apiLevel: Int
    ): Result<List<ClassDef>> = runCatching {
        val workDir = kotlin.io.path.createTempDirectory("nmanager_autosmali_val").toFile()
        try {
            val inputPaths = smaliSources.mapIndexed { idx, (fileHint, code) ->
                val safeName = fileHint.replace(Regex("[^A-Za-z0-9_.-]"), "_")
                val f = File(workDir, "${idx}_$safeName.smali")
                f.writeText(code, Charsets.UTF_8)
                f.absolutePath
            }
            val outDex = File(workDir, "validated_patch.dex")
            val opts = SmaliOptions().apply {
                outputDexFile = outDex.absolutePath
                this.apiLevel = apiLevel
                jobs = 1
                verboseErrors = true
            }
            val ok = Smali.assemble(opts, inputPaths)
            if (!ok || !outDex.exists()) {
                throw IllegalArgumentException(
                    "Smali syntax/register validation failed while assembling patched class(es)."
                )
            }
            val opcodes = Opcodes.forApi(apiLevel)
            val compiled = DexFileFactory.loadDexFile(outDex, opcodes)
            val classes = compiled.classes.toList()
            if (classes.isEmpty()) {
                throw IllegalStateException("Compiled Smali produced 0 classes.")
            }
            classes
        } finally {
            workDir.deleteRecursively()
        }
    }

    /**
     * Step 1–6: Inspects the selected APK, enumerates all multidex `.dex` files, filters &
     * disassembles classes, evaluates safety rules, and collects exact match previews and counts.
     */
    suspend fun inspectAndScanApk(
        apkFile: File,
        patterns: List<SmaliPatchPattern>,
        onProgress: (SmaliPatchProgress) -> Unit = {}
    ): Result<SmaliPatchPlan> = withContext(Dispatchers.IO) {
        runCatching {
            require(apkFile.exists() && apkFile.isFile) { "Selected APK file does not exist." }

            val logs = mutableListOf<String>()
            logs += "[Inspect] Opening ${apkFile.name} (${apkFile.length()} bytes)"
            onProgress(SmaliPatchProgress("Inspecting APK & manifest…", 0, 1))

            var packageName: String? = null
            val dexNames = mutableListOf<String>()
            val dexFiles = linkedMapOf<String, DexFile>()

            ZipFile(apkFile).use { zip ->
                zip.getEntry("AndroidManifest.xml")?.let { entry ->
                    val raw = zip.getInputStream(entry).use { it.readBytes() }
                    packageName = AxmlParser.parseManifest(raw).getOrNull()?.packageName
                }
                val entries = zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".dex") && !it.name.contains('/') }
                    .sortedBy { dexSortKey(it.name) }
                    .toList()
                if (entries.isEmpty()) {
                    throw IllegalStateException("No root-level .dex files found inside ${apkFile.name}.")
                }
                entries.forEach { entry ->
                    dexNames += entry.name
                    zip.getInputStream(entry).use { raw ->
                        val bis = BufferedInputStream(raw)
                        dexFiles[entry.name] = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), bis)
                    }
                }
            }

            logs += "[Inspect] Package: ${packageName ?: "unknown"} • Found ${dexNames.size} DEX file(s): ${dexNames.joinToString()}"

            val enabledPatterns = patterns.filter { it.enabled }
            val safetyMap = enabledPatterns.associate { it.id to SmaliPatchSafetyGuard.evaluatePattern(it) }
            val allowedPatterns = enabledPatterns.filter { safetyMap[it.id]?.allowed == true }
            val blockedCount = enabledPatterns.count { safetyMap[it.id]?.allowed != true }

            enabledPatterns.forEach { p ->
                val safety = safetyMap[p.id]!!
                if (!safety.allowed) {
                    logs += "[Guard] BLOCKED '${p.name}': ${safety.reason}"
                } else {
                    safety.warnings.forEach { w -> logs += "[Warn] '${p.name}': $w" }
                }
            }

            val tokenMap = allowedPatterns.associate { it.id to SmaliPatchSafetyGuard.extractPrefilterTokens(it.originalPattern) }
            val totalClasses = dexFiles.values.sumOf { it.classes.size }
            var scannedClasses = 0
            var disassembledClasses = 0
            val matches = mutableListOf<SmaliMatchLocation>()

            if (allowedPatterns.isEmpty()) {
                logs += "[Scan] No enabled eligible patterns to scan."
            } else {
                for ((dexName, dex) in dexFiles) {
                    logs += "[Scan] Scanning $dexName (${dex.classes.size} classes, API ${dex.opcodes.api})…"
                    for (cls in dex.classes) {
                        scannedClasses++
                        if (scannedClasses % 80 == 0 || scannedClasses == totalClasses) {
                            onProgress(
                                SmaliPatchProgress(
                                    stage = "Scanning $dexName ($scannedClasses/$totalClasses classes)…",
                                    current = scannedClasses,
                                    total = totalClasses.coerceAtLeast(1)
                                )
                            )
                        }

                        // Fast token pre-filter avoids baksmali disassembly of unrelated classes.
                        val candidatePatterns = allowedPatterns.filter { p ->
                            val tokens = tokenMap[p.id].orEmpty()
                            tokens.isEmpty() || classMightContainTokens(cls, tokens)
                        }
                        if (candidatePatterns.isEmpty()) continue

                        val smali = runCatching { disassembleClass(cls) }.getOrNull() ?: continue
                        disassembledClasses++
                        val contextSafety = SmaliPatchSafetyGuard.isProtectedContext(cls.type)

                        for (p in candidatePatterns) {
                            val firstIdx = smali.indexOf(p.originalPattern)
                            if (firstIdx < 0) continue

                            val (afterSmali, hitCount) = applyExactReplacement(
                                smali,
                                p.originalPattern,
                                p.replacementPattern
                            )
                            val lineNumber = 1 + smali.substring(0, firstIdx).count { it == '\n' }
                            val beforePreview = extractContextSnippet(smali, firstIdx, p.originalPattern.length)
                            val afterIdx = afterSmali.indexOf(p.replacementPattern).takeIf { it >= 0 } ?: firstIdx
                            val afterPreview = extractContextSnippet(
                                afterSmali,
                                afterIdx,
                                p.replacementPattern.length.coerceAtLeast(1)
                            )

                            matches += SmaliMatchLocation(
                                patternId = p.id,
                                patternName = p.name,
                                dexName = dexName,
                                classDescriptor = cls.type,
                                readableClass = DexSmaliEngine.descriptorToReadable(cls.type),
                                matchCountInClass = hitCount,
                                firstLineNumber = lineNumber,
                                beforePreview = beforePreview,
                                afterPreview = afterPreview,
                                eligible = contextSafety.allowed,
                                skipReason = contextSafety.reason
                            )
                            if (!contextSafety.allowed) {
                                logs += "[Guard] Skipped $dexName :: ${cls.type} (${contextSafety.reason})"
                            }
                        }
                    }
                }
            }

            val summaries = enabledPatterns.map { p ->
                val pMatches = matches.filter { it.patternId == p.id }
                SmaliPatternScanSummary(
                    patternId = p.id,
                    patternName = p.name,
                    matchCount = pMatches.sumOf { it.matchCountInClass },
                    affectedClasses = pMatches.map { it.dexName to it.classDescriptor }.distinct().size,
                    affectedDexFiles = pMatches.map { it.dexName }.distinct().size,
                    safetyResult = safetyMap[p.id] ?: SmaliPatchSafetyResult(false, "Unknown state")
                )
            }

            val totalHits = matches.sumOf { it.matchCountInClass }
            logs += "[Summary] Scanned $scannedClasses classes (disassembled $disassembledClasses). Exact matches: $totalHits across ${matches.size} class/pattern hit(s)."

            SmaliPatchPlan(
                apkFile = apkFile,
                apkDisplayName = apkFile.name,
                packageName = packageName,
                dexNames = dexNames,
                totalClassesScanned = scannedClasses,
                totalClassesDisassembled = disassembledClasses,
                patternSummaries = summaries,
                matches = matches,
                blockedPatternCount = blockedCount,
                logs = logs
            )
        }
    }

    /**
     * Step 7–11: Applies all confirmed eligible replacements, validates syntax/registers via
     * `Smali.assemble` + `DexFileFactory`, merges patched classes into each affected DEX,
     * rebuilds preserving non-DEX entries & alignment, signs the APK, verifies it, and saves it
     * to `/storage/emulated/0/N Manager/APK/` (or safe app storage fallback if blocked).
     */
    suspend fun applyPatchAndRebuild(
        context: Context,
        plan: SmaliPatchPlan,
        patterns: List<SmaliPatchPattern>,
        customKeystore: File? = null,
        storePassword: String = "android",
        alias: String = "nmanager_dev",
        keyPassword: String = "android",
        onProgress: (SmaliPatchProgress) -> Unit = {}
    ): Result<SmaliPatchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val logs = plan.logs.toMutableList()
            val eligibleMatches = plan.matches.filter { it.eligible }
            require(eligibleMatches.isNotEmpty()) {
                "No eligible replacements found to apply."
            }

            val patternById = patterns.associateBy { it.id }
            val byDex = eligibleMatches.groupBy { it.dexName }
            val totalDexToPatch = byDex.size
            val patchedDexBytes = linkedMapOf<String, File>()
            val workDir = kotlin.io.path.createTempDirectory("nmanager_autosmali_build").toFile()

            var totalReplaced = 0
            var modifiedClassCount = 0

            try {
                var dexIdx = 0
                for ((dexName, dexMatches) in byDex) {
                    dexIdx++
                    onProgress(
                        SmaliPatchProgress(
                            stage = "Patching & validating $dexName ($dexIdx/$totalDexToPatch)…",
                            current = dexIdx,
                            total = totalDexToPatch + 2
                        )
                    )
                    logs += "[Patch] Loading $dexName from ${plan.apkDisplayName}…"
                    val originalDexBytes = ZipFile(plan.apkFile).use { zip ->
                        val entry = zip.getEntry(dexName)
                            ?: throw IllegalStateException("DEX entry missing: $dexName")
                        zip.getInputStream(entry).use { it.readBytes() }
                    }
                    val srcDexFile = File(workDir, "orig_$dexName").apply { writeBytes(originalDexBytes) }
                    val existingDex = DexFileFactory.loadDexFile(srcDexFile, Opcodes.getDefault())
                    val classByDesc = existingDex.classes.associateBy { it.type }

                    val matchesByClass = dexMatches.groupBy { it.classDescriptor }
                    val smaliBatch = mutableListOf<Pair<String, String>>()
                    val replacedDescriptors = mutableSetOf<String>()

                    for ((descriptor, classHits) in matchesByClass) {
                        val cls = classByDesc[descriptor]
                            ?: throw IllegalStateException("Class not found in $dexName: $descriptor")
                        var workingSmali = disassembleClass(cls)
                        var classChanged = false

                        for (hit in classHits) {
                            val pattern = patternById[hit.patternId] ?: continue
                            val safety = SmaliPatchSafetyGuard.evaluatePattern(pattern)
                            if (!safety.allowed) {
                                logs += "[Guard] Re-check blocked '${pattern.name}': ${safety.reason}"
                                continue
                            }
                            val (nextSmali, count) = applyExactReplacement(
                                workingSmali,
                                pattern.originalPattern,
                                pattern.replacementPattern
                            )
                            if (count > 0) {
                                workingSmali = nextSmali
                                totalReplaced += count
                                classChanged = true
                                logs += "[Replace] $dexName :: ${hit.readableClass} — '${pattern.name}' ×$count"
                            }
                        }

                        if (classChanged) {
                            smaliBatch += descriptor.substringAfterLast('/') to workingSmali
                            replacedDescriptors += descriptor
                            modifiedClassCount++
                        }
                    }

                    if (smaliBatch.isEmpty()) continue

                    logs += "[Validate] Assembling ${smaliBatch.size} modified class(es) for $dexName (API ${existingDex.opcodes.api})…"
                    val compiledClasses = assembleAndValidateSmali(smaliBatch, existingDex.opcodes.api).getOrThrow()
                    val mergedDescriptors = replacedDescriptors + compiledClasses.map { it.type }

                    val mergedClasses: MutableList<ClassDef> = existingDex.classes
                        .filter { it.type !in mergedDescriptors }
                        .toMutableList()
                    mergedClasses.addAll(compiledClasses)

                    val outDexFile = File(workDir, "patched_$dexName")
                    val mergedDex = ImmutableDexFile(existingDex.opcodes, mergedClasses)
                    DexPool.writeTo(outDexFile.absolutePath, mergedDex)

                    // Reload written DEX to verify final DEX integrity & compatibility
                    val verifyDex = DexFileFactory.loadDexFile(outDexFile, existingDex.opcodes)
                    logs += "[Validate] Verified $dexName (${verifyDex.classes.size} classes, ${outDexFile.length()} bytes)"
                    patchedDexBytes[dexName] = outDexFile
                }

                if (patchedDexBytes.isEmpty()) {
                    throw IllegalStateException("No DEX files were modified after safety checks.")
                }

                onProgress(
                    SmaliPatchProgress(
                        stage = "Repackaging & aligning APK…",
                        current = totalDexToPatch + 1,
                        total = totalDexToPatch + 2
                    )
                )

                val unsignedApk = File(workDir, "unsigned_patched.apk")
                ZipFile(plan.apkFile).use { zip ->
                    ApkZipAligner.AlignedZipWriter(FileOutputStream(unsignedApk)).use { writer ->
                        val entries = zip.entries()
                        while (entries.hasMoreElements()) {
                            val e = entries.nextElement()
                            if (e.isDirectory) continue
                            val name = e.name
                            if (ApkZipAligner.isLegacySignatureEntry(name)) continue

                            val replacementDex = patchedDexBytes[name]
                            if (replacementDex != null) {
                                writer.writeEntry(name, replacementDex.readBytes(), stored = false)
                                continue
                            }

                            val lower = name.lowercase(Locale.ROOT)
                            val isArsc = lower == "resources.arsc"
                            val isNative = lower.startsWith("lib/") && lower.endsWith(".so")

                            when {
                                isArsc -> {
                                    val bytes = zip.getInputStream(e).use { it.readBytes() }
                                    writer.writeEntry(name, bytes, stored = true, alignment = 4)
                                }
                                isNative && e.method == ZipEntry.STORED -> {
                                    val bytes = zip.getInputStream(e).use { it.readBytes() }
                                    val align = if (ApkZipAligner.requires16KbAlignment(bytes)) 16384 else 4096
                                    writer.writeEntry(name, bytes, stored = true, alignment = align)
                                }
                                e.method == ZipEntry.STORED && e.size >= 0 && e.crc >= 0 -> {
                                    writer.writeStoredFromStream(name, e.size, e.crc, alignment = 4) { out ->
                                        zip.getInputStream(e).use { it.copyTo(out) }
                                    }
                                }
                                else -> {
                                    writer.writeDeflatedFromStream(name) { out ->
                                        zip.getInputStream(e).use { it.copyTo(out) }
                                    }
                                }
                            }
                        }
                    }
                }
                logs += "[Rebuild] Repackaged APK (${unsignedApk.length()} bytes); original APK preserved untouched."

                onProgress(
                    SmaliPatchProgress(
                        stage = "Signing & verifying output APK…",
                        current = totalDexToPatch + 2,
                        total = totalDexToPatch + 2
                    )
                )

                val outDir = NManagerStorage.apkDir(context)
                val (_, isPublic) = NManagerStorage.resolveRootDir(context)
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val baseName = plan.apkFile.nameWithoutExtension.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val finalApk = File(outDir, "${baseName}_patched_$stamp.apk")

                val ks = customKeystore?.takeIf { it.exists() }
                    ?: ApkSigningEngine.ensureDevKeystore(context).getOrThrow()

                val signResult = ApkSigningEngine.signApk(
                    inputApk = unsignedApk,
                    outputApk = finalApk,
                    keystoreFile = ks,
                    storePassword = storePassword,
                    alias = alias,
                    keyPassword = keyPassword,
                    v1Enabled = true,
                    v2Enabled = true,
                    v3Enabled = true
                ).getOrThrow()

                val displayPath = if (isPublic) {
                    "/storage/emulated/0/N Manager/APK/${finalApk.name}"
                } else {
                    finalApk.absolutePath
                }

                val sigOk = signResult.verification.isVerified
                logs += "[Sign] Signed with alias '${signResult.aliasUsed}' (v1/v2/v3). Verified: $sigOk"
                logs += "[Output] Saved to $displayPath"

                SmaliPatchResult(
                    originalApkFile = plan.apkFile,
                    outputApkFile = finalApk,
                    savedDisplayPath = displayPath,
                    usedPrivateFallbackStorage = !isPublic,
                    totalReplaced = totalReplaced,
                    modifiedDexNames = patchedDexBytes.keys.toList(),
                    modifiedClassCount = modifiedClassCount,
                    syntaxValidated = true,
                    signatureVerified = sigOk,
                    signingAlias = signResult.aliasUsed,
                    validationSummary = "Syntax, registers & DEX headers verified across ${patchedDexBytes.size} DEX file(s). Signature valid: $sigOk.",
                    logs = logs
                )
            } finally {
                workDir.deleteRecursively()
            }
        }
    }

    private fun classMightContainTokens(cls: ClassDef, tokens: List<String>): Boolean {
        val header = buildString {
            append(cls.type)
            cls.superclass?.let { append(' ').append(it) }
        }
        val lowerTokens = tokens.map { it.lowercase() }
        // Fast check on fields / class header / method signatures first
        if (lowerTokens.any { header.lowercase().contains(it) }) return true
        for (m in cls.methods) {
            if (lowerTokens.any { m.name.lowercase().contains(it) }) return true
            val impl = m.implementation ?: continue
            for (insn in impl.instructions) {
                val ref = (insn as? ReferenceInstruction)?.reference
                if (ref != null) {
                    val text = when (ref) {
                        is StringReference -> ref.string
                        is MethodReference -> "${ref.definingClass}->${ref.name}"
                        is FieldReference -> "${ref.definingClass}->${ref.name}"
                        is TypeReference -> ref.type
                        else -> ref.toString()
                    }.lowercase()
                    if (lowerTokens.any { text.contains(it) }) return true
                } else {
                    val opName = insn.opcode.name.lowercase()
                    if (lowerTokens.any { opName == it || opName.contains(it) }) return true
                }
            }
        }
        return false
    }

    private fun extractContextSnippet(text: String, matchStart: Int, matchLen: Int): String {
        val lineStart = text.lastIndexOf('\n', (matchStart - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val prevLineStart = if (lineStart > 1) {
            text.lastIndexOf('\n', lineStart - 2).let { if (it < 0) 0 else it + 1 }
        } else 0
        val matchEnd = (matchStart + matchLen).coerceAtMost(text.length)
        val lineEnd = text.indexOf('\n', matchEnd).let { if (it < 0) text.length else it }
        val nextLineEnd = if (lineEnd < text.length - 1) {
            text.indexOf('\n', lineEnd + 1).let { if (it < 0) text.length else it }
        } else lineEnd
        return text.substring(prevLineStart, nextLineEnd).trim()
    }

    private fun dexSortKey(name: String): Int {
        if (name == "classes.dex") return 1
        val num = name.removePrefix("classes").removeSuffix(".dex").toIntOrNull()
        return num ?: Int.MAX_VALUE
    }
}
