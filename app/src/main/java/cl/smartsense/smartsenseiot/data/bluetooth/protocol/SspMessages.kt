package cl.smartsense.smartsenseiot.data.bluetooth.protocol

import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.DeviceFlags
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import kotlin.math.roundToInt

/**
 * Constantes del protocolo SmartSense (SSP v1).
 * La especificación completa está en docs/PROTOCOLO_BLE.md.
 */
object Ssp {
    const val VERSION = 0x01

    /** Todas las tramas caben en el MTU mínimo de BLE (23 - 3 = 20 bytes). */
    const val MAX_FRAME_SIZE = 20
    const val HEADER_SIZE = 5            // tipo (1) + contador (4)
    const val TAG_SIZE = 8               // HMAC-SHA256 truncado a 64 bits
    const val MAX_PAYLOAD = MAX_FRAME_SIZE - HEADER_SIZE - TAG_SIZE

    const val APP_NONCE_SIZE = 16
    const val DEVICE_NONCE_SIZE = 8
    const val PSK_SIZE = 32

    const val DIR_APP_TO_DEVICE: Byte = 0x41  // 'A'
    const val DIR_DEVICE_TO_APP: Byte = 0x44  // 'D'

    const val PBKDF2_ITERATIONS = 10_000
    val PBKDF2_SALT = "SmartSense-IoT-PSK-v1".toByteArray(Charsets.US_ASCII)

    val LABEL_DEVICE_PROOF = "SSD".toByteArray(Charsets.US_ASCII)
    val LABEL_APP_PROOF = "SSA".toByteArray(Charsets.US_ASCII)
    val LABEL_SESSION_KEYS = "SSK".toByteArray(Charsets.US_ASCII)
    val LABEL_CONFIRM = "SSOK".toByteArray(Charsets.US_ASCII)
    val LABEL_DEVICE_ID = "SSID".toByteArray(Charsets.US_ASCII)

    /** Valores reservados para "sensor no disponible". */
    const val TEMPERATURE_UNAVAILABLE = 0x7FFF
    const val PERCENT_UNAVAILABLE = 0xFF
}

/** Tipos de trama. 0xA0–0xAF: handshake en claro. 0x01–0x7F: tramas cifradas. */
object FrameType {
    // Handshake (sin cifrar, autenticado con HMAC sobre la clave de emparejamiento)
    const val HELLO = 0xA0
    const val CHALLENGE = 0xA1
    const val PROOF = 0xA2
    const val AUTH_OK = 0xA3
    const val AUTH_FAIL = 0xAF

    // Dispositivo -> aplicación
    const val SENSOR = 0x01
    const val STATE = 0x02
    const val ACK = 0x03
    const val LOG = 0x04
    const val LOG_END = 0x05
    const val PONG = 0x07

    // Aplicación -> dispositivo
    const val SET_MODE = 0x10
    const val SET_ACTUATORS = 0x11
    const val SET_CONFIG = 0x12
    const val SYNC_REQUEST = 0x13
    const val PING = 0x14
    const val TEST_ACTUATOR = 0x15
    /** Hace parpadear y sonar el dispositivo para que el usuario lo reconozca físicamente. */
    const val IDENTIFY = 0x16

    /** Largo exacto del contenido (en claro) de cada tipo cifrado; null si el tipo no existe. */
    fun payloadSize(type: Int): Int? = when (type) {
        SENSOR -> 4
        STATE -> 3
        ACK -> 4
        LOG -> 6
        LOG_END -> 2
        PONG -> 1
        SET_MODE -> 1
        SET_ACTUATORS -> 1
        SET_CONFIG -> 7
        SYNC_REQUEST -> 0
        PING -> 1
        TEST_ACTUATOR -> 2
        IDENTIFY -> 1
        else -> null
    }

    fun isDeviceToApp(type: Int) = type in SENSOR..PONG
    fun isAppToDevice(type: Int) = type in SET_MODE..IDENTIFY
}

enum class AuthFailReason(val code: Int) {
    UNSUPPORTED_VERSION(1),
    BAD_PROOF(2),
    LOCKED_OUT(3),
    NOT_AUTHENTICATED(4),
    PROTOCOL_ERROR(5);

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: PROTOCOL_ERROR
    }
}

enum class AckResult(val code: Int) {
    OK(0),
    INVALID(1),
    NOT_ALLOWED_IN_MODE(2),
    BAD_VALUE(3);

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: INVALID
    }
}

/** Mensajes que envía el dispositivo IoT. */
sealed interface DeviceMessage {
    data class Sensor(
        val temperature: Float?,
        val humidity: Float?,
        val luminosity: Float?
    ) : DeviceMessage

    data class State(
        val actuators: ActuatorState,
        val mode: OperationMode,
        val flags: DeviceFlags
    ) : DeviceMessage

    /** Confirmación de un comando: [commandCounter] son los 16 bits bajos del contador del comando. */
    data class Ack(
        val commandType: Int,
        val result: AckResult,
        val commandCounter: Int
    ) : DeviceMessage

    /** Medición tomada sin conexión y guardada en el búfer del microcontrolador. */
    data class LogSample(
        val ageSeconds: Int,
        val temperature: Float?,
        val humidity: Float?,
        val luminosity: Float?
    ) : DeviceMessage

    data class LogEnd(val count: Int) : DeviceMessage

    data class Pong(val sequence: Int) : DeviceMessage
}

/** Comandos que envía la aplicación al dispositivo IoT. */
sealed interface AppCommand {
    data class SetMode(val mode: OperationMode) : AppCommand
    data class SetActuators(val actuators: ActuatorState) : AppCommand
    data class SetConfig(val config: IoTConfiguration) : AppCommand
    data object SyncRequest : AppCommand
    data class Ping(val sequence: Int) : AppCommand
    data class TestActuator(val actuator: Actuator, val seconds: Int) : AppCommand
    data class Identify(val seconds: Int) : AppCommand
}

/** Codificación binaria (big-endian) del contenido de los mensajes. */
object SspCodec {

    // ---------- Comandos (aplicación -> dispositivo) ----------

    fun encodeCommand(command: AppCommand): Pair<Int, ByteArray> = when (command) {
        is AppCommand.SetMode ->
            FrameType.SET_MODE to byteArrayOf(command.mode.wireCode.toByte())

        is AppCommand.SetActuators ->
            FrameType.SET_ACTUATORS to byteArrayOf(command.actuators.toBits().toByte())

        is AppCommand.SetConfig -> {
            val c = command.config
            val out = ByteArray(7)
            putInt16(out, 0, encodeTemperature(c.warningTemperature))
            putInt16(out, 2, encodeTemperature(c.criticalTemperature))
            out[4] = encodePercent(c.humidityThreshold).toByte()
            out[5] = encodePercent(c.luminosityThreshold).toByte()
            out[6] = c.enabledBits().toByte()
            FrameType.SET_CONFIG to out
        }

        AppCommand.SyncRequest -> FrameType.SYNC_REQUEST to ByteArray(0)

        is AppCommand.Ping ->
            FrameType.PING to byteArrayOf((command.sequence and 0xFF).toByte())

        is AppCommand.TestActuator ->
            FrameType.TEST_ACTUATOR to byteArrayOf(
                command.actuator.wireCode.toByte(),
                command.seconds.coerceIn(1, 10).toByte()
            )

        is AppCommand.Identify ->
            FrameType.IDENTIFY to byteArrayOf(command.seconds.coerceIn(1, 10).toByte())
    }

    /** Devuelve null si el contenido no es válido (valores fuera de rango, códigos desconocidos). */
    fun decodeCommand(type: Int, p: ByteArray): AppCommand? {
        if (FrameType.payloadSize(type) != p.size) return null
        return when (type) {
            FrameType.SET_MODE -> OperationMode.fromWire(u8(p, 0))?.let { AppCommand.SetMode(it) }

            FrameType.SET_ACTUATORS -> {
                val bits = u8(p, 0)
                if (bits and 0xF8 != 0) null else AppCommand.SetActuators(ActuatorState.fromBits(bits))
            }

            FrameType.SET_CONFIG -> {
                val warn = int16(p, 0)
                val crit = int16(p, 2)
                val hum = u8(p, 4)
                val lux = u8(p, 5)
                val bits = u8(p, 6)
                if (bits and 0xF8 != 0) return null
                val config = IoTConfiguration(
                    warningTemperature = warn / 10f,
                    criticalTemperature = crit / 10f,
                    humidityThreshold = hum.toFloat(),
                    luminosityThreshold = lux.toFloat(),
                    greenLedEnabled = bits and 0x01 != 0,
                    redLedEnabled = bits and 0x02 != 0,
                    buzzerEnabled = bits and 0x04 != 0
                )
                if (config.validate() != null) null else AppCommand.SetConfig(config)
            }

            FrameType.SYNC_REQUEST -> AppCommand.SyncRequest
            FrameType.PING -> AppCommand.Ping(u8(p, 0))

            FrameType.TEST_ACTUATOR -> {
                val actuator = Actuator.fromWire(u8(p, 0))
                val seconds = u8(p, 1)
                if (actuator == null || seconds !in 1..10) null
                else AppCommand.TestActuator(actuator, seconds)
            }

            FrameType.IDENTIFY -> {
                val seconds = u8(p, 0)
                if (seconds !in 1..10) null else AppCommand.Identify(seconds)
            }

            else -> null
        }
    }

    // ---------- Mensajes (dispositivo -> aplicación) ----------

    fun encodeMessage(message: DeviceMessage): Pair<Int, ByteArray> = when (message) {
        is DeviceMessage.Sensor -> {
            val out = ByteArray(4)
            putInt16(out, 0, encodeTemperature(message.temperature))
            out[2] = encodePercent(message.humidity).toByte()
            out[3] = encodePercent(message.luminosity).toByte()
            FrameType.SENSOR to out
        }

        is DeviceMessage.State -> FrameType.STATE to byteArrayOf(
            message.actuators.toBits().toByte(),
            message.mode.wireCode.toByte(),
            message.flags.toBits().toByte()
        )

        is DeviceMessage.Ack -> {
            val out = ByteArray(4)
            out[0] = message.commandType.toByte()
            out[1] = message.result.code.toByte()
            putInt16(out, 2, message.commandCounter and 0xFFFF)
            FrameType.ACK to out
        }

        is DeviceMessage.LogSample -> {
            val out = ByteArray(6)
            putInt16(out, 0, message.ageSeconds.coerceIn(0, 0xFFFF))
            putInt16(out, 2, encodeTemperature(message.temperature))
            out[4] = encodePercent(message.humidity).toByte()
            out[5] = encodePercent(message.luminosity).toByte()
            FrameType.LOG to out
        }

        is DeviceMessage.LogEnd -> {
            val out = ByteArray(2)
            putInt16(out, 0, message.count.coerceIn(0, 0xFFFF))
            FrameType.LOG_END to out
        }

        is DeviceMessage.Pong -> FrameType.PONG to byteArrayOf((message.sequence and 0xFF).toByte())
    }

    fun decodeMessage(type: Int, p: ByteArray): DeviceMessage? {
        if (FrameType.payloadSize(type) != p.size) return null
        return when (type) {
            FrameType.SENSOR -> DeviceMessage.Sensor(
                temperature = decodeTemperature(int16(p, 0)),
                humidity = decodePercent(u8(p, 2)),
                luminosity = decodePercent(u8(p, 3))
            )

            FrameType.STATE -> {
                val mode = OperationMode.fromWire(u8(p, 1)) ?: return null
                DeviceMessage.State(
                    actuators = ActuatorState.fromBits(u8(p, 0) and 0x07),
                    mode = mode,
                    flags = DeviceFlags.fromBits(u8(p, 2))
                )
            }

            FrameType.ACK -> DeviceMessage.Ack(
                commandType = u8(p, 0),
                result = AckResult.fromCode(u8(p, 1)),
                commandCounter = uint16(p, 2)
            )

            FrameType.LOG -> DeviceMessage.LogSample(
                ageSeconds = uint16(p, 0),
                temperature = decodeTemperature(int16(p, 2)),
                humidity = decodePercent(u8(p, 4)),
                luminosity = decodePercent(u8(p, 5))
            )

            FrameType.LOG_END -> DeviceMessage.LogEnd(uint16(p, 0))
            FrameType.PONG -> DeviceMessage.Pong(u8(p, 0))
            else -> null
        }
    }

    // ---------- Escalado de valores ----------

    /** Temperatura en décimas de grado (int16). Null o NaN se codifica como "no disponible". */
    fun encodeTemperature(value: Float?): Int {
        if (value == null || value.isNaN()) return Ssp.TEMPERATURE_UNAVAILABLE
        return (value * 10f).roundToInt().coerceIn(-400, 1250)
    }

    fun decodeTemperature(raw: Int): Float? =
        if (raw == Ssp.TEMPERATURE_UNAVAILABLE || raw !in -400..1250) null else raw / 10f

    fun encodePercent(value: Float?): Int {
        if (value == null || value.isNaN()) return Ssp.PERCENT_UNAVAILABLE
        return value.roundToInt().coerceIn(0, 100)
    }

    fun decodePercent(raw: Int): Float? = if (raw in 0..100) raw.toFloat() else null

    // ---------- Utilidades de bytes ----------

    fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF

    fun uint16(b: ByteArray, i: Int): Int = (u8(b, i) shl 8) or u8(b, i + 1)

    fun int16(b: ByteArray, i: Int): Int = uint16(b, i).toShort().toInt()

    fun putInt16(b: ByteArray, i: Int, value: Int) {
        b[i] = (value shr 8).toByte()
        b[i + 1] = value.toByte()
    }

    fun putUInt32(b: ByteArray, i: Int, value: Long) {
        b[i] = (value shr 24).toByte()
        b[i + 1] = (value shr 16).toByte()
        b[i + 2] = (value shr 8).toByte()
        b[i + 3] = value.toByte()
    }

    fun uint32(b: ByteArray, i: Int): Long =
        (u8(b, i).toLong() shl 24) or (u8(b, i + 1).toLong() shl 16) or
                (u8(b, i + 2).toLong() shl 8) or u8(b, i + 3).toLong()
}
