package com.niamo.nmanager.utilities

data class RegexMatchDetail(
    val matchIndex: Int,
    val range: IntRange,
    val fullMatch: String,
    val groups: List<String>
)

data class RegexEvaluationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val matches: List<RegexMatchDetail> = emptyList(),
    val replacedText: String = ""
)

data class RegexPreset(
    val title: String,
    val pattern: String,
    val sampleReplacement: String,
    val description: String
)

object RegexToolkitEngine {

    val builtInPresets = listOf(
        RegexPreset("Android Package Name", """[a-z][a-z0-9_]*(\.[a-z0-9_]+)+""", "$0", "Matches standard Java/Android package identifiers"),
        RegexPreset("Smali Method Signature", """L([^;]+);->([^(]+)\(([^)]*)\)([^\s]+)""", "$1.$2($3):$4", "Captures class, method, params, return type"),
        RegexPreset("Hex Color ARGB/RGB", """#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})\b""", "#$1", "Matches 6 or 8 digit hex color codes"),
        RegexPreset("IPv4 Address", """\b(?:\d{1,3}\.){3}\d{1,3}\b""", "[IP]", "Matches dotted IPv4 addresses"),
        RegexPreset("URL / URI", """https?://[^\s"<>]+""", "<URL>", "Matches HTTP and HTTPS links"),
        RegexPreset("SHA-256 Digest", """\b[a-fA-F0-9]{64}\b""", "$0", "Matches 64-char SHA-256 hex hashes")
    )

    fun evaluate(
        pattern: String,
        inputText: String,
        replacement: String,
        ignoreCase: Boolean,
        multiline: Boolean,
        dotMatchesAll: Boolean
    ): RegexEvaluationResult {
        if (pattern.isEmpty()) {
            return RegexEvaluationResult(isValid = true, matches = emptyList(), replacedText = inputText)
        }
        return runCatching {
            val options = mutableSetOf<RegexOption>()
            if (ignoreCase) options += RegexOption.IGNORE_CASE
            if (multiline) options += RegexOption.MULTILINE
            if (dotMatchesAll) options += RegexOption.DOT_MATCHES_ALL

            val regex = Regex(pattern, options)
            val allMatches = regex.findAll(inputText).mapIndexed { idx, m ->
                RegexMatchDetail(
                    matchIndex = idx + 1,
                    range = m.range,
                    fullMatch = m.value,
                    groups = m.groupValues.drop(1)
                )
            }.toList()
            val replaced = regex.replace(inputText, replacement)
            RegexEvaluationResult(
                isValid = true,
                matches = allMatches,
                replacedText = replaced
            )
        }.getOrElse { err ->
            RegexEvaluationResult(
                isValid = false,
                errorMessage = err.message ?: "Invalid regular expression",
                matches = emptyList(),
                replacedText = inputText
            )
        }
    }
}
