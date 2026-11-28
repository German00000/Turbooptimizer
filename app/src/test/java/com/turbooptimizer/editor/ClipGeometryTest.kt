package com.turbooptimizer.editor

import com.turbooptimizer.editor.model.ClipVisual
import com.turbooptimizer.editor.model.CropRect
import com.turbooptimizer.editor.processing.ClipGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipGeometryTest {

    private fun assertArray(expected: FloatArray, actual: FloatArray) {
        assertEquals(expected.size, actual.size)
        for (i in expected.indices) assertEquals("index $i", expected[i], actual[i], 1e-5f)
    }

    @Test
    fun identity_whenNoTransform() {
        assertArray(floatArrayOf(1f, 0f, 0f, 1f), ClipGeometry.orientMatrix(ClipVisual()))
    }

    @Test
    fun rotate90_mapsCenteredCornerClockwise() {
        // Esquina superior izquierda (-0,5, -0,5) tras girar 90° horario -> (-0,5, 0,5), es decir uv (0, 1).
        val m = ClipGeometry.orientMatrix(ClipVisual(quarterTurns = 1))
        val x = -0.5f
        val y = -0.5f
        // Columnas: [m00, m10, m01, m11]
        assertEquals(-0.5f, m[0] * x + m[2] * y, 1e-5f)
        assertEquals(0.5f, m[1] * x + m[3] * y, 1e-5f)
    }

    @Test
    fun flipHorizontal_negatesX() {
        assertArray(floatArrayOf(-1f, 0f, 0f, 1f), ClipGeometry.orientMatrix(ClipVisual(flipH = true)))
    }

    @Test
    fun fourQuarterTurns_returnToIdentity() {
        assertArray(floatArrayOf(1f, 0f, 0f, 1f), ClipGeometry.orientMatrix(ClipVisual(quarterTurns = 4)))
    }

    @Test
    fun displayAspect_swapsOnOddQuarterTurns() {
        val aspect = ClipGeometry.displayAspect(1920, 1080, ClipVisual(quarterTurns = 1))
        assertEquals(1080f / 1920f, aspect, 1e-5f)
    }

    @Test
    fun displayAspect_accountsForCrop() {
        val crop = CropRect(0.25f, 0f, 0.75f, 1f) // la mitad de ancho
        val aspect = ClipGeometry.displayAspect(1920, 1080, ClipVisual(crop = crop))
        assertEquals((1920f * 0.5f) / 1080f, aspect, 1e-4f)
    }

    @Test
    fun cropForAspect_centersWideSourceIntoSquare() {
        val crop = ClipGeometry.cropForAspect(16f / 9f, 1f)!!
        assertEquals((1f - 9f / 16f) / 2f, crop.left, 1e-5f)
        assertEquals(1f - crop.left, crop.right, 1e-5f)
        assertEquals(0f, crop.top, 1e-6f)
        assertEquals(1f, crop.bottom, 1e-6f)
    }

    @Test
    fun cropForAspect_centersTallSourceIntoWide() {
        val crop = ClipGeometry.cropForAspect(9f / 16f, 16f / 9f)!!
        assertEquals(0f, crop.left, 1e-6f)
        assertEquals(1f, crop.right, 1e-6f)
        assertEquals((1f - (9f / 16f) / (16f / 9f)) / 2f, crop.top, 1e-5f)
    }

    @Test
    fun cropForAspect_sameAspect_isNull() {
        assertNull(ClipGeometry.cropForAspect(1f, 1f))
    }
}
