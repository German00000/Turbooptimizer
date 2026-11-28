package com.turbooptimizer.antivirus.data

import com.turbooptimizer.core.diagnostics.Diagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** JSON tolerante a campos nuevos (así una versión futura puede añadir campos sin romper los antiguos). */
internal val antivirusJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Archivo JSON con escritura atómica: se escribe en un temporal y luego se renombra, así un corte de energía
 * no deja un archivo a medias. Las llamadas de escritura se serializan con un [Mutex].
 * Las lecturas y escrituras son bloqueantes: llámalas desde Dispatchers.IO.
 */
internal class JsonFile<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val default: T,
) {
    private val mutex = Mutex()

    fun read(): T = try {
        if (file.exists()) antivirusJson.decodeFromString(serializer, file.readText()) else default
    } catch (e: Exception) {
        Diagnostics.w("Antivirus", "Archivo de datos ilegible (${file.name}); se usan valores por defecto")
        default
    }

    suspend fun write(value: T) = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(antivirusJson.encodeToString(serializer, value))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}
