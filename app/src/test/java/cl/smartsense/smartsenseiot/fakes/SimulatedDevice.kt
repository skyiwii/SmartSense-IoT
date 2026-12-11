package cl.smartsense.smartsenseiot.fakes

import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AckResult
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AppCommand
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceMessage
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceSecureSession
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCodec
import cl.smartsense.smartsenseiot.domain.automation.AutomationRules
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.DeviceFlags
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import java.security.SecureRandom

/**
 * Dispositivo falso para pruebas unitarias: replica en Kotlin el comportamiento del
 * firmware de Arduino (arduino/SmartSenseArduino/ss_device.cpp) para probar la lógica
 * de la app sin hardware ni Bluetooth.
 */
class SimulatedDevice(
    psk: ByteArray,
    private val clock: () -> Long = System::currentTimeMillis,
    random: SecureRandom = SecureRandom(),
    private val maxBufferedSamples: Int = 120
) {
    private val session = DeviceSecureSession(psk, random)

    var mode: OperationMode = OperationMode.AUTO
        private set
    var actuators: ActuatorState = ActuatorState.ALL_OFF
        private set
    var config: IoTConfiguration = IoTConfiguration()
        private set
    var readings: SensorReadings = SensorReadings()
        private set
    var failSafeActive: Boolean = false
        private set
    var identifying: Boolean = false
        private set

    val isAuthenticated: Boolean get() = session.isEstablished

    private val testEndsAt = mutableMapOf<Actuator, Long>()
    private var identifyEndsAt = 0L
    private val wifiBlob = ByteArray(102)
    private var wifiChunks = 0
    /** Red WiFi guardada (SSID, clave) o null. */
    var savedWifi: Pair<String, String>? = null
        private set
    var testTemperature: Float? = null
        private set
    private var testTemperatureEndsAt = 0L
    private val buffer = ArrayDeque<Pair<Long, SensorReadings>>()
    private var disconnectedAt: Long? = null
    private var lastBufferedAt = 0L

    /** Procesa una trama recibida y devuelve las tramas que se deben notificar a la app. */
    fun onFrame(frame: ByteArray): List<ByteArray> {
        val now = clock()
        return when (val result = session.onFrame(frame, now)) {
            is DeviceSecureSession.Result.Reply -> listOf(result.frame)

            is DeviceSecureSession.Result.Authenticated -> {
                disconnectedAt = null
                // El primer estado informa si se activó la contingencia; luego se da por notificada.
                listOfNotNull(result.frame, stateFrame()).also { failSafeActive = false }
            }

            is DeviceSecureSession.Result.InvalidCommand ->
                listOfNotNull(ack(result.type, AckResult.BAD_VALUE, result.counter))

            is DeviceSecureSession.Result.Command -> handleCommand(result.command, result.counter)

            is DeviceSecureSession.Result.Ignored -> emptyList()
        }
    }

    /** Nueva lectura de sensores. Devuelve las tramas a notificar (vacío si no hay sesión). */
    fun onSensorReading(newReadings: SensorReadings): List<ByteArray> {
        readings = newReadings
        val out = mutableListOf<ByteArray>()
        val stateChanged = applyAutomation()

        if (session.isEstablished) {
            session.seal(
                DeviceMessage.Sensor(newReadings.temperature, newReadings.humidity, newReadings.luminosity)
            )?.let(out::add)
            if (stateChanged) stateFrame()?.let(out::add)
        } else {
            bufferIfDue(newReadings)
        }
        return out
    }

    /** Debe llamarse periódicamente (≈1 s): fin de pruebas y modo a prueba de fallos. */
    fun tick(): List<ByteArray> {
        val now = clock()
        var changed = false

        val finished = testEndsAt.filterValues { it <= now }.keys
        finished.forEach { actuator ->
            testEndsAt.remove(actuator)
            actuators = actuators.with(actuator, false)
            changed = true
        }

        if (identifying && now >= identifyEndsAt) identifying = false

        if (testTemperature != null && now >= testTemperatureEndsAt) {
            testTemperature = null
            if (mode == OperationMode.TEST) actuators = ActuatorState.ALL_OFF
            changed = true
        }

        val lostAt = disconnectedAt
        if (lostAt != null && mode != OperationMode.AUTO && now - lostAt >= FAIL_SAFE_DELAY_MILLIS) {
            // Plan de contingencia: sin enlace, el dispositivo vuelve a operar solo.
            mode = OperationMode.AUTO
            failSafeActive = true
            testEndsAt.clear()
            applyAutomation()
            changed = true
        }

        return if (changed && session.isEstablished) listOfNotNull(stateFrame()) else emptyList()
    }

    fun onDisconnected() {
        session.reset()
        disconnectedAt = clock()
    }

    fun bufferedCount(): Int = buffer.size

    private fun handleCommand(command: AppCommand, counter: Long): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        val (type, _) = SspCodec.encodeCommand(command)

        when (command) {
            is AppCommand.SetMode -> {
                mode = command.mode
                testTemperature = null
                testEndsAt.clear()
                failSafeActive = false
                when (command.mode) {
                    OperationMode.AUTO -> applyAutomation()
                    OperationMode.TEST -> actuators = ActuatorState.ALL_OFF
                    OperationMode.MANUAL -> Unit
                }
                ack(type, AckResult.OK, counter)?.let(out::add)
                stateFrame()?.let(out::add)
            }

            is AppCommand.SetActuators -> {
                if (mode != OperationMode.MANUAL) {
                    ack(type, AckResult.NOT_ALLOWED_IN_MODE, counter)?.let(out::add)
                } else {
                    actuators = command.actuators
                    ack(type, AckResult.OK, counter)?.let(out::add)
                    stateFrame()?.let(out::add)
                }
            }

            is AppCommand.TestActuator -> {
                if (mode != OperationMode.TEST) {
                    ack(type, AckResult.NOT_ALLOWED_IN_MODE, counter)?.let(out::add)
                } else {
                    actuators = actuators.with(command.actuator, true)
                    testEndsAt[command.actuator] = clock() + command.seconds * 1000L
                    ack(type, AckResult.OK, counter)?.let(out::add)
                    stateFrame()?.let(out::add)
                }
            }

            is AppCommand.SetConfig -> {
                config = command.config
                val changed = applyAutomation()
                ack(type, AckResult.OK, counter)?.let(out::add)
                if (changed) stateFrame()?.let(out::add)
            }

            AppCommand.SyncRequest -> {
                ack(type, AckResult.OK, counter)?.let(out::add)
                val now = clock()
                val count = buffer.size
                buffer.forEach { (takenAt, r) ->
                    val age = ((now - takenAt) / 1000L).toInt()
                    session.seal(
                        DeviceMessage.LogSample(age, r.temperature, r.humidity, r.luminosity)
                    )?.let(out::add)
                }
                buffer.clear()
                session.seal(DeviceMessage.LogEnd(count))?.let(out::add)
                stateFrame()?.let(out::add)
            }

            is AppCommand.Ping -> session.seal(DeviceMessage.Pong(command.sequence))?.let(out::add)

            is AppCommand.WifiChunk -> {
                if (command.index * 6 + 6 <= wifiBlob.size) {
                    command.data.copyInto(wifiBlob, command.index * 6)
                    wifiChunks = wifiChunks or (1 shl command.index)
                    ack(type, AckResult.OK, counter)?.let(out::add)
                } else {
                    ack(type, AckResult.BAD_VALUE, counter)?.let(out::add)
                }
            }

            is AppCommand.WifiApply -> {
                val total = command.totalLength
                val ok = if (total == 0) {
                    savedWifi = null
                    true
                } else {
                    val needed = (total + 5) / 6
                    val mask = (1 shl needed) - 1
                    val ssidLength = wifiBlob[0].toInt() and 0xFF
                    val passLength = if (1 + ssidLength < total) wifiBlob[1 + ssidLength].toInt() and 0xFF else -1
                    val valid = (wifiChunks and mask) == mask && ssidLength in 1..32 && passLength in 0..63 &&
                            2 + ssidLength + passLength == total
                    if (valid) {
                        savedWifi = String(wifiBlob, 1, ssidLength, Charsets.UTF_8) to
                                String(wifiBlob, 2 + ssidLength, passLength, Charsets.UTF_8)
                    }
                    valid
                }
                wifiBlob.fill(0)
                wifiChunks = 0
                ack(type, if (ok) AckResult.OK else AckResult.BAD_VALUE, counter)?.let(out::add)
                if (ok) stateFrame()?.let(out::add)
            }

            is AppCommand.TestTemperature -> {
                if (mode != OperationMode.TEST) {
                    ack(type, AckResult.NOT_ALLOWED_IN_MODE, counter)?.let(out::add)
                } else {
                    testTemperature = command.celsius
                    testTemperatureEndsAt = clock() + command.seconds * 1000L
                    actuators = AutomationRules.evaluate(readings.copy(temperature = command.celsius), config)
                        ?: actuators
                    ack(type, AckResult.OK, counter)?.let(out::add)
                    stateFrame()?.let(out::add)
                }
            }

            is AppCommand.Identify -> {
                identifying = true
                identifyEndsAt = clock() + command.seconds * 1000L
                ack(type, AckResult.OK, counter)?.let(out::add)
            }
        }
        return out
    }

    /** Aplica las reglas en modo AUTO. Devuelve true si cambió el estado de los actuadores. */
    private fun applyAutomation(): Boolean {
        if (mode != OperationMode.AUTO) return false
        val updated = AutomationRules.evaluate(readings, config) ?: return false
        if (updated == actuators) return false
        actuators = updated
        return true
    }

    private fun bufferIfDue(r: SensorReadings) {
        val now = clock()
        if (now - lastBufferedAt < BUFFER_INTERVAL_MILLIS) return
        lastBufferedAt = now
        if (buffer.size >= maxBufferedSamples) buffer.removeFirst()
        buffer.addLast(now to r)
    }

    private fun stateFrame(): ByteArray? = session.seal(
        DeviceMessage.State(
            actuators = actuators,
            mode = mode,
            flags = DeviceFlags(
                sensorFault = !readings.hasAnyValue,
                bufferedDataAvailable = buffer.isNotEmpty(),
                failSafeActive = failSafeActive,
                wifiConfigured = savedWifi != null,
                testTemperatureActive = testTemperature != null
            )
        )
    )

    private fun ack(type: Int, result: AckResult, counter: Long): ByteArray? =
        session.seal(DeviceMessage.Ack(type, result, (counter and 0xFFFF).toInt()))

    companion object {
        const val FAIL_SAFE_DELAY_MILLIS = 10_000L
        const val BUFFER_INTERVAL_MILLIS = 60_000L
    }
}
