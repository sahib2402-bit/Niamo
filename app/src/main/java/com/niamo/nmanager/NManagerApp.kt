package com.niamo.nmanager

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.niamo.nmanager.database.NManagerDatabase
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.settings.SettingsPreferencesRepository
import com.niamo.nmanager.stability.CrashLogManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class NManagerApp : Application(), ImageLoaderFactory {

    val database: NManagerDatabase by lazy { NManagerDatabase.getInstance(this) }
    val settingsRepository: SettingsPreferencesRepository by lazy { SettingsPreferencesRepository(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedImageLoader: ImageLoader? = null

    override fun onCreate() {
        super.onCreate()
        PerformanceMonitor.markAppStart(this)
        CrashLogManager.install(this)
        appScope.launch {
            CrashLogManager.cleanupStaleTempFiles(this@NManagerApp)
        }
    }

    override fun newImageLoader(): ImageLoader {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false)
        val memFraction = if (isLowRam) 0.12 else 0.20

        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memFraction)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(if (isLowRam) 24L * 1024L * 1024L else 64L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(isLowRam)
            .respectCacheHeaders(false)
            .components {
                add(SvgDecoder.Factory())
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .crossfade(!isLowRam)
            .build()
            .also { cachedImageLoader = it }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            PerformanceMonitor.recordMemoryWarning()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            runCatching { cachedImageLoader?.memoryCache?.clear() }
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
            appScope.launch { CrashLogManager.cleanupStaleTempFiles(this@NManagerApp, maxAgeMs = 10L * 60L * 1000L) }
        }
    }
}
