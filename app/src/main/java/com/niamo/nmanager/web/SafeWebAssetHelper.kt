package com.niamo.nmanager.web

import android.content.Context
import android.webkit.WebResourceResponse
import com.niamo.nmanager.filesystem.NManagerStorage
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale

data class HtmlValidationIssue(
    val line: Int,
    val severity: String, // "Error" or "Warning"
    val message: String,
)

data class WebProjectFile(
    val relativePath: String,
    val file: File,
)

/**
 * Shared safe utilities for Web Preview Studio and HTML Viewer:
 * - Strict canonical-path confinement for local asset interception (blocks path traversal).
 * - MIME type mapping for common HTML/CSS/JS/image/font assets.
 * - Lightweight HTML structure validator (unclosed tags, missing doctype, script errors).
 * - Starter multi-page local web project generator.
 */
object SafeWebAssetHelper {

    const val VIRTUAL_ORIGIN_HOST = "local.nmanager.invalid"
    const val VIRTUAL_ORIGIN_URL = "https://$VIRTUAL_ORIGIN_HOST/"

    private val VOID_ELEMENTS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr",
    )

    private val MIME_TYPES = mapOf(
        "html" to "text/html",
        "htm" to "text/html",
        "css" to "text/css",
        "js" to "application/javascript",
        "mjs" to "application/javascript",
        "json" to "application/json",
        "svg" to "image/svg+xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "ico" to "image/x-icon",
        "woff" to "font/woff",
        "woff2" to "font/woff2",
        "ttf" to "font/ttf",
        "txt" to "text/plain",
        "xml" to "application/xml",
    )

    fun mimeTypeFor(path: String): String {
        val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MIME_TYPES[ext] ?: "application/octet-stream"
    }

    /**
     * Resolves [requestedRelativePath] strictly within [baseDir].
     * Returns null if the resolved path escapes [baseDir] or does not exist as a file.
     */
    fun resolveConfinedFile(baseDir: File, requestedRelativePath: String): File? {
        val cleaned = requestedRelativePath
            .substringBefore('?')
            .substringBefore('#')
            .trimStart('/')
        if (cleaned.isEmpty() || cleaned.contains('\u0000')) return null
        return runCatching {
            val baseCanonical = baseDir.canonicalFile
            val basePrefix = baseCanonical.path.let {
                if (it.endsWith(File.separator)) it else it + File.separator
            }
            val candidate = File(baseCanonical, cleaned).canonicalFile
            if (!candidate.path.startsWith(basePrefix) || !candidate.isFile) {
                null
            } else {
                candidate
            }
        }.getOrNull()
    }

    /**
     * Intercepts requests targeting [VIRTUAL_ORIGIN_HOST] and serves files strictly confined
     * inside [projectDir]. Requests escaping the directory receive HTTP 403.
     */
    fun interceptLocalAsset(
        projectDir: File,
        requestHost: String?,
        requestPath: String?,
    ): WebResourceResponse? {
        if (!requestHost.equals(VIRTUAL_ORIGIN_HOST, ignoreCase = true)) return null
        val path = requestPath?.trimStart('/').orEmpty().ifEmpty { "index.html" }
        val resolved = resolveConfinedFile(projectDir, path)
            ?: return WebResourceResponse(
                "text/plain",
                "UTF-8",
                404,
                "Not Found",
                mapOf("X-Content-Type-Options" to "nosniff"),
                ByteArrayInputStream("Asset not found or blocked: $path".toByteArray(Charsets.UTF_8)),
            )
        val mime = mimeTypeFor(resolved.name)
        val encoding = if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") || mime.contains("svg") || mime.contains("xml")) {
            "UTF-8"
        } else {
            null
        }
        return runCatching {
            WebResourceResponse(
                mime,
                encoding,
                200,
                "OK",
                mapOf(
                    "Cache-Control" to "no-store",
                    "X-Content-Type-Options" to "nosniff",
                ),
                resolved.inputStream(),
            )
        }.getOrNull()
    }

    /**
     * Lightweight offline HTML check for common markup mistakes.
     */
    fun validateHtml(html: String): List<HtmlValidationIssue> {
        val issues = mutableListOf<HtmlValidationIssue>()
        if (html.isBlank()) {
            issues.add(HtmlValidationIssue(1, "Warning", "HTML document is empty."))
            return issues
        }
        if (!html.contains("<!doctype html", ignoreCase = true)) {
            issues.add(HtmlValidationIssue(1, "Warning", "Missing <!DOCTYPE html> declaration (quirks mode may affect layout)."))
        }

        // Remove comments, script bodies, and style bodies before tag balance check.
        val sanitized = buildString {
            var i = 0
            val len = html.length
            while (i < len) {
                when {
                    html.startsWith("<!--", i) -> {
                        val end = html.indexOf("-->", i + 4)
                        val chunk = if (end == -1) html.substring(i) else html.substring(i, end + 3)
                        append(chunk.map { if (it == '\n') '\n' else ' ' }.joinToString(""))
                        i = if (end == -1) len else end + 3
                    }
                    else -> {
                        append(html[i])
                        i++
                    }
                }
            }
        }

        val tagRegex = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9-]*)\b[^>]*?(/?)>""")
        val stack = ArrayDeque<Pair<String, Int>>()
        var inRawTag: String? = null

        for (match in tagRegex.findAll(sanitized)) {
            val isClosing = match.groupValues[1] == "/"
            val name = match.groupValues[2].lowercase(Locale.ROOT)
            val isSelfClosing = match.groupValues[3] == "/"
            val line = sanitized.substring(0, match.range.first).count { it == '\n' } + 1

            if (inRawTag != null) {
                if (isClosing && name == inRawTag) {
                    inRawTag = null
                }
                continue
            }

            if (name in VOID_ELEMENTS || isSelfClosing) continue

            if (!isClosing) {
                stack.addLast(name to line)
                if (name == "script" || name == "style") {
                    inRawTag = name
                }
            } else {
                val lastIndex = stack.indexOfLast { it.first == name }
                if (lastIndex == -1) {
                    issues.add(HtmlValidationIssue(line, "Error", "Unexpected closing tag </$name>."))
                } else {
                    while (stack.size > lastIndex + 1) {
                        val unclosed = stack.removeLast()
                        issues.add(HtmlValidationIssue(unclosed.second, "Warning", "Unclosed <${unclosed.first}> tag before </$name>."))
                    }
                    stack.removeLast()
                }
            }
        }

        while (stack.isNotEmpty() && issues.size < 25) {
            val unclosed = stack.removeLast()
            issues.add(HtmlValidationIssue(unclosed.second, "Warning", "Unclosed <${unclosed.first}> tag."))
        }
        return issues
    }

    /**
     * Ensures a starter multi-page local web project exists in [NManagerStorage.webProjectsDir].
     */
    fun ensureStarterProject(context: Context): File {
        val root = File(NManagerStorage.webProjectsDir(context), "Starter Studio")
        if (!root.exists()) {
            root.mkdirs()
        }
        val indexFile = File(root, "index.html")
        val aboutFile = File(root, "about.html")
        val cssFile = File(root, "styles.css")
        val jsFile = File(root, "app.js")
        if (!indexFile.exists()) {
            indexFile.writeText(
                """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>N Manager Web Preview</title>
                  <link rel="stylesheet" href="styles.css" />
                </head>
                <body>
                  <main class="card">
                    <span class="badge">Local Offline Project</span>
                    <h1>Web Preview Studio</h1>
                    <p>Edit HTML, CSS, or JavaScript and watch Live Reload update immediately. Links to local pages work offline.</p>
                    <div class="actions">
                      <button id="countBtn" type="button">Clicks: 0</button>
                      <a class="link-btn" href="about.html">Open About Page</a>
                    </div>
                  </main>
                  <script src="app.js"></script>
                </body>
                </html>
                """.trimIndent(),
            )
        }
        if (!aboutFile.exists()) {
            aboutFile.writeText(
                """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>About - Local Project</title>
                  <link rel="stylesheet" href="styles.css" />
                </head>
                <body>
                  <main class="card">
                    <span class="badge">Page 2</span>
                    <h1>Multi-page Routing</h1>
                    <p>This second HTML page loads local CSS and JS directly from the confined project directory.</p>
                    <a class="link-btn" href="index.html">Back to Home</a>
                  </main>
                </body>
                </html>
                """.trimIndent(),
            )
        }
        if (!cssFile.exists()) {
            cssFile.writeText(
                """
                :root {
                  --violet: #6D28D9;
                  --violet-soft: #EDE9FE;
                  --surface: #FFFFFF;
                  --text: #1F1B2E;
                  --muted: #645E78;
                }
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: grid;
                  place-items: center;
                  padding: 20px;
                  font-family: system-ui, -apple-system, sans-serif;
                  background: linear-gradient(160deg, #F5F3FF 0%, #FFFFFF 100%);
                  color: var(--text);
                }
                .card {
                  width: 100%;
                  max-width: 440px;
                  background: var(--surface);
                  border: 1px solid #DDD6FE;
                  border-radius: 20px;
                  padding: 24px;
                  box-shadow: 0 12px 30px rgba(109, 40, 217, 0.08);
                }
                .badge {
                  display: inline-block;
                  padding: 4px 10px;
                  border-radius: 999px;
                  font-size: 12px;
                  font-weight: 600;
                  background: var(--violet-soft);
                  color: var(--violet);
                }
                h1 { margin: 12px 0 8px; font-size: 24px; }
                p { margin: 0 0 20px; color: var(--muted); line-height: 1.5; }
                .actions { display: flex; flex-wrap: wrap; gap: 10px; }
                button, .link-btn {
                  appearance: none;
                  border: none;
                  border-radius: 12px;
                  padding: 12px 16px;
                  font-weight: 600;
                  font-size: 14px;
                  text-decoration: none;
                  cursor: pointer;
                }
                button { background: var(--violet); color: #fff; }
                .link-btn { background: var(--violet-soft); color: var(--violet); }
                """.trimIndent(),
            )
        }
        if (!jsFile.exists()) {
            jsFile.writeText(
                """
                let count = 0;
                const btn = document.getElementById('countBtn');
                if (btn) {
                  btn.addEventListener('click', () => {
                    count += 1;
                    btn.textContent = 'Clicks: ' + count;
                    console.log('Button clicked count=' + count);
                  });
                }
                console.info('Web Preview Studio starter loaded.');
                """.trimIndent(),
            )
        }
        return root
    }

    /**
     * Lists editable files inside [projectDir], ordered with HTML files first.
     */
    fun listProjectFiles(projectDir: File): List<WebProjectFile> {
        if (!projectDir.exists() || !projectDir.isDirectory) return emptyList()
        val baseCanonical = projectDir.canonicalFile
        val prefix = baseCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        return projectDir.walkTopDown()
            .maxDepth(4)
            .filter { it.isFile && it.length() <= 2 * 1024 * 1024 }
            .mapNotNull { file ->
                val canon = runCatching { file.canonicalFile }.getOrNull() ?: return@mapNotNull null
                if (!canon.path.startsWith(prefix)) return@mapNotNull null
                WebProjectFile(
                    relativePath = canon.path.removePrefix(prefix).replace(File.separatorChar, '/'),
                    file = canon,
                )
            }
            .sortedWith(
                compareBy<WebProjectFile>(
                    { !it.relativePath.endsWith(".html", ignoreCase = true) && !it.relativePath.endsWith(".htm", ignoreCase = true) },
                    { it.relativePath.lowercase(Locale.ROOT) },
                ),
            )
            .take(100)
            .toList()
    }
}
