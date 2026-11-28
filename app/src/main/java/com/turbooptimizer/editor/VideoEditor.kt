package com.turbooptimizer.editor

import android.content.Context
import android.net.Uri
import com.turbooptimizer.editor.export.VideoExporter
import com.turbooptimizer.editor.media.MediaProbe
import com.turbooptimizer.editor.model.ExportPreset
import com.turbooptimizer.editor.model.ExportQuality
import com.turbooptimizer.editor.model.ExportResult
import com.turbooptimizer.editor.model.MediaSource
import com.turbooptimizer.editor.model.VideoProject
import com.turbooptimizer.editor.timeline.EditCommand
import com.turbooptimizer.editor.timeline.VideoTimeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Fachada del motor de edición para la capa de UI: estado del proyecto, historial de deshacer/rehacer
 * y exportación. No contiene nada de Compose; la UI solo observa [project] y envía [EditCommand].
 */
class VideoEditor(private val context: Context) {

    data class HistoryState(val canUndo: Boolean = false, val canRedo: Boolean = false)

    private val _project = MutableStateFlow(VideoProject())
    val project: StateFlow<VideoProject> = _project.asStateFlow()

    private val undoStack = ArrayDeque<VideoProject>()
    private val redoStack = ArrayDeque<VideoProject>()
    private val _history = MutableStateFlow(HistoryState())
    val history: StateFlow<HistoryState> = _history.asStateFlow()

    /** Clave de la última edición agrupable (p. ej. teclear en un texto), o null si la última no lo es. */
    private var coalesceKey: String? = null

    /**
     * Aplica un comando. Si no cambia nada, no entra en el historial.
     * Con [coalesceKey], las ediciones consecutivas con la misma clave comparten una única entrada de
     * deshacer (así teclear un texto no llena el historial letra a letra).
     */
    fun execute(command: EditCommand, coalesceKey: String? = null) {
        val current = _project.value
        val next = VideoTimeline.applyCommand(current, command) { UUID.randomUUID().toString() }
        if (next === current) return
        val continuesPrevious = coalesceKey != null && coalesceKey == this.coalesceKey
        this.coalesceKey = coalesceKey
        if (!continuesPrevious) {
            undoStack.addLast(current)
            if (undoStack.size > HISTORY_LIMIT) undoStack.removeFirst()
            redoStack.clear()
            publishHistory()
        }
        _project.value = next
    }

    fun undo() {
        coalesceKey = null
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_project.value)
        _project.value = previous
        publishHistory()
    }

    fun redo() {
        coalesceKey = null
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_project.value)
        _project.value = next
        publishHistory()
    }

    /** Lee los metadatos de un vídeo importado (no decodifica el contenido). */
    suspend fun probe(uri: Uri): MediaSource = withContext(Dispatchers.IO) { MediaProbe.probe(context, uri) }

    /** Exporta una instantánea del proyecto. Cancelar la corrutina llamante cancela la exportación. */
    suspend fun export(
        preset: ExportPreset,
        onProgress: (Float) -> Unit,
        fps: Int,
        quality: ExportQuality,
    ): ExportResult = VideoExporter(context).export(_project.value, preset, onProgress, fps = fps, quality = quality)

    /** Exporta cada clip como archivo independiente (modo "dividir en partes"). */
    suspend fun exportEachClip(
        preset: ExportPreset,
        onProgress: (Float) -> Unit,
        fps: Int,
        quality: ExportQuality,
    ): ExportResult = VideoExporter(context).exportEachClip(_project.value, preset, onProgress, fps, quality)

    private fun publishHistory() {
        _history.value = HistoryState(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
    }

    private companion object {
        const val HISTORY_LIMIT = 100
    }
}
