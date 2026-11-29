package es.grabadora.llamadas

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings as SystemSettings

/** Qué falta por configurar. */
object SetupState {
    val PERMISSIONS = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.POST_NOTIFICATIONS,
    )

    fun missingPermissions(c: Context) =
        PERMISSIONS.filter { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    fun accessibilityEnabled(c: Context): Boolean {
        val me = ComponentName(c, CallRecorderService::class.java)
        val enabled = SystemSettings.Secure.getString(c.contentResolver, SystemSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun batteryUnrestricted(c: Context) =
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    /** Lista de problemas, vacía si todo está listo para grabar. */
    fun problems(c: Context): List<String> = buildList {
        if (missingPermissions(c).isNotEmpty()) add("faltan permisos")
        if (!accessibilityEnabled(c)) add("el servicio de accesibilidad está desactivado")
        if (!batteryUnrestricted(c)) add("la batería puede cerrar la app")
        if (!ModelDownloader.isReady(c)) add("falta descargar el modelo de transcripción")
    }

    fun permissionLabel(p: String) = when (p) {
        Manifest.permission.RECORD_AUDIO -> "Micrófono"
        Manifest.permission.READ_PHONE_STATE -> "Teléfono"
        Manifest.permission.READ_CALL_LOG -> "Registro de llamadas"
        Manifest.permission.READ_CONTACTS -> "Contactos"
        Manifest.permission.POST_NOTIFICATIONS -> "Notificaciones"
        else -> p
    }
}
