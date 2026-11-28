package com.turbooptimizer.editor.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.turbooptimizer.editor.model.MediaSource

/** Lee los metadatos de un vídeo sin decodificarlo (no carga el contenido). */
object MediaProbe {

    fun probe(context: Context, uri: Uri): MediaSource {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            check(hasVideo && duration > 0 && width > 0 && height > 0) { "El archivo no contiene vídeo reproducible" }

            // Con rotación de 90º/270º el ancho y el alto de presentación se intercambian.
            val rotated = rotation == 90 || rotation == 270
            return MediaSource(
                uri = uri.toString(),
                name = displayName(context, uri),
                durationMs = duration,
                displayWidth = if (rotated) height else width,
                displayHeight = if (rotated) width else height,
                hasAudio = hasAudio,
            )
        } finally {
            retriever.release()
        }
    }

    private fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "Vídeo"
}
