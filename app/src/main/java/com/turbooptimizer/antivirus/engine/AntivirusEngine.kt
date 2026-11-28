package com.turbooptimizer.antivirus.engine

import android.content.Context
import android.net.Uri
import com.turbooptimizer.antivirus.data.AntivirusConfigRepository
import com.turbooptimizer.antivirus.data.ExclusionRepository
import com.turbooptimizer.antivirus.data.ScanRepository
import com.turbooptimizer.antivirus.model.Finding
import com.turbooptimizer.antivirus.model.PackageSnapshot
import com.turbooptimizer.antivirus.model.ScanItem
import com.turbooptimizer.antivirus.model.ScanMode
import com.turbooptimizer.antivirus.model.ScanProgress
import com.turbooptimizer.antivirus.model.ScanRecord
import com.turbooptimizer.antivirus.model.ScanSource
import com.turbooptimizer.antivirus.model.Severity
import com.turbooptimizer.antivirus.model.ThreatStatus
import com.turbooptimizer.antivirus.rules.ThreatDatabase
import com.turbooptimizer.core.diagnostics.Diagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Orquesta un análisis: decide qué revisar, lee cada elemento, aplica los detectores y guarda el resultado.
 *
 * Reglas de funcionamiento:
 *  - Solo hay un análisis a la vez ([progress] indica si está en curso).
 *  - Trabaja en Dispatchers.IO; cada elemento comprueba la cancelación (si el usuario sale o pulsa "Detener").
 *  - Al cancelar, se guardan los resultados parciales; los elementos que faltan quedan como NOT_ANALYZED.
 *  - No ejecuta ni instala nada: solo lee metadatos de PackageManager.
 *
 * DÓNDE MODIFICAR:
 *  - Qué revisa cada tipo de análisis → [buildTargets].
 *  - Cómo se asigna el estado y el riesgo → [statusOf] y [riskOf].
 *  - Detectores adicionales → lista `detectors` en [run].
 */
class AntivirusEngine(
    private val context: Context,
    private val exclusions: ExclusionRepository,
    private val config: AntivirusConfigRepository,
    private val scans: ScanRepository,
) {
    private val inspector = PackageInspector(context)

    private val _progress = MutableStateFlow(ScanProgress())
    /** Estado en vivo para la interfaz. */
    val progress: StateFlow<ScanProgress> = _progress.asStateFlow()

    /**
     * Ejecuta un análisis y devuelve el resultado (también se guarda en el historial).
     * Si la coroutine se cancela, la excepción de cancelación se propaga después de guardar el parcial.
     *
     * @param packages solo para [ScanMode.SELECTED_APPS].
     * @param apkUri   solo para [ScanMode.APK_FILE].
     */
    suspend fun run(mode: ScanMode, packages: Set<String> = emptySet(), apkUri: Uri? = null): ScanRecord {
        check(!_progress.value.running) { "Ya hay un análisis en curso" }

        val id = UUID.randomUUID().toString()
        val startedAt = System.currentTimeMillis()
        val disabled = config.current().disabledRules
        val rules = ThreatDatabase.rules.filter { it.id !in disabled }
        // Lista de detectores: añade aquí nuevos detectores (ver Detectors.kt).
        val detectors: List<Detector> = listOf(RuleDetector(rules))

        val (targets, note) = buildTargets(mode, packages, apkUri)
        val items = ArrayList<ScanItem>(targets.size)
        var excluded = 0
        var threats = 0
        var completed = false
        var saved: ScanRecord? = null

        _progress.value = ScanProgress(running = true, mode = mode, total = targets.size, startedAt = startedAt, note = note)
        Diagnostics.i(TAG, "Análisis iniciado: ${mode.label} (${targets.size} elementos)")

        try {
            withContext(Dispatchers.IO) {
                for (target in targets) {
                    currentCoroutineContext().ensureActive()
                    _progress.update { it.copy(current = target.label) }

                    val snapshot: PackageSnapshot = try {
                        readTarget(target)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Android no permitió leerlo: se registra como Desconocido, sin inventar datos.
                        Diagnostics.w(TAG, "Elemento no disponible (${e.javaClass.simpleName})")
                        items += unknownItem(target, e.message ?: "No disponible")
                        _progress.update { it.copy(done = items.size + excluded, threats = threats) }
                        continue
                    }

                    if (exclusions.isExcluded(snapshot.packageName, snapshot.path)) {
                        excluded++
                        _progress.update { it.copy(done = items.size + excluded) }
                        continue
                    }

                    val findings: List<Finding> = detectors.flatMap { it.inspect(snapshot) }
                    val item = ScanItem(
                        snapshot = snapshot,
                        status = statusOf(findings),
                        riskScore = riskOf(findings),
                        findings = findings,
                        error = null,
                        analyzedAt = System.currentTimeMillis(),
                    )
                    items += item
                    if (item.isThreat) threats++
                    _progress.update { it.copy(done = items.size + excluded, threats = threats) }
                }
            }
            completed = true
        } finally {
            // Se ejecuta también al cancelar: guardamos lo analizado aunque la coroutine esté cancelada.
            withContext(NonCancellable) {
                val processed = items.size + excluded
                val remaining = if (completed) emptyList() else targets.drop(processed).map { notAnalyzedItem(it) }
                val finishedAt = System.currentTimeMillis()
                val record = ScanRecord(
                    id = id,
                    mode = mode,
                    startedAt = startedAt,
                    finishedAt = finishedAt,
                    completed = completed,
                    totalTargets = targets.size,
                    excludedCount = excluded,
                    items = (items + remaining).sortedWith(compareBy({ rank(it.status) }, { -it.riskScore })),
                    note = note,
                )
                runCatching { scans.save(record) }.onFailure { Diagnostics.e(TAG, "No se pudo guardar el análisis", null) }
                saved = record
                _progress.update { it.copy(running = false, current = null, finishedAt = finishedAt) }
                Diagnostics.i(
                    TAG,
                    "Análisis ${if (completed) "terminado" else "detenido"}: ${items.size} analizados, $threats amenazas, $excluded excluidos",
                )
            }
        }
        return checkNotNull(saved)
    }

    /** Decide qué elementos revisar para cada modo. Devuelve también un aviso opcional. */
    private fun buildTargets(mode: ScanMode, packages: Set<String>, apkUri: Uri?): Pair<List<Target>, String?> = when (mode) {
        ScanMode.QUICK -> installedTargets(includeSystem = false, withHash = false) to null
        ScanMode.NOW -> {
            val (apks, note) = inspector.downloadsApks()
            (installedTargets(includeSystem = false, withHash = false) + apks.map { Target.ApkFile(it) }) to note
        }
        ScanMode.FULL -> {
            val (apks, note) = inspector.downloadsApks()
            (installedTargets(includeSystem = true, withHash = true) + apks.map { Target.ApkFile(it) }) to note
        }
        ScanMode.SELECTED_APPS -> packages.sorted().map { Target.Installed(it, withHash = true) } to null
        ScanMode.APK_FILE -> {
            val uri = requireNotNull(apkUri) { "Falta el APK a analizar" }
            listOf<Target>(Target.ApkUri(uri, inspector.displayName(uri))) to null
        }
    }

    private fun installedTargets(includeSystem: Boolean, withHash: Boolean): List<Target> =
        inspector.installedPackages(includeSystem).map { Target.Installed(it, withHash) }

    private suspend fun readTarget(target: Target): PackageSnapshot = when (target) {
        is Target.Installed -> inspector.inspectInstalled(target.packageName, target.withHash)
        is Target.ApkFile -> inspector.inspectApkFile(target.file)
        is Target.ApkUri -> inspector.inspectApkUri(target.uri, target.displayName)
    }

    private fun unknownItem(target: Target, error: String) = ScanItem(
        snapshot = emptySnapshot(target),
        status = ThreatStatus.UNKNOWN,
        riskScore = 0,
        findings = emptyList(),
        error = error,
        analyzedAt = System.currentTimeMillis(),
    )

    private fun notAnalyzedItem(target: Target) = ScanItem(
        snapshot = emptySnapshot(target),
        status = ThreatStatus.NOT_ANALYZED,
        riskScore = 0,
        findings = emptyList(),
        error = null,
        analyzedAt = 0L,
    )

    private fun emptySnapshot(target: Target): PackageSnapshot = PackageSnapshot(
        source = if (target is Target.Installed) ScanSource.INSTALLED_APP else ScanSource.APK_FILE,
        packageName = (target as? Target.Installed)?.packageName,
        label = null,
        path = when (target) {
            is Target.Installed -> null
            is Target.ApkFile -> target.file.absolutePath
            is Target.ApkUri -> target.displayName
        },
        sizeBytes = null,
        versionName = null,
        minSdk = null,
        targetSdk = null,
        installTime = null,
        updateTime = null,
        isSystem = false,
        installer = null,
        permissions = emptyList(),
        components = emptyList(),
        signers = null,
        apkSha256 = null,
    )

    /** Elemento a revisar: una app instalada, un APK de almacenamiento o un APK elegido con el selector. */
    private sealed interface Target {
        val label: String

        data class Installed(val packageName: String, val withHash: Boolean) : Target {
            override val label: String get() = packageName
        }

        data class ApkFile(val file: File) : Target {
            override val label: String get() = file.name
        }

        data class ApkUri(val uri: Uri, val displayName: String) : Target {
            override val label: String get() = displayName
        }
    }

    companion object {
        private const val TAG = "Antivirus"
    }
}

/**
 * Estado según los hallazgos:
 *  - HIGH_RISK si hay alguna regla de severidad alta.
 *  - SUSPICIOUS si hay hallazgos de severidad baja o media.
 *  - SAFE si no hay hallazgos.
 * (UNKNOWN y NOT_ANALYZED los asigna el propio motor cuando no hay datos o el análisis se detuvo.)
 */
internal fun statusOf(findings: List<Finding>): ThreatStatus = when {
    findings.any { it.severity == Severity.HIGH } -> ThreatStatus.HIGH_RISK
    findings.isNotEmpty() -> ThreatStatus.SUSPICIOUS
    else -> ThreatStatus.SAFE
}

/** Puntuación 0–100: suma de los pesos de severidad, sin pasar de 100. */
internal fun riskOf(findings: List<Finding>): Int = findings.sumOf { it.severity.weight }.coerceAtMost(100)

/** Orden de la lista de resultados: primero lo más peligroso. */
private fun rank(status: ThreatStatus): Int = when (status) {
    ThreatStatus.HIGH_RISK -> 0
    ThreatStatus.SUSPICIOUS -> 1
    ThreatStatus.UNKNOWN -> 2
    ThreatStatus.SAFE -> 3
    ThreatStatus.NOT_ANALYZED -> 4
}
