package cl.smartsense.smartsenseiot.data.repository

import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.MeasurementRecord
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.domain.repository.DeviceClaimResult
import cl.smartsense.smartsenseiot.domain.repository.IoTRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import java.util.Calendar

/**
 * Datos en Firestore, aislados por usuario (ISO/IEC 27001 A.5.15 / A.8.3):
 *
 *   usuarios/{uid}                                   perfil
 *   usuarios/{uid}/configuracion/umbrales            reglas del modo AUTO
 *   usuarios/{uid}/dispositivos/{deviceId}           dispositivo (id seudónimo)
 *   usuarios/{uid}/dispositivos/{deviceId}/mediciones/actual
 *   usuarios/{uid}/dispositivos/{deviceId}/actuadores/actual
 *   usuarios/{uid}/dispositivos/{deviceId}/historial/{timestamp}
 *   registro_dispositivos/{deviceId}                 dueño del dispositivo (uno por dispositivo)
 *
 * Las reglas de seguridad (firestore.rules) impiden que un usuario lea o
 * escriba datos de otro. La conexión con Firebase usa siempre TLS.
 */
class FirebaseIoTRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : IoTRepository {

    private fun userDocument(): DocumentReference {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("No hay una sesión iniciada")
        return firestore.collection("usuarios").document(uid)
    }

    private fun deviceDocument(deviceId: String) =
        userDocument().collection("dispositivos").document(deviceId)

    private fun configurationDocument() =
        userDocument().collection("configuracion").document("umbrales")

    override suspend fun claimDevice(deviceId: String, displayName: String): DeviceClaimResult {
        val uid = auth.currentUser?.uid ?: return DeviceClaimResult.UNKNOWN
        val registry = firestore.collection("registro_dispositivos").document(deviceId)
        return try {
            val snapshot = registry.get().await()
            when {
                !snapshot.exists() -> {
                    // Las reglas solo permiten crear si no existe y el dueño es quien escribe.
                    registry.set(
                        mapOf(
                            "owner" to uid,
                            "nombre" to displayName.take(40),
                            "registrado" to System.currentTimeMillis()
                        )
                    ).await()
                    DeviceClaimResult.OWNED_BY_ME
                }
                snapshot.getString("owner") == uid -> DeviceClaimResult.OWNED_BY_ME
                else -> DeviceClaimResult.OWNED_BY_OTHER
            }
        } catch (e: FirebaseFirestoreException) {
            // Las reglas niegan la lectura si el documento pertenece a otra cuenta.
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) DeviceClaimResult.OWNED_BY_OTHER
            else DeviceClaimResult.UNKNOWN
        }
    }

    override suspend fun releaseDevice(deviceId: String) {
        firestore.collection("registro_dispositivos").document(deviceId).delete().await()
    }

    override suspend fun publishCurrentReading(record: MeasurementRecord) {
        deviceDocument(record.deviceId).collection("mediciones").document("actual").set(record.toMap()).await()
    }

    override suspend fun uploadMeasurements(records: List<MeasurementRecord>) {
        if (records.isEmpty()) return
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("No hay una sesión iniciada")
        require(records.all { it.ownerUid == uid }) { "Las mediciones pertenecen a otro usuario" }

        records.chunked(MAX_BATCH).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { record ->
                val device = deviceDocument(record.deviceId)
                batch.set(device.collection("historial").document(record.documentId), record.toMap())
            }
            // El último valor también se publica como "actual" para el panel.
            val latest = chunk.maxBy { it.timestamp }
            batch.set(
                deviceDocument(latest.deviceId).collection("mediciones").document("actual"),
                latest.toMap()
            )
            batch.commit().await()
        }
    }

    override suspend fun publishDeviceState(deviceId: String, actuators: ActuatorState, mode: OperationMode) {
        deviceDocument(deviceId).collection("actuadores").document("actual").set(
            mapOf(
                "greenLedOn" to actuators.greenLedOn,
                "redLedOn" to actuators.redLedOn,
                "buzzerOn" to actuators.buzzerOn,
                "mode" to mode.name,
                "timestamp" to System.currentTimeMillis()
            )
        ).await()
    }

    override suspend fun registerDevice(deviceId: String, displayName: String) {
        deviceDocument(deviceId).set(
            mapOf(
                "nombre" to displayName.take(40),
                "ultimaConexion" to System.currentTimeMillis()
            ),
            SetOptions.merge()
        ).await()
    }

    override suspend fun saveConfiguration(configuration: IoTConfiguration) {
        require(configuration.validate() == null) { "Configuración inválida" }
        configurationDocument().set(
            mapOf(
                "warningTemperature" to configuration.warningTemperature,
                "criticalTemperature" to configuration.criticalTemperature,
                "humidityThreshold" to configuration.humidityThreshold,
                "luminosityThreshold" to configuration.luminosityThreshold,
                "greenLedEnabled" to configuration.greenLedEnabled,
                "redLedEnabled" to configuration.redLedEnabled,
                "buzzerEnabled" to configuration.buzzerEnabled,
                "updatedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    override suspend fun loadConfiguration(): IoTConfiguration {
        val snapshot = configurationDocument().get().await()
        if (!snapshot.exists()) return IoTConfiguration()

        val defaults = IoTConfiguration()
        val loaded = IoTConfiguration(
            warningTemperature = snapshot.getDouble("warningTemperature")?.toFloat() ?: defaults.warningTemperature,
            criticalTemperature = snapshot.getDouble("criticalTemperature")?.toFloat() ?: defaults.criticalTemperature,
            humidityThreshold = snapshot.getDouble("humidityThreshold")?.toFloat() ?: defaults.humidityThreshold,
            luminosityThreshold = snapshot.getDouble("luminosityThreshold")?.toFloat() ?: defaults.luminosityThreshold,
            greenLedEnabled = snapshot.getBoolean("greenLedEnabled") ?: true,
            redLedEnabled = snapshot.getBoolean("redLedEnabled") ?: true,
            buzzerEnabled = snapshot.getBoolean("buzzerEnabled") ?: true
        )
        // Validación de entrada: un documento alterado no puede introducir reglas inválidas.
        return if (loaded.validate() == null) loaded else defaults
    }

    override suspend fun getMeasurementHistory(deviceId: String, periodDays: Int): List<SensorReadings> {
        val start = Calendar.getInstance().apply {
            if (periodDays > 1) add(Calendar.DAY_OF_YEAR, -(periodDays - 1))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val snapshot = deviceDocument(deviceId).collection("historial")
            .whereGreaterThanOrEqualTo("timestamp", start)
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limit(MAX_HISTORY_DOCUMENTS)
            .get()
            .await()

        return snapshot.documents.mapNotNull { document ->
            val timestamp = document.getLong("timestamp") ?: return@mapNotNull null
            val readings = SensorReadings(
                temperature = document.getDouble("temperature")?.toFloat(),
                humidity = document.getDouble("humidity")?.toFloat(),
                luminosity = document.getDouble("luminosity")?.toFloat(),
                timestamp = timestamp
            )
            if (readings.hasAnyValue) readings else null
        }
    }

    private fun MeasurementRecord.toMap(): Map<String, Any?> = mapOf(
        "temperature" to temperature,
        "humidity" to humidity,
        "luminosity" to luminosity,
        "timestamp" to timestamp,
        "fromDeviceBuffer" to fromDeviceBuffer
    )

    companion object {
        private const val MAX_BATCH = 200
        private const val MAX_HISTORY_DOCUMENTS = 9_000L // 30 días a 1 muestra cada 5 min
    }
}
