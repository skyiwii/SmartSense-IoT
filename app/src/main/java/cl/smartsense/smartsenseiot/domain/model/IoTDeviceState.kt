package cl.smartsense.smartsenseiot.domain.model

/**
 * Modelos de dominio. No dependen de Android para poder probarse en la JVM.
 */

enum class ConnectionStatus {
    /** Sin enlace con el dispositivo. */
    DISCONNECTED,

    /** Estableciendo el enlace GATT y descubriendo servicios. */
    CONNECTING,

    /** Enlace GATT listo; se está ejecutando la autenticación mutua. */
    AUTHENTICATING,

    /** Enlace autenticado y cifrado. Solo en este estado se intercambian datos. */
    CONNECTED,

    /** Se perdió el enlace y la app intenta recuperarlo automáticamente. */
    RECONNECTING;

    val isBusy: Boolean
        get() = this == CONNECTING || this == AUTHENTICATING || this == RECONNECTING
}

enum class OperationMode(val wireCode: Int) {
    AUTO(0),
    MANUAL(1),
    TEST(2);

    companion object {
        fun fromWire(code: Int): OperationMode? = entries.firstOrNull { it.wireCode == code }
    }
}

enum class Actuator(val wireCode: Int) {
    GREEN_LED(0),
    RED_LED(1),
    BUZZER(2);

    companion object {
        fun fromWire(code: Int): Actuator? = entries.firstOrNull { it.wireCode == code }
    }
}

data class SensorReadings(
    val temperature: Float? = null,
    val humidity: Float? = null,
    val luminosity: Float? = null,
    val timestamp: Long? = null
) {
    val hasAnyValue: Boolean
        get() = temperature != null || humidity != null || luminosity != null
}

data class ActuatorState(
    val greenLedOn: Boolean = false,
    val redLedOn: Boolean = false,
    val buzzerOn: Boolean = false
) {
    fun isOn(actuator: Actuator): Boolean = when (actuator) {
        Actuator.GREEN_LED -> greenLedOn
        Actuator.RED_LED -> redLedOn
        Actuator.BUZZER -> buzzerOn
    }

    fun with(actuator: Actuator, on: Boolean): ActuatorState = when (actuator) {
        Actuator.GREEN_LED -> copy(greenLedOn = on)
        Actuator.RED_LED -> copy(redLedOn = on)
        Actuator.BUZZER -> copy(buzzerOn = on)
    }

    /** Representación compacta usada por el protocolo (bit 0 verde, bit 1 rojo, bit 2 buzzer). */
    fun toBits(): Int =
        (if (greenLedOn) 0x01 else 0) or
                (if (redLedOn) 0x02 else 0) or
                (if (buzzerOn) 0x04 else 0)

    companion object {
        val ALL_OFF = ActuatorState()

        fun fromBits(bits: Int): ActuatorState = ActuatorState(
            greenLedOn = bits and 0x01 != 0,
            redLedOn = bits and 0x02 != 0,
            buzzerOn = bits and 0x04 != 0
        )
    }
}

/** Indicadores que el dispositivo informa junto con su estado. */
data class DeviceFlags(
    val sensorFault: Boolean = false,
    val bufferedDataAvailable: Boolean = false,
    val failSafeActive: Boolean = false,
    /** El dispositivo tiene una red WiFi guardada. */
    val wifiConfigured: Boolean = false,
    /** La última subida directa del dispositivo a Firebase funcionó. */
    val cloudSyncOk: Boolean = false,
    /** El dispositivo está reintentando subir a Firebase (red o cuenta con problemas). */
    val cloudError: Boolean = false,
    /** Diagnóstico activo: la temperatura informada es un valor de PRUEBA, no real. */
    val testTemperatureActive: Boolean = false
) {
    fun toBits(): Int =
        (if (sensorFault) 0x01 else 0) or
                (if (bufferedDataAvailable) 0x02 else 0) or
                (if (failSafeActive) 0x04 else 0) or
                (if (wifiConfigured) 0x08 else 0) or
                (if (cloudSyncOk) 0x10 else 0) or
                (if (cloudError) 0x20 else 0) or
                (if (testTemperatureActive) 0x40 else 0)

    companion object {
        fun fromBits(bits: Int) = DeviceFlags(
            sensorFault = bits and 0x01 != 0,
            bufferedDataAvailable = bits and 0x02 != 0,
            failSafeActive = bits and 0x04 != 0,
            wifiConfigured = bits and 0x08 != 0,
            cloudSyncOk = bits and 0x10 != 0,
            cloudError = bits and 0x20 != 0,
            testTemperatureActive = bits and 0x40 != 0
        )
    }
}

/** Métricas para evaluar la estabilidad de la comunicación bidireccional. */
data class LinkStatistics(
    val connectedSinceMillis: Long? = null,
    val framesReceived: Long = 0,
    val framesSent: Long = 0,
    val framesRejected: Long = 0,
    val commandsAcknowledged: Long = 0,
    val commandsFailed: Long = 0,
    val reconnections: Int = 0,
    val lastRoundTripMillis: Long? = null,
    val averageRoundTripMillis: Long? = null
) {
    /** Porcentaje de comandos confirmados por el dispositivo. */
    val commandSuccessRate: Float?
        get() {
            val total = commandsAcknowledged + commandsFailed
            return if (total == 0L) null else commandsAcknowledged * 100f / total
        }
}

data class IoTDeviceState(
    val deviceName: String = "Sin dispositivo",
    val deviceId: String? = null,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val operationMode: OperationMode = OperationMode.AUTO,
    val sensors: SensorReadings = SensorReadings(),
    val actuators: ActuatorState = ActuatorState(),
    val flags: DeviceFlags = DeviceFlags(),
    val lastMessageTimestamp: Long? = null,
    val statistics: LinkStatistics = LinkStatistics()
) {
    val isConnected: Boolean
        get() = connectionStatus == ConnectionStatus.CONNECTED
}

/**
 * Umbrales del modo automático. El dispositivo los guarda y los aplica
 * incluso si pierde la conexión con la aplicación.
 */
data class IoTConfiguration(
    val warningTemperature: Float = 30f,
    val criticalTemperature: Float = 35f,
    val humidityThreshold: Float = 70f,
    val luminosityThreshold: Float = 20f,
    val greenLedEnabled: Boolean = true,
    val redLedEnabled: Boolean = true,
    val buzzerEnabled: Boolean = true
) {
    /** Devuelve un mensaje de error si la configuración no es válida, o null si lo es. */
    fun validate(): String? = when {
        warningTemperature !in TEMPERATURE_RANGE || criticalTemperature !in TEMPERATURE_RANGE ->
            "Las temperaturas deben estar entre ${TEMPERATURE_RANGE.start.toInt()} y ${TEMPERATURE_RANGE.endInclusive.toInt()} °C."

        criticalTemperature <= warningTemperature ->
            "La temperatura crítica debe ser mayor que la de advertencia."

        humidityThreshold !in PERCENT_RANGE || luminosityThreshold !in PERCENT_RANGE ->
            "La humedad y la luminosidad deben estar entre 0 y 100 %."

        else -> null
    }

    fun enabledBits(): Int =
        (if (greenLedEnabled) 0x01 else 0) or
                (if (redLedEnabled) 0x02 else 0) or
                (if (buzzerEnabled) 0x04 else 0)

    companion object {
        val TEMPERATURE_RANGE = -40f..125f
        val PERCENT_RANGE = 0f..100f
    }
}

/** Medición lista para guardarse localmente y sincronizarse con la nube. */
data class MeasurementRecord(
    val ownerUid: String,
    val deviceId: String,
    val timestamp: Long,
    val temperature: Float?,
    val humidity: Float?,
    val luminosity: Float?,
    /** true si la medición proviene del búfer del microcontrolador (tomada sin conexión). */
    val fromDeviceBuffer: Boolean = false
) {
    /**
     * Identificador determinista = intervalo de 5 minutos de la medición. La app y el
     * dispositivo (por WiFi) usan la misma regla, así que reintentar o subir desde ambos
     * lados nunca duplica documentos.
     */
    val documentId: String
        get() = (timestamp / HISTORY_BUCKET_MILLIS).toString()

    companion object {
        const val HISTORY_BUCKET_MILLIS = 5 * 60_000L
    }
}
