package com.turbooptimizer

import android.app.Application
import android.content.ComponentCallbacks2
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.memory.MemoryCache
import com.turbooptimizer.ui.components.AppIconCache
import com.turbooptimizer.util.AppVisibility
import com.turbooptimizer.util.NotificationChannels

class TurboApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppVisibility.install(this)
        container = AppContainer(this)
        NotificationChannels.create(this)
        container.start()
    }

    /**
     * Coil con soporte de miniaturas de vídeo (vista previa de duplicados).
     * Caché en memoria limitada al 10 % del heap (por defecto Coil usa hasta el 25 %) y
     * RGB_565 en imágenes sin transparencia: la mitad de bytes por píxel en las miniaturas.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.10).build() }
        .allowRgb565(true)
        .crossfade(true)
        .build()

    /** Con la interfaz oculta (p. ej. jugando), se liberan las cachés de imágenes: se recargan al volver. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            AppIconCache.clear()
        }
    }
}
