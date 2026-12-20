package com.niamo.nmanager.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.niamo.nmanager.web.SafeWebAssetHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

private enum class ViewerWidth(val label: String, val maxWidthDp: Int?) {
    MOBILE("Mobile", 412),
    TABLET("Tablet", 768),
    FULL("Full", null),
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HtmlViewerScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scratchDir = remember { File(context.cacheDir, "html_viewer_scratch").apply { mkdirs() } }

    var htmlContent by remember {
        mutableStateOf(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>HTML Viewer</title>
              <style>
                body { font-family: system-ui, sans-serif; margin: 24px; color: #1F1B2E; background: #F5F3FF; }
                .box { background: #fff; border: 1px solid #DDD6FE; border-radius: 16px; padding: 20px; }
                h2 { color: #6D28D9; margin-top: 0; }
              </style>
            </head>
            <body>
              <div class="box">
                <h2>HTML Viewer Ready</h2>
                <p>Paste HTML in the Code tab or import a local .html/.htm file from storage.</p>
              </div>
            </body>
            </html>
            """.trimIndent(),
        )
    }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Preview, 1=Code
    var fullScreen by remember { mutableStateOf(false) }
    var widthMode by remember { mutableStateOf(ViewerWidth.FULL) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var rendererCrashed by remember { mutableStateOf(false) }
    val jsErrors = remember { mutableStateListOf<String>() }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    val importHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Unable to open HTML file.")
                }
            }
            result.onSuccess { text ->
                htmlContent = text
                jsErrors.clear()
                rendererCrashed = false
                reloadNonce++
                selectedTab = 0
                onMessage("Loaded HTML (${text.length} chars)")
            }.onFailure { err ->
                onMessage("Failed to load HTML: ${err.message}")
            }
        }
    }

    val markupIssues = remember(htmlContent) { SafeWebAssetHelper.validateHtml(htmlContent) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.let { view ->
                view.stopLoading()
                view.loadUrl("about:blank")
                view.removeAllViews()
                view.destroy()
            }
            webViewRef.value = null
        }
    }

    Scaffold(
        topBar = {
            if (!fullScreen) {
                TopAppBar(
                    title = {
                        Text(
                            "HTML Viewer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("html_viewer_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { importHtmlLauncher.launch(arrayOf("text/html", "text/plain", "*/*")) },
                            modifier = Modifier.testTag("html_viewer_import"),
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = "Import HTML file")
                        }
                        IconButton(
                            onClick = {
                                jsErrors.clear()
                                rendererCrashed = false
                                reloadNonce++
                            },
                            modifier = Modifier.testTag("html_viewer_reload"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reload preview")
                        }
                        IconButton(
                            onClick = { fullScreen = true },
                            modifier = Modifier.testTag("html_viewer_fullscreen"),
                        ) {
                            Icon(Icons.Filled.Fullscreen, contentDescription = "Full-screen preview")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!fullScreen) {
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            reloadNonce++
                            selectedTab = 0
                        },
                        text = { Text("Preview") },
                        icon = { Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Code") },
                        icon = { Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }

            when {
                fullScreen || selectedTab == 0 -> {
                    if (!fullScreen) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ViewerWidth.entries.forEach { mode ->
                                FilterChip(
                                    selected = widthMode == mode,
                                    onClick = { widthMode = mode },
                                    label = { Text(mode.label) },
                                    leadingIcon = when (mode) {
                                        ViewerWidth.MOBILE -> { { Icon(Icons.Filled.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                        ViewerWidth.TABLET -> { { Icon(Icons.Filled.TabletAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                        ViewerWidth.FULL -> { { Icon(Icons.Filled.Web, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    },
                                )
                            }
                        }
                    }

                    if (jsErrors.isNotEmpty() && !fullScreen) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                "JS/Error: ${jsErrors.first()}",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        if (rendererCrashed) {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("Preview renderer crashed.", color = MaterialTheme.colorScheme.error)
                                Button(onClick = {
                                    rendererCrashed = false
                                    reloadNonce++
                                }) { Text("Reload") }
                            }
                        } else {
                            val widthMod = if (fullScreen || widthMode.maxWidthDp == null) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier.widthIn(max = widthMode.maxWidthDp!!.dp).fillMaxWidth()
                            }
                            Surface(
                                modifier = widthMod.fillMaxHeight(),
                                color = MaterialTheme.colorScheme.surface,
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            settings.apply {
                                                javaScriptEnabled = true
                                                domStorageEnabled = false
                                                allowFileAccess = false
                                                allowContentAccess = false
                                                allowFileAccessFromFileURLs = false
                                                allowUniversalAccessFromFileURLs = false
                                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                                cacheMode = WebSettings.LOAD_NO_CACHE
                                            }
                                            webChromeClient = object : WebChromeClient() {
                                                override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                                                    if (msg.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                                        jsErrors.add(0, "${msg.message()} (line ${msg.lineNumber()})")
                                                    }
                                                    return true
                                                }
                                            }
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldInterceptRequest(
                                                    view: WebView?,
                                                    request: WebResourceRequest,
                                                ): WebResourceResponse? {
                                                    if (!request.url.host.equals(SafeWebAssetHelper.VIRTUAL_ORIGIN_HOST, true)) {
                                                        return null
                                                    }
                                                    val path = request.url.encodedPath?.trimStart('/').orEmpty()
                                                    if (path.isEmpty() || path == "index.html") {
                                                        return WebResourceResponse(
                                                            "text/html",
                                                            "UTF-8",
                                                            200,
                                                            "OK",
                                                            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
                                                            ByteArrayInputStream(htmlContent.toByteArray(Charsets.UTF_8)),
                                                        )
                                                    }
                                                    return SafeWebAssetHelper.interceptLocalAsset(
                                                        projectDir = scratchDir,
                                                        requestHost = request.url.host,
                                                        requestPath = request.url.encodedPath,
                                                    )
                                                }

                                                override fun onRenderProcessGone(
                                                    view: WebView?,
                                                    detail: RenderProcessGoneDetail?,
                                                ): Boolean {
                                                    rendererCrashed = true
                                                    view?.destroy()
                                                    webViewRef.value = null
                                                    return true
                                                }
                                            }
                                            webViewRef.value = this
                                        }
                                    },
                                    update = { view ->
                                        val token = "$reloadNonce-${htmlContent.hashCode()}"
                                        if (view.tag != token) {
                                            view.tag = token
                                            view.loadUrl("${SafeWebAssetHelper.VIRTUAL_ORIGIN_URL}index.html?v=$reloadNonce")
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        if (fullScreen) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp),
                            ) {
                                IconButton(onClick = { fullScreen = false }) {
                                    Icon(Icons.Filled.FullscreenExit, contentDescription = "Exit full screen")
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (markupIssues.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    "${markupIssues.size} check note(s): ${markupIssues.first().message}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                        ) {
                            BasicTextField(
                                value = htmlContent,
                                onValueChange = { htmlContent = it },
                                textStyle = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxSize().padding(12.dp).testTag("html_viewer_code_input"),
                            )
                        }
                    }
                }
            }
        }
    }
}
