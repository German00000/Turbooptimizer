package com.turbooptimizer.antivirus.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

/**
 * Configuración del antivirus (`filesDir/antivirus/config.json`).
 * [disabledRules] guarda los ids de las reglas desactivadas desde Antivirus → Ajustes.
 * Para añadir una opción nueva: añade el campo con valor por defecto y úsalo en AntivirusEngine.
 */
@Serializable
data class AntivirusConfig(
    val disabledRules: Set<String> = emptySet(),
)

class AntivirusConfigRepository(context: Context) {

    private val file = JsonFile(File(context.filesDir, "antivirus/config.json"), AntivirusConfig.serializer(), AntivirusConfig())

    private val _config = MutableStateFlow(AntivirusConfig())
    val config: StateFlow<AntivirusConfig> = _config.asStateFlow()

    fun current(): AntivirusConfig = _config.value

    suspend fun refresh() {
        _config.value = withContext(Dispatchers.IO) { file.read() }
    }

    suspend fun setRuleEnabled(ruleId: String, enabled: Boolean) {
        _config.update { c -> c.copy(disabledRules = if (enabled) c.disabledRules - ruleId else c.disabledRules + ruleId) }
        file.write(_config.value)
    }

    suspend fun resetRules() {
        _config.update { it.copy(disabledRules = emptySet()) }
        file.write(_config.value)
    }
}
