package com.turbooptimizer.editor.export

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.FileDescriptor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Archivo de salida en MediaStore, en Descargas/TurboOptimizer (no requiere permisos desde Android 10).
 * Queda "pendiente" hasta terminar; si la exportación falla o se cancela, [finish] lo elimina.
 */
class ExportTarget private constructor(
    private val resolver: ContentResolver,
    private val uri: Uri,
    val displayName: String,
    private val pfd: ParcelFileDescriptor,
) {
    val fileDescriptor: FileDescriptor get() = pfd.fileDescriptor

    fun finish(success: Boolean) {
        runCatching { pfd.close() }
        runCatching {
            if (success) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } else {
                resolver.delete(uri, null, null)
            }
        }
    }

    companion object {
        fun create(context: Context, suffix: String = ""): ExportTarget {
            val name = "TurboEdit_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + suffix + ".mp4"
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/TurboOptimizer")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: error("No se pudo crear el archivo de salida en Descargas")
            val pfd = resolver.openFileDescriptor(uri, "rw") ?: run {
                resolver.delete(uri, null, null)
                error("No se pudo abrir el archivo de salida")
            }
            return ExportTarget(resolver, uri, name, pfd)
        }
    }
}
