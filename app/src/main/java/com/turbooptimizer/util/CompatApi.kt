package com.turbooptimizer.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager

/**
 * Envoltorios de APIs que no existen en todas las versiones soportadas (Android 10 = API 29 en adelante).
 * Cada función usa la API nueva solo si el dispositivo la tiene y, si no, una alternativa compatible.
 * Así la app funciona igual en Android 10 que en las versiones más recientes.
 */
object CompatApi {


    // ---------- PackageManager (las *Flags.of() son de API 33; antes, flags Int) ----------

    @Suppress("DEPRECATION")
    fun installedApplications(pm: PackageManager, flags: Int): List<ApplicationInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(flags.toLong()))
        else pm.getInstalledApplications(flags)

    @Suppress("DEPRECATION")
    fun applicationInfo(pm: PackageManager, pkg: String, flags: Int): ApplicationInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(flags.toLong()))
        else pm.getApplicationInfo(pkg, flags)

    @Suppress("DEPRECATION")
    fun packageInfo(pm: PackageManager, pkg: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else pm.getPackageInfo(pkg, flags)

    @Suppress("DEPRECATION")
    fun packageArchiveInfo(pm: PackageManager, path: String, flags: Int): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else pm.getPackageArchiveInfo(path, flags)

    @Suppress("DEPRECATION")
    fun queryIntentActivities(pm: PackageManager, intent: Intent, flags: Int): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        else pm.queryIntentActivities(intent, flags)

    @Suppress("DEPRECATION")
    fun resolveActivity(pm: PackageManager, intent: Intent, flags: Int): ResolveInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        else pm.resolveActivity(intent, flags)

    /** Instalador de la app: getInstallSourceInfo() es de API 30; antes, getInstallerPackageName(). */
    @Suppress("DEPRECATION")
    fun installerPackage(pm: PackageManager, pkg: String): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) pm.getInstallSourceInfo(pkg).installingPackageName
        else pm.getInstallerPackageName(pkg)

    // ---------- Broadcasts ----------

    /**
     * Último ACTION_BATTERY_CHANGED (broadcast fijo, sin receptor). registerReceiver(…, flags) es de API 33;
     * con receptor null la sobrecarga sin flags funciona en todas las versiones.
     */
    fun stickyBatteryIntent(context: Context): Intent? =
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    // ---------- Servicios en primer plano ----------

    /** Tipo "specialUse" (API 34+). En versiones anteriores 0 = sin tipo, que es válido desde API 29. */
    fun fgsTypeSpecialUse(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0

    /** Tipo "mediaProjection" (API 29+). */
    fun fgsTypeMediaProjection(): Int = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION

    /** Tipo "microphone" (API 30+). En Android 10 el micrófono se usa igual, sin tipo específico. */
    fun fgsTypeMicrophone(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0

    // ---------- Hardware ----------

    /** Modelo del SoC (API 31+). Null en versiones anteriores o si Android no lo informa. */
    fun socModel(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN } else null

    /** Fabricante del SoC (API 31+). */
    fun socManufacturer(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER.takeIf { it.isNotBlank() && it != Build.UNKNOWN } else null

    /** Margen térmico (API 30+). */
    fun thermalHeadroom(power: PowerManager, forecastSeconds: Int): Float? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { power.getThermalHeadroom(forecastSeconds) }.getOrNull()?.takeIf { !it.isNaN() }
        else null

    /** Estándar Wi-Fi soportado (API 30+). */
    fun wifiStandardSupported(wifi: WifiManager?, standard: Int): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifi != null &&
            runCatching { wifi.isWifiStandardSupported(standard) }.getOrDefault(false)

    /** Banda de 6 GHz (API 30+). */
    fun is6GHzBandSupported(wifi: WifiManager?): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifi != null &&
            runCatching { wifi.is6GHzBandSupported }.getOrDefault(false)
}
