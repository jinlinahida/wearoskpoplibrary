package com.kpoplibrary

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.kpoplibrary.data.ImageAssetManager
import com.kpoplibrary.data.LibraryStartup

class KPopLibraryApp : Application(), ImageLoaderFactory {
    internal val libraryStartup by lazy { LibraryStartup(this) }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this@KPopLibraryApp)
                    .maxSizePercent(0.15)
                    .build()
            }
            .crossfade(200)
            .respectCacheHeaders(false)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        ImageAssetManager.init(assets)
        libraryStartup.start()
    }
}
