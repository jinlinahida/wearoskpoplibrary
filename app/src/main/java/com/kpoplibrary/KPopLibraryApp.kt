package com.kpoplibrary

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.kpoplibrary.data.DatabaseTransferManager
import com.kpoplibrary.data.ImageAssetManager
import com.kpoplibrary.data.LibraryDatabase
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class KPopLibraryApp : Application(), ImageLoaderFactory {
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
        val database = LibraryDatabase.get(this)
        val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
            Log.e("KPopLibraryApp", "Uncaught exception in database initialization coroutine", throwable)
        }
        CoroutineScope(Dispatchers.IO + exceptionHandler).launch {
            try {
                DatabaseTransferManager.syncBundledSeedIfNeeded(this@KPopLibraryApp, database)
            } catch (e: Throwable) {
                Log.e("KPopLibraryApp", "Failed to seed or update database on startup", e)
            }
        }
    }
}
