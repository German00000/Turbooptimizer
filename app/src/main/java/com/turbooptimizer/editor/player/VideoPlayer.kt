package com.turbooptimizer.editor.player

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.view.SurfaceHolder

/**
 * Vista previa basada en MediaPlayer (decodificación por hardware). El contenido se transmite desde
 * el proveedor del archivo; no se carga completo en memoria.
 *
 * Usar siempre desde el hilo principal (los callbacks de MediaPlayer llegan a ese hilo).
 */
class VideoPlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var display: SurfaceHolder? = null
    private var ready = false

    val isReady: Boolean get() = ready

    /** Carga [uri] de forma asíncrona. [onReady] o [onError] se llaman en el hilo principal. */
    fun load(uri: Uri, onReady: () -> Unit, onError: () -> Unit) {
        release()
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(context, uri)
            display?.let { mp.setDisplay(it) }
            mp.setOnPreparedListener {
                ready = true
                onReady()
            }
            mp.setOnErrorListener { _, _, _ ->
                ready = false
                onError()
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            release()
            onError()
        }
    }

    /** Superficie donde se dibuja el vídeo (null al destruirse la vista). */
    fun attachDisplay(holder: SurfaceHolder?) {
        display = holder
        runCatching { player?.setDisplay(holder) }
    }

    fun play() {
        if (ready) runCatching { player?.start() }
    }

    fun pause() {
        runCatching { if (player?.isPlaying == true) player?.pause() }
    }

    fun seekTo(positionMs: Long) {
        if (ready) runCatching { player?.seekTo(positionMs.coerceAtLeast(0L), MediaPlayer.SEEK_CLOSEST) }
    }

    fun positionMs(): Long = if (ready) runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L) else 0L

    fun release() {
        ready = false
        runCatching { player?.release() }
        player = null
    }
}
