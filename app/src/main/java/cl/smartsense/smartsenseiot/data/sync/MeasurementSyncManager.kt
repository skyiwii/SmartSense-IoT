package cl.smartsense.smartsenseiot.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.local.EncryptedMeasurementStore
import cl.smartsense.smartsenseiot.domain.model.MeasurementRecord
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.domain.repository.IoTRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class SyncStatus(
    val pendingCount: Int = 0,
    val lastSyncAt: Long? = null,
    val online: Boolean = true,
    val syncing: Boolean = false,
    val lastError: String? = null
)

/**
 * Guarda mediciones localmente (cifradas) y las sincroniza con Firebase
 * cuando hay conexión. Garantiza que no se pierdan datos si se corta internet.
 *
 * Optimización de energía y cuota: no se escribe cada lectura (cada 2 s), sino el valor
 * actual cada 30 s y una muestra de historial cada 5 min, en lotes.
 */
class MeasurementSyncManager(
    context: Context,
    private val repository: IoTRepository,
    private val store: EncryptedMeasurementStore,
    private val scope: CoroutineScope,
    private val currentUid: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private var syncJob: Job? = null
    private var retryJob: Job? = null
    private var lastLiveSampleAt = 0L
    private var lastCurrentPublishedAt = 0L
    private var failures = 0

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch {
                _status.update { it.copy(online = true) }
                requestSync()
            }
        }

        override fun onLost(network: Network) {
            scope.launch { _status.update { it.copy(online = isOnline()) } }
        }
    }

    fun start() {
        try {
            connectivity?.registerDefaultNetworkCallback(networkCallback)
        } catch (e: SecurityException) {
            SecureLog.w(TAG, "Sin permiso para observar la red", e)
        }
        _status.update { it.copy(online = isOnline()) }
        refreshPendingCount()
        requestSync()
    }

    fun stop() {
        try {
            connectivity?.unregisterNetworkCallback(networkCallback)
        } catch (_: IllegalArgumentException) {
            // No estaba registrado.
        }
        retryJob?.cancel()
    }

    /**
     * Lectura en vivo:
     * - cada [CURRENT_INTERVAL_MILLIS] se actualiza el documento "actual" (ver datos en Firebase casi en vivo);
     * - cada [HISTORY_INTERVAL_MILLIS] se guarda una muestra en el historial (con respaldo local cifrado).
     */
    fun onLiveReading(deviceId: String, readings: SensorReadings) {
        val uid = currentUid() ?: return
        val now = readings.timestamp ?: clock()
        val record = readings.toRecord(uid, deviceId, now, fromBuffer = false)

        if (now - lastCurrentPublishedAt >= CURRENT_INTERVAL_MILLIS && isOnline()) {
            lastCurrentPublishedAt = now
            scope.launch {
                try {
                    withTimeout(UPLOAD_TIMEOUT_MILLIS) { repository.publishCurrentReading(record) }
                } catch (e: CancellationException) {
                    if (e !is TimeoutCancellationException) throw e
                } catch (e: Exception) {
                    SecureLog.w(TAG, "No se pudo publicar la medición actual", e)
                }
            }
        }

        if (now - lastLiveSampleAt < HISTORY_INTERVAL_MILLIS) return
        lastLiveSampleAt = now
        enqueue(listOf(record))
    }

    /** Mediciones que el microcontrolador guardó mientras estaba sin conexión. */
    fun onBufferedReadings(deviceId: String, samples: List<Pair<Long, SensorReadings>>) {
        val uid = currentUid() ?: return
        enqueue(samples.map { (timestamp, r) -> r.toRecord(uid, deviceId, timestamp, fromBuffer = true) })
    }

    /** Borra las mediciones pendientes del usuario (cierre definitivo de la cuenta). */
    suspend fun clearLocal(uid: String) {
        store.clear(uid)
        refreshPendingCountNow(uid)
    }

    fun requestSync() {
        if (syncJob?.isActive == true) return
        val uid = currentUid() ?: return
        syncJob = scope.launch { syncNow(uid) }
    }

    private fun enqueue(records: List<MeasurementRecord>) {
        if (records.isEmpty()) return
        scope.launch {
            store.add(records)
            refreshPendingCount()
            requestSync()
        }
    }

    private suspend fun syncNow(uid: String) {
        if (!isOnline()) {
            _status.update { it.copy(online = false) }
            return
        }
        _status.update { it.copy(syncing = true, online = true) }
        try {
            while (true) {
                val batch = store.peek(uid, BATCH_SIZE)
                if (batch.isEmpty()) break
                withTimeout(UPLOAD_TIMEOUT_MILLIS) { repository.uploadMeasurements(batch) }
                store.remove(batch)
                failures = 0
                _status.update { it.copy(lastSyncAt = clock(), lastError = null) }
                refreshPendingCountNow(uid)
            }
        } catch (e: TimeoutCancellationException) {
            onSyncFailed("Firebase no respondió; se reintentará", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onSyncFailed("No se pudo sincronizar; los datos siguen guardados en el teléfono", e)
        } finally {
            _status.update { it.copy(syncing = false) }
            refreshPendingCountNow(uid)
        }
    }

    private fun onSyncFailed(message: String, error: Throwable) {
        SecureLog.w(TAG, "Sincronización fallida", error)
        failures++
        _status.update { it.copy(lastError = message) }
        // Reintento con espera creciente (máx. 5 min).
        val wait = minOf(MAX_RETRY_MILLIS, RETRY_BASE_MILLIS shl minOf(failures, 5))
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(wait)
            requestSync()
        }
    }

    private fun refreshPendingCount() {
        val uid = currentUid() ?: return
        scope.launch { refreshPendingCountNow(uid) }
    }

    private suspend fun refreshPendingCountNow(uid: String) {
        val count = store.count(uid)
        _status.update { it.copy(pendingCount = count) }
    }

    private fun isOnline(): Boolean {
        val cm = connectivity ?: return true
        val capabilities = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun SensorReadings.toRecord(uid: String, deviceId: String, timestamp: Long, fromBuffer: Boolean) =
        MeasurementRecord(
            ownerUid = uid,
            deviceId = deviceId,
            timestamp = timestamp,
            temperature = temperature,
            humidity = humidity,
            luminosity = luminosity,
            fromDeviceBuffer = fromBuffer
        )

    companion object {
        private const val TAG = "MeasurementSync"
        const val HISTORY_INTERVAL_MILLIS = 5 * 60_000L
        const val CURRENT_INTERVAL_MILLIS = 30_000L
        private const val BATCH_SIZE = 200
        private const val UPLOAD_TIMEOUT_MILLIS = 15_000L
        private const val RETRY_BASE_MILLIS = 5_000L
        private const val MAX_RETRY_MILLIS = 5 * 60_000L
    }
}
