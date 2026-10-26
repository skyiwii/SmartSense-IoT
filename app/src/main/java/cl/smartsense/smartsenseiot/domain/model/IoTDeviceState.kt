
package cl.smartsense.smartsenseiot.domain.model

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

enum class OperationMode {
    AUTO,
    MANUAL,
    TEST
}

data class SensorReadings(
    val temperature: Float? = null,
    val humidity: Float? = null,
    val luminosity: Float? = null,
    val timestamp: Long? = null
)

data class ActuatorState(
    val greenLedOn: Boolean = false,
    val redLedOn: Boolean = false,
    val buzzerOn: Boolean = false
)

data class IoTDeviceState(
    val deviceName: String = "Sin dispositivo",
    val connectionStatus: ConnectionStatus =
        ConnectionStatus.DISCONNECTED,
    val operationMode: OperationMode = OperationMode.AUTO,
    val sensors: SensorReadings = SensorReadings(),
    val actuators: ActuatorState = ActuatorState(),
    val lastMessageTimestamp: Long? = null
)

data class IoTConfiguration(
    val warningTemperature: Float = 30f,
    val criticalTemperature: Float = 35f,
    val humidityThreshold: Float = 70f,
    val luminosityThreshold: Float = 20f,
    val greenLedEnabled: Boolean = true,
    val redLedEnabled: Boolean = true,
    val buzzerEnabled: Boolean = true
)
