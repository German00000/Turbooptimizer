package com.turbooptimizer.util

import android.Manifest
import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Comprobaciones y accesos directos a los permisos especiales que concede el usuario.
 * Compatible con Android 10 (API 29) y versiones posteriores.
 */
object Permissions {

    fun granted(ctx: Context, permission: String) =
        ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

    fun hasUsageAccess(ctx: Context): Boolean {
        val aom = ctx.getSystemService(AppOpsManager::class.java)
        val mode = aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) granted(ctx, Manifest.permission.PACKAGE_USAGE_STATS)
        else mode == AppOpsManager.MODE_ALLOWED
    }

    fun canDrawOverlays(ctx: Context) = Settings.canDrawOverlays(ctx)

    /**
     * Acceso a todos los archivos. Android 11+ (API 30): MANAGE_EXTERNAL_STORAGE.
     * Android 10: permisos clásicos de almacenamiento (concedidos en Ajustes de la app).
     */
    fun hasAllFilesAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) &&
            granted(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    /**
     * Notificaciones. Android 13+ tiene permiso de tiempo de ejecución (POST_NOTIFICATIONS).
     * En versiones anteriores basta con que el usuario no las haya desactivado en Ajustes.
     */
    fun hasNotifications(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) granted(ctx, Manifest.permission.POST_NOTIFICATIONS)
        else NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /** Permiso de notificaciones que hay que pedir en tiempo de ejecución (vacío si no aplica). */
    fun notificationPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()

    /** Ajustes de notificaciones de la app (Android 10–12, donde no hay permiso de tiempo de ejecución). */
    fun notificationSettingsIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)

    fun hasMicrophone(ctx: Context) = granted(ctx, Manifest.permission.RECORD_AUDIO)

    /**
     * Acceso completo o parcial. Android 13+: READ_MEDIA_*; Android 14+: «Seleccionar fotos y vídeos».
     * Android 10–12: READ_EXTERNAL_STORAGE.
     */
    fun hasMediaAccess(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
        val full = granted(ctx, Manifest.permission.READ_MEDIA_IMAGES) && granted(ctx, Manifest.permission.READ_MEDIA_VIDEO)
        val partial = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            granted(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        return full || partial
    }

    fun mediaPermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        } else {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        }
    }.toTypedArray()

    fun usageAccessIntent(ctx: Context) =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

    fun overlayIntent(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))

    /** Android 11+: pantalla «Acceso a todos los archivos». Android 10: detalles de la app (permisos de almacenamiento). */
    fun allFilesIntent(ctx: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        else appDetailsIntent(ctx.packageName)

    fun appDetailsIntent(pkg: String) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

    /** Abre una pantalla de Ajustes con alternativas si el fabricante no la implementa. */
    fun open(ctx: Context, intent: Intent, fallback: Intent? = null) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            try {
                val alt = fallback ?: Intent(intent.action)
                ctx.startActivity(alt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                ctx.startActivity(appDetailsIntent(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } catch (_: SecurityException) {
            ctx.startActivity(appDetailsIntent(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
