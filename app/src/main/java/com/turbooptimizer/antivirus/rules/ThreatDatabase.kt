package com.turbooptimizer.antivirus.rules

import com.turbooptimizer.antivirus.model.ComponentKind
import com.turbooptimizer.antivirus.model.Severity

/*
 * ===================================================================================
 *  REGLAS DE DETECCIÓN — EDITA ESTE ARCHIVO PARA AÑADIR, QUITAR O CAMBIAR REGLAS
 * ===================================================================================
 *
 *  - Para añadir una regla: copia un bloque de `rules` y cambia id (único y estable),
 *    nombre, descripción, severidad, tipo, condición y recomendación.
 *  - La severidad fija el peso en la puntuación (Severity.weight, en antivirus/model/AntivirusModels.kt).
 *  - Las reglas pueden desactivarse desde Antivirus → Ajustes sin editar código
 *    (se guarda el id en la configuración).
 *  - Las condiciones disponibles están en ThreatRule.kt: HasAllPermissions,
 *    HasAtLeastPermissions, HasComponentWithPermission, SignerIn, FileHashIn,
 *    TargetSdkBelow, UserAppOnly, InstalledOutsideStores; se combinan con allOf(...) y anyOf(...).
 *
 *  AVISO: son heurísticas basadas en permisos, componentes y metadatos. Una regla que
 *  coincide NO demuestra que una app sea maliciosa, y la ausencia de detecciones NO
 *  garantiza que una app sea segura. Las listas de firmantes y hashes conocidos están
 *  vacías porque TurboOptimizer no incluye una base de firmas de malware; si añades
 *  entradas, usa SHA-256 reales y verificadas.
 * ===================================================================================
 */
object ThreatDatabase {

    private const val P = "android.permission."

    /** Permisos que se muestran como "importantes" en los detalles, con su nombre en español. */
    val importantPermissions: Map<String, String> = mapOf(
        P + "READ_SMS" to "Leer SMS",
        P + "SEND_SMS" to "Enviar SMS",
        P + "RECEIVE_SMS" to "Recibir SMS",
        P + "READ_CALL_LOG" to "Leer registro de llamadas",
        P + "CALL_PHONE" to "Realizar llamadas",
        P + "READ_PHONE_STATE" to "Estado del teléfono",
        P + "READ_CONTACTS" to "Leer contactos",
        P + "CAMERA" to "Cámara",
        P + "RECORD_AUDIO" to "Micrófono",
        P + "ACCESS_FINE_LOCATION" to "Ubicación precisa",
        P + "ACCESS_BACKGROUND_LOCATION" to "Ubicación en segundo plano",
        P + "SYSTEM_ALERT_WINDOW" to "Mostrar sobre otras apps",
        P + "REQUEST_INSTALL_PACKAGES" to "Instalar otras apps",
        P + "MANAGE_EXTERNAL_STORAGE" to "Acceso a todos los archivos",
        P + "PACKAGE_USAGE_STATS" to "Acceso de uso",
        P + "BIND_ACCESSIBILITY_SERVICE" to "Servicio de accesibilidad",
        P + "BIND_DEVICE_ADMIN" to "Administrador del dispositivo",
        P + "BIND_NOTIFICATION_LISTENER_SERVICE" to "Leer notificaciones",
    )

    /** Permisos sensibles que cuentan para la regla "muchos permisos sensibles". */
    private val sensitivePermissions: Set<String> = setOf(
        P + "READ_SMS", P + "READ_CALL_LOG", P + "READ_CONTACTS", P + "CAMERA",
        P + "RECORD_AUDIO", P + "ACCESS_FINE_LOCATION", P + "READ_PHONE_STATE", P + "CALL_PHONE",
    )

    /** Instaladores de tiendas conocidas. Una app de usuario instalada desde otro origen se marca como dato informativo. */
    private val knownStores: Set<String> = setOf(
        "com.android.vending",
        "com.amazon.venezia",
        "com.sec.android.app.samsungapps",
        "com.huawei.appmarket",
    )

    /**
     * Firmantes (SHA-256 del certificado) conocidos como maliciosos. VACÍO por defecto: no hay base de firmas incluida.
     * Añade aquí hashes verificados en lugar de inventarlos.
     */
    private val knownBadSigners: Set<String> = emptySet()

    /** Hashes SHA-256 de APK conocidos como maliciosos. VACÍO por defecto (ver nota anterior). */
    private val knownBadFileHashes: Set<String> = emptySet()

    val rules: List<ThreatRule> = listOf(
        ThreatRule(
            id = "SMS_READ_SEND",
            name = "Lectura y envío de SMS",
            description = "La app puede leer y enviar SMS. Es común en mensajería o apps de verificación, pero también aparece en software que intercepta códigos de un solo uso.",
            severity = Severity.MEDIUM,
            type = DetectionType.PERMISSION_COMBINATION,
            condition = allOf(HasAllPermissions(setOf(P + "READ_SMS", P + "SEND_SMS"))),
            recommendation = "Comprueba que la app es de confianza y que necesita leer y enviar SMS.",
        ),
        ThreatRule(
            id = "SMS_RECEIVE_INSTALL",
            name = "Recibir SMS e instalar apps",
            description = "Combina recibir SMS con instalar otras apps. Esta combinación puede ser legítima, pero es un patrón típico de software malicioso.",
            severity = Severity.HIGH,
            type = DetectionType.PERMISSION_COMBINATION,
            condition = allOf(HasAllPermissions(setOf(P + "RECEIVE_SMS", P + "REQUEST_INSTALL_PACKAGES"))),
            recommendation = "Revisa el origen de la app. Si no la instalaste a propósito, desinstálala.",
        ),
        ThreatRule(
            id = "ACCESSIBILITY_SERVICE",
            name = "Servicio de accesibilidad",
            description = "La app declara un servicio de accesibilidad. Muchas apps legítimas lo usan, pero puede leer la pantalla y pulsar botones en nombre del usuario.",
            severity = Severity.MEDIUM,
            type = DetectionType.COMPONENT,
            condition = allOf(HasComponentWithPermission(ComponentKind.SERVICE, P + "BIND_ACCESSIBILITY_SERVICE")),
            recommendation = "Actívalo solo si confías en la app. Revísalo en Ajustes > Accesibilidad.",
        ),
        ThreatRule(
            id = "ACCESSIBILITY_OVERLAY",
            name = "Accesibilidad con superposición",
            description = "Servicio de accesibilidad combinado con 'mostrar sobre otras apps'. Esta mezcla se usa para tapar pantallas y engañar al usuario.",
            severity = Severity.HIGH,
            type = DetectionType.PERMISSION_COMBINATION,
            condition = allOf(
                HasComponentWithPermission(ComponentKind.SERVICE, P + "BIND_ACCESSIBILITY_SERVICE"),
                HasAllPermissions(setOf(P + "SYSTEM_ALERT_WINDOW")),
            ),
            recommendation = "Desactiva el servicio de accesibilidad y quita el permiso de superposición si no reconoces la app.",
        ),
        ThreatRule(
            id = "DEVICE_ADMIN",
            name = "Administrador del dispositivo",
            description = "La app se registra como administrador del dispositivo. Puede bloquear la pantalla o impedir su desinstalación. Lo usan algunas apps de empresa.",
            severity = Severity.HIGH,
            type = DetectionType.COMPONENT,
            condition = allOf(HasComponentWithPermission(ComponentKind.RECEIVER, P + "BIND_DEVICE_ADMIN")),
            recommendation = "Revisa Ajustes > Seguridad > Administradores del dispositivo y desactívalo si no lo esperas.",
        ),
        ThreatRule(
            id = "NOTIFICATION_LISTENER",
            name = "Lectura de notificaciones",
            description = "La app puede leer todas las notificaciones, incluidos códigos y mensajes privados.",
            severity = Severity.MEDIUM,
            type = DetectionType.COMPONENT,
            condition = allOf(HasComponentWithPermission(ComponentKind.SERVICE, P + "BIND_NOTIFICATION_LISTENER_SERVICE")),
            recommendation = "Comprueba si la app necesita leer notificaciones (p. ej. un reloj inteligente o un gestor de notificaciones).",
        ),
        ThreatRule(
            id = "INSTALL_OTHER_APPS",
            name = "Puede instalar otras apps",
            description = "La app pide el permiso para instalar APK. Lo necesitan las tiendas y los instaladores, pero también puede usarse para instalar software no deseado.",
            severity = Severity.LOW,
            type = DetectionType.PERMISSION_COMBINATION,
            condition = allOf(HasAllPermissions(setOf(P + "REQUEST_INSTALL_PACKAGES"))),
            recommendation = "Es normal en tiendas y gestores de archivos. Si no lo esperas, retira el permiso en Ajustes.",
        ),
        ThreatRule(
            id = "MANY_SENSITIVE_PERMISSIONS",
            name = "Muchos permisos sensibles",
            description = "La app pide cinco o más permisos sensibles (cámara, micrófono, ubicación, contactos, llamadas, SMS). Puede ser legítimo en apps de comunicación o de mapas.",
            severity = Severity.LOW,
            type = DetectionType.PERMISSION_COMBINATION,
            condition = allOf(HasAtLeastPermissions(5, sensitivePermissions)),
            recommendation = "Revisa qué permisos realmente usa la app y retira los que no necesite.",
        ),
        ThreatRule(
            id = "OLD_TARGET_SDK",
            name = "SDK objetivo antiguo",
            description = "La app apunta a una versión muy antigua de Android. Android aplica menos protecciones a estas apps.",
            severity = Severity.LOW,
            type = DetectionType.METADATA,
            condition = allOf(UserAppOnly, TargetSdkBelow(26)),
            recommendation = "Una app abandonada puede tener fallos de seguridad. Busca una versión actualizada.",
        ),
        ThreatRule(
            id = "OUTSIDE_STORE",
            name = "Instalada fuera de una tienda",
            description = "La app de usuario no proviene de una tienda conocida. Es habitual con APK descargados o instalados con ADB.",
            severity = Severity.LOW,
            type = DetectionType.INSTALL_SOURCE,
            condition = allOf(UserAppOnly, InstalledOutsideStores(knownStores)),
            recommendation = "Si no sabes de dónde viene, desinstálala o verifica su origen.",
        ),
        ThreatRule(
            id = "KNOWN_BAD_SIGNER",
            name = "Firmante conocido como malicioso",
            description = "El certificado de la app está en la lista de firmantes conocidos como maliciosos.",
            severity = Severity.HIGH,
            type = DetectionType.SIGNER,
            condition = allOf(SignerIn(knownBadSigners)),
            recommendation = "No instales ni conserves esta app. Desinstálala.",
        ),
        ThreatRule(
            id = "KNOWN_BAD_HASH",
            name = "APK conocido como malicioso",
            description = "El hash SHA-256 del archivo coincide con la lista de APK conocidos como maliciosos.",
            severity = Severity.HIGH,
            type = DetectionType.FILE_HASH,
            condition = allOf(FileHashIn(knownBadFileHashes)),
            recommendation = "Elimina el archivo. Si ya lo instalaste, desinstala la app.",
        ),
    )
}
