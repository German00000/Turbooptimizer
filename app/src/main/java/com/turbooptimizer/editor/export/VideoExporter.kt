package com.turbooptimizer.editor.export

import android.content.Context
import android.media.MediaMuxer
import android.util.Log
import com.turbooptimizer.editor.media.EditorCodecs
import com.turbooptimizer.editor.model.ExportPreset
import com.turbooptimizer.editor.model.ExportQuality
import com.turbooptimizer.editor.model.ExportResult
import com.turbooptimizer.editor.model.VideoProject
import com.turbooptimizer.editor.processing.AudioProcessor
import com.turbooptimizer.editor.processing.TrackGate
import com.turbooptimizer.editor.processing.VideoProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Orquesta la exportación: abre el destino, crea el muxer MP4 y ejecuta en paralelo el pipeline de
 * vídeo (hilo GL dedicado) y el de audio (corrutina IO). Cancelar la corrutina detiene ambos,
 * libera codificadores, decodificadores, EGL y muxer, y elimina el archivo parcial.
 */
class VideoExporter(private val context: Context) {

    /**
     * Exporta [project]. [onProgress] recibe valores 0..1 desde un hilo de trabajo.
     * Lanza [CancellationException] si la corrutina se cancela.
     */
    suspend fun export(
        project: VideoProject,
        preset: ExportPreset,
        onProgress: (Float) -> Unit,
        fileSuffix: String = "",
        fps: Int = DEFAULT_FPS,
        quality: ExportQuality = ExportQuality.MEDIUM,
    ): ExportResult = withContext(Dispatchers.IO) {
        if (project.clips.isEmpty()) return@withContext ExportResult.Failed("Añade al menos un clip")

        val first = project.clips.first().source
        val (presetWidth, presetHeight) = preset.outputSize(first.displayWidth, first.displayHeight)
        // Ajusta a lo que el codificador admite (gama baja puede no tener 1080p a 60 FPS).
        val (width, height) = EditorCodecs.fitToEncoder(presetWidth, presetHeight, fps)
        val spec = VideoProcessor.VideoSpec(
            width = width,
            height = height,
            fps = fps,
            bitrate = (EditorCodecs.videoBitrate(width, height, fps) * quality.factor).toInt(),
        )
        val hasAudio = project.clips.any { it.source.hasAudio }
        val target = ExportTarget.create(context, fileSuffix)
        var muxer: MediaMuxer? = null
        var gate: TrackGate? = null
        var success = false
        try {
            val createdMuxer = MediaMuxer(target.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = createdMuxer
            val tracks = TrackGate(createdMuxer, if (hasAudio) 2 else 1)
            gate = tracks

            val glExecutor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "editor-gl") }
            try {
                coroutineScope {
                    if (hasAudio) launch { AudioProcessor(context, project, tracks).run() }
                    withContext(glExecutor.asCoroutineDispatcher()) {
                        VideoProcessor(context, project, spec, tracks, onProgress).run()
                    }
                }
            } finally {
                glExecutor.shutdownNow()
            }
            success = true
            ExportResult.Success(target.displayName)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Log.e(TAG, "Exportación fallida", t)
            ExportResult.Failed(t.message ?: t.javaClass.simpleName)
        } finally {
            // Orden: muxer antes que el descriptor; el descriptor antes que el borrado/publicación.
            if (gate?.isStarted == true) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            target.finish(success)
        }
    }

    /**
     * Modo "un archivo por clip" (dividir en partes): cada clip se exporta por separado, uno a uno.
     * Solo se procesa un tramo a la vez, así que la memoria no crece con el número de partes.
     * Si una parte falla, las anteriores ya escritas se conservan y se informa de cuál falló.
     */
    suspend fun exportEachClip(
        project: VideoProject,
        preset: ExportPreset,
        onProgress: (Float) -> Unit,
        fps: Int = DEFAULT_FPS,
        quality: ExportQuality = ExportQuality.MEDIUM,
    ): ExportResult {
        val total = project.clips.size
        if (total == 0) return ExportResult.Failed("Añade al menos un clip")
        val names = mutableListOf<String>()
        var clipStartMs = 0L
        project.clips.forEachIndexed { i, clip ->
            val clipEndMs = clipStartMs + clip.durationMs
            // Cada parte solo lleva los textos de su tramo, con los tiempos relativos al inicio de la parte.
            val texts = project.textOverlays.mapNotNull { it.rebasedTo(clipStartMs, clipEndMs) }
            clipStartMs = clipEndMs
            val part = project.copy(clips = listOf(clip), textOverlays = texts)
            val result = export(
                part, preset, { fraction -> onProgress((i + fraction) / total) },
                fileSuffix = "_parte${i + 1}", fps = fps, quality = quality,
            )
            when (result) {
                is ExportResult.Success -> names += result.fileName
                is ExportResult.Failed -> return ExportResult.Failed("Parte ${i + 1}: ${result.reason}")
            }
        }
        return ExportResult.Success(names.joinToString(", "))
    }

    private companion object {
        const val TAG = "VideoExporter"
        const val DEFAULT_FPS = 30
    }
}
