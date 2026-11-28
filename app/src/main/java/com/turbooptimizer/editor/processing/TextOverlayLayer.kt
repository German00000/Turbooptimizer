package com.turbooptimizer.editor.processing

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import com.turbooptimizer.editor.model.TextOverlay
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Capa de textos sobre la GPU. Cada texto se rasteriza una sola vez, se sube a una textura y se libera
 * el bitmap de CPU. Por fotograma solo se dibujan los textos activos en ese instante (un cuadrilátero
 * por texto). Debe usarse desde el hilo con el contexto GL (el del renderer).
 */
internal class TextOverlayLayer(
    outWidth: Int,
    outHeight: Int,
    overlays: List<TextOverlay>,
) {
    private class Entry(val overlay: TextOverlay, val texture: Int, val halfWidth: Float, val halfHeight: Float)

    private val entries = ArrayList<Entry>(overlays.size)
    private val program: Int
    private val aPosition: Int
    private val aTexCoord: Int
    private val uAlpha: Int
    /** Cuatro vértices de tira de triángulos, cada uno (x, y, u, v). Reutilizado en cada dibujo. */
    private val vertices: FloatBuffer = ByteBuffer.allocateDirect(VERTEX_FLOATS * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    init {
        program = GlPrograms.build(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha")

        // Un bitmap cada vez: el pico de memoria es el del texto más grande, no la suma de todos.
        for (overlay in overlays) {
            if (overlay.text.isEmpty()) continue
            val bitmap = TextOverlayRasterizer.rasterize(overlay, outWidth, outHeight)
            try {
                val texture = uploadTexture(bitmap)
                // El cuadrilátero de NDC mide 2 unidades para outWidth/outHeight px: media anchura = px / out.
                entries += Entry(
                    overlay = overlay,
                    texture = texture,
                    halfWidth = bitmap.width.toFloat() / outWidth,
                    halfHeight = bitmap.height.toFloat() / outHeight,
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    /** Dibuja sobre el fotograma actual los textos activos en [timelineMs]. */
    fun draw(timelineMs: Long) {
        if (entries.none { it.overlay.isActiveAt(timelineMs) }) return
        GLES20.glEnable(GLES20.GL_BLEND)
        // Bitmap premultiplicado: el color ya viene multiplicado por su alfa.
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        for (entry in entries) {
            if (!entry.overlay.isActiveAt(timelineMs)) continue
            writeQuad(entry)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, entry.texture)
            GLES20.glUniform1f(uAlpha, entry.overlay.opacity)
            vertices.position(0)
            GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertices)
            vertices.position(2)
            GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertices)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTexCoord)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    /** Libera texturas y shader. Debe llamarse con el contexto GL actual. */
    fun release() {
        for (entry in entries) GLES20.glDeleteTextures(1, intArrayOf(entry.texture), 0)
        entries.clear()
        if (program != 0) GLES20.glDeleteProgram(program)
    }

    private fun writeQuad(entry: Entry) {
        // Centro en NDC: x de -1 (izquierda) a 1 (derecha); y de 1 (arriba) a -1 (abajo).
        val cx = entry.overlay.centerX * 2f - 1f
        val cy = 1f - entry.overlay.centerY * 2f
        val hw = entry.halfWidth
        val hh = entry.halfHeight
        // Textura: la fila 0 del bitmap (arriba) es v = 0.
        vertices.clear()
        vertices.put(
            floatArrayOf(
                cx - hw, cy - hh, 0f, 1f,
                cx + hw, cy - hh, 1f, 1f,
                cx - hw, cy + hh, 0f, 0f,
                cx + hw, cy + hh, 1f, 0f,
            ),
        )
    }

    private fun uploadTexture(bitmap: Bitmap): Int {
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        return tex[0]
    }

    private companion object {
        const val VERTEX_FLOATS = 16
        const val STRIDE_BYTES = 16

        const val VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
        """

        const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D sTexture;
            uniform float uAlpha;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord) * uAlpha;
            }
        """
    }
}
