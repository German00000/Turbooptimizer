package com.turbooptimizer.ui.screens

/*
 * DETALLE DE UNA DETECCIÓN — DÓNDE MODIFICAR:
 *  - Campos de información ............... InfoSection
 *  - Permisos importantes (nombres) ....... ThreatDatabase.importantPermissions (antivirus/rules/ThreatDatabase.kt)
 *  - Motivos y recomendaciones ........... FindingsSection (vienen de las reglas, no se escriben aquí)
 *  - Acciones (excluir, desinstalar) ..... ActionsSection
 *
 * Ningún dato se inventa: lo que Android no permite leer se muestra como "No disponible".
 */

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turbooptimizer.TurboApp
import com.turbooptimizer.antivirus.model.ComponentKind
import com.turbooptimizer.antivirus.model.Exclusion
import com.turbooptimizer.antivirus.model.ExclusionType
import com.turbooptimizer.antivirus.model.Finding
import com.turbooptimizer.antivirus.model.PackageSnapshot
import com.turbooptimizer.antivirus.model.ScanItem
import com.turbooptimizer.antivirus.model.ScanSource
import com.turbooptimizer.antivirus.model.Severity
import com.turbooptimizer.antivirus.model.ThreatStatus
import com.turbooptimizer.antivirus.rules.ThreatDatabase
import com.turbooptimizer.ui.components.CommandBox
import com.turbooptimizer.ui.components.ConfirmDialog
import com.turbooptimizer.ui.components.EmptyState
import com.turbooptimizer.ui.components.InfoRow
import com.turbooptimizer.ui.components.Pill
import com.turbooptimizer.ui.components.SectionCard
import com.turbooptimizer.ui.components.TurboScaffold
import com.turbooptimizer.ui.components.list
import com.turbooptimizer.ui.theme.TurboColors
import com.turbooptimizer.util.formatBytes
import com.turbooptimizer.util.formatDate
import kotlinx.coroutines.launch

private const val NA = "No disponible"

@Composable
fun AntivirusDetailScreen(scanId: String, index: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as TurboApp).container
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val exclusions by container.avExclusions.exclusions.collectAsStateWithLifecycle()
    var item by remember { mutableStateOf<ScanItem?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var confirmUninstall by remember { mutableStateOf(false) }

    LaunchedEffect(scanId, index) {
        item = container.avScans.load(scanId)?.items?.getOrNull(index)
        loaded = true
    }

    TurboScaffold("Detalle de detección", onBack, snackbar = snackbar) { padding ->
        val detail = item
        if (detail == null) {
            Column(Modifier.padding(padding)) {
                EmptyState(if (loaded) "Este resultado ya no está disponible" else "Cargando…")
            }
        } else {
            LazyColumn(
                contentPadding = padding.list(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { HeaderCard(detail) }
                item { InfoSection(detail.snapshot, detail.analyzedAt) }
                item { ImportantPermissionsSection(detail) }
                item { AllPermissionsSection(detail) }
                item { ComponentsSection(detail) }
                item { SignerSection(detail.snapshot) }
                item { HashSection(detail.snapshot) }
                item { FindingsSection(detail) }
                item {
                    ActionsSection(
                        snapshot = detail.snapshot,
                        alreadyExcludedPackage = exclusions.any { it.type == ExclusionType.PACKAGE && it.value == detail.snapshot.packageName },
                        canUninstall = detail.snapshot.source == ScanSource.INSTALLED_APP &&
                            detail.snapshot.packageName != null &&
                            container.safety.canUninstall(detail.snapshot.packageName, detail.snapshot.isSystem),
                        onExcludePackage = {
                            scope.launch {
                                container.avExclusions.add(Exclusion(ExclusionType.PACKAGE, it))
                                snackbar.showSnackbar("Paquete añadido a exclusiones")
                            }
                        },
                        onExcludePath = {
                            scope.launch {
                                container.avExclusions.add(Exclusion(ExclusionType.PATH, it))
                                snackbar.showSnackbar("Ruta añadida a exclusiones")
                            }
                        },
                        onUninstall = { confirmUninstall = true },
                    )
                }
            }

            if (confirmUninstall) {
                val pkg = detail.snapshot.packageName.orEmpty()
                ConfirmDialog(
                    title = "Desinstalar ${detail.title}",
                    message = "Se abrirá el diálogo oficial de Android para desinstalar la app. Se borrarán sus datos. TurboOptimizer no la desinstala por sí mismo.",
                    confirmText = "Continuar",
                    dangerous = true,
                    onConfirm = {
                        confirmUninstall = false
                        context.startActivity(container.apps.uninstallIntent(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    onDismiss = { confirmUninstall = false },
                )
            }
        }
    }
}

@Composable
private fun HeaderCard(item: ScanItem) {
    SectionCard(title = item.title, icon = Icons.Default.Warning, accent = statusAccent(item.status)) {
        Text(item.snapshot.packageName ?: NA, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(item.status.label, statusAccent(item.status))
            Pill("Riesgo ${item.riskScore}/100 · ${riskLevelLabel(item.riskScore)}", TurboColors.Violet)
        }
        item.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TurboColors.Warn) }
    }
}

@Composable
private fun InfoSection(s: PackageSnapshot, analyzedAt: Long) {
    SectionCard(title = "Información", icon = Icons.Default.Block) {
        InfoRow("Nombre", s.label ?: NA)
        InfoRow("Paquete", s.packageName ?: NA, mono = true)
        InfoRow("Ruta", s.path ?: NA, mono = true)
        InfoRow("Tamaño", s.sizeBytes?.let { formatBytes(it) } ?: NA)
        InfoRow("Versión", s.versionName ?: NA)
        InfoRow("SDK mínimo / objetivo", "${s.minSdk ?: NA} / ${s.targetSdk ?: NA}")
        InfoRow("Fecha de instalación", s.installTime?.let { formatDate(it) } ?: NA)
        InfoRow("Última actualización", s.updateTime?.let { formatDate(it) } ?: NA)
        InfoRow("Origen", when {
            s.source == ScanSource.APK_FILE -> "Archivo APK analizado"
            s.installer != null -> s.installer
            else -> "Desconocido o instalación manual"
        })
        InfoRow("Tipo", if (s.isSystem) "Sistema" else "Usuario")
        InfoRow("Analizado", if (analyzedAt > 0L) formatDate(analyzedAt) else NA)
    }
}

@Composable
private fun ImportantPermissionsSection(item: ScanItem) {
    val found = ThreatDatabase.importantPermissions.filterKeys { it in item.snapshot.permissions }
    SectionCard(title = "Permisos importantes", icon = Icons.Default.Warning, accent = TurboColors.Amber) {
        when {
            item.snapshot.permissions.isEmpty() && item.error != null -> Text(NA, style = MaterialTheme.typography.bodySmall)
            found.isEmpty() -> Text("Ninguno de los permisos sensibles conocidos", style = MaterialTheme.typography.bodySmall)
            else -> found.values.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun AllPermissionsSection(item: ScanItem) {
    val perms = item.snapshot.permissions
    SectionCard(title = "Todos los permisos solicitados · ${perms.size}") {
        when {
            perms.isNotEmpty() -> CommandBox(perms.sorted().joinToString("\n") { it.removePrefix("android.permission.") })
            item.error != null -> Text(NA, style = MaterialTheme.typography.bodySmall)
            else -> Text("Ninguno", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ComponentsSection(item: ScanItem) {
    val comps = item.snapshot.components
    SectionCard(title = "Componentes · ${comps.size}") {
        if (comps.isEmpty()) {
            Text(if (item.error != null) NA else "Ninguno declarado", style = MaterialTheme.typography.bodySmall)
        }
        ComponentKind.entries.forEach { kind ->
            val list = comps.filter { it.kind == kind }
            if (list.isNotEmpty()) {
                Text("${kind.label} (${list.size})", style = MaterialTheme.typography.labelLarge)
                CommandBox(
                    list.take(MAX_COMPONENTS_SHOWN).joinToString("\n") { c ->
                        c.name + (c.permission?.let { "  [$it]" } ?: "")
                    } + if (list.size > MAX_COMPONENTS_SHOWN) "\n… y ${list.size - MAX_COMPONENTS_SHOWN} más" else "",
                )
            }
        }
    }
}

@Composable
private fun SignerSection(s: PackageSnapshot) {
    SectionCard(title = "Firmante del certificado") {
        val signers = s.signers
        if (signers == null) {
            Text(NA, style = MaterialTheme.typography.bodySmall)
        } else if (signers.isEmpty()) {
            Text(NA, style = MaterialTheme.typography.bodySmall)
        } else {
            signers.forEach { sig ->
                InfoRow("Titular", sig.subject ?: NA)
                InfoRow("Certificado SHA-256", sig.sha256, mono = true)
            }
        }
    }
}

@Composable
private fun HashSection(s: PackageSnapshot) {
    SectionCard(title = "Hash SHA-256 del APK") {
        Text(
            s.apkSha256 ?: "No calculado en este análisis o no disponible",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun FindingsSection(item: ScanItem) {
    SectionCard(title = "Motivo de la detección · ${item.findings.size}", icon = Icons.Default.Warning, accent = statusAccent(item.status)) {
        if (item.findings.isEmpty()) {
            Text(
                if (item.status == ThreatStatus.UNKNOWN) "No se pudo analizar" else "Ninguna regla activa coincide con esta app.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "Esto no garantiza que la app sea segura: el análisis es heurístico.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item.findings.forEach { FindingRow(it) }
    }
}

@Composable
private fun FindingRow(f: Finding) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.ruleName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Pill(f.severity.label, severityColor(f.severity))
        }
        Text(f.reason, style = MaterialTheme.typography.bodySmall)
        Text("Recomendación: ${f.recommendation}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Regla ${f.ruleId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ActionsSection(
    snapshot: PackageSnapshot,
    alreadyExcludedPackage: Boolean,
    canUninstall: Boolean,
    onExcludePackage: (String) -> Unit,
    onExcludePath: (String) -> Unit,
    onUninstall: () -> Unit,
) {
    SectionCard(title = "Acciones", icon = Icons.Default.Block) {
        Text(
            "Ninguna acción elimina archivos sin tu confirmación. Desinstalar siempre pide confirmación.",
            style = MaterialTheme.typography.bodySmall,
        )
        snapshot.packageName?.let { pkg ->
            if (!alreadyExcludedPackage) {
                OutlinedButton(onClick = { onExcludePackage(pkg) }, modifier = Modifier.fillMaxWidth()) { Text("Excluir esta app del análisis") }
            }
        }
        if (snapshot.source == ScanSource.APK_FILE) {
            snapshot.path?.let { path ->
                OutlinedButton(onClick = { onExcludePath(path) }, modifier = Modifier.fillMaxWidth()) { Text("Excluir esta ruta") }
            }
        }
        if (canUninstall) {
            Button(
                onClick = onUninstall,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = TurboColors.Bad),
            ) {
                Icon(Icons.Default.Delete, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Desinstalar…")
            }
        }
    }
}

private const val MAX_COMPONENTS_SHOWN = 60

private fun statusAccent(status: ThreatStatus) = when (status) {
    ThreatStatus.SAFE -> TurboColors.Good
    ThreatStatus.SUSPICIOUS -> TurboColors.Warn
    ThreatStatus.HIGH_RISK -> TurboColors.Bad
    ThreatStatus.UNKNOWN -> TurboColors.Sky
    ThreatStatus.NOT_ANALYZED -> TurboColors.Violet
}

private fun severityColor(severity: Severity) = when (severity) {
    Severity.LOW -> TurboColors.Sky
    Severity.MEDIUM -> TurboColors.Warn
    Severity.HIGH -> TurboColors.Bad
}

private fun riskLevelLabel(score: Int): String = when {
    score >= 50 -> "Alto"
    score > 0 -> "Medio"
    else -> "Bajo"
}
