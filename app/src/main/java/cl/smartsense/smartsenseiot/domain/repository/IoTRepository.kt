package cl.smartsense.smartsenseiot.domain.repository

import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.MeasurementRecord
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings

/** Resultado de reclamar un dispositivo para la cuenta del usuario. */
enum class DeviceClaimResult {
    /** El dispositivo quedó (o ya estaba) registrado a esta cuenta. */
    OWNED_BY_ME,
    /** El dispositivo ya pertenece a otra cuenta. */
    OWNED_BY_OTHER,
    /** Sin conexión con la nube: se reintenta en la próxima conexión. */
    UNKNOWN
}

/** Último estado publicado en la nube (por la app o por el propio dispositivo vía WiFi). */
data class CloudSnapshot(
    val readings: SensorReadings,
    val actuators: ActuatorState?,
    val mode: OperationMode?,
    /** "dispositivo" (WiFi directo) o "app" (relevo por Bluetooth). */
    val origin: String?
)

/** Persistencia remota (Firebase) de los datos del usuario autenticado. */
interface IoTRepository {

    /**
     * Vincula el dispositivo a la cuenta (un dueño por dispositivo) y crea/activa su
     * cuenta de nube para que pueda subir datos por WiFi por su cuenta.
     */
    suspend fun claimDevice(deviceId: String, displayName: String, cloudEmail: String, cloudPassword: String): DeviceClaimResult

    /** Desvincula el dispositivo para que otra persona pueda registrarlo. */
    suspend fun releaseDevice(deviceId: String)

    suspend fun registerDevice(deviceId: String, displayName: String)

    /** Sube un lote de mediciones. Es idempotente: reintentar no duplica documentos. */
    suspend fun uploadMeasurements(records: List<MeasurementRecord>)

    /** Última medición en vivo (documento estado/actual). */
    suspend fun publishCurrentReading(record: MeasurementRecord)

    suspend fun publishDeviceState(deviceId: String, actuators: ActuatorState, mode: OperationMode)

    /** Último estado en la nube, para mostrarlo cuando el teléfono no está cerca del dispositivo. */
    suspend fun loadCloudSnapshot(deviceId: String): CloudSnapshot?

    suspend fun loadConfiguration(): IoTConfiguration

    suspend fun saveConfiguration(configuration: IoTConfiguration)

    /** Historial entre [fromMillis] y [toMillis] (ambos incluidos), en orden cronológico. */
    suspend fun getMeasurementHistory(deviceId: String, fromMillis: Long, toMillis: Long): List<SensorReadings>

    /** Borra todos los datos del usuario en la nube (derecho de supresión). */
    suspend fun deleteUserData(deviceId: String?)
}
