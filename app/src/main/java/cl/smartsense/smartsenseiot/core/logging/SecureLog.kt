package cl.smartsense.smartsenseiot.core.logging

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log

/**
 * Registro de eventos sin datos sensibles (ISO/IEC 27001 A.8.15).
 *
 * - En versiones de producción (no depurables) solo se registran advertencias y errores.
 * - Nunca se deben registrar claves, tramas, correos, contraseñas ni mediciones asociadas a un usuario.
 * - Las excepciones se registran solo por su tipo, no por su mensaje, que podría contener datos.
 */
object SecureLog {

    @Volatile
    private var debugEnabled = false

    fun init(context: Context) {
        debugEnabled = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    }

    fun d(tag: String, message: String) {
        if (debugEnabled) Log.d(tag, message)
    }

    fun i(tag: String, message: String) {
        if (debugEnabled) Log.i(tag, message)
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        Log.w(tag, withType(message, error))
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        Log.e(tag, withType(message, error))
    }

    private fun withType(message: String, error: Throwable?) =
        if (error == null) message else "$message [${error.javaClass.simpleName}]"
}
