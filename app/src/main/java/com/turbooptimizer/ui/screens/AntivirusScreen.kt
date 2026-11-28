package com.turbooptimizer.ui.screens

/*
 * PANTALLA ANTIVIRUS — DÓNDE MODIFICAR:
 *  - Botones y textos de análisis ........ ScanActions (función `scanTab`, sección "Analizar").
 *  - Progreso, barra y botón Detener ..... ProgressCard.
 *  - Lista de resultados ................. ResultRow (toca una fila para abrir el detalle).
 *  - Historial ........................... historyTab / HistoryCard.
 *  - Lista de exclusiones ................ ExclusionsPanel / PathDialog.
 *  - Ajustes y reglas activas ............ settingsTab / RulesSettings (las reglas se editan en ThreatDatabase.kt).
 *  - Lógica (qué se analiza, cómo) ....... antivirus/engine/AntivirusEngine.kt.
 *
 * Todo el análisis es manual: no hay servicio permanente ni análisis en segundo plano.
 * Al salir de la pantalla el ViewModel se destruye y el análisis en curso se cancela.
 */

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.turbooptimizer.AppContainer
import com.turbooptimizer.antivirus.model.Exclusion
import com.turbooptimizer.antivirus.model.ExclusionType
import com.turbooptimizer.antivirus.model.ScanItem
import com.turbooptimizer.antivirus.model.ScanMode
import com.turbooptimizer.antivirus.model.ScanProgress
import com.turbooptimizer.antivirus.model.ScanRecord
import com.turbooptimizer.antivirus.model.ScanSource
import com.turbooptimizer.antivirus.model.ScanSummary
import com.turbooptimizer.antivirus.model.ThreatStatus
import com.turbooptimizer.antivirus.rules.ThreatDatabase
import com.turbooptimizer.antivirus.data.AntivirusConfig
import com.turbooptimizer.apps.AppEntry
import com.turbooptimizer.ui.components.AppIcon
import com.turbooptimizer.ui.components.AppPickerDialog
import com.turbooptimizer.ui.components.ConfirmDialog
import com.turbooptimizer.ui.components.EmptyState
import com.turbooptimizer.ui.components.Pill
import com.turbooptimizer.ui.components.SectionCard
import com.turbooptimizer.ui.components.TurboScaffold
import com.turbooptimizer.ui.navigation.turboViewModel
import com.turbooptimizer.ui.theme.TurboColors
import com.turbooptimizer.util.formatDate
import com.turbooptimizer.util.formatDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val APK_MIME_TYPES = arrayOf("application/vnd.android.package-archive", "application/octet-stream")

/** ViewModel del antivirus. Un único análisis en curso; se cancela al salir de la pantalla. */
class AntivirusViewModel(private val c: AppContainer) : ViewModel() {
    val progress = c.antivirus.progress
    val history = c.avScans.history
    val exclusions = c.avExclusions.exclusions
    val config = c.avConfig.config

    private val _last = MutableStateFlow<ScanRecord?>(null)
    /** Último análisis terminado (o guardado) que se muestra en la pestaña Análisis. */
    val last = _last.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps = _apps.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            c.avScans.refresh()
            _last.value = c.avScans.latest()
        }
    }

    fun start(mode: ScanMode, packages: Set<String> = emptySet(), apkUri: Uri? = null) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                val record = c.antivirus.run(mode, packages, apkUri)
                _last.value = record
                _message.value = if (record.completed) {
                    "Análisis terminado: ${record.items.count { it.isThreat }} amenazas"
                } else {
                    "Análisis detenido"
                }
            } catch (e: CancellationException) {
                _message.value = "Análisis detenido. Los resultados parciales están en el historial."
                throw e
            } catch (e: Exception) {
                _message.value = e.message ?: "No se pudo completar el análisis"
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun loadApps() {
        if (_apps.value.isNotEmpty()) return
        viewModelScope.launch { _apps.value = runCatching { c.apps.loadApps() }.getOrDefault(emptyList()) }
    }

    fun label(pkg: String): String = _apps.value.firstOrNull { it.packageName == pkg }?.label ?: pkg
    fun addExclusion(e: Exclusion) = viewModelScope.launch { c.avExclusions.add(e) }
    fun removeExclusion(e: Exclusion) = viewModelScope.launch { c.avExclusions.remove(e) }
    fun setRuleEnabled(id: String, enabled: Boolean) = viewModelScope.launch { c.avConfig.setRuleEnabled(id, enabled) }
    fun resetRules() = viewModelScope.launch { c.avConfig.resetRules() }
    fun clearHistory() = viewModelScope.launch {
        c.avScans.clear()
        _last.value = null
        _message.value = "Historial borrado"
    }
    suspend fun loadRecord(id: String): ScanRecord? = c.avScans.load(id)
    fun consume() {
        _message.value = null
    }

    override fun onCleared() {
        job?.cancel()
        super.onCleared()
    }
}

@Composable
fun AntivirusScreen(onBack: () -> Unit, onOpenDetail: (scanId: String, index: Int) -> Unit) {
    val vm = turboViewModel { AntivirusViewModel(it) }
    val progress by vm.progress.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val last by vm.last.collectAsStateWithLifecycle()
    val exclusions by vm.exclusions.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pickingApps by rememberSaveable { mutableStateOf(false) }

    // Selector del sistema: solo devuelve un URI; el APK no se ejecuta ni se instala.
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.start(ScanMode.APK_FILE, apkUri = uri)
    }

    // Reloj para el tiempo transcurrido: solo se actualiza mientras hay un análisis en curso.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(progress.running) {
        if (progress.running) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it.take(300))
            vm.consume()
        }
    }

    TurboScaffold("Antivirus", onBack, snackbar = snackbar) { padding ->
        Column(Modifier.padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                listOf("Análisis", "Historial", "Exclusiones", "Ajustes").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) })
                }
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(16.dp),
            ) {
                when (tab) {
                    0 -> scanTab(
                        progress = progress,
                        last = last,
                        now = now,
                        onStart = { mode -> vm.start(mode) },
                        onStop = vm::stop,
                        onOpen = onOpenDetail,
                        onPickApk = { apkPicker.launch(APK_MIME_TYPES) },
                        onPickApps = {
                            vm.loadApps()
                            pickingApps = true
                        },
                    )
                    1 -> historyTab(history, vm, onOpenDetail)
                    2 -> item { ExclusionsPanel(exclusions, apps, vm) }
                    else -> item { RulesSettings(config, vm, history.isNotEmpty()) }
                }
            }
        }
    }

    if (pickingApps) {
        AppPickerDialog(
            title = "Analizar apps instaladas",
            apps = apps,
            initial = emptySet(),
            onConfirm = { pkgs ->
                pickingApps = false
                if (pkgs.isNotEmpty()) vm.start(ScanMode.SELECTED_APPS, packages = pkgs)
            },
            onDismiss = { pickingApps = false },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Pestaña Análisis
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.scanTab(
    progress: ScanProgress,
    last: ScanRecord?,
    now: Long,
    onStart: (ScanMode) -> Unit,
    onStop: () -> Unit,
    onOpen: (String, Int) -> Unit,
    onPickApk: () -> Unit,
    onPickApps: () -> Unit,
) {
    item { StatusCard(last) }
    item { ScanActions(running = progress.running, onStart = onStart, onPickApk = onPickApk, onPickApps = onPickApps) }
    if (progress.running) item { ProgressCard(progress, now, onStop) }
    if (last != null) {
        item { ResultsHeader(last) }
        itemsIndexed(last.items) { index, item ->
            ResultRow(item) { onOpen(last.id, index) }
        }
    }
}

@Composable
private fun StatusCard(last: ScanRecord?) {
    SectionCard(title = "Estado", icon = Icons.Default.VerifiedUser, accent = TurboColors.Teal) {
        Text(
            if (last == null) "Aún no has analizado nada." else "Último análisis: ${formatDate(last.startedAt)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Análisis heurístico bajo demanda. Sin servicio en segundo plano. Ningún antivirus garantiza detectar todo el malware: " +
                "una detección es una señal para revisar, y la ausencia de detecciones no garantiza que una app sea segura. " +
                "Nada se elimina ni se desinstala automáticamente.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Reglas activas: ${ThreatDatabase.rules.size} (ver Ajustes)", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ScanActions(running: Boolean, onStart: (ScanMode) -> Unit, onPickApk: () -> Unit, onPickApps: () -> Unit) {
    SectionCard(title = "Analizar", icon = Icons.Default.Search) {
        Button(
            onClick = { onStart(ScanMode.NOW) },
            enabled = !running,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) { Text("Analizar ahora") }
        Text("Apps de usuario y APK de Descargas. Recomendado.", style = MaterialTheme.typography.bodySmall)

        OutlinedButton(onClick = { onStart(ScanMode.QUICK) }, enabled = !running, modifier = Modifier.fillMaxWidth()) { Text("Análisis rápido") }
        Text("Solo apps de usuario instaladas. Sin hashes SHA-256.", style = MaterialTheme.typography.bodySmall)

        OutlinedButton(onClick = { onStart(ScanMode.FULL) }, enabled = !running, modifier = Modifier.fillMaxWidth()) { Text("Análisis completo") }
        Text("Todas las apps (incluidas las del sistema) con SHA-256 y APK de Descargas. Tarda más.", style = MaterialTheme.typography.bodySmall)

        OutlinedButton(onClick = onPickApk, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Description, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Analizar APK seleccionado")
        }
        Text("Elige un archivo .apk. Se lee sin instalarlo ni ejecutarlo.", style = MaterialTheme.typography.bodySmall)

        OutlinedButton(onClick = onPickApps, enabled = !running, modifier = Modifier.fillMaxWidth()) { Text("Analizar aplicaciones instaladas") }
        Text("Elige una o varias apps instaladas.", style = MaterialTheme.typography.bodySmall)
    }
}

/** Estado del análisis: barra, contadores, tiempo y botón para detenerlo. */
@Composable
private fun ProgressCard(p: ScanProgress, now: Long, onStop: () -> Unit) {
    val fraction = if (p.total == 0) null else (p.done.toFloat() / p.total).coerceIn(0f, 1f)
    SectionCard(title = "${p.mode?.label ?: "Análisis"} en curso", icon = Icons.Default.Refresh, accent = TurboColors.Sky) {
        Text(
            if (p.total == 0) "Preparando…" else "${p.done} de ${p.total} elementos",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (fraction == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Amenazas: ${p.threats}", style = MaterialTheme.typography.bodySmall)
            Text("Tiempo: ${formatDuration((now - p.startedAt).coerceAtLeast(0L))}", style = MaterialTheme.typography.bodySmall)
        }
        p.current?.let {
            Text("Analizando: $it", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        p.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TurboColors.Warn) }
        Button(
            onClick = onStop,
            colors = ButtonDefaults.buttonColors(containerColor = TurboColors.Bad),
        ) { Text("Detener análisis") }
    }
}

@Composable
private fun ResultsHeader(r: ScanRecord) {
    val threats = r.items.count { it.isThreat }
    SectionCard(title = "Resultados · ${r.mode.label}", icon = Icons.Default.CheckCircle, accent = if (threats > 0) TurboColors.Bad else TurboColors.Good) {
        Text(
            "${formatDate(r.startedAt)} · ${formatDuration(r.finishedAt - r.startedAt)}" + if (r.completed) "" else " · detenido",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("${r.items.count { it.status != ThreatStatus.NOT_ANALYZED }} analizados", TurboColors.Sky)
            Pill("$threats amenazas", if (threats > 0) TurboColors.Bad else TurboColors.Good)
            if (r.excludedCount > 0) Pill("${r.excludedCount} excluidos", TurboColors.Violet)
        }
        r.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TurboColors.Warn) }
        Text("Toca un elemento para ver los detalles.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ResultRow(item: ScanItem, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val pkg = item.snapshot.packageName
            if (item.snapshot.source == ScanSource.INSTALLED_APP && pkg != null) {
                AppIcon(pkg, 36.dp)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    pkg ?: item.snapshot.path ?: "No disponible",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Pill(item.status.label, antivirusStatusColor(item.status))
        }
        val detail = when {
            item.error != null -> item.error
            item.status == ThreatStatus.NOT_ANALYZED -> "No llegó a analizarse"
            item.findings.isEmpty() -> "Sin hallazgos"
            else -> "Riesgo ${item.riskScore}/100 · ${item.findings.size} motivo(s)"
        }
        Text(detail, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------------------------------------
// Pestaña Historial
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.historyTab(history: List<ScanSummary>, vm: AntivirusViewModel, onOpen: (String, Int) -> Unit) {
    if (history.isEmpty()) item { EmptyState("Aún no hay análisis guardados") }
    items(history, key = { it.id }) { s -> HistoryCard(s, vm, onOpen) }
}

@Composable
private fun HistoryCard(s: ScanSummary, vm: AntivirusViewModel, onOpen: (String, Int) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var record by remember { mutableStateOf<ScanRecord?>(null) }
    // Solo se carga el resultado completo al abrir la tarjeta (ahorra memoria).
    LaunchedEffect(expanded) {
        if (expanded && record == null) record = vm.loadRecord(s.id)
    }
    SectionCard(
        title = s.mode.label,
        icon = if (s.threats > 0) Icons.Default.GppBad else Icons.Default.VerifiedUser,
        accent = if (s.threats > 0) TurboColors.Bad else TurboColors.Good,
        onClick = { expanded = !expanded },
    ) {
        Text("${formatDate(s.startedAt)} · ${formatDuration(s.durationMs)}", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("${s.analyzed} analizados", TurboColors.Sky)
            Pill("${s.threats} amenazas", if (s.threats > 0) TurboColors.Bad else TurboColors.Good)
            if (s.excluded > 0) Pill("${s.excluded} excluidos", TurboColors.Violet)
            if (!s.completed) Pill("Detenido", TurboColors.Warn)
        }
        if (expanded) {
            val rec = record
            when {
                rec == null -> Text("Cargando…", style = MaterialTheme.typography.bodySmall)
                else -> {
                    rec.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TurboColors.Warn) }
                    val threatItems = rec.items.withIndex().filter { it.value.isThreat }
                    if (threatItems.isEmpty()) {
                        Text("Sin amenazas detectadas en este análisis.", style = MaterialTheme.typography.bodySmall)
                    }
                    threatItems.forEach { (index, item) ->
                        TextButton(onClick = { onOpen(rec.id, index) }) {
                            Text("${item.title} · ${item.status.label}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pestaña Exclusiones
// ---------------------------------------------------------------------------------------------

@Composable
private fun ExclusionsPanel(list: List<Exclusion>, apps: List<AppEntry>, vm: AntivirusViewModel) {
    var addingApp by rememberSaveable { mutableStateOf(false) }
    var addingPath by rememberSaveable { mutableStateOf(false) }
    SectionCard(title = "Exclusiones · ${list.size}", icon = Icons.Default.Block, accent = TurboColors.Violet) {
        Text(
            "Las apps y rutas excluidas no se analizan ni aparecen en los resultados. Úsalo solo con elementos en los que confíes.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                vm.loadApps()
                addingApp = true
            }) { Text("Excluir app") }
            OutlinedButton(onClick = { addingPath = true }) { Text("Excluir ruta") }
        }
        if (list.isEmpty()) Text("Lista vacía", style = MaterialTheme.typography.bodySmall)
        list.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (e.type == ExclusionType.PACKAGE) vm.label(e.value) else e.value,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (e.type == ExclusionType.PACKAGE) "Paquete: ${e.value}" else "Ruta (prefijo)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { vm.removeExclusion(e) }) { Icon(Icons.Default.Close, "Quitar exclusión") }
            }
        }
    }
    if (addingApp) {
        AppPickerDialog(
            title = "Excluir apps",
            apps = apps,
            initial = emptySet(),
            onConfirm = { pkgs ->
                addingApp = false
                pkgs.forEach { vm.addExclusion(Exclusion(ExclusionType.PACKAGE, it)) }
            },
            onDismiss = { addingApp = false },
        )
    }
    if (addingPath) {
        PathDialog(
            onConfirm = { path ->
                addingPath = false
                vm.addExclusion(Exclusion(ExclusionType.PATH, path))
            },
            onDismiss = { addingPath = false },
        )
    }
}

@Composable
private fun PathDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Excluir ruta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Se excluyen las rutas que empiecen por este texto.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Ruta") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text("Excluir") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ---------------------------------------------------------------------------------------------
// Pestaña Ajustes
// ---------------------------------------------------------------------------------------------

@Composable
private fun RulesSettings(config: AntivirusConfig, vm: AntivirusViewModel, hasHistory: Boolean) {
    var confirmClear by remember { mutableStateOf(false) }
    val active = ThreatDatabase.rules.count { it.id !in config.disabledRules }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = "Reglas de detección · $active/${ThreatDatabase.rules.size} activas", icon = Icons.Default.Settings, accent = TurboColors.Teal) {
            Text(
                "Desactiva las reglas que te generen falsos positivos. Para cambiar textos, severidades o añadir reglas nuevas, edita ThreatDatabase.kt.",
                style = MaterialTheme.typography.bodySmall,
            )
            ThreatDatabase.rules.forEach { rule ->
                val enabled = rule.id !in config.disabledRules
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(rule.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${rule.type.label} · ${rule.severity.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enabled, onCheckedChange = { vm.setRuleEnabled(rule.id, it) })
                }
            }
            TextButton(onClick = { vm.resetRules() }) { Text("Restablecer reglas") }
        }
        SectionCard(title = "Historial", icon = Icons.Default.History) {
            Text("Se guardan los últimos 20 análisis solo en este dispositivo.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { confirmClear = true }, enabled = hasHistory) { Text("Borrar historial") }
        }
        SectionCard(title = "Privacidad y seguridad", icon = Icons.Default.Warning, accent = TurboColors.Warn) {
            Text(
                "El antivirus no ejecuta APK, no los instala, no envía datos a Internet y no elimina nada automáticamente. " +
                    "Desinstalar una app siempre requiere tu confirmación. No necesita root ni Shizuku.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            title = "Borrar historial",
            message = "Se eliminarán todos los análisis guardados. Las exclusiones no se borran.",
            confirmText = "Borrar",
            dangerous = true,
            onConfirm = {
                confirmClear = false
                vm.clearHistory()
            },
            onDismiss = { confirmClear = false },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Utilidades compartidas con la pantalla de detalle
// ---------------------------------------------------------------------------------------------

@Composable
internal fun antivirusStatusColor(status: ThreatStatus): Color = when (status) {
    ThreatStatus.SAFE -> TurboColors.Good
    ThreatStatus.SUSPICIOUS -> TurboColors.Warn
    ThreatStatus.HIGH_RISK -> TurboColors.Bad
    ThreatStatus.UNKNOWN -> TurboColors.Sky
    ThreatStatus.NOT_ANALYZED -> MaterialTheme.colorScheme.onSurfaceVariant
}
