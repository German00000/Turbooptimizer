package com.turbooptimizer.editor.processing

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.turbooptimizer.editor.media.EditorCodecs
import com.turbooptimizer.editor.model.Clip
import com.turbooptimizer.editor.model.VideoProject
import kotlinx.coroutines.ensureActive
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.min

/**
 * Procesamiento de audio: decodifica cada tramo, recorta con precisión, aplica el volumen del clip,
 * convierte a 44,1 kHz estéreo y codifica AAC. Los clips sin audio se sustituyen por silencio para
 * mantener la sincronía. Se ejecuta en su propio hilo (corrutina IO), independiente del vídeo.
 */
internal class AudioProcessor(
    private val context: Context,
    private val project: VideoProject,
    private val gate: TrackGate,
) {
    suspend fun run() {
        val format = MediaFormat.createAudioFormat(EditorCodecs.AUDIO_MIME, OUT_RATE, OUT_CHANNELS).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val encoder = MediaCodec.createEncoderByType(EditorCodecs.AUDIO_MIME)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val feeder = AudioFeeder(encoder, EncoderSink(encoder, gate))

            var offsetUs = 0L
            for (clip in project.clips) {
                coroutineContext.ensureActive()
                feeder.beginClip(offsetUs)
                if (clip.source.hasAudio) decodeClip(clip, feeder) else feeder.submitSilence(clip.durationMs)
                offsetUs += clip.durationMs * 1000L
            }
            feeder.endOfStream()
            feeder.sink.drainUntilFinished()
        } finally {
            runCatching { encoder.stop() }
            encoder.release()
        }
    }

    private suspend fun decodeClip(clip: Clip, feeder: AudioFeeder) {
        val inUs = clip.inMs * 1000L
        val outUs = clip.outMs * 1000L
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, Uri.parse(clip.source.uri), null)
            val track = findTrack(extractor, "audio/")
                ?: error("'${clip.source.name}' no tiene pista de audio")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            extractor.seekTo(inUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val decoder = EditorCodecs.createDecoder(format)
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                var inRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var converter = PcmConverter(inRate, OUT_RATE, clip.volume)
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    coroutineContext.ensureActive()
                    if (!inputDone) inputDone = feedDecoder(decoder, extractor, outUs)

                    val idx = decoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
                    if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val out = decoder.outputFormat
                        inRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        converter = PcmConverter(inRate, OUT_RATE, clip.volume)
                    } else if (idx >= 0) {
                        val pts = info.presentationTimeUs
                        if (info.size > 0) {
                            val buffer = checkNotNull(decoder.getOutputBuffer(idx))
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val samples = ShortArray(info.size / 2)
                            buffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(samples)

                            val frames = samples.size / channels
                            val (start, end) = framesInRange(pts, frames, inRate, inUs, outUs)
                            if (end > start) {
                                val slice = samples.copyOfRange(start * channels, end * channels)
                                val pcm = converter.process(slice, end - start, channels)
                                feeder.submit(pcm, pcm.size)
                            }
                        }
                        decoder.releaseOutputBuffer(idx, false)
                        val endOfStream = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (endOfStream || pts >= outUs) outputDone = true
                    }
                    feeder.sink.drain(0)
                }
            } finally {
                runCatching { decoder.stop() }
                decoder.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun feedDecoder(decoder: MediaCodec, extractor: MediaExtractor, outUs: Long): Boolean {
        val idx = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
        if (idx < 0) return false
        val buffer = decoder.getInputBuffer(idx) ?: return false
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0 || extractor.sampleTime > outUs + REORDER_MARGIN_US) {
            decoder.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        decoder.queueInputBuffer(idx, 0, size, extractor.sampleTime, extractor.sampleFlags)
        extractor.advance()
        return false
    }

    /**
     * Rango de fotogramas [start, end) de un bloque decodificado que cae dentro de [inUs, outUs).
     */
    private fun framesInRange(ptsUs: Long, frames: Int, rate: Int, inUs: Long, outUs: Long): Pair<Int, Int> {
        val start = if (ptsUs < inUs) {
            ((inUs - ptsUs) * rate / 1_000_000L).coerceIn(0L, frames.toLong()).toInt()
        } else 0
        val end = if (ptsUs + frames * 1_000_000L / rate > outUs) {
            ((outUs - ptsUs) * rate / 1_000_000L).coerceIn(0L, frames.toLong()).toInt()
        } else frames
        return start to end
    }

    private companion object {
        const val OUT_RATE = 44_100
        const val OUT_CHANNELS = 2
        const val REORDER_MARGIN_US = 1_000_000L
    }
}

/**
 * Entrega PCM al codificador de audio con marcas de tiempo monótonas. Cada clip se reancla a su
 * posición en la línea de tiempo, así que los errores de redondeo no se acumulan.
 */
private class AudioFeeder(private val encoder: MediaCodec, val sink: EncoderSink) {
    private var baseUs = 0L
    private var sentFrames = 0L

    fun beginClip(offsetUs: Long) {
        baseUs = offsetUs
        sentFrames = 0
    }

    /** Envía las primeras [length] muestras (estéreo intercalado, 44,1 kHz). */
    suspend fun submit(pcm: ShortArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val count = min(length - offset, CHUNK_FRAMES * OUT_CHANNELS)
            queue(pcm, offset, count, currentPtsUs())
            sentFrames += count / OUT_CHANNELS
            offset += count
        }
    }

    /** Silencio para clips sin audio, generado por bloques para no reservar memoria del tramo completo. */
    suspend fun submitSilence(durationMs: Long) {
        val silence = ShortArray(CHUNK_FRAMES * OUT_CHANNELS)
        var remaining = durationMs * OUT_RATE / 1000L
        while (remaining > 0) {
            val frames = min(remaining, CHUNK_FRAMES.toLong()).toInt()
            submit(silence, frames * OUT_CHANNELS)
            remaining -= frames
        }
    }

    suspend fun endOfStream() {
        while (true) {
            coroutineContext.ensureActive()
            val idx = encoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
            if (idx >= 0) {
                encoder.queueInputBuffer(idx, 0, 0, currentPtsUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                return
            }
            sink.drain(0)
        }
    }

    private fun currentPtsUs(): Long = baseUs + sentFrames * 1_000_000L / OUT_RATE

    private suspend fun queue(pcm: ShortArray, offset: Int, count: Int, ptsUs: Long) {
        while (true) {
            coroutineContext.ensureActive()
            val idx = encoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
            if (idx >= 0) {
                val buffer = checkNotNull(encoder.getInputBuffer(idx))
                buffer.clear()
                buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, offset, count)
                encoder.queueInputBuffer(idx, 0, count * 2, ptsUs, 0)
                sink.drain(0)
                return
            }
            // Sin búfer libre: vaciar salidas para que el codificador avance.
            sink.drain(0)
        }
    }

    private companion object {
        const val OUT_RATE = 44_100
        const val OUT_CHANNELS = 2
        const val CHUNK_FRAMES = 1024
    }
}
