package com.turbooptimizer.editor

import com.turbooptimizer.editor.processing.PcmConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmConverterTest {

    @Test
    fun sameRate_monoToStereo_keepsSamplesAligned() {
        val converter = PcmConverter(44_100, 44_100, 1f)
        val input = ShortArray(100) { (it * 10).toShort() }
        val out = converter.process(input, input.size, channels = 1)
        // Con la misma frecuencia se emiten 99 muestras (la última necesita su vecina siguiente).
        assertEquals(198, out.size)
        for (k in 0 until 99) {
            assertEquals("L[$k]", input[k], out[2 * k])
            assertEquals("R[$k]", input[k], out[2 * k + 1])
        }
    }

    @Test
    fun downsampling_producesExpectedCountAcrossBlocks() {
        // 48 kHz -> 44,1 kHz: 4800 fotogramas (0,1 s) deben dar ~4410 muestras aunque lleguen en bloques.
        val converter = PcmConverter(48_000, 44_100, 1f)
        var total = 0
        repeat(10) {
            val block = ShortArray(480 * 2)
            total += converter.process(block, 480, channels = 2).size / 2
        }
        assertTrue("total=$total", total in 4409..4411)
    }

    @Test
    fun constantSignal_staysConstantAcrossBlockBoundaries() {
        val converter = PcmConverter(48_000, 44_100, 1f)
        val first = converter.process(ShortArray(1000) { 1000 }, 1000, channels = 1)
        val second = converter.process(ShortArray(1000) { 1000 }, 1000, channels = 1)
        for (out in listOf(first, second)) {
            for (k in 0 until out.size / 2) assertEquals(1000, out[2 * k].toInt())
        }
    }

    @Test
    fun gain_scalesOutput() {
        val converter = PcmConverter(44_100, 44_100, 0.5f)
        val out = converter.process(ShortArray(10) { 400 }, 10, channels = 1)
        for (k in 0 until 9) assertEquals(200, out[2 * k].toInt())
    }

    @Test
    fun clipping_isClampedToShortRange() {
        val converter = PcmConverter(44_100, 44_100, 4f)
        val out = converter.process(ShortArray(4) { 20_000 }, 4, channels = 1)
        assertEquals(Short.MAX_VALUE, out[2 * 2])
    }
}
