package com.turbooptimizer.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * true mientras alguna Activity de la app está visible (entre onStart y onStop).
 * Sirve para bajar la frecuencia del monitor cuando la interfaz no se ve (p. ej. durante un juego,
 * cuando solo queda el overlay). No usa librerías extra: basta un contador de Activities iniciadas.
 */
object AppVisibility : Application.ActivityLifecycleCallbacks {

    private var started = 0
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    fun install(app: Application) = app.registerActivityLifecycleCallbacks(this)

    override fun onActivityStarted(activity: Activity) {
        started++
        _visible.value = true
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        // Un cambio de configuración (rotación) detiene y reinicia la Activity: no cuenta como salir.
        if (started == 0 && !activity.isChangingConfigurations) _visible.value = false
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
