package com.nexlauncher

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nexlauncher.core.Nex
import java.io.File

class NexApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Nex.init(this)
        configureImageLoading()
    }

    /**
     * News and account avatars are image heavy. Coil's defaults re-decode thumbnails and
     * keep a small memory cache, which caused visible stutter while scrolling; a wider memory
     * cache and an on-disk cache keep decoded bitmaps warm between screens.
     */
    private fun configureImageLoading() {
        val loader = ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(96L * 1024 * 1024)
                    .build()
            }
            .crossfade(120)
            .respectCacheHeaders(false)
            .build()
        Coil.setImageLoader(loader)
    }
}
