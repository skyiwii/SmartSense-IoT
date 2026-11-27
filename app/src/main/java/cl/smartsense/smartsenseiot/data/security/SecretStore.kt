package cl.smartsense.smartsenseiot.data.security

import android.content.Context
import android.util.Base64
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCrypto
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake

/**
 * Almacén de secretos de la app (ISO/IEC 27001 A.5.17 y A.8.24).
 *
 * - Guarda la clave de emparejamiento derivada (PSK), nunca el código en texto plano.
 * - Los valores se cifran con una clave del Android Keystore antes de escribirse
 *   en SharedPreferences privadas (excluidas de las copias de seguridad).
 * - El último dispositivo usado se guarda solo para la reconexión.
 */
class SecretStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val cipher = KeystoreCipher(KEY_ALIAS)

    /** Valida, deriva (PBKDF2) y guarda la clave. Devuelve un mensaje de error o null. Operación lenta: usar fuera del hilo principal. */
    fun savePairingCode(code: String): String? {
        SspHandshake.validatePairingCode(code)?.let { return it }
        val psk = SspHandshake.derivePairingKey(code)
        return try {
            putEncrypted(KEY_PSK, psk)
            null
        } catch (e: Exception) {
            SecureLog.e(TAG, "No se pudo guardar la clave", e)
            "No se pudo guardar la clave en el almacén seguro."
        } finally {
            SspCrypto.wipe(psk)
        }
    }

    /** Devuelve una copia de la PSK o null si no se ha configurado. El llamador debe borrarla tras usarla. */
    fun pairingKey(): ByteArray? = getDecrypted(KEY_PSK)

    fun hasPairingKey(): Boolean = prefs.contains(KEY_PSK)

    fun clearPairingKey() {
        prefs.edit().remove(KEY_PSK).remove(KEY_LAST_ADDRESS).remove(KEY_LAST_NAME).apply()
    }

    fun saveLastDevice(address: String, name: String) {
        try {
            putEncrypted(KEY_LAST_ADDRESS, address.toByteArray(Charsets.UTF_8))
            putEncrypted(KEY_LAST_NAME, name.toByteArray(Charsets.UTF_8))
        } catch (e: Exception) {
            SecureLog.w(TAG, "No se pudo recordar el dispositivo", e)
        }
    }

    fun lastDevice(): Pair<String, String>? {
        val address = getDecrypted(KEY_LAST_ADDRESS)?.toString(Charsets.UTF_8) ?: return null
        val name = getDecrypted(KEY_LAST_NAME)?.toString(Charsets.UTF_8) ?: "SmartSense"
        return address to name
    }

    /** Borrado completo (cierre de cuenta o restablecimiento). */
    fun wipeAll() {
        prefs.edit().clear().apply()
        cipher.destroyKey()
    }

    private fun putEncrypted(key: String, value: ByteArray) {
        val encrypted = cipher.encrypt(value)
        prefs.edit().putString(key, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    private fun getDecrypted(key: String): ByteArray? {
        val stored = prefs.getString(key, null) ?: return null
        val bytes = try {
            Base64.decode(stored, Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            null
        }
        val plain = bytes?.let { cipher.decrypt(it) }
        if (plain == null) {
            // Dato corrupto o clave invalidada: se descarta en vez de usar algo no confiable.
            SecureLog.w(TAG, "Secreto ilegible; se elimina")
            prefs.edit().remove(key).apply()
        }
        return plain
    }

    companion object {
        private const val TAG = "SecretStore"
        private const val PREFS = "smartsense_secure"
        private const val KEY_ALIAS = "smartsense_secrets_v1"
        private const val KEY_PSK = "pairing_psk"
        private const val KEY_LAST_ADDRESS = "last_device_address"
        private const val KEY_LAST_NAME = "last_device_name"
    }
}
