package com.turbooptimizer.antivirus.data

import android.content.Context
import com.turbooptimizer.antivirus.model.ExclusionType
import com.turbooptimizer.antivirus.model.Exclusion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * Lista de exclusiones (`filesDir/antivirus/exclusions.json`).
 * Un elemento excluido no se analiza ni aparece en los resultados.
 *  - PACKAGE: coincide por nombre de paquete exacto.
 *  - PATH: coincide si la ruta analizada empieza por el valor (p. ej. una carpeta de APK).
 *
 * Para añadir otro tipo de exclusión, añade un valor a [ExclusionType] y su comparación en [isExcluded].
 */
class ExclusionRepository(context: Context) {

    private val file = JsonFile(
        File(context.filesDir, "antivirus/exclusions.json"),
        ListSerializer(Exclusion.serializer()),
        emptyList(),
    )

    private val _exclusions = MutableStateFlow<List<Exclusion>>(emptyList())
    val exclusions: StateFlow<List<Exclusion>> = _exclusions.asStateFlow()

    suspend fun refresh() {
        _exclusions.value = withContext(Dispatchers.IO) { file.read() }
    }

    suspend fun add(exclusion: Exclusion) {
        if (exclusion.value.isBlank() || exclusion in _exclusions.value) return
        _exclusions.update { it + exclusion }
        file.write(_exclusions.value)
    }

    suspend fun remove(exclusion: Exclusion) {
        _exclusions.update { it - exclusion }
        file.write(_exclusions.value)
    }

    /** Usado por el motor al analizar cada elemento. */
    fun isExcluded(packageName: String?, path: String?): Boolean = _exclusions.value.any { e ->
        when (e.type) {
            ExclusionType.PACKAGE -> packageName != null && e.value == packageName
            ExclusionType.PATH -> path != null && path.startsWith(e.value)
        }
    }
}
