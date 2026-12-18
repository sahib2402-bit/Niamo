package com.niamo.nmanager

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import com.niamo.nmanager.database.NManagerDatabase
import com.niamo.nmanager.settings.SettingsPreferencesRepository

class NManagerApp : Application(), ImageLoaderFactory {

    val database: NManagerDatabase by lazy { NManagerDatabase.getInstance(this) }
    val settingsRepository: SettingsPreferencesRepository by lazy { SettingsPreferencesRepository(this) }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(SvgDecoder.Factory())
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .crossfade(true)
            .build()
    }
}
