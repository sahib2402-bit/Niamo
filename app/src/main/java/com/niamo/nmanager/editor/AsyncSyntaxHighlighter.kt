package com.niamo.nmanager.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.niamo.nmanager.ui.theme.NManagerSemanticColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * High-performance asynchronous syntax highlighter engine for DEX/Smali, XML, Manifest,
 * Java, JSON, and plain text editors.
 *
 * Eliminates UI-thread stalls during rapid typing by:
 * 1. Never calling regex tokenizers synchronously inside VisualTransformation.filter().
 * 2. Debouncing edits and running tokenization on Dispatchers.Default with coroutine cancellation.
 * 3. Highlighting only a bounded active window on very large files (> MAX_FULL_HIGHLIGHT_CHARS),
 *    preserving full text fidelity and instant 60/90/120 Hz typing responsiveness.
 */
object AsyncSyntaxHighlighter {
    const val MAX_FULL_HIGHLIGHT_CHARS = 48_000
    const val WINDOW_RADIUS_CHARS = 12_000

    /**
     * Zero-allocation cursor line/column computation. Avoids substring copies on every keystroke.
     */
    fun computeCursorLineCol(text: String, cursorOffset: Int): Pair<Int, Int> {
        val clamped = cursorOffset.coerceIn(0, text.length)
        var line = 1
        var lastNewline = -1
        var i = 0
        while (i < clamped) {
            if (text[i] == '\n') {
                line++
                lastNewline = i
            }
            i++
        }
        val col = clamped - lastNewline
        return line to col
    }

    /**
     * Computes line count without allocating a List<String>.
     */
    fun countLines(text: String): Int {
        if (text.isEmpty()) return 1
        var count = 1
        for (i in 0 until text.length) {
            if (text[i] == '\n') count++
        }
        return count
    }

    /**
     * Builds a highlighted AnnotatedString on a background dispatcher.
     * For files larger than [MAX_FULL_HIGHLIGHT_CHARS], only the window around [focusOffset]
     * is tokenized with syntax colors; the rest stays rendered in [defaultColor] so scrolling,
     * selection, and typing never block.
     */
    suspend fun highlightText(
        text: String,
        language: EditorLanguage,
        semantic: NManagerSemanticColors,
        defaultColor: Color,
        focusOffset: Int = 0
    ): AnnotatedString = withContext(Dispatchers.Default) {
        if (text.isEmpty()) return@withContext AnnotatedString("")
        val rangeStart: Int
        val rangeEnd: Int
        if (text.length <= MAX_FULL_HIGHLIGHT_CHARS) {
            rangeStart = 0
            rangeEnd = text.length
        } else {
            val center = focusOffset.coerceIn(0, text.length)
            val rawStart = (center - WINDOW_RADIUS_CHARS).coerceAtLeast(0)
            val rawEnd = (center + WINDOW_RADIUS_CHARS).coerceAtMost(text.length)
            // Snap cleanly to line boundaries
            rangeStart = if (rawStart == 0) 0 else text.lastIndexOf('\n', rawStart).let { if (it < 0) 0 else it + 1 }
            rangeEnd = if (rawEnd >= text.length) text.length else text.indexOf('\n', rawEnd).let { if (it < 0) text.length else it }
        }

        val builder = AnnotatedString.Builder(text.length)
        if (rangeStart > 0) {
            builder.pushStyle(SpanStyle(color = defaultColor))
            builder.append(text, 0, rangeStart)
            builder.pop()
        }

        var lineStart = rangeStart
        while (lineStart < rangeEnd && isActive) {
            val nl = text.indexOf('\n', lineStart).let { if (it < 0 || it > rangeEnd) rangeEnd else it }
            val line = text.substring(lineStart, nl)
            builder.append(SyntaxHighlighter.highlightLine(line, language, semantic, defaultColor))
            if (nl < rangeEnd) {
                builder.append('\n')
            }
            lineStart = nl + 1
        }
        // Preserve trailing newline when rangeEnd == text.length and text ends with '\n'
        if (rangeEnd == text.length && text.endsWith('\n') && builder.length < text.length) {
            builder.append('\n')
        }

        if (rangeEnd < text.length) {
            builder.pushStyle(SpanStyle(color = defaultColor))
            builder.append(text, rangeEnd, text.length)
            builder.pop()
        }

        builder.toAnnotatedString()
    }
}

/**
 * Remembers an asynchronously syntax-highlighted AnnotatedString and exposes a lightweight
 * [VisualTransformation] that performs zero parsing inside Compose's layout/measure pass.
 */
@Composable
fun rememberAsyncHighlightTransformation(
    text: String,
    language: EditorLanguage,
    semantic: NManagerSemanticColors,
    defaultColor: Color,
    focusOffset: Int = 0,
    enabled: Boolean = true,
    debounceMs: Long = 110L
): VisualTransformation {
    var cached by remember(language, semantic, defaultColor, enabled) {
        mutableStateOf<AnnotatedString?>(null)
    }

    LaunchedEffect(text, language, semantic, defaultColor, enabled) {
        if (!enabled || text.isEmpty()) {
            cached = null
            return@LaunchedEffect
        }
        // Immediate highlight on first load; debounce subsequent keystrokes.
        if (cached != null && debounceMs > 0L) {
            delay(debounceMs)
        }
        val result = AsyncSyntaxHighlighter.highlightText(
            text = text,
            language = language,
            semantic = semantic,
            defaultColor = defaultColor,
            focusOffset = focusOffset
        )
        cached = result
    }

    return remember(cached, enabled) {
        if (!enabled) {
            VisualTransformation.None
        } else {
            VisualTransformation { incoming ->
                val ready = cached
                if (ready != null && ready.text == incoming.text) {
                    TransformedText(ready, OffsetMapping.Identity)
                } else {
                    TransformedText(incoming, OffsetMapping.Identity)
                }
            }
        }
    }
}
