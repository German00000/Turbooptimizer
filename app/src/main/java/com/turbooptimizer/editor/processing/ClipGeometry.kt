package com.turbooptimizer.editor.processing

import com.turbooptimizer.editor.model.ClipVisual
import com.turbooptimizer.editor.model.CropRect
import kotlin.math.abs

/**
 * Geometría de la transformación de un clip (sin Android, probable en JVM).
 *
 * Las coordenadas de textura van de 0 a 1. Los giros y volteos se expresan como una matriz 2×2
 * aplicada sobre coordenadas centradas (x - 0,5, y - 0,5). El recorte se aplica después, sobre la
 * imagen ya girada y volteada.
 */
internal object ClipGeometry {

    /** Matriz 2×2 en orden de columnas (como la espera GLES: [m00, m10, m01, m11]). */
    fun orientMatrix(visual: ClipVisual): FloatArray {
        var m = identity()
        if (visual.flipH) m = multiply(diag(-1f, 1f), m)
        if (visual.flipV) m = multiply(diag(1f, -1f), m)
        m = multiply(rotation(visual.quarterTurns), m)
        return floatArrayOf(m[0][0], m[1][0], m[0][1], m[1][1])
    }

    /** Relación de aspecto de lo que se ve tras girar y recortar. */
    fun displayAspect(sourceWidth: Int, sourceHeight: Int, visual: ClipVisual): Float {
        val turned = visual.quarterTurns % 2 == 1
        var w = (if (turned) sourceHeight else sourceWidth).toFloat()
        var h = (if (turned) sourceWidth else sourceHeight).toFloat()
        visual.crop?.let { c ->
            w *= (c.right - c.left).coerceAtLeast(0.01f)
            h *= (c.bottom - c.top).coerceAtLeast(0.01f)
        }
        return w / h.coerceAtLeast(1f)
    }

    /** Recorte centrado que da la relación [target] sobre una imagen de relación [sourceAspect]. null = sin recorte. */
    fun cropForAspect(sourceAspect: Float, target: Float): CropRect? {
        if (abs(sourceAspect - target) < 0.01f) return null
        return if (sourceAspect > target) {
            val w = target / sourceAspect
            val left = (1f - w) / 2f
            CropRect(left, 0f, left + w, 1f)
        } else {
            val h = sourceAspect / target
            val top = (1f - h) / 2f
            CropRect(0f, top, 1f, top + h)
        }
    }

    private fun rotation(quarterTurns: Int): Array<FloatArray> = when (((quarterTurns % 4) + 4) % 4) {
        1 -> arrayOf(floatArrayOf(0f, 1f), floatArrayOf(-1f, 0f))   // 90° horario: (x, y) -> (y, -x)
        2 -> arrayOf(floatArrayOf(-1f, 0f), floatArrayOf(0f, -1f)) // 180°
        3 -> arrayOf(floatArrayOf(0f, -1f), floatArrayOf(1f, 0f))  // 270°: (x, y) -> (-y, x)
        else -> identity()
    }

    private fun identity() = arrayOf(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f))

    private fun diag(a: Float, d: Float) = arrayOf(floatArrayOf(a, 0f), floatArrayOf(0f, d))

    private fun multiply(a: Array<FloatArray>, b: Array<FloatArray>): Array<FloatArray> = Array(2) { r ->
        FloatArray(2) { c -> a[r][0] * b[0][c] + a[r][1] * b[1][c] }
    }
}
