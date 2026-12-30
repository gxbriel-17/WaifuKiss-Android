package dev.gxbriel.lite

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory

class WaifuKissApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .bitmapFactoryMaxParallelism(2)
            .build()
}
