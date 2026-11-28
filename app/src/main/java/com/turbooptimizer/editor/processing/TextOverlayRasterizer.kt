package com.turbooptimizer.editor.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.turbooptimizer.editor.model.TextOverlay
import kotlin.math.ceil

/**
 * Dibuja un [TextOverlay] en un mapa de bits a la resolución exacta de salida (1 px = 1 px de vídeo).
 * El bitmap solo ocupa el texto y su fondo, así que pesa poco; quien lo llama lo libera tras subirlo a la GPU.
 *
 * El resultado está premultiplicado (así lo guarda Canvas); [TextOverlayLayer] mezcla con ese criterio.
 */
internal object TextOverlayRasterizer {

    /** Lado máximo admitido por la textura. Los dispositivos actuales soportan al menos 4096 px. */
    const val MAX_TEXTURE_SIDE = 4096

    fun rasterize(overlay: TextOverlay, outWidth: Int, outHeight: Int): Bitmap {
        val textSize = overlay.sizeFraction * outHeight
        val pad = textSize * TextOverlay.PADDING_EM
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = overlay.colorArgb
            this.textSize = textSize
            typeface = Typeface.create(overlay.font.family, styleOf(overlay))
        }

        // Primero se envuelve al ancho máximo; después se rehace con el ancho real del texto para que la
        // alineación centrada quede pegada al bitmap (sin márgenes sobrantes a un lado).
        val maxWidth = (outWidth * TextOverlay.MAX_LINE_WIDTH_RATIO - 2 * pad).toInt().coerceAtLeast(1)
        val wrapped = buildLayout(overlay.text, paint, maxWidth)
        val widest = (0 until wrapped.lineCount).maxOfOrNull { wrapped.getLineWidth(it) } ?: 0f
        val layout = buildLayout(overlay.text, paint, ceil(widest).toInt().coerceAtLeast(1))

        val width = ceil(layout.width + 2 * pad).toInt().coerceAtLeast(1)
        val height = ceil(layout.height + 2 * pad).toInt().coerceAtLeast(1)
        check(width <= MAX_TEXTURE_SIDE && height <= MAX_TEXTURE_SIDE) {
            "El texto es demasiado grande para esta resolución: acórtalo o reduce su tamaño"
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        overlay.backgroundArgb?.let { background ->
            val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background }
            val corner = textSize * TextOverlay.CORNER_EM
            canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), corner, corner, backgroundPaint)
        }
        canvas.save()
        canvas.translate(pad, pad)
        layout.draw(canvas)
        canvas.restore()
        return bitmap
    }

    private fun buildLayout(text: CharSequence, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()

    private fun styleOf(overlay: TextOverlay): Int = when {
        overlay.bold && overlay.italic -> Typeface.BOLD_ITALIC
        overlay.bold -> Typeface.BOLD
        overlay.italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }
}
