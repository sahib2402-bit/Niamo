package com.niamo.nmanager.builder

import android.graphics.Color
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import java.io.File

/**
 * Generates and compiles pure-Android-SDK Dalvik bytecode (`classes.dex`) using the bundled
 * `smali` assembler (`com.android.tools.smali:smali:3.0.9`).
 *
 * The compiled app requires ZERO AndroidX/support libraries and runs on Android 7.0+ (API 24+):
 * - Full HTML5 / CSS3 / JavaScript execution via system `WebView`
 * - `localStorage` & IndexedDB (`domStorageEnabled` + `databaseEnabled`)
 * - Local asset loading (`file:///android_asset/www/<entryHtml>`) & offline caching
 * - HTML `<input type="file">` picker via `WebChromeClient.onShowFileChooser` + `onActivityResult`
 * - Fullscreen HTML5 video / element support (`onShowCustomView` / `onHideCustomView`)
 * - Proper Android Back button navigation (closes fullscreen -> WebView history -> exit)
 * - Status bar & navigation bar colors with automatic light/dark system icon contrast
 * - Optional fullscreen immersive mode & optional timed splash overlay (icon or custom image)
 */
object WebViewSmaliGenerator {

    private const val FILE_CHOOSER_REQ_CODE = 0x4E42

    data class WebViewCompileConfig(
        val packageName: String,
        val entryHtml: String,
        val statusBarColorHex: String,
        val navigationBarColorHex: String,
        val splashEnabled: Boolean,
        val splashBgColorHex: String,
        val splashDurationMs: Int,
        val splashDrawableResId: Int,
        val splashIsCustomImage: Boolean,
        val fullscreen: Boolean,
        val enableFilePicker: Boolean,
        val enableZoom: Boolean,
        val minSdk: Int
    )

    fun compileToDex(
        config: WebViewCompileConfig,
        workDir: File,
        outputDexFile: File
    ): Result<File> = runCatching {
        val smaliDir = File(workDir, "smali").apply { mkdirs() }
        val pkgSlash = config.packageName.replace('.', '/')
        val mainDesc = "L$pkgSlash/MainActivity;"
        val webClientDesc = "L$pkgSlash/MainActivity\$WebClient;"
        val chromeClientDesc = "L$pkgSlash/MainActivity\$ChromeClient;"
        val splashRunDesc = "L$pkgSlash/MainActivity\$SplashRunnable;"

        val statusColor = parseColorInt(config.statusBarColorHex, 0xFF6D28D9.toInt())
        val navColor = parseColorInt(config.navigationBarColorHex, 0xFFFFFFFF.toInt())
        val splashColor = parseColorInt(config.splashBgColorHex, 0xFFFFFFFF.toInt())
        val lightStatusBar = isLightColor(statusColor)
        val lightNavBar = isLightColor(navColor)
        val safeEntryUrl = "file:///android_asset/www/${config.entryHtml.trim().trimStart('/')}"

        val mainFile = File(smaliDir, "MainActivity.smali")
        val webClientFile = File(smaliDir, "MainActivity_WebClient.smali")
        val chromeClientFile = File(smaliDir, "MainActivity_ChromeClient.smali")
        val splashRunFile = File(smaliDir, "MainActivity_SplashRunnable.smali")

        mainFile.writeText(
            buildMainActivitySmali(
                mainDesc = mainDesc,
                webClientDesc = webClientDesc,
                chromeClientDesc = chromeClientDesc,
                splashRunDesc = splashRunDesc,
                entryUrl = escapeSmaliString(safeEntryUrl),
                statusColor = statusColor,
                navColor = navColor,
                splashColor = splashColor,
                lightStatusBar = lightStatusBar,
                lightNavBar = lightNavBar,
                config = config
            )
        )
        webClientFile.writeText(buildWebClientSmali(mainDesc, webClientDesc))
        chromeClientFile.writeText(buildChromeClientSmali(mainDesc, chromeClientDesc, config.enableFilePicker))
        splashRunFile.writeText(buildSplashRunnableSmali(mainDesc, splashRunDesc))

        val options = SmaliOptions().apply {
            apiLevel = config.minSdk.coerceIn(24, 35)
            this.outputDexFile = outputDexFile.absolutePath
            jobs = 1
            verboseErrors = true
        }

        val ok = Smali.assemble(
            options,
            listOf(
                mainFile.absolutePath,
                webClientFile.absolutePath,
                chromeClientFile.absolutePath,
                splashRunFile.absolutePath
            )
        )
        if (!ok || !outputDexFile.exists() || outputDexFile.length() == 0L) {
            throw IllegalStateException("Smali assembler failed to produce classes.dex for ${config.packageName}.")
        }
        outputDexFile
    }

    private fun buildMainActivitySmali(
        mainDesc: String,
        webClientDesc: String,
        chromeClientDesc: String,
        splashRunDesc: String,
        entryUrl: String,
        statusColor: Int,
        navColor: Int,
        splashColor: Int,
        lightStatusBar: Boolean,
        lightNavBar: Boolean,
        config: WebViewCompileConfig
    ): String {
        val statusUiFlag = if (lightStatusBar) 0x2000 else 0
        val navUiFlag = if (lightNavBar) 0x0010 else 0
        val immersiveFlags = if (config.fullscreen) {
            0x00000002 or 0x00000004 or 0x00001000 // HIDE_NAVIGATION | FULLSCREEN | IMMERSIVE_STICKY
        } else 0
        val systemUiFlags = statusUiFlag or navUiFlag or immersiveFlags
        val fullscreenWindowFlag = if (config.fullscreen) {
            """
                const/16 v1, 0x400
                invoke-virtual {v0, v1}, Landroid/view/Window;->addFlags(I)V
            """.trimIndent()
        } else ""
        val zoomInt = if (config.enableZoom) 1 else 0
        val splashDuration = config.splashDurationMs.coerceIn(300, 5000).toLong()

        val splashBlock = if (config.splashEnabled) {
            val lpSpec = if (config.splashIsCustomImage) {
                """
                    const/4 v3, -0x1
                    const/4 v4, -0x1
                    const/16 v5, 0x11
                """.trimIndent()
            } else {
                """
                    invoke-virtual {p0}, Landroid/app/Activity;->getResources()Landroid/content/res/Resources;
                    move-result-object v3
                    invoke-virtual {v3}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;
                    move-result-object v3
                    iget v3, v3, Landroid/util/DisplayMetrics;->density:F
                    const/high16 v4, 0x43000000    # 128.0f
                    mul-float/2addr v3, v4
                    float-to-int v3, v3
                    move v4, v3
                    const/16 v5, 0x11
                """.trimIndent()
            }
            """
                # Splash overlay
                new-instance v0, Landroid/widget/FrameLayout;
                invoke-direct {v0, p0}, Landroid/widget/FrameLayout;-><init>(Landroid/content/Context;)V
                iput-object v0, p0, $mainDesc->splashOverlay:Landroid/widget/FrameLayout;
                const v1, ${formatHexInt(splashColor)}
                invoke-virtual {v0, v1}, Landroid/widget/FrameLayout;->setBackgroundColor(I)V

                new-instance v1, Landroid/widget/ImageView;
                invoke-direct {v1, p0}, Landroid/widget/ImageView;-><init>(Landroid/content/Context;)V
                sget-object v2, Landroid/widget/ImageView${'$'}ScaleType;->FIT_CENTER:Landroid/widget/ImageView${'$'}ScaleType;
                invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView${'$'}ScaleType;)V
                const v2, ${formatHexInt(config.splashDrawableResId)}
                invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setImageResource(I)V

                new-instance v2, Landroid/widget/FrameLayout${'$'}LayoutParams;
                $lpSpec
                invoke-direct {v2, v3, v4, v5}, Landroid/widget/FrameLayout${'$'}LayoutParams;-><init>(III)V
                invoke-virtual {v0, v1, v2}, Landroid/widget/FrameLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup${'$'}LayoutParams;)V

                new-instance v1, Landroid/widget/FrameLayout${'$'}LayoutParams;
                const/4 v2, -0x1
                const/4 v3, -0x1
                invoke-direct {v1, v2, v3}, Landroid/widget/FrameLayout${'$'}LayoutParams;-><init>(II)V
                iget-object v2, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                invoke-virtual {v2, v0, v1}, Landroid/widget/FrameLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup${'$'}LayoutParams;)V

                new-instance v0, $splashRunDesc
                invoke-direct {v0, p0}, $splashRunDesc;-><init>($mainDesc)V
                iget-object v1, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                const-wide/16 v2, ${formatHexLong(splashDuration)}
                invoke-virtual {v1, v0, v2, v3}, Landroid/widget/FrameLayout;->postDelayed(Ljava/lang/Runnable;J)Z
            """.trimIndent()
        } else ""

        return """
            .class public $mainDesc
            .super Landroid/app/Activity;

            .field public webView:Landroid/webkit/WebView;
            .field public rootLayout:Landroid/widget/FrameLayout;
            .field public splashOverlay:Landroid/widget/FrameLayout;
            .field public customView:Landroid/view/View;
            .field public customViewCallback:Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;
            .field public filePathCallback:Landroid/webkit/ValueCallback;

            .method public constructor <init>()V
                .registers 1
                invoke-direct {p0}, Landroid/app/Activity;-><init>()V
                return-void
            .end method

            .method public onCreate(Landroid/os/Bundle;)V
                .registers 8
                invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V

                # Window system bars & optional fullscreen
                invoke-virtual {p0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
                move-result-object v0
                const/high16 v1, -0x80000000
                invoke-virtual {v0, v1}, Landroid/view/Window;->addFlags(I)V
                $fullscreenWindowFlag
                const v1, ${formatHexInt(statusColor)}
                invoke-virtual {v0, v1}, Landroid/view/Window;->setStatusBarColor(I)V
                const v1, ${formatHexInt(navColor)}
                invoke-virtual {v0, v1}, Landroid/view/Window;->setNavigationBarColor(I)V
                invoke-virtual {v0}, Landroid/view/Window;->getDecorView()Landroid/view/View;
                move-result-object v0
                const v1, ${formatHexInt(systemUiFlags)}
                invoke-virtual {v0, v1}, Landroid/view/View;->setSystemUiVisibility(I)V

                # Root container
                new-instance v0, Landroid/widget/FrameLayout;
                invoke-direct {v0, p0}, Landroid/widget/FrameLayout;-><init>(Landroid/content/Context;)V
                iput-object v0, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                const v1, ${formatHexInt(splashColor)}
                invoke-virtual {v0, v1}, Landroid/widget/FrameLayout;->setBackgroundColor(I)V

                # WebView engine
                new-instance v0, Landroid/webkit/WebView;
                invoke-direct {v0, p0}, Landroid/webkit/WebView;-><init>(Landroid/content/Context;)V
                iput-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;

                invoke-virtual {v0}, Landroid/webkit/WebView;->getSettings()Landroid/webkit/WebSettings;
                move-result-object v1
                const/4 v2, 0x1
                const/4 v3, 0x0
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setJavaScriptEnabled(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setDomStorageEnabled(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setDatabaseEnabled(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setAllowFileAccess(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setAllowContentAccess(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setAllowFileAccessFromFileURLs(Z)V
                invoke-virtual {v1, v3}, Landroid/webkit/WebSettings;->setAllowUniversalAccessFromFileURLs(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setUseWideViewPort(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setLoadWithOverviewMode(Z)V
                invoke-virtual {v1, v3}, Landroid/webkit/WebSettings;->setMediaPlaybackRequiresUserGesture(Z)V
                invoke-virtual {v1, v2}, Landroid/webkit/WebSettings;->setJavaScriptCanOpenWindowsAutomatically(Z)V
                const/4 v4, $zoomInt
                invoke-virtual {v1, v4}, Landroid/webkit/WebSettings;->setSupportZoom(Z)V
                invoke-virtual {v1, v4}, Landroid/webkit/WebSettings;->setBuiltInZoomControls(Z)V
                invoke-virtual {v1, v3}, Landroid/webkit/WebSettings;->setDisplayZoomControls(Z)V
                const/4 v4, -0x1
                invoke-virtual {v1, v4}, Landroid/webkit/WebSettings;->setCacheMode(I)V

                # WebViewClient & WebChromeClient
                new-instance v1, $webClientDesc
                invoke-direct {v1, p0}, $webClientDesc;-><init>($mainDesc)V
                invoke-virtual {v0, v1}, Landroid/webkit/WebView;->setWebViewClient(Landroid/webkit/WebViewClient;)V

                new-instance v1, $chromeClientDesc
                invoke-direct {v1, p0}, $chromeClientDesc;-><init>($mainDesc)V
                invoke-virtual {v0, v1}, Landroid/webkit/WebView;->setWebChromeClient(Landroid/webkit/WebChromeClient;)V

                new-instance v1, Landroid/widget/FrameLayout${'$'}LayoutParams;
                const/4 v2, -0x1
                const/4 v3, -0x1
                invoke-direct {v1, v2, v3}, Landroid/widget/FrameLayout${'$'}LayoutParams;-><init>(II)V
                iget-object v2, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                invoke-virtual {v2, v0, v1}, Landroid/widget/FrameLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup${'$'}LayoutParams;)V

                $splashBlock

                iget-object v0, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                invoke-virtual {p0, v0}, Landroid/app/Activity;->setContentView(Landroid/view/View;)V

                iget-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;
                const-string v1, "$entryUrl"
                invoke-virtual {v0, v1}, Landroid/webkit/WebView;->loadUrl(Ljava/lang/String;)V
                return-void
            .end method

            .method public dismissSplash()V
                .registers 3
                iget-object v0, p0, $mainDesc->splashOverlay:Landroid/widget/FrameLayout;
                if-eqz v0, :done
                iget-object v1, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                if-eqz v1, :clear
                invoke-virtual {v1, v0}, Landroid/widget/FrameLayout;->removeView(Landroid/view/View;)V
                :clear
                const/4 v0, 0x0
                iput-object v0, p0, $mainDesc->splashOverlay:Landroid/widget/FrameLayout;
                :done
                return-void
            .end method

            .method public showCustomView(Landroid/view/View;Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;)V
                .registers 6
                iget-object v0, p0, $mainDesc->customView:Landroid/view/View;
                if-eqz v0, :attach
                if-eqz p2, :ret_dup
                invoke-interface {p2}, Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;->onCustomViewHidden()V
                :ret_dup
                return-void
                :attach
                iput-object p1, p0, $mainDesc->customView:Landroid/view/View;
                iput-object p2, p0, $mainDesc->customViewCallback:Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;
                iget-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;
                if-eqz v0, :add_view
                const/16 v1, 0x8
                invoke-virtual {v0, v1}, Landroid/webkit/WebView;->setVisibility(I)V
                :add_view
                new-instance v0, Landroid/widget/FrameLayout${'$'}LayoutParams;
                const/4 v1, -0x1
                const/4 v2, -0x1
                invoke-direct {v0, v1, v2}, Landroid/widget/FrameLayout${'$'}LayoutParams;-><init>(II)V
                iget-object v1, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                if-eqz v1, :done
                invoke-virtual {v1, p1, v0}, Landroid/widget/FrameLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup${'$'}LayoutParams;)V
                :done
                return-void
            .end method

            .method public hideCustomView()V
                .registers 3
                iget-object v0, p0, $mainDesc->customView:Landroid/view/View;
                if-nez v0, :remove
                return-void
                :remove
                iget-object v1, p0, $mainDesc->rootLayout:Landroid/widget/FrameLayout;
                if-eqz v1, :show_web
                invoke-virtual {v1, v0}, Landroid/widget/FrameLayout;->removeView(Landroid/view/View;)V
                :show_web
                const/4 v0, 0x0
                iput-object v0, p0, $mainDesc->customView:Landroid/view/View;
                iget-object v1, p0, $mainDesc->webView:Landroid/webkit/WebView;
                if-eqz v1, :cb
                const/4 v0, 0x0
                invoke-virtual {v1, v0}, Landroid/webkit/WebView;->setVisibility(I)V
                :cb
                iget-object v0, p0, $mainDesc->customViewCallback:Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;
                const/4 v1, 0x0
                iput-object v1, p0, $mainDesc->customViewCallback:Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;
                if-eqz v0, :done
                invoke-interface {v0}, Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;->onCustomViewHidden()V
                :done
                return-void
            .end method

            .method protected onActivityResult(IILandroid/content/Intent;)V
                .registers 6
                invoke-super {p0, p1, p2, p3}, Landroid/app/Activity;->onActivityResult(IILandroid/content/Intent;)V
                const v0, ${formatHexInt(FILE_CHOOSER_REQ_CODE)}
                if-ne p1, v0, :done
                iget-object v0, p0, $mainDesc->filePathCallback:Landroid/webkit/ValueCallback;
                if-eqz v0, :done
                invoke-static {p2, p3}, Landroid/webkit/WebChromeClient${'$'}FileChooserParams;->parseResult(ILandroid/content/Intent;)[Landroid/net/Uri;
                move-result-object v1
                invoke-interface {v0, v1}, Landroid/webkit/ValueCallback;->onReceiveValue(Ljava/lang/Object;)V
                const/4 v0, 0x0
                iput-object v0, p0, $mainDesc->filePathCallback:Landroid/webkit/ValueCallback;
                :done
                return-void
            .end method

            .method public onBackPressed()V
                .registers 2
                iget-object v0, p0, $mainDesc->customView:Landroid/view/View;
                if-eqz v0, :check_web
                invoke-virtual {p0}, $mainDesc->hideCustomView()V
                return-void
                :check_web
                iget-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;
                if-eqz v0, :super_back
                invoke-virtual {v0}, Landroid/webkit/WebView;->canGoBack()Z
                move-result v0
                if-eqz v0, :super_back
                iget-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;
                invoke-virtual {v0}, Landroid/webkit/WebView;->goBack()V
                return-void
                :super_back
                invoke-super {p0}, Landroid/app/Activity;->onBackPressed()V
                return-void
            .end method

            .method protected onResume()V
                .registers 2
                invoke-super {p0}, Landroid/app/Activity;->onResume()V
                iget-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;
                if-eqz v0, :done
                invoke-virtual {v0}, Landroid/webkit/WebView;->onResume()V
                :done
                return-void
            .end method

            .method protected onPause()V
                .registers 2
                iget-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;
                if-eqz v0, :done
                invoke-virtual {v0}, Landroid/webkit/WebView;->onPause()V
                :done
                invoke-super {p0}, Landroid/app/Activity;->onPause()V
                return-void
            .end method

            .method protected onDestroy()V
                .registers 2
                iget-object v0, p0, $mainDesc->webView:Landroid/webkit/WebView;
                if-eqz v0, :done
                invoke-virtual {v0}, Landroid/webkit/WebView;->destroy()V
                :done
                invoke-super {p0}, Landroid/app/Activity;->onDestroy()V
                return-void
            .end method
        """.trimIndent()
    }

    private fun buildWebClientSmali(mainDesc: String, webClientDesc: String): String = """
        .class public $webClientDesc
        .super Landroid/webkit/WebViewClient;

        .field public final activity:$mainDesc

        .method public constructor <init>($mainDesc)V
            .registers 2
            invoke-direct {p0}, Landroid/webkit/WebViewClient;-><init>()V
            iput-object p1, p0, $webClientDesc->activity:$mainDesc
            return-void
        .end method

        .method public shouldOverrideUrlLoading(Landroid/webkit/WebView;Ljava/lang/String;)Z
            .registers 6
            if-nez p2, :check
            const/4 v0, 0x0
            return v0
            :check
            const-string v0, "tel:"
            invoke-virtual {p2, v0}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
            move-result v0
            if-nez v0, :external
            const-string v0, "mailto:"
            invoke-virtual {p2, v0}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
            move-result v0
            if-nez v0, :external
            const/4 v0, 0x0
            return v0
            :external
            :try_start
            new-instance v0, Landroid/content/Intent;
            const-string v1, "android.intent.action.VIEW"
            invoke-static {p2}, Landroid/net/Uri;->parse(Ljava/lang/String;)Landroid/net/Uri;
            move-result-object v2
            invoke-direct {v0, v1, v2}, Landroid/content/Intent;-><init>(Ljava/lang/String;Landroid/net/Uri;)V
            iget-object v1, p0, $webClientDesc->activity:$mainDesc
            invoke-virtual {v1, v0}, Landroid/app/Activity;->startActivity(Landroid/content/Intent;)V
            :try_end
            .catch Ljava/lang/Exception; {:try_start .. :try_end} :catch_ext
            :catch_ext
            const/4 v0, 0x1
            return v0
        .end method

        .method public onReceivedError(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;Landroid/webkit/WebResourceError;)V
            .registers 12
            if-eqz p2, :done
            invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->isForMainFrame()Z
            move-result v0
            if-eqz v0, :done
            const/4 v3, 0x0
            const-string v4, "<html><body style='font-family:sans-serif;padding:24px;text-align:center'><h3>Page unavailable</h3><p>Check your local files or internet connection.</p><button onclick='history.back()' style='padding:10px 18px;border:0;border-radius:8px;background:#6D28D9;color:#fff'>Go Back</button></body></html>"
            const-string v5, "text/html"
            const-string v6, "UTF-8"
            const/4 v7, 0x0
            move-object v2, p1
            invoke-virtual/range {v2 .. v7}, Landroid/webkit/WebView;->loadDataWithBaseURL(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
            :done
            return-void
        .end method
    """.trimIndent()

    private fun buildChromeClientSmali(
        mainDesc: String,
        chromeClientDesc: String,
        enableFilePicker: Boolean
    ): String {
        val fileChooserMethod = if (enableFilePicker) {
            """
                .method public onShowFileChooser(Landroid/webkit/WebView;Landroid/webkit/ValueCallback;Landroid/webkit/WebChromeClient${'$'}FileChooserParams;)Z
                    .registers 7
                    iget-object v0, p0, $chromeClientDesc->activity:$mainDesc
                    iget-object v1, v0, $mainDesc->filePathCallback:Landroid/webkit/ValueCallback;
                    const/4 v2, 0x0
                    if-eqz v1, :store
                    invoke-interface {v1, v2}, Landroid/webkit/ValueCallback;->onReceiveValue(Ljava/lang/Object;)V
                    :store
                    iput-object p2, v0, $mainDesc->filePathCallback:Landroid/webkit/ValueCallback;
                    :try_start
                    invoke-virtual {p3}, Landroid/webkit/WebChromeClient${'$'}FileChooserParams;->createIntent()Landroid/content/Intent;
                    move-result-object v1
                    const-string v2, "Select File"
                    invoke-static {v1, v2}, Landroid/content/Intent;->createChooser(Landroid/content/Intent;Ljava/lang/CharSequence;)Landroid/content/Intent;
                    move-result-object v1
                    const v2, ${formatHexInt(FILE_CHOOSER_REQ_CODE)}
                    invoke-virtual {v0, v1, v2}, Landroid/app/Activity;->startActivityForResult(Landroid/content/Intent;I)V
                    const/4 v0, 0x1
                    return v0
                    :try_end
                    .catch Ljava/lang/Exception; {:try_start .. :try_end} :catch_err
                    :catch_err
                    const/4 v1, 0x0
                    iput-object v1, v0, $mainDesc->filePathCallback:Landroid/webkit/ValueCallback;
                    const/4 v0, 0x0
                    return v0
                .end method
            """.trimIndent()
        } else ""

        return """
            .class public $chromeClientDesc
            .super Landroid/webkit/WebChromeClient;

            .field public final activity:$mainDesc

            .method public constructor <init>($mainDesc)V
                .registers 2
                invoke-direct {p0}, Landroid/webkit/WebChromeClient;-><init>()V
                iput-object p1, p0, $chromeClientDesc->activity:$mainDesc
                return-void
            .end method

            $fileChooserMethod

            .method public onShowCustomView(Landroid/view/View;Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;)V
                .registers 4
                iget-object v0, p0, $chromeClientDesc->activity:$mainDesc
                invoke-virtual {v0, p1, p2}, $mainDesc->showCustomView(Landroid/view/View;Landroid/webkit/WebChromeClient${'$'}CustomViewCallback;)V
                return-void
            .end method

            .method public onHideCustomView()V
                .registers 2
                iget-object v0, p0, $chromeClientDesc->activity:$mainDesc
                invoke-virtual {v0}, $mainDesc->hideCustomView()V
                return-void
            .end method
        """.trimIndent()
    }

    private fun buildSplashRunnableSmali(mainDesc: String, splashRunDesc: String): String = """
        .class public $splashRunDesc
        .super Ljava/lang/Object;
        .implements Ljava/lang/Runnable;

        .field public final activity:$mainDesc

        .method public constructor <init>($mainDesc)V
            .registers 2
            invoke-direct {p0}, Ljava/lang/Object;-><init>()V
            iput-object p1, p0, $splashRunDesc->activity:$mainDesc
            return-void
        .end method

        .method public run()V
            .registers 2
            iget-object v0, p0, $splashRunDesc->activity:$mainDesc
            invoke-virtual {v0}, $mainDesc->dismissSplash()V
            return-void
        .end method
    """.trimIndent()

    internal fun parseColorInt(hex: String, fallback: Int): Int {
        val cleaned = hex.trim()
        return runCatching { Color.parseColor(cleaned) }.getOrElse {
            val raw = cleaned.removePrefix("#")
            when (raw.length) {
                6 -> raw.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() } ?: fallback
                8 -> raw.toLongOrNull(16)?.toInt() ?: fallback
                else -> fallback
            }
        }
    }

    private fun isLightColor(colorInt: Int): Boolean {
        val r = (colorInt shr 16) and 0xFF
        val g = (colorInt shr 8) and 0xFF
        val b = colorInt and 0xFF
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return luminance > 0.62
    }

    private fun formatHexInt(value: Int): String {
        return if (value < 0) "-0x${(-value.toLong()).toString(16)}" else "0x${value.toString(16)}"
    }

    private fun formatHexLong(value: Long): String {
        return "0x${value.toString(16)}L"
    }

    private fun escapeSmaliString(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")
}
