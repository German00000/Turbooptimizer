package com.turbooptimizer.editor.processing

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Tiempo máximo de espera de un bloque de E/S de MediaCodec (microsegundos). */
internal const val CODEC_TIMEOUT_US = 10_000L

/** Índice de la primera pista con el tipo MIME indicado (p. ej. "video/"), o null. */
internal fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int? =
    (0 until extractor.trackCount).firstOrNull { i ->
        extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith(mimePrefix) == true
    }

/**
 * Reparto del muxer MP4 entre las pistas de vídeo y audio. MediaMuxer exige que todas las pistas
 * estén añadidas antes de start(); cada productor espera [awaitStarted] antes de escribir.
 */
internal class TrackGate(private val muxer: MediaMuxer, private val expectedTracks: Int) {
    private val lock = Any()
    private var added = 0
    private val startedSignal = CompletableDeferred<Unit>()

    val isStarted: Boolean get() = startedSignal.isCompleted

    fun addTrack(format: MediaFormat): Int = synchronized(lock) {
        val index = muxer.addTrack(format)
        added++
        if (added == expectedTracks) {
            muxer.start()
            startedSignal.complete(Unit)
        }
        index
    }

    suspend fun awaitStarted() {
        if (startedSignal.isCompleted) return
        withTimeout(START_TIMEOUT_MS) { startedSignal.await() }
    }

    fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) = synchronized(lock) {
        muxer.writeSampleData(track, buffer, info)
    }

    private companion object {
        const val START_TIMEOUT_MS = 30_000L
    }
}

/**
 * Drena las salidas de un codificador hacia el muxer. Se usa en el mismo hilo que el envío de
 * entrada del codificador, así que no hay accesos concurrentes a MediaCodec.
 */
internal class EncoderSink(private val codec: MediaCodec, private val gate: TrackGate) {
    private val info = MediaCodec.BufferInfo()
    private var track = -1

    var finished = false
        private set

    /** Escribe las salidas listas. Con [waitUs] > 0 espera brevemente si todavía no hay ninguna. */
    suspend fun drain(waitUs: Long) {
        while (!finished) {
            val idx = codec.dequeueOutputBuffer(info, waitUs)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> track = gate.addTrack(codec.outputFormat)
                idx >= 0 -> {
                    // Las cabeceras SPS/PPS/AudioSpecificConfig ya van en el formato de la pista.
                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (info.size > 0 && !isConfig) {
                        gate.awaitStarted()
                        codec.getOutputBuffer(idx)?.let { buffer ->
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            gate.write(track, buffer, info)
                        }
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) finished = true
                }
            }
        }
    }

    /** Tras enviar el fin de flujo, espera hasta que el codificador haya escrito todo. */
    suspend fun drainUntilFinished() {
        while (!finished) {
            coroutineContext.ensureActive()
            drain(CODEC_TIMEOUT_US)
        }
    }
}
