package com.turbooptimizer.editor.timeline

import com.turbooptimizer.editor.model.Clip
import com.turbooptimizer.editor.model.ClipVisual
import com.turbooptimizer.editor.model.MediaSource
import com.turbooptimizer.editor.model.TextOverlay
import com.turbooptimizer.editor.model.VideoProject

/** Posición en la línea de tiempo: índice del clip y desplazamiento (ms) dentro de él. */
data class TimelinePosition(val index: Int, val offsetMs: Long)

/**
 * Comandos de edición. Cada uno describe un cambio; [VideoTimeline.applyCommand] lo aplica.
 * Para añadir una herramienta nueva: añade un comando aquí y su rama en [VideoTimeline.applyCommand].
 */
sealed interface EditCommand {
    data class Append(val source: MediaSource) : EditCommand
    data class Trim(val index: Int, val inMs: Long, val outMs: Long) : EditCommand
    /** Parte el clip en [offsetMs] (relativo al inicio del clip). */
    data class Split(val index: Int, val offsetMs: Long) : EditCommand
    data class Remove(val index: Int) : EditCommand
    data class Move(val from: Int, val to: Int) : EditCommand
    data class Duplicate(val index: Int) : EditCommand
    data class SetVolume(val index: Int, val volume: Float) : EditCommand
    /** Importa varias fuentes de una vez; se añaden al final en el orden recibido (unir). */
    data class AppendAll(val sources: List<MediaSource>) : EditCommand
    /** Elimina el tramo [startMs, endMs) del clip (relativo a su inicio); el clip queda partido en dos. */
    data class CutRange(val index: Int, val startMs: Long, val endMs: Long) : EditCommand
    /** Divide el clip en [parts] trozos de duración igual. */
    data class SplitEvenly(val index: Int, val parts: Int) : EditCommand
    /** Reemplaza las transformaciones y filtros del clip. */
    data class SetVisual(val index: Int, val visual: ClipVisual) : EditCommand
    /** Añade un texto sobre el vídeo. Su id se asigna al aplicarlo. */
    data class AddText(val overlay: TextOverlay) : EditCommand
    /** Reemplaza el texto que tiene el mismo id que [overlay]. */
    data class UpdateText(val overlay: TextOverlay) : EditCommand
    data class RemoveText(val id: String) : EditCommand
}

/**
 * Lógica pura de la línea de tiempo (sin Android ni estado). Todas las operaciones devuelven
 * listas nuevas; si un comando no cambia nada, se devuelve la misma instancia del proyecto.
 */
object VideoTimeline {
    const val MIN_CLIP_MS = 100L
    const val MAX_VOLUME = 2f

    fun startOf(clips: List<Clip>, index: Int): Long = clips.take(index).sumOf { it.durationMs }

    /** Qué clip ocupa el instante [timelineMs] de la línea de tiempo completa. */
    fun locate(clips: List<Clip>, timelineMs: Long): TimelinePosition? {
        var start = 0L
        clips.forEachIndexed { index, clip ->
            if (timelineMs < start + clip.durationMs) return TimelinePosition(index, timelineMs - start)
            start += clip.durationMs
        }
        return null
    }

    fun applyCommand(project: VideoProject, command: EditCommand, newId: () -> String): VideoProject {
        val clips = project.clips
        val texts = project.textOverlays
        val updatedTexts: List<TextOverlay> = when (command) {
            is EditCommand.AddText -> texts + command.overlay.copy(id = newId()).normalized()
            is EditCommand.UpdateText -> texts.map { if (it.id == command.overlay.id) command.overlay.normalized() else it }
            is EditCommand.RemoveText -> texts.filterNot { it.id == command.id }
            else -> texts
        }
        val updated: List<Clip> = when (command) {
            is EditCommand.Append -> clips + Clip(newId(), command.source, 0, command.source.durationMs)
            is EditCommand.Trim -> replaceAt(clips, command.index) { trim(it, command.inMs, command.outMs) }
            is EditCommand.Split -> split(clips, command.index, command.offsetMs, newId)
            is EditCommand.Remove -> if (command.index in clips.indices) clips.filterIndexed { i, _ -> i != command.index } else clips
            is EditCommand.Move -> move(clips, command.from, command.to)
            is EditCommand.Duplicate -> duplicate(clips, command.index, newId)
            is EditCommand.SetVolume -> replaceAt(clips, command.index) { it.copy(volume = command.volume.coerceIn(0f, MAX_VOLUME)) }
            is EditCommand.AppendAll -> clips + command.sources.map { Clip(newId(), it, 0, it.durationMs) }
            is EditCommand.CutRange -> cutRange(clips, command.index, command.startMs, command.endMs, newId)
            is EditCommand.SplitEvenly -> splitEvenly(clips, command.index, command.parts, newId)
            is EditCommand.SetVisual -> replaceAt(clips, command.index) { it.copy(visual = command.visual) }
            is EditCommand.AddText, is EditCommand.UpdateText, is EditCommand.RemoveText -> clips
        }
        return if (updated == clips && updatedTexts == texts) project
        else project.copy(clips = updated, textOverlays = updatedTexts)
    }

    /** Nuevo recorte dentro de la fuente; se ignora si quedaría demasiado corto. */
    fun trim(clip: Clip, inMs: Long, outMs: Long): Clip {
        val lo = inMs.coerceIn(0L, clip.source.durationMs)
        val hi = outMs.coerceIn(0L, clip.source.durationMs)
        return if (hi - lo >= MIN_CLIP_MS) clip.copy(inMs = lo, outMs = hi) else clip
    }

    private fun split(clips: List<Clip>, index: Int, offsetMs: Long, newId: () -> String): List<Clip> {
        val clip = clips.getOrNull(index) ?: return clips
        if (offsetMs < MIN_CLIP_MS || offsetMs > clip.durationMs - MIN_CLIP_MS) return clips
        val cut = clip.inMs + offsetMs
        return clips.toMutableList().apply {
            this[index] = clip.copy(outMs = cut)
            add(index + 1, clip.copy(id = newId(), inMs = cut))
        }
    }

    /**
     * Quita [startMs, endMs) del clip. Los trozos sobrantes menores de [MIN_CLIP_MS] se descartan;
     * si no queda nada, el clip desaparece.
     */
    private fun cutRange(clips: List<Clip>, index: Int, startMs: Long, endMs: Long, newId: () -> String): List<Clip> {
        val clip = clips.getOrNull(index) ?: return clips
        val start = startMs.coerceIn(0L, clip.durationMs)
        val end = endMs.coerceIn(0L, clip.durationMs)
        if (end - start < MIN_CLIP_MS) return clips
        val pieces = buildList {
            if (start >= MIN_CLIP_MS) add(clip.copy(outMs = clip.inMs + start))
            if (clip.durationMs - end >= MIN_CLIP_MS) add(clip.copy(id = newId(), inMs = clip.inMs + end))
        }
        return clips.replaceWith(index, pieces)
    }

    private fun splitEvenly(clips: List<Clip>, index: Int, parts: Int, newId: () -> String): List<Clip> {
        val clip = clips.getOrNull(index) ?: return clips
        if (parts < 2 || clip.durationMs < parts * MIN_CLIP_MS) return clips
        val pieces = (0 until parts).map { k ->
            val from = clip.inMs + clip.durationMs * k / parts
            val to = clip.inMs + clip.durationMs * (k + 1) / parts
            if (k == 0) clip.copy(outMs = to) else clip.copy(id = newId(), inMs = from, outMs = to)
        }
        return clips.replaceWith(index, pieces)
    }

    /** Sustituye el clip de [index] por [pieces] (lista vacía = eliminar). */
    private fun List<Clip>.replaceWith(index: Int, pieces: List<Clip>): List<Clip> =
        subList(0, index) + pieces + subList(index + 1, size)

    private fun move(clips: List<Clip>, from: Int, to: Int): List<Clip> {
        if (from !in clips.indices || to !in clips.indices || from == to) return clips
        return clips.toMutableList().apply { add(to, removeAt(from)) }
    }

    private fun duplicate(clips: List<Clip>, index: Int, newId: () -> String): List<Clip> {
        val clip = clips.getOrNull(index) ?: return clips
        return clips.toMutableList().apply { add(index + 1, clip.copy(id = newId())) }
    }

    private inline fun replaceAt(clips: List<Clip>, index: Int, transform: (Clip) -> Clip): List<Clip> {
        if (index !in clips.indices) return clips
        return clips.toMutableList().also { it[index] = transform(clips[index]) }
    }
}
