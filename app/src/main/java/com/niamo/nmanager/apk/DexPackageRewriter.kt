package com.niamo.nmanager.apk

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction31c
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.value.EncodedValue
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction31c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference
import com.android.tools.smali.dexlib2.immutable.value.ImmutableStringEncodedValue
import com.android.tools.smali.dexlib2.rewriter.DexRewriter
import com.android.tools.smali.dexlib2.rewriter.Rewriter
import com.android.tools.smali.dexlib2.rewriter.RewriterModule
import com.android.tools.smali.dexlib2.rewriter.Rewriters
import com.android.tools.smali.dexlib2.writer.io.FileDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale

/**
 * Bytecode-safe DEX package-identity & reference rewriter powered by `dexlib2`.
 *
 * Rewrites safe package-ID string literals, provider authorities, custom permissions,
 * `package:<oldPkg>`, `content://<oldAuth>`, `android-app://<oldPkg>`, and
 * `Android/data/<oldPkg>` strings across all `classes*.dex` files while strictly preserving:
 * - All class type descriptors (`Lcom/old/pkg/...;`) so reflection and JNI `Java_...` keep working.
 * - Any string literal matching an actual class name inside the APK's DEX files.
 * - Original DEX version opcodes and class counts.
 */
object DexPackageRewriter {

    data class DexRewriteOutcome(
        val dexName: String,
        val bytes: ByteArray,
        val modified: Boolean,
        val stringsRewritten: Int,
        val preservedClassRefs: Int,
        val unresolvedRefs: Set<String>,
        val error: String? = null
    )

    /**
     * Collects all dotted class names defined across the given raw DEX entries so we never
     * corrupt runtime `Class.forName(...)` strings when rewriting package-ID literals.
     */
    fun collectClassNames(dexEntries: Map<String, ByteArray>): Set<String> {
        val names = HashSet<String>(4096)
        for ((_, raw) in dexEntries) {
            runCatching {
                val dex = DexBackedDexFile.fromInputStream(
                    opcodesForHeader(raw),
                    BufferedInputStream(ByteArrayInputStream(raw))
                )
                for (cls: ClassDef in dex.classes) {
                    val t = cls.type
                    if (t.startsWith("L") && t.endsWith(";")) {
                        names.add(t.substring(1, t.length - 1).replace('/', '.'))
                    }
                }
            }
        }
        return names
    }

    /**
     * Rewrites safe package-scoped string references inside a single `.dex` file.
     * On any parse/write error (e.g., packed/encrypted DEX), returns original bytes untouched
     * alongside the exact error message so the engine reports it honestly.
     */
    fun rewriteDexBytes(
        dexName: String,
        originalBytes: ByteArray,
        oldPkg: String,
        newPkg: String,
        authorityMap: Map<String, String>,
        permissionMap: Map<String, String>,
        knownClassNames: Set<String>,
        tempDir: File
    ): DexRewriteOutcome {
        if (oldPkg.isBlank() || newPkg.isBlank() || oldPkg == newPkg) {
            return DexRewriteOutcome(dexName, originalBytes, false, 0, 0, emptySet())
        }

        return try {
            val opcodes = opcodesForHeader(originalBytes)
            val dex = DexBackedDexFile.fromInputStream(
                opcodes,
                BufferedInputStream(ByteArrayInputStream(originalBytes))
            )
            val originalClassCount = dex.classes.size

            // Build exact replacement map first for O(1) lookup and report unresolved strings
            val replacements = LinkedHashMap<String, String>()
            val unresolved = LinkedHashSet<String>()
            var preservedClasses = 0

            // Pre-scan string section so we only invoke DexPool write when changes actually exist
            val stringSection = dex.stringSection
            for (s in stringSection) {
                if (!s.contains(oldPkg)) continue
                val classified = classifyAndMapString(
                    value = s,
                    oldPkg = oldPkg,
                    newPkg = newPkg,
                    authorityMap = authorityMap,
                    permissionMap = permissionMap,
                    knownClassNames = knownClassNames
                )
                when (classified) {
                    is StringDecision.Rewrite -> replacements[s] = classified.newValue
                    is StringDecision.PreserveClassRef -> preservedClasses++
                    is StringDecision.Unresolved -> if (unresolved.size < 40) unresolved.add(s)
                    StringDecision.Ignore -> Unit
                }
            }

            if (replacements.isEmpty()) {
                return DexRewriteOutcome(
                    dexName = dexName,
                    bytes = originalBytes,
                    modified = false,
                    stringsRewritten = 0,
                    preservedClassRefs = preservedClasses,
                    unresolvedRefs = unresolved
                )
            }

            val rewrittenKeys = HashSet<String>()
            val rewriter = DexRewriter(object : RewriterModule() {
                override fun getInstructionRewriter(rewriters: Rewriters): Rewriter<Instruction> {
                    val delegate = super.getInstructionRewriter(rewriters)
                    return Rewriter { insn ->
                        when {
                            insn is Instruction21c && insn.reference is StringReference -> {
                                val raw = (insn.reference as StringReference).string
                                val mapped = replacements[raw]
                                if (mapped != null) {
                                    rewrittenKeys.add(raw)
                                    ImmutableInstruction21c(insn.opcode, insn.registerA, ImmutableStringReference(mapped))
                                } else {
                                    delegate.rewrite(insn)
                                }
                            }
                            insn is Instruction31c && insn.reference is StringReference -> {
                                val raw = (insn.reference as StringReference).string
                                val mapped = replacements[raw]
                                if (mapped != null) {
                                    rewrittenKeys.add(raw)
                                    ImmutableInstruction31c(insn.opcode, insn.registerA, ImmutableStringReference(mapped))
                                } else {
                                    delegate.rewrite(insn)
                                }
                            }
                            else -> delegate.rewrite(insn)
                        }
                    }
                }

                override fun getEncodedValueRewriter(rewriters: Rewriters): Rewriter<EncodedValue> {
                    val delegate = super.getEncodedValueRewriter(rewriters)
                    return Rewriter { value ->
                        if (value is StringEncodedValue) {
                            val mapped = replacements[value.value]
                            if (mapped != null) {
                                rewrittenKeys.add(value.value)
                                ImmutableStringEncodedValue(mapped)
                            } else {
                                delegate.rewrite(value)
                            }
                        } else {
                            delegate.rewrite(value)
                        }
                    }
                }
            })

            val rewrittenDex = rewriter.dexFileRewriter.rewrite(dex)
            val pool = DexPool(opcodes)
            for (cls in rewrittenDex.classes) {
                pool.internClass(cls)
            }
            if (rewrittenKeys.isEmpty()) {
                return DexRewriteOutcome(
                    dexName = dexName,
                    bytes = originalBytes,
                    modified = false,
                    stringsRewritten = 0,
                    preservedClassRefs = preservedClasses,
                    unresolvedRefs = unresolved
                )
            }
            tempDir.mkdirs()
            val outDexFile = File(tempDir, "rw_${System.nanoTime()}_$dexName")
            try {
                pool.writeTo(FileDataStore(outDexFile))
                val newBytes = outDexFile.readBytes()

                // Verify rewritten DEX parses cleanly and preserves every class
                val verifiedDex = DexBackedDexFile.fromInputStream(
                    opcodesForHeader(newBytes),
                    BufferedInputStream(ByteArrayInputStream(newBytes))
                )
                if (verifiedDex.classes.size != originalClassCount) {
                    return DexRewriteOutcome(
                        dexName = dexName,
                        bytes = originalBytes,
                        modified = false,
                        stringsRewritten = 0,
                        preservedClassRefs = preservedClasses,
                        unresolvedRefs = unresolved,
                        error = "Class count mismatch after rewrite ($originalClassCount -> ${verifiedDex.classes.size}); kept original $dexName."
                    )
                }

                DexRewriteOutcome(
                    dexName = dexName,
                    bytes = newBytes,
                    modified = true,
                    stringsRewritten = rewrittenKeys.size,
                    preservedClassRefs = preservedClasses,
                    unresolvedRefs = unresolved
                )
            } finally {
                outDexFile.delete()
            }
        } catch (t: Throwable) {
            DexRewriteOutcome(
                dexName = dexName,
                bytes = originalBytes,
                modified = false,
                stringsRewritten = 0,
                preservedClassRefs = 0,
                unresolvedRefs = emptySet(),
                error = "DEX rewrite skipped for $dexName: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }

    /**
     * Checks whether a DEX byte array has a valid Dalvik header and returns its class count.
     */
    fun verifyDexBytes(bytes: ByteArray): Result<Int> = runCatching {
        if (bytes.size < 112 ||
            bytes[0] != 'd'.code.toByte() ||
            bytes[1] != 'e'.code.toByte() ||
            bytes[2] != 'x'.code.toByte() ||
            bytes[3] != '\n'.code.toByte()
        ) {
            throw IllegalStateException("Invalid DEX header magic.")
        }
        val dex = DexBackedDexFile.fromInputStream(
            opcodesForHeader(bytes),
            BufferedInputStream(ByteArrayInputStream(bytes))
        )
        dex.classes.size
    }

    /**
     * Scans native `.so` binary bytes for JNI exported symbols matching `Java_<oldPkgUnderscored>_`.
     * Uses a bounded ASCII scan to avoid high memory usage on large native libraries.
     */
    fun findJniPackageSymbols(soBytes: ByteArray, oldPkg: String, maxMatches: Int = 8): List<String> {
        if (oldPkg.isBlank() || soBytes.isEmpty()) return emptyList()
        val needle = "Java_${oldPkg.replace('.', '_')}_".toByteArray(Charsets.US_ASCII)
        val matches = LinkedHashSet<String>()
        var i = 0
        val limit = soBytes.size - needle.size
        while (i <= limit && matches.size < maxMatches) {
            var matched = true
            for (j in needle.indices) {
                if (soBytes[i + j] != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) {
                val end = (i + 120).coerceAtMost(soBytes.size)
                var k = i
                while (k < end && isSymbolByte(soBytes[k])) k++
                if (k > i + needle.size) {
                    matches.add(String(soBytes, i, k - i, Charsets.US_ASCII))
                }
                i = k
            } else {
                i++
            }
        }
        return matches.toList()
    }

    private sealed interface StringDecision {
        data class Rewrite(val newValue: String) : StringDecision
        data object PreserveClassRef : StringDecision
        data object Unresolved : StringDecision
        data object Ignore : StringDecision
    }

    private fun classifyAndMapString(
        value: String,
        oldPkg: String,
        newPkg: String,
        authorityMap: Map<String, String>,
        permissionMap: Map<String, String>,
        knownClassNames: Set<String>
    ): StringDecision {
        // 1. Ignore Dalvik type descriptors & internal slash class names (preserve bytecode + JNI)
        val oldSlash = oldPkg.replace('.', '/')
        if (value.startsWith("L$oldSlash/") || value.startsWith("[L$oldSlash/")) {
            return StringDecision.PreserveClassRef
        }
        if (value in knownClassNames || value.substringBefore('$') in knownClassNames) {
            return StringDecision.PreserveClassRef
        }
        // Check if it looks like a Java class name inside the app package (not an authority/permission/URI)
        if (value.startsWith("$oldPkg.") &&
            value !in authorityMap &&
            value !in permissionMap &&
            !value.contains('/') &&
            !value.contains(':') &&
            value.substringAfterLast('.').firstOrNull()?.isUpperCase() == true
        ) {
            return StringDecision.PreserveClassRef
        }

        // 2. Exact package ID
        if (value == oldPkg) {
            return StringDecision.Rewrite(newPkg)
        }

        // 3. Exact renamed provider authority or custom permission
        authorityMap[value]?.let { return StringDecision.Rewrite(it) }
        permissionMap[value]?.let { return StringDecision.Rewrite(it) }

        // 4. Safe URI schemes containing package ID or renamed authority
        if (value == "package:$oldPkg") {
            return StringDecision.Rewrite("package:$newPkg")
        }
        if (value.startsWith("android-app://$oldPkg") &&
            (value.length == "android-app://$oldPkg".length || value["android-app://$oldPkg".length] == '/')
        ) {
            return StringDecision.Rewrite("android-app://$newPkg" + value.removePrefix("android-app://$oldPkg"))
        }
        if (value.startsWith("content://")) {
            val rest = value.removePrefix("content://")
            val authPart = rest.substringBefore('/')
            val mappedAuth = authorityMap[authPart]
                ?: if (authPart == oldPkg) newPkg
                else if (authPart.startsWith("$oldPkg.")) newPkg + authPart.removePrefix(oldPkg)
                else null
            if (mappedAuth != null) {
                val suffix = if (rest.contains('/')) "/" + rest.substringAfter('/') else ""
                return StringDecision.Rewrite("content://$mappedAuth$suffix")
            }
        }

        // 5. App-specific Android data / cache paths containing exact package segment
        val dataMarkers = listOf(
            "/Android/data/$oldPkg",
            "Android/data/$oldPkg",
            "/Android/obb/$oldPkg",
            "Android/obb/$oldPkg",
            "/data/data/$oldPkg",
            "/data/user/0/$oldPkg"
        )
        for (marker in dataMarkers) {
            val idx = value.indexOf(marker)
            if (idx >= 0) {
                val endIdx = idx + marker.length
                val nextChar = value.getOrNull(endIdx)
                if (nextChar == null || nextChar == '/' || nextChar == '\\') {
                    val replacedMarker = marker.substring(0, marker.length - oldPkg.length) + newPkg
                    return StringDecision.Rewrite(value.replaceRange(idx, endIdx, replacedMarker))
                }
            }
        }

        // 6. Report other exact-boundary hardcoded references so user gets honest feedback
        val boundaryRegex = Regex("(^|[^A-Za-z0-9_])" + Regex.escape(oldPkg) + "($|[^A-Za-z0-9_])")
        if (boundaryRegex.containsMatchIn(value) && value.length <= 200) {
            // Skip plain source file / internal package slash paths
            if (value.startsWith("$oldSlash/") || value.lowercase(Locale.ROOT).endsWith(".java") || value.lowercase(Locale.ROOT).endsWith(".kt")) {
                return StringDecision.Ignore
            }
            return StringDecision.Unresolved
        }
        return StringDecision.Ignore
    }

    private fun isSymbolByte(b: Byte): Boolean {
        val c = b.toInt() and 0xFF
        return (c in 'a'.code..'z'.code) ||
            (c in 'A'.code..'Z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '_'.code
    }

    private fun opcodesForHeader(bytes: ByteArray): Opcodes {
        val ver = if (bytes.size >= 8 &&
            bytes[0] == 'd'.code.toByte() &&
            bytes[1] == 'e'.code.toByte() &&
            bytes[2] == 'x'.code.toByte()
        ) {
            runCatching { String(bytes, 4, 3, Charsets.US_ASCII) }.getOrDefault("035")
        } else "035"
        val api = when (ver) {
            "035" -> 23
            "037" -> 25
            "038" -> 27
            "039" -> 28
            "040" -> 33
            "041" -> 35
            else -> 28
        }
        return Opcodes.forApi(api)
    }
}
