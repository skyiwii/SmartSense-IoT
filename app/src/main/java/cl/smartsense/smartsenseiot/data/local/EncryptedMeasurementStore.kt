package cl.smartsense.smartsenseiot.data.local

import android.content.Context
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.security.KeystoreCipher
import cl.smartsense.smartsenseiot.domain.model.MeasurementRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Almacenamiento temporal local de mediciones pendientes de sincronizar.
 *
 * - Se usa cuando no hay internet o Firebase no responde (continuidad del servicio).
 * - El archivo está en el almacenamiento privado de la app y CIFRADO con AES-256-GCM
 *   (clave en Android Keystore): ni con acceso al archivo se pueden leer los datos.
 * - Capacidad limitada (gestión de capacidad): si se llena, se descartan las más antiguas.
 * - Escritura atómica (archivo temporal + rename) para no corromper datos ante un cierre.
 */
class EncryptedMeasurementStore(
    context: Context,
    private val capacity: Int = DEFAULT_CAPACITY
) {
    private val file = File(context.applicationContext.filesDir, FILE_NAME)
    private val cipher = KeystoreCipher(KEY_ALIAS)
    private val mutex = Mutex()
    private var cache: MutableList<MeasurementRecord>? = null

    suspend fun add(records: List<MeasurementRecord>) {
        if (records.isEmpty()) return
        mutex.withLock {
            val list = load()
            val known = list.mapTo(HashSet()) { it.ownerUid + it.deviceId + it.timestamp }
            records.filter { known.add(it.ownerUid + it.deviceId + it.timestamp) }.forEach(list::add)
            while (list.size > capacity) list.removeAt(0)
            persist(list)
        }
    }

    /** Devuelve hasta [limit] mediciones del usuario indicado, de la más antigua a la más nueva. */
    suspend fun peek(ownerUid: String, limit: Int): List<MeasurementRecord> = mutex.withLock {
        load().asSequence().filter { it.ownerUid == ownerUid }.sortedBy { it.timestamp }.take(limit).toList()
    }

    suspend fun remove(records: List<MeasurementRecord>) {
        if (records.isEmpty()) return
        mutex.withLock {
            val keys = records.mapTo(HashSet()) { it.ownerUid + it.deviceId + it.timestamp }
            val list = load()
            list.removeAll { (it.ownerUid + it.deviceId + it.timestamp) in keys }
            persist(list)
        }
    }

    suspend fun count(ownerUid: String): Int = mutex.withLock { load().count { it.ownerUid == ownerUid } }

    /** Borra los datos de un usuario (p. ej. al eliminar su cuenta). */
    suspend fun clear(ownerUid: String) = mutex.withLock {
        val list = load()
        list.removeAll { it.ownerUid == ownerUid }
        persist(list)
    }

    private suspend fun load(): MutableList<MeasurementRecord> {
        cache?.let { return it }
        val loaded = withContext(Dispatchers.IO) { readFile() }
        cache = loaded
        return loaded
    }

    private fun readFile(): MutableList<MeasurementRecord> {
        if (!file.exists()) return mutableListOf()
        val plain = cipher.decrypt(file.readBytes())
        if (plain == null) {
            // Integridad comprometida o clave invalidada: no se usan datos no confiables.
            SecureLog.w(TAG, "Búfer local ilegible; se descarta")
            file.delete()
            return mutableListOf()
        }
        return try {
            val array = JSONArray(plain.toString(Charsets.UTF_8))
            MutableList(array.length()) { i -> array.getJSONObject(i).toRecord() }
        } catch (e: org.json.JSONException) {
            SecureLog.w(TAG, "Formato del búfer local inválido", e)
            mutableListOf()
        } finally {
            plain.fill(0)
        }
    }

    private suspend fun persist(list: List<MeasurementRecord>) = withContext(Dispatchers.IO) {
        if (list.isEmpty()) {
            file.delete()
            return@withContext
        }
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        val plain = array.toString().toByteArray(Charsets.UTF_8)
        val encrypted = cipher.encrypt(plain)
        plain.fill(0)

        val temp = File(file.parentFile, "$FILE_NAME.tmp")
        temp.writeBytes(encrypted)
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }

    private fun MeasurementRecord.toJson() = JSONObject().apply {
        put("u", ownerUid)
        put("d", deviceId)
        put("t", timestamp)
        temperature?.let { put("te", it.toDouble()) }
        humidity?.let { put("h", it.toDouble()) }
        luminosity?.let { put("l", it.toDouble()) }
        put("b", fromDeviceBuffer)
    }

    private fun JSONObject.toRecord() = MeasurementRecord(
        ownerUid = getString("u"),
        deviceId = getString("d"),
        timestamp = getLong("t"),
        temperature = if (has("te")) getDouble("te").toFloat() else null,
        humidity = if (has("h")) getDouble("h").toFloat() else null,
        luminosity = if (has("l")) getDouble("l").toFloat() else null,
        fromDeviceBuffer = optBoolean("b", false)
    )

    companion object {
        private const val TAG = "MeasurementStore"
        private const val FILE_NAME = "pending_measurements.bin"
        private const val KEY_ALIAS = "smartsense_local_store_v1"
        const val DEFAULT_CAPACITY = 5_000
    }
}
