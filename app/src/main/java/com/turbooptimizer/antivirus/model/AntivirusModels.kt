package com.turbooptimizer.antivirus.model

import kotlinx.serialization.Serializable

/**
 * Estado de cada elemento analizado.
 *  - SAFE: ninguna regla activa coincide.
 *  - SUSPICIOUS: coincide al menos una regla de severidad baja o media.
 *  - HIGH_RISK: coincide al menos una regla de severidad alta.
 *  - UNKNOWN: Android no permitió leer lo necesario (se muestra "No disponible").
 *  - NOT_ANALYZED: el análisis se detuvo antes de llegar a este elemento.
 */
@Serializable
enum class ThreatStatus(val label: String) {
    SAFE("Seguro"),
    SUSPICIOUS("Sospechoso"),
    HIGH_RISK("Riesgo alto"),
    UNKNOWN("Desconocido"),
    NOT_ANALYZED("No analizado"),
}

/** Severidad de una regla. El [weight] suma a la puntuación de riesgo (0–100). Edítalo aquí para ajustar la puntuación. */
@Serializable
enum class Severity(val label: String, val weight: Int) {
    LOW("Baja", 10),
    MEDIUM("Media", 25),
    HIGH("Alta", 50),
}

@Serializable
enum class ScanSource { INSTALLED_APP, APK_FILE }

/** Tipos de análisis disponibles en la pantalla Antivirus. */
@Serializable
enum class ScanMode(val label: String) {
    /** Apps de usuario instaladas + APK en Descargas (sin hash de apps). */
    NOW("Analizar ahora"),
    /** Solo apps de usuario instaladas (sin hash, sin archivos). */
    QUICK("Análisis rápido"),
    /** Todas las apps (incluidas del sistema) con SHA-256 + APK en Descargas. */
    FULL("Análisis completo"),
    /** Apps elegidas por el usuario, con SHA-256. */
    SELECTED_APPS("Apps seleccionadas"),
    /** Un APK elegido con el selector del sistema. */
    APK_FILE("APK seleccionado"),
}

@Serializable
enum class ComponentKind(val label: String) {
    ACTIVITY("Activities"),
    SERVICE("Services"),
    RECEIVER("Receivers"),
    PROVIDER("Providers"),
}

@Serializable
data class ComponentInfo(val kind: ComponentKind, val name: String, val permission: String? = null)

@Serializable
data class SignerInfo(val sha256: String, val subject: String?)

/**
 * Datos de un paquete o APK leídos con PackageManager. Nunca se ejecuta ni instala nada.
 * Los campos `null` significan "No disponible" en la interfaz.
 */
@Serializable
data class PackageSnapshot(
    val source: ScanSource,
    val packageName: String?,
    val label: String?,
    /** Ruta del APK instalado, o ruta/nombre del archivo analizado. */
    val path: String?,
    val sizeBytes: Long?,
    val versionName: String?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val installTime: Long?,
    val updateTime: Long?,
    val isSystem: Boolean,
    /** Paquete que instaló la app (p. ej. com.android.vending). null = desconocido o instalación manual. */
    val installer: String?,
    val permissions: List<String>,
    val components: List<ComponentInfo>,
    /** null = Android no permitió leer el firmante. */
    val signers: List<SignerInfo>?,
    /** null = no calculado (análisis rápido) o no disponible. */
    val apkSha256: String?,
)

/** Motivo concreto de una detección: qué regla coincidió y por qué. */
@Serializable
data class Finding(
    val ruleId: String,
    val ruleName: String,
    val severity: Severity,
    val reason: String,
    val recommendation: String,
)

@Serializable
data class ScanItem(
    val snapshot: PackageSnapshot,
    val status: ThreatStatus,
    val riskScore: Int,
    val findings: List<Finding>,
    val error: String?,
    val analyzedAt: Long,
) {
    val title: String get() = snapshot.label ?: snapshot.packageName ?: snapshot.path ?: "Desconocido"
    val isThreat: Boolean get() = status == ThreatStatus.SUSPICIOUS || status == ThreatStatus.HIGH_RISK
}

/** Resultado completo de un análisis, guardado en `filesDir/antivirus/scans/<id>.json`. */
@Serializable
data class ScanRecord(
    val id: String,
    val mode: ScanMode,
    val startedAt: Long,
    val finishedAt: Long,
    val completed: Boolean,
    val totalTargets: Int,
    val excludedCount: Int,
    /** Ordenados: amenazas primero (por riesgo), luego el resto. Los índices de la pantalla de detalle apuntan aquí. */
    val items: List<ScanItem>,
    /** Avisos, p. ej. "Sin acceso a Descargas". */
    val note: String? = null,
)

/** Resumen ligero para la lista de historial (`history.json`). */
@Serializable
data class ScanSummary(
    val id: String,
    val mode: ScanMode,
    val startedAt: Long,
    val durationMs: Long,
    val analyzed: Int,
    val threats: Int,
    val excluded: Int,
    val completed: Boolean,
)

@Serializable
enum class ExclusionType { PACKAGE, PATH }

/** Elemento de la lista de exclusiones. Ver ExclusionRepository. */
@Serializable
data class Exclusion(val type: ExclusionType, val value: String)

/** Estado en vivo del análisis en curso (no se guarda). */
data class ScanProgress(
    val running: Boolean = false,
    val mode: ScanMode? = null,
    val total: Int = 0,
    val done: Int = 0,
    val threats: Int = 0,
    val current: String? = null,
    val startedAt: Long = 0L,
    val finishedAt: Long = 0L,
    val note: String? = null,
)
