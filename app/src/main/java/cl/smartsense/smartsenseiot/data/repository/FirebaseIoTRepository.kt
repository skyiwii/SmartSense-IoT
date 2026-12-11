package cl.smartsense.smartsenseiot.data.repository

import android.content.Context
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.MeasurementRecord
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.domain.repository.CloudSnapshot
import cl.smartsense.smartsenseiot.domain.repository.DeviceClaimResult
import cl.smartsense.smartsenseiot.domain.repository.IoTRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

/**
 * Datos en Firestore (reglas en firestore.rules):
 *
 *   usuarios/{uid}                                  perfil (nombre, correo, aceptación de términos)
 *   usuarios/{uid}/configuracion/umbrales           reglas del modo AUTO
 *   usuarios/{uid}/dispositivos/{deviceId}          dispositivos del usuario
 *   registro_dispositivos/{deviceId}                dueño + cuenta de nube del dispositivo
 *   telemetria/{deviceId}/lecturas/{intervalo5min}  historial (lo escriben la app y el dispositivo)
 *   telemetria/{deviceId}/estado/actual             último estado (app o dispositivo)
 *
 * La telemetría pertenece al dispositivo, no a una persona: solo su dueño la lee y solo
 * el dueño o la cuenta del propio dispositivo la escriben. Todo viaja con TLS.
 */
class FirebaseIoTRepository(
    private val context: Context,
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : IoTRepository {

    private fun uid(): String = auth.currentUser?.uid ?: throw IllegalStateException("No hay una sesión iniciada")

    private fun userDocument(): DocumentReference = firestore.collection("usuarios").document(uid())

    private fun registry(deviceId: String) = firestore.collection("registro_dispositivos").document(deviceId)

    private fun telemetry(deviceId: String) = firestore.collection("telemetria").document(deviceId)

    private fun readings(deviceId: String): CollectionReference = telemetry(deviceId).collection("lecturas")

    private fun current(deviceId: String) = telemetry(deviceId).collection("estado").document("actual")

    private fun configurationDocument() = userDocument().collection("configuracion").document("umbrales")

    // ------------------------------------------------------------------ Dispositivos

    override suspend fun claimDevice(
        deviceId: String,
        displayName: String,
        cloudEmail: String,
        cloudPassword: String
    ): DeviceClaimResult {
        val owner = auth.currentUser?.uid ?: return DeviceClaimResult.UNKNOWN
        val reference = registry(deviceId)
        return try {
            val snapshot = reference.get().await()
            when {
                snapshot.exists() && snapshot.getString("owner") != owner -> DeviceClaimResult.OWNED_BY_OTHER
                else -> {
                    if (!snapshot.exists()) {
                        // Las reglas solo permiten crearlo si no existe y el dueño es quien escribe.
                        reference.set(
                            mapOf(
                                "owner" to owner,
                                "nombre" to displayName.take(40),
                                "registrado" to System.currentTimeMillis()
                            )
                        ).await()
                    }
                    if (snapshot.getString("deviceUid") == null) {
                        activateDeviceCloudAccount(cloudEmail, cloudPassword)?.let { deviceUid ->
                            reference.set(mapOf("deviceUid" to deviceUid), SetOptions.merge()).await()
                        }
                    }
                    DeviceClaimResult.OWNED_BY_ME
                }
            }
        } catch (e: FirebaseFirestoreException) {
            // Las reglas niegan leer un registro ajeno: así se sabe que es de otra cuenta.
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) DeviceClaimResult.OWNED_BY_OTHER
            else DeviceClaimResult.UNKNOWN
        }
    }

    /**
     * Crea (o verifica) la cuenta de nube del dispositivo con una instancia SEPARADA de
     * Firebase Auth, para no cerrar la sesión del usuario. Devuelve su UID o null.
     * Con esa cuenta el Arduino sube sus datos directamente por WiFi.
     */
    private suspend fun activateDeviceCloudAccount(email: String, password: String): String? {
        val app = FirebaseApp.getApps(context).firstOrNull { it.name == PROVISIONING_APP }
            ?: FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, PROVISIONING_APP)
        val deviceAuth = FirebaseAuth.getInstance(app)
        return try {
            val result = try {
                deviceAuth.createUserWithEmailAndPassword(email, password).await()
            } catch (e: FirebaseAuthUserCollisionException) {
                deviceAuth.signInWithEmailAndPassword(email, password).await()
            }
            result.user?.uid
        } catch (e: Exception) {
            SecureLog.w(TAG, "No se pudo activar la cuenta de nube del dispositivo", e)
            null
        } finally {
            deviceAuth.signOut()
        }
    }

    override suspend fun releaseDevice(deviceId: String) {
        registry(deviceId).delete().await()
        userDocument().collection("dispositivos").document(deviceId).delete().await()
    }

    override suspend fun registerDevice(deviceId: String, displayName: String) {
        userDocument().collection("dispositivos").document(deviceId).set(
            mapOf(
                "nombre" to displayName.take(40),
                "ultimaConexion" to System.currentTimeMillis()
            ),
            SetOptions.merge()
        ).await()
    }

    // ------------------------------------------------------------------ Telemetría

    override suspend fun uploadMeasurements(records: List<MeasurementRecord>) {
        if (records.isEmpty()) return
        val owner = uid()
        require(records.all { it.ownerUid == owner }) { "Las mediciones pertenecen a otro usuario" }

        records.chunked(MAX_BATCH).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { record ->
                batch.set(readings(record.deviceId).document(record.documentId), record.toMap())
            }
            batch.commit().await()
        }
    }

    override suspend fun publishCurrentReading(record: MeasurementRecord) {
        current(record.deviceId).set(record.toMap(), SetOptions.merge()).await()
    }

    override suspend fun publishDeviceState(deviceId: String, actuators: ActuatorState, mode: OperationMode) {
        current(deviceId).set(
            mapOf(
                "greenLedOn" to actuators.greenLedOn,
                "redLedOn" to actuators.redLedOn,
                "buzzerOn" to actuators.buzzerOn,
                "mode" to mode.name
            ),
            SetOptions.merge()
        ).await()
    }

    override suspend fun loadCloudSnapshot(deviceId: String): CloudSnapshot? {
        val doc = current(deviceId).get().await()
        if (!doc.exists()) return null
        val readings = SensorReadings(
            temperature = doc.getDouble("temperature")?.toFloat(),
            humidity = doc.getDouble("humidity")?.toFloat(),
            luminosity = doc.getDouble("luminosity")?.toFloat(),
            timestamp = doc.getLong("timestamp")
        )
        val green = doc.getBoolean("greenLedOn")
        val actuators = if (green == null) null else ActuatorState(
            greenLedOn = green,
            redLedOn = doc.getBoolean("redLedOn") ?: false,
            buzzerOn = doc.getBoolean("buzzerOn") ?: false
        )
        val mode = doc.getString("mode")?.let { name -> OperationMode.entries.firstOrNull { it.name == name } }
        return CloudSnapshot(readings, actuators, mode, doc.getString("origen"))
    }

    override suspend fun getMeasurementHistory(deviceId: String, fromMillis: Long, toMillis: Long): List<SensorReadings> {
        val snapshot = readings(deviceId)
            .whereGreaterThanOrEqualTo("timestamp", fromMillis)
            .whereLessThanOrEqualTo("timestamp", toMillis)
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limit(MAX_HISTORY_DOCUMENTS)
            .get()
            .await()

        return snapshot.documents.mapNotNull { document ->
            val timestamp = document.getLong("timestamp") ?: return@mapNotNull null
            val r = SensorReadings(
                temperature = document.getDouble("temperature")?.toFloat(),
                humidity = document.getDouble("humidity")?.toFloat(),
                luminosity = document.getDouble("luminosity")?.toFloat(),
                timestamp = timestamp
            )
            if (r.hasAnyValue) r else null
        }
    }

    // ------------------------------------------------------------------ Configuración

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

    // ------------------------------------------------------------------ Supresión de datos

    override suspend fun deleteUserData(deviceId: String?) {
        if (deviceId != null) {
            // La telemetría solo se borra si el dispositivo es de este usuario.
            val owned = try {
                registry(deviceId).get().await().getString("owner") == uid()
            } catch (_: FirebaseFirestoreException) {
                false
            }
            if (owned) {
                deleteCollection(readings(deviceId))
                current(deviceId).delete().await()
                registry(deviceId).delete().await()
            }
        }
        deleteCollection(userDocument().collection("dispositivos"))
        deleteCollection(userDocument().collection("configuracion"))
        userDocument().delete().await()
    }

    private suspend fun deleteCollection(collection: CollectionReference) {
        while (true) {
            val page = collection.limit(DELETE_PAGE.toLong()).get().await()
            if (page.isEmpty) return
            val batch = firestore.batch()
            page.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            if (page.size() < DELETE_PAGE) return
        }
    }

    private fun MeasurementRecord.toMap(): Map<String, Any> = buildMap {
        put("timestamp", timestamp)
        put("origen", "app")
        temperature?.let { put("temperature", it.toDouble()) }
        humidity?.let { put("humidity", it.toDouble()) }
        luminosity?.let { put("luminosity", it.toDouble()) }
    }

    companion object {
        private const val TAG = "FirebaseIoTRepository"
        private const val PROVISIONING_APP = "smartsense-device-provisioning"
        private const val MAX_BATCH = 200
        private const val DELETE_PAGE = 200
        private const val MAX_HISTORY_DOCUMENTS = 9_000L // 30 días a 1 muestra cada 5 min
    }
}
