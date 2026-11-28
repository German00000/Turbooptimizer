package com.turbooptimizer.antivirus.data

import android.content.Context
import com.turbooptimizer.antivirus.model.ScanRecord
import com.turbooptimizer.antivirus.model.ScanSummary
import com.turbooptimizer.antivirus.model.ThreatStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * Historial de análisis (en `filesDir/antivirus/`).
 *  - `history.json`: índice ligero (ScanSummary), siempre en memoria.
 *  - `scans/<id>.json`: resultado completo; se carga solo al abrir un análisis.
 * Se conservan los últimos [MAX_HISTORY] análisis; los más antiguos se borran.
 *
 * Para cambiar cuántos análisis se guardan, modifica [MAX_HISTORY].
 */
class ScanRepository(context: Context) {

    private val root = File(context.filesDir, "antivirus")
    private val scansDir = File(root, "scans")
    private val index = JsonFile(File(root, "history.json"), ListSerializer(ScanSummary.serializer()), emptyList())
    private val mutex = Mutex()

    private val _history = MutableStateFlow<List<ScanSummary>>(emptyList())
    val history: StateFlow<List<ScanSummary>> = _history.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _history.value = index.read()
    }

    suspend fun save(record: ScanRecord) = withContext(Dispatchers.IO) {
        mutex.withLock {
            scansDir.mkdirs()
            File(scansDir, "${record.id}.json").writeText(antivirusJson.encodeToString(ScanRecord.serializer(), record))
            val previous = index.read()
            val updated = (listOf(record.toSummary()) + previous).take(MAX_HISTORY)
            val kept = updated.map { it.id }.toSet()
            previous.filter { it.id !in kept }.forEach { File(scansDir, "${it.id}.json").delete() }
            index.write(updated)
            _history.value = updated
        }
    }

    /** Carga el resultado completo de un análisis guardado, o null si ya no existe. */
    suspend fun load(id: String): ScanRecord? = withContext(Dispatchers.IO) {
        runCatching {
            File(scansDir, "$id.json").takeIf { it.exists() }
                ?.let { antivirusJson.decodeFromString(ScanRecord.serializer(), it.readText()) }
        }.getOrNull()
    }

    suspend fun latest(): ScanRecord? = _history.value.firstOrNull()?.let { load(it.id) }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            scansDir.listFiles()?.forEach { it.delete() }
            index.write(emptyList())
            _history.value = emptyList()
        }
    }

    companion object {
        /** Número máximo de análisis guardados. */
        const val MAX_HISTORY = 20
    }
}

/** Resumen para el historial a partir de un resultado completo. */
fun ScanRecord.toSummary(): ScanSummary = ScanSummary(
    id = id,
    mode = mode,
    startedAt = startedAt,
    durationMs = (finishedAt - startedAt).coerceAtLeast(0L),
    analyzed = items.count { it.status != ThreatStatus.NOT_ANALYZED },
    threats = items.count { it.isThreat },
    excluded = excludedCount,
    completed = completed,
)
