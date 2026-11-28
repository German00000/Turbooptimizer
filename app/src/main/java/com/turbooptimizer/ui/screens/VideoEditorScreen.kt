package com.turbooptimizer.ui.screens

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.turbooptimizer.editor.VideoEditor
import com.turbooptimizer.editor.media.DeviceProfile
import com.turbooptimizer.editor.media.EditorCodecs
import com.turbooptimizer.editor.model.Clip
import com.turbooptimizer.editor.model.ClipVisual
import com.turbooptimizer.editor.model.ExportPreset
import com.turbooptimizer.editor.model.ExportQuality
import com.turbooptimizer.editor.model.ExportResult
import com.turbooptimizer.editor.model.MediaSource
import com.turbooptimizer.editor.model.TextOverlay
import com.turbooptimizer.editor.model.VideoProject
import com.turbooptimizer.editor.player.VideoPlayer
import com.turbooptimizer.editor.processing.ClipGeometry
import com.turbooptimizer.editor.timeline.EditCommand
import com.turbooptimizer.editor.timeline.VideoTimeline
import com.turbooptimizer.ui.components.ClipStrip
import com.turbooptimizer.ui.components.SectionCard
import com.turbooptimizer.ui.components.TurboScaffold
import com.turbooptimizer.ui.components.formatClock
import com.turbooptimizer.ui.components.list
import com.turbooptimizer.ui.navigation.turboViewModel
import com.turbooptimizer.ui.theme.TurboColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Estado de la exportación visible en la pantalla. */
data class ExportUiState(
    val running: Boolean = false,
    val progress: Float = 0f,
    val result: ExportResult? = null,
)

/** Cómo se exporta la línea de tiempo: todo unido en un archivo, o un archivo por clip. */
enum class ExportMode(val label: String) {
    JOIN("Unir en un archivo"),
    PER_CLIP("Un archivo por clip"),
}

/** Marcas de corte sobre un clip concreto (ms relativos al inicio del clip). */
data class CutMarks(val clipId: String, val inMs: Long? = null, val outMs: Long? = null)

/**
 * ViewModel del editor: traduce acciones de la UI en comandos del motor ([VideoEditor]) y coordina
 * la vista previa. El motor no conoce Compose; este ViewModel no conoce MediaCodec.
 */
class VideoEditorViewModel(app: Application) : ViewModel() {
    private val editor = VideoEditor(app)
    private val player = VideoPlayer(app)

    /** En gama baja se usa 720p por defecto y miniaturas más pequeñas. */
    val lowRam: Boolean = DeviceProfile.isLowRam(app)
    val defaultPreset: ExportPreset = DeviceProfile.defaultPreset(app)

    val project: StateFlow<VideoProject> = editor.project
    val history: StateFlow<VideoEditor.HistoryState> = editor.history

    private val selectedId = MutableStateFlow<String?>(null)
    val selectedIdFlow: StateFlow<String?> = selectedId.asStateFlow()

    /** Clip seleccionado, o null si ya no existe (p. ej. tras deshacer). */
    val selectedClip: StateFlow<Clip?> = combine(editor.project, selectedId) { p, id ->
        p.clips.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Posición del cabezal dentro del clip seleccionado (ms desde su inicio). */
    private val _playhead = MutableStateFlow(0L)
    val playhead: StateFlow<Long> = _playhead.asStateFlow()

    /** Instante actual en la línea de tiempo completa: inicio del clip seleccionado + cabezal. */
    val timelinePlayhead: StateFlow<Long> = combine(editor.project, selectedId, _playhead) { p, id, local ->
        val index = p.clips.indexOfFirst { it.id == id }
        if (index < 0) 0L else VideoTimeline.startOf(p.clips, index) + local
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    private val _selectedTextId = MutableStateFlow<String?>(null)
    /** Texto que se está editando (null = ninguno). */
    val selectedTextId: StateFlow<String?> = _selectedTextId.asStateFlow()

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _marks = MutableStateFlow<CutMarks?>(null)
    val marks: StateFlow<CutMarks?> = _marks.asStateFlow()

    private val _exportMode = MutableStateFlow(ExportMode.JOIN)
    val exportMode: StateFlow<ExportMode> = _exportMode.asStateFlow()

    private val _export = MutableStateFlow(ExportUiState())
    val export: StateFlow<ExportUiState> = _export.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var loadedUri: String? = null
    private var playJob: Job? = null
    private var exportJob: Job? = null

    init {
        viewModelScope.launch { selectedClip.collect { syncPlayer(it) } }
    }

    // ---------------- Importación y selección ----------------

    /**
     * Importa varios vídeos (unir). Solo se leen metadatos, uno a uno: la memoria no crece con el número
     * de archivos, y los que fallan no bloquean al resto.
     */
    fun importClips(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val sources = mutableListOf<MediaSource>()
                var failed = 0
                for (uri in uris) {
                    try {
                        sources += editor.probe(uri)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        failed++
                    }
                }
                if (sources.isNotEmpty()) {
                    val firstNew = editor.project.value.clips.size
                    editor.execute(EditCommand.AppendAll(sources))
                    select(editor.project.value.clips[firstNew].id)
                }
                if (failed > 0) _message.value = "$failed archivo(s) no se pudieron importar"
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _message.value = "No se pudo importar: ${t.message ?: "formato no compatible"}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun select(clipId: String) {
        pause()
        selectedId.value = clipId
        _playhead.value = 0L
    }

    // ---------------- Reproducción ----------------

    fun attachDisplay(holder: SurfaceHolder?) = player.attachDisplay(holder)

    fun togglePlay() = if (_playing.value) pause() else play()

    fun scrub(localMs: Long) {
        pause()
        val clip = selectedClip.value ?: return
        _playhead.value = localMs.coerceIn(0L, clip.durationMs)
        player.seekTo(clip.inMs + _playhead.value)
    }

    /** Avanza (o retrocede si es negativo) [deltaMs] dentro del clip seleccionado. */
    fun skip(deltaMs: Long) = scrub(_playhead.value + deltaMs)

    fun pause() {
        playJob?.cancel()
        playJob = null
        player.pause()
        _playing.value = false
    }

    private fun play() {
        val clip = selectedClip.value ?: return
        if (!player.isReady) return
        if (_playhead.value >= clip.durationMs - END_TOLERANCE_MS) _playhead.value = 0L
        player.seekTo(clip.inMs + _playhead.value)
        player.play()
        _playing.value = true
        playJob = viewModelScope.launch {
            while (true) {
                delay(PLAYHEAD_TICK_MS)
                val current = selectedClip.value ?: break
                val local = (player.positionMs() - current.inMs).coerceAtLeast(0L)
                _playhead.value = local
                if (local >= current.durationMs) {
                    pause() // se detiene al llegar al punto de salida del recorte
                    break
                }
            }
        }
    }

    /** Carga la fuente del clip seleccionado en el reproductor (solo si cambia el archivo). */
    private fun syncPlayer(clip: Clip?) {
        if (clip == null) {
            pause()
            player.release()
            loadedUri = null
            _playhead.value = 0L
            return
        }
        _playhead.value = _playhead.value.coerceIn(0L, clip.durationMs)
        if (clip.source.uri == loadedUri) return
        loadedUri = clip.source.uri
        pause()
        player.load(
            uri = Uri.parse(clip.source.uri),
            onReady = { player.seekTo(clip.inMs + _playhead.value) },
            onError = { _message.value = "No se puede reproducir «${clip.source.name}»" },
        )
    }

    // ---------------- Textos ----------------

    /** Añade un texto en el instante actual (con duración por defecto, sin pasar del final) y lo selecciona. */
    fun addText() {
        val total = editor.project.value.durationMs
        if (total <= 0L) return
        val start = min(timelinePlayhead.value, max(0L, total - TextOverlay.MIN_DURATION_MS))
        val end = min(start + TextOverlay.DEFAULT_DURATION_MS, total).coerceAtLeast(start + TextOverlay.MIN_DURATION_MS)
        pause()
        editor.execute(EditCommand.AddText(TextOverlay(id = "", text = "Texto", startMs = start, endMs = end)))
        _selectedTextId.value = editor.project.value.textOverlays.lastOrNull()?.id
    }

    fun selectText(id: String?) {
        _selectedTextId.value = id
    }

    /**
     * Cambia un texto existente. Con [coalesceKey], las ediciones seguidas con la misma clave (teclear)
     * forman una única entrada de deshacer.
     */
    fun editText(id: String, coalesceKey: String? = null, change: (TextOverlay) -> TextOverlay) {
        val current = editor.project.value.textOverlays.firstOrNull { it.id == id } ?: return
        editor.execute(EditCommand.UpdateText(change(current)), coalesceKey)
    }

    /** Fija inicio y fin (ms de la línea de tiempo), acotados a la duración del vídeo. */
    fun setTextTiming(id: String, startMs: Long, endMs: Long) {
        val total = editor.project.value.durationMs.coerceAtLeast(0L)
        val start = startMs.coerceIn(0L, total)
        val end = endMs.coerceIn(start, total)
        editText(id) { it.copy(startMs = start, endMs = end) }
    }

    fun removeText(id: String) {
        editor.execute(EditCommand.RemoveText(id))
        if (_selectedTextId.value == id) _selectedTextId.value = null
    }

    // ---------------- Edición ----------------

    fun trimSelected(inMs: Long, outMs: Long) = editSelected { EditCommand.Trim(it, inMs, outMs) }

    fun setVolumeSelected(volume: Float) = editSelected { EditCommand.SetVolume(it, volume) }

    /** Parte el clip seleccionado en la posición del cabezal. */
    fun splitAtPlayhead() = editSelected { EditCommand.Split(it, _playhead.value) }

    /** Divide el clip seleccionado en [parts] trozos iguales. */
    fun splitEvenly(parts: Int) = editSelected { EditCommand.SplitEvenly(it, parts) }

    fun duplicateSelected() = editSelected { EditCommand.Duplicate(it) }

    fun markIn() = setMark { it.copy(inMs = _playhead.value) }

    fun markOut() = setMark { it.copy(outMs = _playhead.value) }

    fun clearMarks() {
        _marks.value = null
    }

    /** Elimina el tramo entre las dos marcas. Tras cortar, la selección queda en el trozo que ocupa ese sitio. */
    fun cutMarked() {
        val index = indexOfSelected()
        val clip = selectedClip.value ?: return
        val marks = _marks.value?.takeIf { it.clipId == clip.id } ?: return
        val start = marks.inMs ?: return
        val end = marks.outMs ?: return
        if (abs(end - start) < VideoTimeline.MIN_CLIP_MS) return
        pause()
        editor.execute(EditCommand.CutRange(index, min(start, end), max(start, end)))
        _marks.value = null
        val clips = editor.project.value.clips
        selectedId.value = clips.getOrNull(index)?.id ?: clips.lastOrNull()?.id
        _playhead.value = 0L
    }

    private fun setMark(change: (CutMarks) -> CutMarks) {
        val clip = selectedClip.value ?: return
        val current = _marks.value?.takeIf { it.clipId == clip.id } ?: CutMarks(clip.id)
        _marks.value = change(current)
    }

    fun moveSelected(delta: Int) {
        val from = indexOfSelected()
        if (from < 0) return
        editor.execute(EditCommand.Move(from, from + delta))
    }

    fun removeSelected() {
        val index = indexOfSelected()
        if (index < 0) return
        pause()
        editor.execute(EditCommand.Remove(index))
        val clips = editor.project.value.clips
        selectedId.value = clips.getOrNull(index)?.id ?: clips.lastOrNull()?.id
        _playhead.value = 0L
    }

    fun undo() {
        pause()
        editor.undo()
    }

    fun redo() {
        pause()
        editor.redo()
    }

    private fun editSelected(command: (index: Int) -> EditCommand) {
        val index = indexOfSelected()
        if (index >= 0) editor.execute(command(index))
    }

    private fun indexOfSelected(): Int {
        val id = selectedId.value ?: return -1
        return editor.project.value.clips.indexOfFirst { it.id == id }
    }

    // ---------------- Exportación ----------------

    fun setExportMode(mode: ExportMode) {
        _exportMode.value = mode
    }

    /** Cambia transformaciones y filtros del clip seleccionado. */
    fun updateVisual(change: (ClipVisual) -> ClipVisual) {
        val clip = selectedClip.value ?: return
        val index = indexOfSelected()
        if (index >= 0) editor.execute(EditCommand.SetVisual(index, change(clip.visual)))
    }

    fun startExport(preset: ExportPreset, fps: Int, quality: ExportQuality) {
        if (exportJob?.isActive == true || editor.project.value.clips.isEmpty()) return
        pause()
        val mode = _exportMode.value
        exportJob = viewModelScope.launch {
            _export.value = ExportUiState(running = true)
            val onProgress: (Float) -> Unit = { fraction -> _export.update { it.copy(progress = fraction) } }
            val result = try {
                when (mode) {
                    ExportMode.JOIN -> editor.export(preset, onProgress, fps, quality)
                    ExportMode.PER_CLIP -> editor.exportEachClip(preset, onProgress, fps, quality)
                }
            } catch (t: Throwable) {
                // Cancelación o fallo: la exportación ya liberó sus recursos y borró el archivo parcial.
                if (t is CancellationException) ExportResult.Failed("Exportación cancelada")
                else ExportResult.Failed(t.message ?: "Error desconocido")
            }
            _export.value = ExportUiState(running = false, progress = 1f, result = result)
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    fun consumeMessage() {
        _message.value = null
    }

    override fun onCleared() {
        player.release()
    }

    private companion object {
        const val PLAYHEAD_TICK_MS = 33L
        const val END_TOLERANCE_MS = 30L
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun VideoEditorScreen(onBack: () -> Unit) {
    val vm = turboViewModel { VideoEditorViewModel(it.app) }
    val project by vm.project.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val selectedId by vm.selectedIdFlow.collectAsStateWithLifecycle()
    val clip by vm.selectedClip.collectAsStateWithLifecycle()
    val playhead by vm.playhead.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val marks by vm.marks.collectAsStateWithLifecycle()
    val exportMode by vm.exportMode.collectAsStateWithLifecycle()
    val export by vm.export.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val timelinePlayhead by vm.timelinePlayhead.collectAsStateWithLifecycle()
    val selectedTextId by vm.selectedTextId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Selección múltiple: unir varios vídeos de una vez.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        uris.forEach { uri ->
            // Permiso de lectura persistente: el vídeo sigue accesible al reabrir el editor.
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        vm.importClips(uris)
    }
    val pickVideos = { picker.launch(arrayOf("video/*")) }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }
    DisposableEffect(Unit) { onDispose { vm.pause() } }

    TurboScaffold(
        title = "Editor de vídeo",
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            IconButton(onClick = vm::undo, enabled = history.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer")
            }
            IconButton(onClick = vm::redo, enabled = history.canRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, "Rehacer")
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = padding.list(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (project.clips.isEmpty()) {
                item { EmptyCard(busy = busy, onImport = pickVideos) }
            } else {
                item { PreviewCard(clip, playing, playhead, timelinePlayhead, project.textOverlays, selectedTextId, vm) }
                item {
                    TimelineCard(
                        project = project,
                        selectedId = selectedId,
                        canEdit = clip != null,
                        canMoveBack = project.clips.indexOfFirst { it.id == selectedId } > 0,
                        canMoveForward = project.clips.indexOfFirst { it.id == selectedId } in 0 until project.clips.lastIndex,
                        busy = busy,
                        vm = vm,
                        onImport = pickVideos,
                    )
                }
                if (project.textOverlays.isNotEmpty()) {
                    item {
                        TextTrackCard(
                            overlays = project.textOverlays,
                            selectedId = selectedTextId,
                            totalMs = project.durationMs,
                            playheadMs = timelinePlayhead,
                            vm = vm,
                        )
                    }
                }
                project.textOverlays.firstOrNull { it.id == selectedTextId }?.let { text ->
                    item { TextEditorCard(text, timelinePlayhead, vm) }
                }
                clip?.let { c ->
                    item { InspectorCard(c, vm) }
                    item { CutCard(c, marks, vm) }
                    item { VisualCard(c, vm) }
                }
            }
            item { ExportCard(project, export, exportMode, vm) }
        }
    }
}

@Composable
private fun EmptyCard(busy: Boolean, onImport: () -> Unit) {
    SectionCard(title = "Importar vídeos", icon = Icons.Default.Movie, accent = TurboColors.Sky) {
        Text(
            "Elige uno o varios vídeos (se unen en el orden elegido). Se leen en streaming y se procesan por tramos: no se cargan completos en memoria.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("Elegir vídeos")
        }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun PreviewCard(
    clip: Clip?,
    playing: Boolean,
    playhead: Long,
    timelineMs: Long,
    overlays: List<TextOverlay>,
    selectedTextId: String?,
    vm: VideoEditorViewModel,
) {
    SectionCard(
        title = clip?.source?.name ?: "Vista previa",
        icon = Icons.Default.PlayArrow,
        accent = TurboColors.Teal,
    ) {
        val ratio = clip?.let { c ->
            (c.source.displayWidth.toFloat() / c.source.displayHeight.coerceAtLeast(1)).coerceIn(0.4f, 2.5f)
        } ?: (16f / 9f)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) = vm.attachDisplay(holder)
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                            override fun surfaceDestroyed(holder: SurfaceHolder) = vm.attachDisplay(null)
                        })
                    }
                },
            )
            // Textos superpuestos: misma posición y tiempos que en la exportación.
            TextOverlaysPreview(overlays, timelineMs, selectedTextId, vm)
        }
        if (clip != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.skip(-SKIP_MS) }) {
                    Icon(Icons.Default.FastRewind, "Retroceder 5 s")
                }
                FilledTonalIconButton(onClick = vm::togglePlay) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pausar" else "Reproducir")
                }
                IconButton(onClick = { vm.skip(SKIP_MS) }) {
                    Icon(Icons.Default.FastForward, "Avanzar 5 s")
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "${formatClock(playhead)} / ${formatClock(clip.durationMs)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Slider(
                value = playhead.toFloat(),
                onValueChange = { vm.scrub(it.toLong()) },
                valueRange = 0f..clip.durationMs.coerceAtLeast(1L).toFloat(),
            )
        }
    }
}

@Composable
private fun TimelineCard(
    project: VideoProject,
    selectedId: String?,
    canEdit: Boolean,
    canMoveBack: Boolean,
    canMoveForward: Boolean,
    busy: Boolean,
    vm: VideoEditorViewModel,
    onImport: () -> Unit,
) {
    SectionCard(
        title = "Línea de tiempo · ${formatClock(project.durationMs)}",
        icon = Icons.Default.Timeline,
        accent = TurboColors.Violet,
    ) {
        ClipStrip(clips = project.clips, selectedId = selectedId, onSelect = vm::select)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onImport, enabled = !busy) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Añadir")
            }
            OutlinedButton(onClick = vm::splitAtPlayhead, enabled = canEdit) {
                Icon(Icons.Default.ContentCut, null); Spacer(Modifier.width(6.dp)); Text("Dividir")
            }
            OutlinedButton(onClick = vm::duplicateSelected, enabled = canEdit) {
                Icon(Icons.Default.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text("Duplicar")
            }
            OutlinedButton(onClick = vm::addText, enabled = canEdit) {
                Icon(Icons.Default.TextFields, null); Spacer(Modifier.width(6.dp)); Text("Texto")
            }
            OutlinedButton(onClick = { vm.moveSelected(-1) }, enabled = canMoveBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null); Spacer(Modifier.width(6.dp)); Text("Antes")
            }
            OutlinedButton(onClick = { vm.moveSelected(1) }, enabled = canMoveForward) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null); Spacer(Modifier.width(6.dp)); Text("Después")
            }
            OutlinedButton(onClick = vm::removeSelected, enabled = canEdit) {
                Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Quitar")
            }
        }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun InspectorCard(clip: Clip, vm: VideoEditorViewModel) {
    val sourceMax = clip.source.durationMs.coerceAtLeast(1L).toFloat()
    // Valores locales mientras se arrastra; se confirman al soltar para no reconstruir el proyecto en cada píxel.
    var range by remember(clip.id, clip.inMs, clip.outMs) {
        mutableStateOf(clip.inMs.toFloat()..clip.outMs.toFloat())
    }
    var volume by remember(clip.id, clip.volume) { mutableFloatStateOf(clip.volume) }

    SectionCard(title = "Recorte y audio", icon = Icons.Default.ContentCut, accent = TurboColors.Amber) {
        Text(
            "Inicio ${formatClock(range.start.toLong())} · Fin ${formatClock(range.endInclusive.toLong())} · " +
                "Duración ${formatClock((range.endInclusive - range.start).toLong())}",
            style = MaterialTheme.typography.bodySmall,
        )
        RangeSlider(
            value = range,
            onValueChange = { range = it },
            valueRange = 0f..sourceMax,
            onValueChangeFinished = { vm.trimSelected(range.start.toLong(), range.endInclusive.toLong()) },
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text("Volumen ${(volume * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
        }
        Slider(
            value = volume,
            onValueChange = { volume = it },
            valueRange = 0f..VideoTimeline.MAX_VOLUME,
            onValueChangeFinished = { vm.setVolumeSelected(volume) },
        )
        if (!clip.source.hasAudio) {
            Text(
                "Este clip no tiene pista de audio: se exportará en silencio.",
                style = MaterialTheme.typography.bodySmall,
                color = TurboColors.Warn,
            )
        }
    }
}

/** Giro, volteo, recorte por proporción y filtros de color del clip seleccionado. */
@Composable
private fun VisualCard(clip: Clip, vm: VideoEditorViewModel) {
    val visual = clip.visual
    val orientedAspect = remember(clip.id, visual.quarterTurns) {
        ClipGeometry.displayAspect(
            clip.source.displayWidth, clip.source.displayHeight, ClipVisual(quarterTurns = visual.quarterTurns),
        )
    }
    var brightness by remember(clip.id, visual.brightness) { mutableFloatStateOf(visual.brightness) }
    var contrast by remember(clip.id, visual.contrast) { mutableFloatStateOf(visual.contrast) }
    var saturation by remember(clip.id, visual.saturation) { mutableFloatStateOf(visual.saturation) }

    SectionCard(title = "Transformar y filtros", icon = Icons.Default.Tune, accent = TurboColors.Violet) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.updateVisual { it.copy(quarterTurns = (it.quarterTurns + 1) % 4) } }) {
                Icon(Icons.AutoMirrored.Filled.RotateRight, null); Spacer(Modifier.width(6.dp)); Text("Girar")
            }
            OutlinedButton(onClick = { vm.updateVisual { it.copy(flipH = !it.flipH) } }) {
                Icon(Icons.Default.Flip, null); Spacer(Modifier.width(6.dp)); Text("Voltear H")
            }
            OutlinedButton(onClick = { vm.updateVisual { it.copy(flipV = !it.flipV) } }) {
                Icon(Icons.Default.Flip, null); Spacer(Modifier.width(6.dp)); Text("Voltear V")
            }
        }
        Text("Recorte", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CROP_PRESETS.forEach { (label, target) ->
                FilterChip(
                    selected = false,
                    onClick = {
                        vm.updateVisual { it.copy(crop = target?.let { t -> ClipGeometry.cropForAspect(orientedAspect, t) }) }
                    },
                    label = { Text(label) },
                )
            }
        }
        Text("Brillo ${(brightness * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = brightness,
            onValueChange = { brightness = it },
            valueRange = -1f..1f,
            onValueChangeFinished = { vm.updateVisual { it.copy(brightness = brightness) } },
        )
        Text("Contraste ${(contrast * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = contrast,
            onValueChange = { contrast = it },
            valueRange = 0f..2f,
            onValueChangeFinished = { vm.updateVisual { it.copy(contrast = contrast) } },
        )
        Text("Saturación ${(saturation * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = saturation,
            onValueChange = { saturation = it },
            valueRange = 0f..2f,
            onValueChangeFinished = { vm.updateVisual { it.copy(saturation = saturation) } },
        )
        Text(
            "Los filtros y transformaciones se aplican al exportar; la vista previa muestra el original.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = {
            vm.updateVisual { ClipVisual() }
            brightness = 0f; contrast = 1f; saturation = 1f
        }) { Text("Restablecer") }
    }
}

/** Recorte por relación de aspecto; null = sin recorte. */
private val CROP_PRESETS: List<Pair<String, Float?>> = listOf(
    "Sin recorte" to null,
    "16:9" to 16f / 9f,
    "9:16" to 9f / 16f,
    "1:1" to 1f,
    "4:3" to 4f / 3f,
)

/** Cortar un tramo entre dos marcas, o dividir el clip en partes iguales. */
@Composable
private fun CutCard(clip: Clip, marks: CutMarks?, vm: VideoEditorViewModel) {
    val current = marks?.takeIf { it.clipId == clip.id }
    val inMs = current?.inMs
    val outMs = current?.outMs
    val canCut = inMs != null && outMs != null && abs(outMs - inMs) >= VideoTimeline.MIN_CLIP_MS
    var parts by rememberSaveable { mutableIntStateOf(2) }

    SectionCard(title = "Cortar y dividir", icon = Icons.Default.ContentCut, accent = TurboColors.Pink) {
        Text(
            "Marca inicio y fin con el cabezal para quitar ese tramo, o divide el clip en partes iguales.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::markIn) {
                Text("Inicio ${inMs?.let { formatClock(it) } ?: "–"}")
            }
            OutlinedButton(onClick = vm::markOut) {
                Text("Fin ${outMs?.let { formatClock(it) } ?: "–"}")
            }
            Button(onClick = vm::cutMarked, enabled = canCut) { Text("Cortar tramo") }
            if (current != null) TextButton(onClick = vm::clearMarks) { Text("Limpiar") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Partes iguales", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { parts = max(MIN_PARTS, parts - 1) }, enabled = parts > MIN_PARTS) {
                Icon(Icons.Default.Remove, "Menos partes")
            }
            Text("$parts", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
            IconButton(onClick = { parts = min(MAX_PARTS, parts + 1) }, enabled = parts < MAX_PARTS) {
                Icon(Icons.Default.Add, "Más partes")
            }
            Button(onClick = { vm.splitEvenly(parts) }) { Text("Dividir") }
        }
    }
}

@Composable
private fun ExportCard(project: VideoProject, ui: ExportUiState, mode: ExportMode, vm: VideoEditorViewModel) {
    var preset by rememberSaveable { mutableStateOf(vm.defaultPreset) }
    var fps by rememberSaveable { mutableIntStateOf(30) }
    var quality by rememberSaveable { mutableStateOf(ExportQuality.MEDIUM) }
    val hardware = remember { EditorCodecs.hasHardwareVideoEncoder() }
    val parts = project.clips.size

    SectionCard(title = "Exportar", icon = Icons.Default.Save, accent = TurboColors.Teal) {
        Text(
            if (project.clips.isEmpty()) "Importa un vídeo para exportar."
            else "$parts clip(s) · ${formatClock(project.durationMs)} · " +
                if (hardware) "codificación H.264 por hardware" else "codificación H.264 por software",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (vm.lowRam) {
            Text(
                "Dispositivo de poca RAM: se procesa por tramos y se exporta a 720p por defecto.",
                style = MaterialTheme.typography.bodySmall,
                color = TurboColors.Warn,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportMode.entries.forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { vm.setExportMode(option) },
                    enabled = !ui.running,
                    label = { Text(option.label) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportPreset.entries.forEach { option ->
                FilterChip(
                    selected = preset == option,
                    onClick = { preset = option },
                    enabled = !ui.running,
                    label = { Text(option.label) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EXPORT_FPS_OPTIONS.forEach { option ->
                FilterChip(
                    selected = fps == option,
                    onClick = { fps = option },
                    enabled = !ui.running,
                    label = { Text("$option FPS") },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportQuality.entries.forEach { option ->
                FilterChip(
                    selected = quality == option,
                    onClick = { quality = option },
                    enabled = !ui.running,
                    label = { Text("Calidad ${option.label.lowercase()}") },
                )
            }
        }
        if (ui.running) {
            LinearProgressIndicator(progress = { ui.progress }, modifier = Modifier.fillMaxWidth())
            Text("Procesando… ${(ui.progress * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = vm::cancelExport) {
                Icon(Icons.Default.Close, null); Spacer(Modifier.width(6.dp)); Text("Cancelar")
            }
        } else {
            val label = when (mode) {
                ExportMode.JOIN -> "Exportar a Movies/TurboOptimizer"
                ExportMode.PER_CLIP -> "Exportar $parts archivo(s)"
            }
            Button(
                onClick = { vm.startExport(preset, fps, quality) },
                enabled = project.clips.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(label) }
        }
        when (val result = ui.result) {
            is ExportResult.Success -> Text("Guardado en Descargas/TurboOptimizer: ${result.fileName}", color = TurboColors.Good)
            is ExportResult.Failed -> Text(result.reason, color = TurboColors.Bad)
            null -> Unit
        }
    }
}

private const val SKIP_MS = 5_000L
private val EXPORT_FPS_OPTIONS = listOf(24, 30, 60)
private const val MIN_PARTS = 2
private const val MAX_PARTS = 10
