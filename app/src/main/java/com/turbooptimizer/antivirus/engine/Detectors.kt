package com.turbooptimizer.antivirus.engine

import com.turbooptimizer.antivirus.model.Finding
import com.turbooptimizer.antivirus.model.PackageSnapshot
import com.turbooptimizer.antivirus.rules.ThreatRule

/*
 * DETECTORES — para añadir un detector nuevo (p. ej. uno que consulte otra fuente de datos):
 *  1. Crea una clase que implemente Detector y devuelva Finding para cada hallazgo.
 *  2. Añádela a la lista `detectors` en AntivirusEngine.run().
 * No hace falta tocar la interfaz: los hallazgos se muestran siempre igual.
 */
fun interface Detector {
    /** Analiza un paquete ya leído. No debe lanzar excepciones: devuelve lista vacía si no aplica. */
    fun inspect(snapshot: PackageSnapshot): List<Finding>
}

/** Aplica las reglas de ThreatDatabase (ya filtradas por las desactivadas en Ajustes). */
class RuleDetector(private val rules: List<ThreatRule>) : Detector {
    override fun inspect(snapshot: PackageSnapshot): List<Finding> = rules.mapNotNull { rule ->
        rule.condition.explain(snapshot)?.let { reason ->
            Finding(
                ruleId = rule.id,
                ruleName = rule.name,
                severity = rule.severity,
                reason = reason.ifBlank { rule.description },
                recommendation = rule.recommendation,
            )
        }
    }
}
