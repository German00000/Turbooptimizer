package com.turbooptimizer.antivirus.rules

import com.turbooptimizer.antivirus.model.ComponentKind
import com.turbooptimizer.antivirus.model.PackageSnapshot
import com.turbooptimizer.antivirus.model.ScanSource
import com.turbooptimizer.antivirus.model.Severity

/*
 * MODELO DE REGLAS (no editar salvo para añadir tipos nuevos de condición).
 * Las reglas concretas están en ThreatDatabase.kt.
 *
 * Una regla = id + nombre + descripción + severidad + tipo + condición + recomendación.
 * Una condición mira un PackageSnapshot y devuelve el motivo en texto si se cumple, o null si no.
 * Las condiciones se combinan con allOf(...) y anyOf(...).
 */

enum class DetectionType(val label: String) {
    PERMISSION_COMBINATION("Combinación de permisos"),
    COMPONENT("Componente declarado"),
    SIGNER("Firmante del certificado"),
    FILE_HASH("Hash SHA-256 del archivo"),
    METADATA("Metadatos"),
    INSTALL_SOURCE("Origen de instalación"),
}

data class ThreatRule(
    val id: String,
    val name: String,
    val description: String,
    val severity: Severity,
    val type: DetectionType,
    val condition: RuleCondition,
    val recommendation: String,
)

/** Condición evaluable sobre los datos de un paquete. */
interface RuleCondition {
    /** Texto con el motivo si se cumple (puede ser vacío si solo es un filtro), o null si no se cumple. */
    fun explain(s: PackageSnapshot): String?
}

fun allOf(vararg conditions: RuleCondition): RuleCondition = AllOf(conditions.toList())
fun anyOf(vararg conditions: RuleCondition): RuleCondition = AnyOf(conditions.toList())

/** Nombre corto de un permiso: `android.permission.READ_SMS` → `READ_SMS`. */
fun shortPermission(permission: String): String = permission.substringAfterLast('.')

private class AllOf(private val conditions: List<RuleCondition>) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        val reasons = conditions.map { it.explain(s) ?: return null }
        return reasons.filter { it.isNotBlank() }.joinToString("; ")
    }
}

private class AnyOf(private val conditions: List<RuleCondition>) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? = conditions.firstNotNullOfOrNull { it.explain(s) }
}

/** Cumple si el paquete pide TODOS los permisos indicados. */
class HasAllPermissions(private val permissions: Set<String>) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        if (permissions.isEmpty() || !s.permissions.containsAll(permissions)) return null
        return "Pide " + permissions.joinToString(" y ") { shortPermission(it) }
    }
}

/** Cumple si el paquete pide al menos [min] permisos de [of]. */
class HasAtLeastPermissions(private val min: Int, private val of: Set<String>) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        val found = s.permissions.filter { it in of }
        if (found.size < min) return null
        return "Pide ${found.size} permisos sensibles: " + found.joinToString(", ") { shortPermission(it) }
    }
}

/** Cumple si un componente del tipo [kind] está protegido por [permission] (p. ej. servicio de accesibilidad). */
class HasComponentWithPermission(private val kind: ComponentKind, private val permission: String) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        val found = s.components.filter { it.kind == kind && it.permission == permission }
        if (found.isEmpty()) return null
        val names = found.take(3).joinToString(", ") { it.name.substringAfterLast('.') }
        return "${kind.label} \"$names\" protegido por ${shortPermission(permission)}"
    }
}

/** Cumple si algún firmante del certificado está en la lista de hashes SHA-256. */
class SignerIn(private val sha256: Set<String>) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        if (sha256.isEmpty()) return null
        val match = s.signers?.firstOrNull { it.sha256 in sha256 } ?: return null
        return "Firmado con un certificado de la lista de firmantes conocidos (${match.sha256.take(12)}…)"
    }
}

/** Cumple si el hash SHA-256 del APK está en la lista. Solo aplica si se calculó el hash. */
class FileHashIn(private val sha256: Set<String>) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        if (sha256.isEmpty()) return null
        val h = s.apkSha256 ?: return null
        return if (h in sha256) "El APK coincide con un hash de la lista de archivos conocidos" else null
    }
}

/** Cumple si el targetSdk es menor que [sdk]. */
class TargetSdkBelow(private val sdk: Int) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        val target = s.targetSdk ?: return null
        return if (target < sdk) "targetSdk $target (inferior a $sdk)" else null
    }
}

/** Filtro: solo apps que no son del sistema. Devuelve "" (sin motivo propio) cuando se cumple. */
object UserAppOnly : RuleCondition {
    override fun explain(s: PackageSnapshot): String? = if (s.isSystem) null else ""
}

/** Cumple si la app instalada no proviene de ninguno de los instaladores de [stores]. */
class InstalledOutsideStores(private val stores: Set<String>) : RuleCondition {
    override fun explain(s: PackageSnapshot): String? {
        if (s.source != ScanSource.INSTALLED_APP) return null
        if (s.installer != null && s.installer in stores) return null
        return "Instalador: ${s.installer ?: "desconocido o instalación manual"}"
    }
}
