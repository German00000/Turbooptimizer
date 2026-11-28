package com.turbooptimizer

import android.app.Application
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import com.turbooptimizer.antivirus.data.AntivirusConfigRepository
import com.turbooptimizer.antivirus.data.ExclusionRepository
import com.turbooptimizer.antivirus.data.ScanRepository
import com.turbooptimizer.antivirus.engine.AntivirusEngine
import com.turbooptimizer.apps.AppRepository
import com.turbooptimizer.core.diagnostics.Diagnostics
import com.turbooptimizer.cleaner.CleanerExecutor
import com.turbooptimizer.cleaner.DuplicateFinder
import com.turbooptimizer.cleaner.StorageScanner
import com.turbooptimizer.core.safety.SafetyGuard
import com.turbooptimizer.core.shizuku.ShizukuManager
import com.turbooptimizer.data.OperationLogRepository
import com.turbooptimizer.data.SettingsRepository
import com.turbooptimizer.device.DeviceInfoProvider
import com.turbooptimizer.game.GameBoostController
import com.turbooptimizer.monitor.FpsMonitor
import com.turbooptimizer.monitor.SystemMonitor
import com.turbooptimizer.monitor.SystemSnapshot
import com.turbooptimizer.optimizer.OptimizationEngine
import com.turbooptimizer.optimizer.RamBoostManager
import com.turbooptimizer.optimizer.UndoManager
import com.turbooptimizer.util.AppVisibility
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Inyección de dependencias manual: un único grafo por proceso. */
class AppContainer(val app: Application) {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsRepository(app)
    val log = OperationLogRepository(app)
    val shizuku = ShizukuManager(app)
    val safety = SafetyGuard(app)
    val apps = AppRepository(app, shizuku)
    val monitor = SystemMonitor(app, shizuku)
    /** Hz máximos del panel: no cambian, se leen una vez (el medidor de FPS los consulta en cada muestra). */
    private val maxRefreshHz: Float by lazy {
        runCatching {
            app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                ?.supportedModes?.maxOfOrNull { it.refreshRate }
        }.getOrNull() ?: 120f
    }
    val fps = FpsMonitor(shizuku) { maxRefreshHz }
    val deviceInfo = DeviceInfoProvider(app)
    val optimizer = OptimizationEngine(app, shizuku, safety, settings, log, apps, monitor)
    val undo = UndoManager(shizuku, settings, log)
    val ramBoost = RamBoostManager(app, shizuku, safety, settings, log, apps, monitor)
    val scanner = StorageScanner(app)
    val duplicates = DuplicateFinder(app)
    val cleaner = CleanerExecutor(app, log)
    val gameBooster = GameBoostController(app, optimizer, undo, log, apps)

    // Antivirus: análisis bajo demanda (ver antivirus/). Sin servicio en segundo plano.
    val avExclusions = ExclusionRepository(app)
    val avConfig = AntivirusConfigRepository(app)
    val avScans = ScanRepository(app)
    val antivirus = AntivirusEngine(app, avExclusions, avConfig, avScans)

    /**
     * Métricas en tiempo real compartidas; solo se calculan mientras alguien las observa.
     * Cada 1 s con la interfaz visible; cada 2 s si solo las usa el servicio de juego (overlay).
     */
    val snapshots: StateFlow<SystemSnapshot?> = monitor
        .stream { if (AppVisibility.visible.value) VISIBLE_INTERVAL_MS else HIDDEN_INTERVAL_MS }
        .stateIn(appScope, SharingStarted.WhileSubscribed(5_000), null)

    fun start() {
        Diagnostics.i(
            "App",
            "Inicio de TurboOptimizer ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.MODEL}",
        )
        shizuku.init()
        appScope.launch { log.load() }
        appScope.launch {
            avScans.refresh()
            avExclusions.refresh()
            avConfig.refresh()
        }
    }

    private companion object {
        const val VISIBLE_INTERVAL_MS = 1_000L
        const val HIDDEN_INTERVAL_MS = 2_000L
    }
}
