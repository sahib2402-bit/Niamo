package com.niamo.nmanager.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.niamo.nmanager.ui.theme.NManagerSemanticColors

enum class EditorLanguage(val label: String, val extensions: Set<String>) {
    PLAIN("Plain Text", setOf("txt", "log", "")),
    XML("XML", setOf("xml", "xsd", "svg")),
    JSON("JSON", setOf("json", "json5")),
    HTML("HTML", setOf("html", "htm")),
    CSS("CSS", setOf("css", "scss")),
    JAVASCRIPT("JavaScript", setOf("js", "mjs", "ts")),
    KOTLIN("Kotlin", setOf("kt", "kts")),
    JAVA("Java", setOf("java")),
    PYTHON("Python", setOf("py")),
    SMALI("Smali", setOf("smali")),
    MARKDOWN("Markdown", setOf("md", "markdown")),
    PROPERTIES("Properties", setOf("properties", "env", "conf")),
    INI("INI / TOML", setOf("ini", "cfg", "toml")),
    YAML("YAML", setOf("yaml", "yml")),
    CSV("CSV", setOf("csv", "tsv"));

    companion object {
        fun fromExtension(ext: String): EditorLanguage {
            val lower = ext.lowercase()
            return entries.firstOrNull { lower in it.extensions } ?: PLAIN
        }
    }
}

object SyntaxHighlighter {

    private val kotlinJavaKeywords = setOf(
        "package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else",
        "when", "for", "while", "do", "return", "break", "continue", "try", "catch", "finally",
        "throw", "public", "private", "protected", "internal", "override", "abstract", "sealed",
        "data", "enum", "companion", "suspend", "inline", "void", "static", "final", "new",
        "extends", "implements", "switch", "case", "default", "true", "false", "null", "this", "super"
    )

    private val jsKeywords = setOf(
        "const", "let", "var", "function", "return", "if", "else", "for", "while", "switch",
        "case", "break", "import", "export", "from", "default", "async", "await", "try", "catch",
        "class", "extends", "new", "true", "false", "null", "undefined", "typeof", "this"
    )

    private val pythonKeywords = setOf(
        "def", "class", "import", "from", "as", "if", "elif", "else", "for", "while", "return",
        "yield", "try", "except", "finally", "with", "lambda", "pass", "break", "continue",
        "True", "False", "None", "and", "or", "not", "in", "is", "async", "await"
    )

    private val smaliDirectives = Regex("""\.[a-zA-Z0-9_-]+""")
    private val smaliRegisters = Regex("""\b[vp]\d+\b""")
    private val smaliOpcodes = Regex("""\b(invoke-\w+|move-\w+|const(?:/\w+)?|return(?:-\w+)?|if-\w+|goto(?:/\w+)?|iget(?:-\w+)?|iput(?:-\w+)?|sget(?:-\w+)?|sput(?:-\w+)?|new-instance|check-cast)\b""")
    private val numberRegex = Regex("""\b(0x[0-9a-fA-F]+|\d+(?:\.\d+)?)\b""")
    private val stringRegex = Regex(""""(?:\\.|[^"\\])*?"|'(?:\\.|[^'\\])*?'""")
    private val xmlTagRegex = Regex("""</?[\w:.-]+|/?>""")
    private val xmlAttrRegex = Regex("""\b[\w:.-]+(?==)""")

    fun highlightLine(
        line: String,
        language: EditorLanguage,
        colors: NManagerSemanticColors,
        defaultTextColor: Color
    ): AnnotatedString {
        if (line.isEmpty() || language == EditorLanguage.PLAIN) {
            return AnnotatedString(line)
        }
        return buildAnnotatedString {
            append(line)
            when (language) {
                EditorLanguage.XML, EditorLanguage.HTML -> {
                    val trimmed = line.trimStart()
                    if (trimmed.startsWith("<!--")) {
                        addStyle(SpanStyle(color = colors.syntaxComment), 0, line.length)
                        return@buildAnnotatedString
                    }
                    xmlTagRegex.findAll(line).forEach {
                        addStyle(SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1)
                    }
                    xmlAttrRegex.findAll(line).forEach {
                        addStyle(SpanStyle(color = colors.syntaxType), it.range.first, it.range.last + 1)
                    }
                    stringRegex.findAll(line).forEach {
                        addStyle(SpanStyle(color = colors.syntaxString), it.range.first, it.range.last + 1)
                    }
                }

                EditorLanguage.JSON -> {
                    val keyRegex = Regex(""""([^"\\]|\\.)*"\s*:""")
                    stringRegex.findAll(line).forEach {
                        addStyle(SpanStyle(color = colors.syntaxString), it.range.first, it.range.last + 1)
                    }
                    keyRegex.findAll(line).forEach {
                        val endQuote = line.lastIndexOf('"', it.range.last)
                        if (endQuote > it.range.first) {
                            addStyle(SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium), it.range.first, endQuote + 1)
                        }
                    }
                    numberRegex.findAll(line).forEach {
                        addStyle(SpanStyle(color = colors.syntaxNumber), it.range.first, it.range.last + 1)
                    }
                    Regex("""\b(true|false|null)\b""").findAll(line).forEach {
                        addStyle(SpanStyle(color = colors.syntaxType, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1)
                    }
                }

                EditorLanguage.SMALI -> {
                    val commentIdx = line.indexOf('#')
                    val codeEnd = if (commentIdx >= 0) commentIdx else line.length
                    if (commentIdx >= 0) {
                        addStyle(SpanStyle(color = colors.syntaxComment), commentIdx, line.length)
                    }
                    val sub = line.substring(0, codeEnd)
                    smaliDirectives.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxType, fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1)
                    }
                    smaliOpcodes.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1)
                    }
                    smaliRegisters.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxNumber), it.range.first, it.range.last + 1)
                    }
                    stringRegex.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxString), it.range.first, it.range.last + 1)
                    }
                }

                EditorLanguage.KOTLIN, EditorLanguage.JAVA, EditorLanguage.JAVASCRIPT, EditorLanguage.CSS -> {
                    val commentIdx = line.indexOf("//")
                    val codeEnd = if (commentIdx >= 0) commentIdx else line.length
                    if (commentIdx >= 0) {
                        addStyle(SpanStyle(color = colors.syntaxComment), commentIdx, line.length)
                    }
                    val sub = line.substring(0, codeEnd)
                    val kws = when (language) {
                        EditorLanguage.JAVASCRIPT -> jsKeywords
                        else -> kotlinJavaKeywords
                    }
                    Regex("""\b[A-Za-z_][A-Za-z0-9_]*\b""").findAll(sub).forEach { m ->
                        if (m.value in kws) {
                            addStyle(SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                        } else if (m.value.first().isUpperCase()) {
                            addStyle(SpanStyle(color = colors.syntaxType), m.range.first, m.range.last + 1)
                        }
                    }
                    numberRegex.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxNumber), it.range.first, it.range.last + 1)
                    }
                    stringRegex.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxString), it.range.first, it.range.last + 1)
                    }
                }

                EditorLanguage.PYTHON, EditorLanguage.YAML, EditorLanguage.PROPERTIES, EditorLanguage.INI -> {
                    val commentIdx = line.indexOf('#')
                    val codeEnd = if (commentIdx >= 0) commentIdx else line.length
                    if (commentIdx >= 0) {
                        addStyle(SpanStyle(color = colors.syntaxComment), commentIdx, line.length)
                    }
                    val sub = line.substring(0, codeEnd)
                    if (language == EditorLanguage.PYTHON) {
                        Regex("""\b[A-Za-z_][A-Za-z0-9_]*\b""").findAll(sub).forEach { m ->
                            if (m.value in pythonKeywords) {
                                addStyle(SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                            }
                        }
                    } else {
                        Regex("""^[^:=#\[]+(?=[:=])""").findAll(sub).forEach {
                            addStyle(SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1)
                        }
                    }
                    numberRegex.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxNumber), it.range.first, it.range.last + 1)
                    }
                    stringRegex.findAll(sub).forEach {
                        addStyle(SpanStyle(color = colors.syntaxString), it.range.first, it.range.last + 1)
                    }
                }

                EditorLanguage.MARKDOWN -> {
                    val trimmed = line.trimStart()
                    if (trimmed.startsWith("#")) {
                        addStyle(SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Bold), 0, line.length)
                    } else if (trimmed.startsWith("```") || trimmed.startsWith(">")) {
                        addStyle(SpanStyle(color = colors.syntaxComment), 0, line.length)
                    } else {
                        Regex("""`[^`]+`""").findAll(line).forEach {
                            addStyle(SpanStyle(color = colors.syntaxString), it.range.first, it.range.last + 1)
                        }
                    }
                }

                EditorLanguage.CSV -> {
                    val colorsCycle = listOf(defaultTextColor, colors.syntaxKeyword, colors.syntaxString, colors.syntaxNumber, colors.syntaxType)
                    var start = 0
                    var col = 0
                    line.forEachIndexed { i, c ->
                        if (c == ',') {
                            addStyle(SpanStyle(color = colorsCycle[col % colorsCycle.size]), start, i)
                            start = i + 1
                            col++
                        }
                    }
                    addStyle(SpanStyle(color = colorsCycle[col % colorsCycle.size]), start, line.length)
                }

                EditorLanguage.PLAIN -> Unit
            }
        }
    }
}
