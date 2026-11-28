package com.turbooptimizer.editor.media

import android.app.ActivityManager
import android.content.Context
import com.turbooptimizer.editor.model.ExportPreset

/** Perfil del dispositivo para elegir valores por defecto que no saturen la RAM. */
object DeviceProfile {
    /** Por debajo de ~5 GB (la RAM "de 4 GB" se reporta como ~3,7 GB) se considera gama baja. */
    private const val LOW_RAM_THRESHOLD_BYTES = 5L * 1024 * 1024 * 1024

    fun isLowRam(context: Context): Boolean {
        val am = context.getSystemService(ActivityManager::class.java) ?: return true
        if (am.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return info.totalMem < LOW_RAM_THRESHOLD_BYTES
    }

    /** En gama baja se exporta a 720p por defecto: menos memoria de códec y más velocidad. */
    fun defaultPreset(context: Context): ExportPreset =
        if (isLowRam(context)) ExportPreset.P720 else ExportPreset.P1080
}
