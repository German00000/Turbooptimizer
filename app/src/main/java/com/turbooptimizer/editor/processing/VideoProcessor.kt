package com.turbooptimizer.editor.processing

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.view.Surface
import com.turbooptimizer.editor.media.EditorCodecs
import com.turbooptimizer.editor.model.Clip
import com.turbooptimizer.editor.model.VideoProject
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * Procesamiento de vídeo por tramos. Cada clip se decodifica en streaming con MediaCodec (salida a
 * superficie, sin copias en CPU), pasa por la GPU ([GlFrameRenderer]) y se codifica en H.264 por
 * hardware. En memoria solo hay un fotograma a la vez.
 *
 * Debe ejecutarse en un hilo único: EGL/GL quedan ligados al hilo que crea el contexto.
 */
internal class VideoProcessor(
    private val context: Context,
    private val project: VideoProject,
    private val spec: VideoSpec,
    private val gate: TrackGate,
    private val onProgress: (Float) -> Unit,
) {
    /** Parámetros del vídeo de salida. */
    class VideoSpec(val width: Int, val height: Int, val fps: Int, val bitrate: Int)

    private val frameIntervalUs = 1_000_000L / spec.fps
    /** Última rejilla de fotograma emitida (se mantiene entre clips para que las marcas sean monótonas). */
    private var lastSlot = -1L

    suspend fun run() {
        val format = MediaFormat.createVideoFormat(EditorCodecs.VIDEO_MIME, spec.width, spec.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, spec.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, spec.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = EditorCodecs.createVideoEncoder()
        var inputSurface: Surface? = null
        var renderer: GlFrameRenderer? = null
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = encoder.createInputSurface()
            encoder.start()

            val sink = EncoderSink(encoder, gate)
            val gl = GlFrameRenderer(spec.width, spec.height, inputSurface, project.textOverlays)
            renderer = gl

            val totalUs = project.durationMs * 1000L
            var offsetUs = 0L
            for (clip in project.clips) {
                coroutineContext.ensureActive()
                decodeClip(clip, offsetUs, totalUs, gl, sink)
                offsetUs += clip.durationMs * 1000L
            }
            encoder.signalEndOfInputStream()
            sink.drainUntilFinished()
        } finally {
            renderer?.release()
            inputSurface?.release()
            runCatching { encoder.stop() }
            encoder.release()
        }
    }

    /** Decodifica el tramo [clip] y lo dibuja en la línea de tiempo a partir de [offsetUs]. */
    private suspend fun decodeClip(clip: Clip, offsetUs: Long, totalUs: Long, gl: GlFrameRenderer, sink: EncoderSink) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, Uri.parse(clip.source.uri), null)
            val track = findTrack(extractor, "video/")
                ?: error("'${clip.source.name}' no tiene pista de vídeo")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            // Empieza en el keyframe anterior al inicio del recorte; los fotogramas previos se descartan.
            extractor.seekTo(clip.inMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val decoder = EditorCodecs.createDecoder(format)
            try {
                decoder.configure(format, gl.decoderSurface, null, 0)
                decoder.start()
                decodeLoop(decoder, extractor, clip, offsetUs, totalUs, gl, sink)
            } finally {
                runCatching { decoder.stop() }
                decoder.release()
            }
        } finally {
            extractor.release()
        }
    }

    private suspend fun decodeLoop(
        decoder: MediaCodec,
        extractor: MediaExtractor,
        clip: Clip,
        offsetUs: Long,
        totalUs: Long,
        gl: GlFrameRenderer,
        sink: EncoderSink,
    ) {
        val inUs = clip.inMs * 1000L
        val outUs = clip.outMs * 1000L
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        while (!outputDone) {
            coroutineContext.ensureActive()
            if (!inputDone) inputDone = feedDecoder(decoder, extractor, outUs)

            val idx = decoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
            if (idx >= 0) {
                val pts = info.presentationTimeUs
                val endOfStream = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                if (info.size > 0 && pts >= inUs && pts < outUs) {
                    val timelineUs = offsetUs + (pts - inUs)
                    // Rejilla de FPS de salida: varios fotogramas en el mismo intervalo se reducen a uno.
                    val slot = (timelineUs + frameIntervalUs / 2) / frameIntervalUs
                    if (slot > lastSlot) {
                        lastSlot = slot
                        decoder.releaseOutputBuffer(idx, true) // al liberar, el fotograma va a la SurfaceTexture
                        awaitFrame(gl)
                        gl.drawFrame(
                            clip.visual, clip.source.displayWidth, clip.source.displayHeight,
                            presentationNs = slot * frameIntervalUs * 1000L,
                            timelineMs = slot * frameIntervalUs / 1000L,
                        )
                        onProgress((timelineUs.toFloat() / totalUs).coerceIn(0f, 1f))
                    } else {
                        decoder.releaseOutputBuffer(idx, false)
                    }
                } else {
                    decoder.releaseOutputBuffer(idx, false)
                }
                if (endOfStream || pts >= outUs) outputDone = true
            }
            sink.drain(0)
        }
    }

    /** Alimenta el decodificador con muestras del extractor. Devuelve true al enviar el fin de flujo. */
    private fun feedDecoder(decoder: MediaCodec, extractor: MediaExtractor, outUs: Long): Boolean {
        val idx = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
        if (idx < 0) return false
        val buffer = decoder.getInputBuffer(idx) ?: return false
        val size = extractor.readSampleData(buffer, 0)
        // Margen de 1 s: los B-frames pueden necesitar muestras posteriores al punto de salida.
        if (size < 0 || extractor.sampleTime > outUs + REORDER_MARGIN_US) {
            decoder.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        decoder.queueInputBuffer(idx, 0, size, extractor.sampleTime, extractor.sampleFlags)
        extractor.advance()
        return false
    }

    /** Espera el fotograma liberado; el decodificador debe entregarlo en pocos milisegundos. */
    private suspend fun awaitFrame(gl: GlFrameRenderer) {
        repeat(MAX_FRAME_WAIT_SLICES) {
            if (gl.awaitFrame(FRAME_WAIT_SLICE_MS)) return
            coroutineContext.ensureActive()
        }
        error("El decodificador no entregó el fotograma a tiempo")
    }

    private companion object {
        const val REORDER_MARGIN_US = 1_000_000L
        const val FRAME_WAIT_SLICE_MS = 100L
        const val MAX_FRAME_WAIT_SLICES = 50
    }
}
