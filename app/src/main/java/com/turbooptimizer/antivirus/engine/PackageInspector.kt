package com.turbooptimizer.antivirus.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.turbooptimizer.antivirus.model.ComponentInfo
import com.turbooptimizer.antivirus.model.ComponentKind
import com.turbooptimizer.antivirus.model.PackageSnapshot
import com.turbooptimizer.antivirus.model.ScanSource
import com.turbooptimizer.antivirus.model.SignerInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID

/**
 * Lee metadatos de apps instaladas y de archivos APK.
 *
 * SEGURIDAD: solo se usa PackageManager en modo lectura (getPackageInfo / getPackageArchiveInfo).
 * Nunca se ejecuta código del APK ni se instala nada. Los APK elegidos con el selector se copian a
 * la caché privada de la app, se analizan y se borran al terminar.
 *
 * Cuando Android no permite leer un dato, el campo queda en null y la interfaz muestra "No disponible".
 */
class PackageInspector(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val tempDir = File(context.cacheDir, "av_scan")

    /** Paquetes instalados. Con [includeSystem] = false solo apps de usuario. */
    fun installedPackages(includeSystem: Boolean): List<String> =
        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(MATCH_FLAGS))
            .filter { includeSystem || (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map { it.packageName }

    /**
     * APK encontrados en Descargas (hasta [MAX_STORAGE_APKS], profundidad 3).
     * Devuelve también un aviso si no hay acceso al almacenamiento.
     */
    @Suppress("DEPRECATION") // getExternalStoragePublicDirectory: única forma estable de acceder a Descargas
    fun downloadsApks(): Pair<List<File>, String?> {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.canRead()) {
            return emptyList<File>() to "Sin acceso a Descargas: concede \"Acceso a todos los archivos\" para analizar APK descargados."
        }
        val files = dir.walkTopDown().maxDepth(3)
            .filter { it.isFile && it.extension.equals("apk", ignoreCase = true) }
            .take(MAX_STORAGE_APKS)
            .toList()
        return files to null
    }

    /** Lee una app instalada. Lanza excepción si el paquete ya no existe. */
    suspend fun inspectInstalled(packageName: String, withHash: Boolean): PackageSnapshot {
        val pi = pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PKG_FLAGS))
        val ai = pi.applicationInfo ?: throw IOException("Android no devuelve información de la app")
        val sourceDir = ai.sourceDir
        val apk = sourceDir?.let(::File)
        return PackageSnapshot(
            source = ScanSource.INSTALLED_APP,
            packageName = packageName,
            label = ai.loadLabel(pm).toString(),
            path = sourceDir,
            sizeBytes = apk?.takeIf { it.canRead() }?.length(),
            versionName = pi.versionName,
            minSdk = ai.minSdkVersion,
            targetSdk = ai.targetSdkVersion,
            installTime = pi.firstInstallTime,
            updateTime = pi.lastUpdateTime,
            isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            installer = runCatching { pm.getInstallSourceInfo(packageName).installingPackageName }.getOrNull(),
            permissions = pi.requestedPermissions?.toList().orEmpty(),
            components = components(pi),
            signers = signers(pi.signingInfo),
            apkSha256 = if (withHash && apk != null && apk.canRead()) sha256(apk) else null,
        )
    }

    /** Lee un APK del almacenamiento (ruta real). Siempre calcula SHA-256. */
    suspend fun inspectApkFile(file: File): PackageSnapshot = readArchive(
        file = file,
        displayPath = file.absolutePath,
        apkSha256 = sha256(file),
    )

    /** Lee un APK elegido con el selector del sistema: lo copia a caché, lo analiza y lo borra. */
    suspend fun inspectApkUri(uri: Uri, displayName: String): PackageSnapshot {
        tempDir.mkdirs()
        val temp = File(tempDir, "${UUID.randomUUID()}.apk")
        try {
            copyWithLimit(uri, temp)
            return readArchive(temp, displayPath = displayName, apkSha256 = sha256(temp))
        } finally {
            temp.delete()
        }
    }

    /** Nombre del archivo que muestra el selector (para mostrarlo y para exclusiones por ruta). */
    fun displayName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "APK seleccionado"

    /** Lee el manifiesto del APK con PackageManager (sin ejecutarlo). */
    private fun readArchive(file: File, displayPath: String, apkSha256: String?): PackageSnapshot {
        val pi = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(PKG_FLAGS))
            ?: throw IOException("No se pudo leer el APK: archivo dañado o formato no compatible")
        val ai = pi.applicationInfo ?: throw IOException("El APK no contiene información de aplicación")
        // Necesario para que PackageManager resuelva etiqueta y recursos de un APK que no está instalado.
        ai.sourceDir = file.absolutePath
        ai.publicSourceDir = file.absolutePath
        return PackageSnapshot(
            source = ScanSource.APK_FILE,
            packageName = pi.packageName,
            label = ai.loadLabel(pm).toString(),
            path = displayPath,
            sizeBytes = file.length(),
            versionName = pi.versionName,
            minSdk = ai.minSdkVersion,
            targetSdk = ai.targetSdkVersion,
            installTime = null,
            updateTime = null,
            isSystem = false,
            installer = null,
            permissions = pi.requestedPermissions?.toList().orEmpty(),
            components = components(pi),
            signers = signers(pi.signingInfo),
            apkSha256 = apkSha256,
        )
    }

    private fun components(pi: PackageInfo): List<ComponentInfo> = buildList {
        pi.activities?.forEach { add(ComponentInfo(ComponentKind.ACTIVITY, it.name, it.permission)) }
        pi.services?.forEach { add(ComponentInfo(ComponentKind.SERVICE, it.name, it.permission)) }
        pi.receivers?.forEach { add(ComponentInfo(ComponentKind.RECEIVER, it.name, it.permission)) }
        pi.providers?.forEach { add(ComponentInfo(ComponentKind.PROVIDER, it.name, it.readPermission ?: it.writePermission)) }
    }

    private fun signers(info: SigningInfo?): List<SignerInfo>? {
        val sigs = info?.apkContentsSigners ?: return null
        return sigs.map { sig ->
            val bytes = sig.toByteArray()
            SignerInfo(sha256 = sha256(bytes), subject = subjectOf(bytes))
        }
    }

    private fun subjectOf(certBytes: ByteArray): String? = runCatching {
        (CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(certBytes)) as X509Certificate)
            .subjectX500Principal.name
    }.getOrNull()

    /** Copia el URI a [dest] respetando [MAX_APK_BYTES] y la cancelación. */
    private suspend fun copyWithLimit(uri: Uri, dest: File) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No se puede abrir el archivo seleccionado")
        input.use { ins ->
            dest.outputStream().use { out ->
                val buf = ByteArray(BUFFER_BYTES)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = ins.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_APK_BYTES) throw IOException("El APK supera el límite de 512 MB")
                    out.write(buf, 0, n)
                }
            }
        }
    }

    /** SHA-256 de un archivo en streaming (no carga el APK completo en memoria). Cancelable. */
    private suspend fun sha256(file: File): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(BUFFER_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = ins.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().toHex()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    companion object {
        /** Banderas para leer permisos, componentes y firmantes en una sola llamada. */
        private const val PKG_FLAGS: Long =
            (PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_SIGNING_CERTIFICATES).toLong()
        private const val MATCH_FLAGS: Long = PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
        private const val BUFFER_BYTES = 64 * 1024

        /** Límite de tamaño de un APK analizado (evita llenar el almacenamiento de caché). */
        const val MAX_APK_BYTES = 512L * 1024 * 1024

        /** Máximo de APK de Descargas que se analizan en un mismo análisis. */
        const val MAX_STORAGE_APKS = 300
    }
}
