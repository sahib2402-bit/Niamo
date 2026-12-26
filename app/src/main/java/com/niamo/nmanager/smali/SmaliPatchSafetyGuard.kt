package com.niamo.nmanager.smali

/**
 * Enforces safety, non-blind replacement, and Smali syntax sanity checks before any patch
 * can be scanned or applied.
 *
 * Protected license, DRM, signature-verification, and integrity-check patterns are strictly
 * rejected so the patcher can only be used for authorized refactoring, debugging toggles,
 * and resource/string maintenance.
 */
object SmaliPatchSafetyGuard {

    private val PROTECTED_MARKERS: List<Pair<String, String>> = listOf(
        "pairip/licensecheck" to "Protected licensing verification package",
        "licenseclient" to "Protected license client check",
        "ilicensingservice" to "Protected Play Licensing service call",
        "vending/licensing" to "Protected Play Licensing verification",
        "checklicense" to "Protected license verification method",
        "licensecheck" to "Protected license check routine",
        "checksignature" to "Protected APK signature check",
        "checksignatures" to "Protected PackageManager signature verification",
        "verifysignature" to "Protected signature verification method",
        "signatureverifier" to "Protected signature verifier class",
        "playintegrity" to "Protected Play Integrity check",
        "integritymanager" to "Protected integrity verification API",
        "safetynet" to "Protected SafetyNet attestation check",
        "antitamper" to "Protected anti-tamper check",
        "tampercheck" to "Protected tamper verification routine",
        "drmmanager" to "Protected DRM enforcement API",
        "billingclient" to "Protected billing verification call"
    )

    private val REGISTER_REGEX = Regex("""\b([vp])(\d+)\b""")

    private val SMALI_CLASS_HEADER_DIRECTIVES = setOf(".class", ".super", ".source", ".implements")

    /**
     * Checks whether a saved pattern is allowed to run.
     * Rejects empty/blind patterns and any pattern targeting protected license/security checks.
     */
    fun evaluatePattern(pattern: SmaliPatchPattern): SmaliPatchSafetyResult {
        val original = pattern.originalPattern.trim()
        val replacement = pattern.replacementPattern

        if (original.isEmpty()) {
            return SmaliPatchSafetyResult(
                allowed = false,
                reason = "Original pattern cannot be empty (blind replacement is blocked)."
            )
        }
        if (original.length < 4) {
            return SmaliPatchSafetyResult(
                allowed = false,
                reason = "Original pattern is too short (minimum 4 characters) to avoid blind replacements."
            )
        }
        if (original == replacement.trim() && original == replacement) {
            return SmaliPatchSafetyResult(
                allowed = false,
                reason = "Replacement pattern is identical to the original pattern."
            )
        }

        // Normalize delimiters so variations in spacing/case/slashes cannot slip past the guard.
        val normalizedOriginal = original.lowercase().replace("\\s+".toRegex(), "")
        val normalizedReplacement = replacement.lowercase().replace("\\s+".toRegex(), "")
        val normalizedName = pattern.name.lowercase().replace("\\s+".toRegex(), "")

        for ((marker, reason) in PROTECTED_MARKERS) {
            val compactMarker = marker.lowercase()
            if (compactMarker in normalizedOriginal || compactMarker in normalizedName) {
                return SmaliPatchSafetyResult(
                    allowed = false,
                    reason = "Blocked: $reason ($marker). Modifying protected license or security checks is not permitted."
                )
            }
            if (compactMarker in normalizedReplacement && compactMarker !in normalizedOriginal) {
                return SmaliPatchSafetyResult(
                    allowed = false,
                    reason = "Blocked: replacement references protected security API ($marker)."
                )
            }
        }

        // Reject attempts to overwrite structural class metadata headers blindly.
        val firstToken = original.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.substringBefore(' ')
        if (firstToken != null && firstToken in SMALI_CLASS_HEADER_DIRECTIVES && original.lines().size == 1) {
            return SmaliPatchSafetyResult(
                allowed = false,
                reason = "Single-line class header replacement ($firstToken) is blocked to preserve DEX structure."
            )
        }

        val warnings = mutableListOf<String>()
        validateSyntaxHints(original, replacement, warnings)

        val criticalSyntaxError = checkFatalSyntaxError(replacement)
        if (criticalSyntaxError != null) {
            return SmaliPatchSafetyResult(
                allowed = false,
                reason = criticalSyntaxError,
                warnings = warnings
            )
        }

        return SmaliPatchSafetyResult(
            allowed = true,
            reason = null,
            warnings = warnings
        )
    }

    /**
     * Checks whether a single match context (around the hit inside a class) belongs to a protected
     * license/security class even when the pattern itself looks generic.
     */
    fun isProtectedContext(classDescriptor: String): SmaliPatchSafetyResult {
        val lowerDesc = classDescriptor.lowercase()
        for ((marker, reason) in PROTECTED_MARKERS) {
            if (marker in lowerDesc) {
                return SmaliPatchSafetyResult(
                    allowed = false,
                    reason = "Skipped class inside protected module: $reason"
                )
            }
        }
        return SmaliPatchSafetyResult(allowed = true)
    }

    /**
     * Extracts high-signal tokens from a Smali pattern for fast pre-filtering over DEX bytecode
     * before disassembling a class via baksmali.
     */
    fun extractPrefilterTokens(pattern: String): List<String> {
        val tokens = linkedSetOf<String>()
        // Extract quoted string literals
        Regex(""""([^"\\]{2,})"""").findAll(pattern).forEach { m ->
            tokens += m.groupValues[1]
        }
        // Extract type descriptors like Lcom/example/Foo;
        Regex("""L[A-Za-z0-9_$/]+;""").findAll(pattern).forEach { m ->
            tokens += m.value
        }
        // Extract method/field names after ->
        Regex("""->([A-Za-z0-9_<>]+)""").findAll(pattern).forEach { m ->
            if (m.groupValues[1].length >= 2) tokens += m.groupValues[1]
        }
        // If no references found, fall back to opcode tokens (non-comment lines)
        if (tokens.isEmpty()) {
            pattern.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { it.substringBefore(' ').substringBefore('\t') }
                .filter { it.length >= 3 }
                .forEach { tokens += it }
        }
        return tokens.toList()
    }

    private fun checkFatalSyntaxError(replacement: String): String? {
        val trimmed = replacement.trim()
        if (trimmed.isEmpty()) return null // Deleting a matched line or replacing with blank is allowed if validated by Smali.assemble
        for ((idx, rawLine) in replacement.lines().withIndex()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val quoteCount = countUnescapedQuotes(line)
            if (quoteCount % 2 != 0) {
                return "Unbalanced quote in replacement line ${idx + 1}."
            }
            val openBraces = line.count { it == '{' }
            val closeBraces = line.count { it == '}' }
            if (openBraces != closeBraces) {
                return "Unbalanced register braces '{}' in replacement line ${idx + 1}."
            }
        }
        return null
    }

    private fun validateSyntaxHints(original: String, replacement: String, warnings: MutableList<String>) {
        val origRegs = REGISTER_REGEX.findAll(original).map { it.value }.toSet()
        val replRegs = REGISTER_REGEX.findAll(replacement)
            .filter { !replacement.trimStart().startsWith("#") }
            .map { it.value }
            .toSet()
        val introduced = replRegs - origRegs
        if (introduced.isNotEmpty() && !replacement.trim().startsWith("#") && replacement.isNotBlank()) {
            warnings += "Replacement introduces register(s) ${introduced.joinToString()} — verified during Smali assembly."
        }
        val origHasInvoke = original.contains("invoke-")
        val replIsCommented = replacement.trim().lines().all { it.isBlank() || it.trim().startsWith("#") || it.trim() == "nop" }
        if (origHasInvoke && replIsCommented) {
            warnings += "Replacing an invoke call may affect a following move-result instruction; DEX validation will verify bytecode safety."
        }
    }

    private fun countUnescapedQuotes(line: String): Int {
        var count = 0
        var escaped = false
        for (c in line) {
            if (escaped) {
                escaped = false
                continue
            }
            when (c) {
                '\\' -> escaped = true
                '"' -> count++
            }
        }
        return count
    }
}
