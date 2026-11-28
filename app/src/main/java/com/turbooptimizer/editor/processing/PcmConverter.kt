package com.turbooptimizer.editor.processing

import kotlin.math.roundToInt

/**
 * Convierte PCM 16 bits de cualquier frecuencia/nº de canales a estéreo a [outRate] Hz, aplicando
 * una ganancia. Remuestreo lineal con estado: mantiene la fase entre bloques consecutivos,
 * así que se puede llamar bloque a bloque sin clics en las fronteras.
 */
internal class PcmConverter(inRate: Int, private val outRate: Int, private val gain: Float) {
    private val step = inRate.toDouble() / outRate
    private var prevL = 0f
    private var prevR = 0f
    /**
     * Posición de la siguiente muestra de salida. En la escala de [xl]/[xr]: el índice 0 es el
     * fotograma previo y el índice k+1 es la muestra k del bloque. Empieza en 1 (= muestra 0).
     */
    private var pos = 1.0

    /** [input] son [frames] fotogramas intercalados de [channels] canales. Devuelve estéreo intercalado. */
    fun process(input: ShortArray, frames: Int, channels: Int): ShortArray {
        if (frames <= 0) return ShortArray(0)
        val xl = FloatArray(frames + 1)
        val xr = FloatArray(frames + 1)
        xl[0] = prevL
        xr[0] = prevR
        for (k in 0 until frames) {
            val base = k * channels
            val left = input[base].toFloat()
            val right = if (channels > 1) input[base + 1].toFloat() else left
            xl[k + 1] = left * gain
            xr[k + 1] = right * gain
        }

        val out = ShortArray(((frames / step).toInt() + 2) * 2)
        var n = 0
        while (pos < frames) {
            val i = pos.toInt()
            val f = (pos - i).toFloat()
            out[2 * n] = toShort(xl[i] + (xl[i + 1] - xl[i]) * f)
            out[2 * n + 1] = toShort(xr[i] + (xr[i + 1] - xr[i]) * f)
            n++
            pos += step
        }
        pos -= frames
        prevL = xl[frames]
        prevR = xr[frames]
        return out.copyOf(n * 2)
    }

    private fun toShort(value: Float): Short = value.roundToInt().coerceIn(-32768, 32767).toShort()
}
