package com.turbooptimizer.editor.processing

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.view.Surface
import com.turbooptimizer.editor.model.ClipVisual
import com.turbooptimizer.editor.model.TextOverlay
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Etapa de render por GPU (EGL + OpenGL ES 2.0).
 *
 * El decodificador entrega cada fotograma a una [SurfaceTexture] (sin copias en CPU). Aquí se aplican
 * giro, volteo y recorte del clip, se encaja (letterbox, sin deformar) en la salida y se aplican los
 * filtros de color. Todas las llamadas EGL/GL deben hacerse desde el mismo hilo.
 */
internal class GlFrameRenderer(
    private val outWidth: Int,
    private val outHeight: Int,
    encoderSurface: Surface,
    textOverlays: List<TextOverlay> = emptyList(),
) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var texId = 0
    private var uScale = 0
    private var uTexMatrix = 0
    private var uOrient = 0
    private var uCropMin = 0
    private var uCropSize = 0
    private var uBrightness = 0
    private var uContrast = 0
    private var uSaturation = 0
    private var aPosition = 0
    private var aTexCoord = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var textLayer: TextOverlayLayer? = null
    private val texMatrix = FloatArray(16)
    private val positions: FloatBuffer = floatBuffer(QUAD_POSITIONS)
    private val texCoords: FloatBuffer = floatBuffer(QUAD_TEX_COORDS)

    private val frameLock = ReentrantLock()
    private val frameArrived = frameLock.newCondition()
    private var frameAvailable = false

    /** Superficie que el decodificador usa como salida. */
    lateinit var decoderSurface: Surface
        private set

    init {
        try {
            setupEgl(encoderSurface)
            setupGl()
            if (textOverlays.isNotEmpty()) textLayer = TextOverlayLayer(outWidth, outHeight, textOverlays)
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    private fun setupEgl(encoderSurface: Surface) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "EGL no disponible" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "No se pudo inicializar EGL" }

        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            // Necesario para que la configuración sea compatible con la superficie del codificador.
            EGLExt.EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "Sin configuración EGL compatible con el codificador"
        }
        val config = checkNotNull(configs[0])
        eglContext = EGL14.eglCreateContext(
            eglDisplay, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "No se pudo crear el contexto OpenGL ES" }
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, encoderSurface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "No se pudo crear la superficie de codificación" }
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent falló" }
    }

    private fun setupGl() {
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        texId = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val texture = SurfaceTexture(texId)
        texture.setOnFrameAvailableListener {
            frameLock.withLock {
                frameAvailable = true
                frameArrived.signalAll()
            }
        }
        surfaceTexture = texture
        decoderSurface = Surface(texture)

        program = GlPrograms.build(VERTEX_SHADER, FRAGMENT_SHADER)
        uScale = GLES20.glGetUniformLocation(program, "uScale")
        uTexMatrix = GLES20.glGetUniformLocation(program, "uTexMatrix")
        uOrient = GLES20.glGetUniformLocation(program, "uOrient")
        uCropMin = GLES20.glGetUniformLocation(program, "uCropMin")
        uCropSize = GLES20.glGetUniformLocation(program, "uCropSize")
        uBrightness = GLES20.glGetUniformLocation(program, "uBrightness")
        uContrast = GLES20.glGetUniformLocation(program, "uContrast")
        uSaturation = GLES20.glGetUniformLocation(program, "uSaturation")
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
        GLES20.glViewport(0, 0, outWidth, outHeight)
    }

    /**
     * Espera a que el decodificador haya entregado el fotograma que acaba de liberar.
     * Devuelve false si no llegó dentro de [timeoutMs] (el llamador decide si reintentar).
     */
    fun awaitFrame(timeoutMs: Long): Boolean = frameLock.withLock {
        if (!frameAvailable) frameArrived.await(timeoutMs, TimeUnit.MILLISECONDS)
        val arrived = frameAvailable
        frameAvailable = false
        arrived
    }

    /**
     * Dibuja el último fotograma recibido con las transformaciones y filtros de [visual], superpone los
     * textos activos en [timelineMs] de la línea de tiempo y lo entrega al codificador con la marca
     * de tiempo [presentationNs].
     */
    fun drawFrame(visual: ClipVisual, sourceWidth: Int, sourceHeight: Int, presentationNs: Long, timelineMs: Long) {
        val texture = checkNotNull(surfaceTexture) { "Renderer liberado" }
        texture.updateTexImage()
        texture.getTransformMatrix(texMatrix) // incluye la rotación que trae el contenedor

        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)

        // Letterbox: encaja lo que se ve (tras girar y recortar) dentro de la salida sin deformarlo.
        val srcAspect = ClipGeometry.displayAspect(sourceWidth, sourceHeight, visual)
        val outAspect = outWidth.toFloat() / outHeight
        val scaleX: Float
        val scaleY: Float
        if (srcAspect > outAspect) {
            scaleX = 1f
            scaleY = outAspect / srcAspect
        } else {
            scaleX = srcAspect / outAspect
            scaleY = 1f
        }
        val crop = visual.crop
        GLES20.glUniform2f(uScale, scaleX, scaleY)
        GLES20.glUniformMatrix2fv(uOrient, 1, false, ClipGeometry.orientMatrix(visual), 0)
        GLES20.glUniform2f(uCropMin, crop?.left ?: 0f, crop?.top ?: 0f)
        GLES20.glUniform2f(uCropSize, (crop?.right ?: 1f) - (crop?.left ?: 0f), (crop?.bottom ?: 1f) - (crop?.top ?: 0f))
        GLES20.glUniform1f(uBrightness, visual.brightness)
        GLES20.glUniform1f(uContrast, visual.contrast)
        GLES20.glUniform1f(uSaturation, visual.saturation)
        GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, texMatrix, 0)

        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, positions)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, texCoords)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        textLayer?.draw(timelineMs)

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationNs)
        check(EGL14.eglSwapBuffers(eglDisplay, eglSurface)) { "eglSwapBuffers falló" }
    }

    fun release() {
        runCatching { surfaceTexture?.setOnFrameAvailableListener(null) }
        if (::decoderSurface.isInitialized) runCatching { decoderSurface.release() }
        runCatching { surfaceTexture?.release() }
        surfaceTexture = null

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
                textLayer?.release()
                if (program != 0) GLES20.glDeleteProgram(program)
                if (texId != 0) GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
            }
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        textLayer = null
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
        program = 0
        texId = 0
    }

    private companion object {
        val QUAD_POSITIONS = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val QUAD_TEX_COORDS = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)

        const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uTexMatrix;
            uniform vec2 uScale;
            uniform mat2 uOrient;
            uniform vec2 uCropMin;
            uniform vec2 uCropSize;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPosition.xy * uScale, 0.0, 1.0);
                // Giro/volteo alrededor del centro, luego recorte, luego la matriz del SurfaceTexture.
                vec2 s = uOrient * (aTexCoord.xy - 0.5) + 0.5;
                s = uCropMin + s * uCropSize;
                vTexCoord = (uTexMatrix * vec4(s, 0.0, 1.0)).xy;
            }
        """

        const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            uniform float uBrightness;
            uniform float uContrast;
            uniform float uSaturation;

            // Filtros de color: brillo, contraste y saturación. Añade aquí más efectos
            // (LUT, desenfoque, transiciones…) sin tocar el resto del pipeline.
            vec4 applyEffects(vec4 color) {
                vec3 rgb = color.rgb + uBrightness;
                rgb = (rgb - 0.5) * uContrast + 0.5;
                float lum = dot(rgb, vec3(0.299, 0.587, 0.114));
                rgb = mix(vec3(lum), rgb, uSaturation);
                return vec4(clamp(rgb, 0.0, 1.0), color.a);
            }

            void main() {
                gl_FragColor = applyEffects(texture2D(sTexture, vTexCoord));
            }
        """

        fun floatBuffer(values: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(values)
                position(0)
            }
    }
}
