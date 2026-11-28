package com.turbooptimizer.editor.model

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fuente de vídeo importada. Solo guarda la referencia (URI) y metadatos: el contenido
 * nunca se carga completo en memoria; se lee en streaming durante la reproducción y la exportación.
 */
data class MediaSource(
    val uri: String,
    val name: String,
    val durationMs: Long,
    /** Ancho/alto de presentación (con la rotación del contenedor ya aplicada). */
    val displayWidth: Int,
    val displayHeight: Int,
    val hasAudio: Boolean,
)

/** Tramo [inMs, outMs) de una fuente, con sus propiedades de edición. */
data class Clip(
    val id: String,
    val source: MediaSource,
    val inMs: Long,
    val outMs: Long,
    /** Ganancia lineal del audio: 1 = original, 0 = silencio, máximo 2. */
    val volume: Float = 1f,
    /** Transformación y filtros de vídeo aplicados en la GPU durante la exportación. */
    val visual: ClipVisual = ClipVisual(),
) {
    val durationMs: Long get() = outMs - inMs
}

/** Recorte en coordenadas normalizadas (0..1) sobre la imagen ya girada y volteada. */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Transformaciones y filtros de un clip. Valores por defecto = sin cambios. */
data class ClipVisual(
    /** Giros de 90° en sentido horario (0..3), además de la rotación que trae el archivo. */
    val quarterTurns: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val crop: CropRect? = null,
    /** Brillo en -1..1 (0 = sin cambio). */
    val brightness: Float = 0f,
    /** Contraste 0..2 (1 = sin cambio). */
    val contrast: Float = 1f,
    /** Saturación 0..2 (1 = sin cambio, 0 = escala de grises). */
    val saturation: Float = 1f,
) {
    val hasFilters: Boolean get() = brightness != 0f || contrast != 1f || saturation != 1f
}

/** Calidad de exportación: multiplica el bitrate base (0,1 bit/píxel/fotograma). */
enum class ExportQuality(val label: String, val factor: Float) {
    LOW("Baja", 0.6f),
    MEDIUM("Media", 1f),
    HIGH("Alta", 1.6f),
}

/** Estado del proyecto: lista ordenada de clips. Inmutable; las ediciones producen un proyecto nuevo. */
data class VideoProject(
    val name: String = "Proyecto",
    val clips: List<Clip> = emptyList(),
    /** Textos superpuestos. Sus tiempos son de la línea de tiempo completa, no de cada clip. */
    val textOverlays: List<TextOverlay> = emptyList(),
) {
    val durationMs: Long get() = clips.sumOf { it.durationMs }
}

/** Tipografías del texto. [family] es el nombre de familia que entienden Android (Typeface) y Compose. */
enum class TextFont(val label: String, val family: String) {
    SANS("Sans", "sans-serif"),
    SERIF("Serif", "serif"),
    MONO("Monoespaciada", "monospace"),
    CURSIVE("Cursiva", "cursive"),
}

/**
 * Texto superpuesto al vídeo. Se dibuja igual en la vista previa (Compose) y en la exportación (GPU).
 *
 * - [startMs]/[endMs]: intervalo [inicio, fin) en la línea de tiempo del proyecto.
 * - [centerX]/[centerY]: centro del texto en la imagen de salida, normalizado (0..1, origen arriba-izquierda).
 * - [sizeFraction]: altura de la letra como fracción de la altura de la imagen (independiente de la resolución).
 * - [backgroundArgb]: color del fondo; su canal alfa es la transparencia del fondo. null = sin fondo.
 * - [opacity]: opacidad global del texto y de su fondo.
 */
data class TextOverlay(
    val id: String,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val font: TextFont = TextFont.SANS,
    val sizeFraction: Float = DEFAULT_SIZE,
    val colorArgb: Int = WHITE,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val backgroundArgb: Int? = null,
    val opacity: Float = 1f,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.85f,
) {
    val durationMs: Long get() = endMs - startMs

    fun isActiveAt(timelineMs: Long): Boolean = timelineMs >= startMs && timelineMs < endMs

    /** Versión válida de este texto: rangos y tamaños acotados, duración mínima. */
    fun normalized(): TextOverlay {
        val start = startMs.coerceAtLeast(0L)
        return copy(
            text = text.take(MAX_TEXT_LENGTH),
            startMs = start,
            endMs = endMs.coerceAtLeast(start + MIN_DURATION_MS),
            sizeFraction = sizeFraction.coerceIn(MIN_SIZE, MAX_SIZE),
            opacity = opacity.coerceIn(0f, 1f),
            centerX = centerX.coerceIn(0f, 1f),
            centerY = centerY.coerceIn(0f, 1f),
        )
    }

    /**
     * Parte del texto que cae dentro de la ventana [windowStart, windowEnd) del proyecto, con los tiempos
     * desplazados para que la ventana empiece en 0. null si no se solapa. Se usa al exportar por clip.
     */
    fun rebasedTo(windowStart: Long, windowEnd: Long): TextOverlay? {
        val from = maxOf(startMs, windowStart)
        val to = minOf(endMs, windowEnd)
        if (to <= from) return null
        return copy(startMs = from - windowStart, endMs = to - windowStart)
    }

    companion object {
        const val MAX_TEXT_LENGTH = 120
        const val MIN_SIZE = 0.02f
        const val MAX_SIZE = 0.2f
        const val DEFAULT_SIZE = 0.06f
        const val MIN_DURATION_MS = 300L
        const val DEFAULT_DURATION_MS = 3_000L
        const val WHITE = -0x1 // 0xFFFFFFFF
        /** Relleno del fondo y radio de esquinas, en fracción del tamaño de letra. Compartido por preview y export. */
        const val PADDING_EM = 0.25f
        const val CORNER_EM = 0.15f
        /** Ancho máximo de una línea de texto, en fracción del ancho de la imagen. */
        const val MAX_LINE_WIDTH_RATIO = 0.9f
    }
}

/** Calidad de salida. El lado corto se limita a [shortSide] (0 = sin escalar). */
enum class ExportPreset(val label: String, val shortSide: Int) {
    ORIGINAL("Original", 0),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480);

    /** Dimensiones de salida: proporción conservada y pares (requisito de los codificadores H.264). */
    fun outputSize(srcWidth: Int, srcHeight: Int): Pair<Int, Int> {
        val shortSrc = min(srcWidth, srcHeight)
        val scale = if (shortSide > 0 && shortSrc > shortSide) shortSide.toDouble() / shortSrc else 1.0
        return even(srcWidth * scale) to even(srcHeight * scale)
    }

    private fun even(value: Double): Int = (value.roundToInt() / 2 * 2).coerceAtLeast(2)
}

sealed interface ExportResult {
    data class Success(val fileName: String) : ExportResult
    data class Failed(val reason: String) : ExportResult
}
