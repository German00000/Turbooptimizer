package com.turbooptimizer.editor.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

/** Selección de codificadores y decodificadores. Prioriza siempre los aceleradores por hardware. */
object EditorCodecs {
    const val VIDEO_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    const val AUDIO_MIME = MediaFormat.MIMETYPE_AUDIO_AAC

    private fun encoders(mime: String): List<MediaCodecInfo> =
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }

    /** true si hay un codificador H.264 por hardware (si no, el export usa software y es más lento). */
    fun hasHardwareVideoEncoder(): Boolean = encoders(VIDEO_MIME).any { it.isHardwareAccelerated }

    fun createVideoEncoder(): MediaCodec {
        val list = encoders(VIDEO_MIME)
        val info = list.firstOrNull { it.isHardwareAccelerated } ?: list.firstOrNull()
        return if (info != null) MediaCodec.createByCodecName(info.name)
        else MediaCodec.createEncoderByType(VIDEO_MIME)
    }

    /** Decodificador para el formato de la pista (el primero de la lista suele ser hardware). */
    fun createDecoder(format: MediaFormat): MediaCodec {
        val name = MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format)
        return if (name != null) MediaCodec.createByCodecName(name)
        else MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
    }

    /**
     * Ajusta la resolución de salida a lo que el codificador real admite (en gama baja a veces no hay 1080p).
     * Reduce paso a paso un 15 % y alinea a 16 px hasta encontrar un tamaño soportado.
     */
    fun fitToEncoder(width: Int, height: Int, fps: Int): Pair<Int, Int> {
        val caps = videoCapabilities() ?: return width to height
        var w = width
        var h = height
        repeat(MAX_DOWNSCALE_STEPS) {
            val supported = runCatching { caps.areSizeAndRateSupported(w, h, fps.toDouble()) }.getOrDefault(false)
            if (supported) return w to h
            w = align16(w * 0.85)
            h = align16(h * 0.85)
        }
        return w to h
    }

    private fun videoCapabilities(): MediaCodecInfo.VideoCapabilities? {
        val list = encoders(VIDEO_MIME)
        val info = list.firstOrNull { it.isHardwareAccelerated } ?: list.firstOrNull() ?: return null
        return runCatching { info.getCapabilitiesForType(VIDEO_MIME).videoCapabilities }.getOrNull()
    }

    private fun align16(value: Double): Int = (value.toInt() / 16 * 16).coerceAtLeast(16)

    private const val MAX_DOWNSCALE_STEPS = 6

    /** ~0,1 bit por píxel y fotograma, acotado a un rango razonable para H.264. */
    fun videoBitrate(width: Int, height: Int, fps: Int): Int =
        (width.toLong() * height * fps / 10).coerceIn(2_000_000L, 25_000_000L).toInt()
}
