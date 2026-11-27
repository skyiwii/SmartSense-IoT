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

/** Persistencia remota de los datos del usuario autenticado. */
interface IoTRepository {

    /**
     * Registra el dispositivo a nombre del usuario (propiedad única, como al vincular
     * un producto a una cuenta). Un dispositivo no puede pertenecer a dos cuentas.
     */
    suspend fun claimDevice(deviceId: String, displayName: String): DeviceClaimResult

    /** Desvincula el dispositivo de la cuenta para que otra persona pueda registrarlo. */
    suspend fun releaseDevice(deviceId: String)

    /** Última medición en vivo (documento "actual"); se llama como máximo cada 30 s. */
    suspend fun publishCurrentReading(record: MeasurementRecord)

    /** Sube un lote de mediciones. Es idempotente: reintentar no duplica documentos. */
    suspend fun uploadMeasurements(records: List<MeasurementRecord>)

    suspend fun publishDeviceState(deviceId: String, actuators: ActuatorState, mode: OperationMode)

    suspend fun registerDevice(deviceId: String, displayName: String)

    suspend fun loadConfiguration(): IoTConfiguration

    suspend fun saveConfiguration(configuration: IoTConfiguration)

    suspend fun getMeasurementHistory(deviceId: String, periodDays: Int): List<SensorReadings>
}
