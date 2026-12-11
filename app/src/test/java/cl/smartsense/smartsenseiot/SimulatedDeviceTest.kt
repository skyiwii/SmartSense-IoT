package cl.smartsense.smartsenseiot

import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AckResult
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AppCommand
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.CentralSecureSession
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceMessage
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.WifiProvisioning
import cl.smartsense.smartsenseiot.domain.automation.AutomationRules
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.fakes.SimulatedDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prueba de integración: app (central) <-> dispositivo simulado, sin Bluetooth. */
class SimulatedDeviceTest {

    private val psk = SspHandshake.derivePairingKey("Laboratorio2026")
    private var now = 1_000_000L

    private inner class Link {
        val device = SimulatedDevice(psk, clock = { now })
        var app = CentralSecureSession(psk)
        val received = mutableListOf<DeviceMessage>()

        fun connect() {
            app = CentralSecureSession(psk)
            deliverToApp(device.onFrame(app.start()))
            assertTrue(app.isEstablished)
        }

        fun deliverToApp(frames: List<ByteArray>) {
            for (f in frames) {
                when (val e = app.onFrame(f)) {
                    is CentralSecureSession.Event.Send -> deliverToApp(device.onFrame(e.frame))
                    is CentralSecureSession.Event.Message -> received += e.message
                    else -> Unit
                }
            }
        }

        fun send(command: AppCommand) = deliverToApp(device.onFrame(app.seal(command)!!.frame))

        fun lastAck() = received.filterIsInstance<DeviceMessage.Ack>().last()
        fun lastState() = received.filterIsInstance<DeviceMessage.State>().last()
    }

    @Test
    fun stateIsReportedRightAfterAuthentication() {
        val link = Link()
        link.connect()
        assertEquals(OperationMode.AUTO, link.lastState().mode)
    }

    @Test
    fun autoMode_followsRules() {
        val link = Link()
        link.connect()
        link.deliverToApp(link.device.onSensorReading(SensorReadings(40f, 50f, 60f)))
        val state = link.lastState()
        assertTrue(state.actuators.redLedOn)
        assertTrue(state.actuators.buzzerOn)
        assertFalse(state.actuators.greenLedOn)
    }

    @Test
    fun manualCommands_requireManualMode() {
        val link = Link()
        link.connect()
        link.send(AppCommand.SetActuators(ActuatorState(greenLedOn = true)))
        assertEquals(AckResult.NOT_ALLOWED_IN_MODE, link.lastAck().result)

        link.send(AppCommand.SetMode(OperationMode.MANUAL))
        link.send(AppCommand.SetActuators(ActuatorState(redLedOn = true, buzzerOn = true)))
        assertEquals(AckResult.OK, link.lastAck().result)
        assertEquals(ActuatorState(redLedOn = true, buzzerOn = true), link.lastState().actuators)

        // En modo manual, los sensores NO cambian los actuadores.
        link.deliverToApp(link.device.onSensorReading(SensorReadings(10f, 10f, 90f)))
        assertEquals(ActuatorState(redLedOn = true, buzzerOn = true), link.device.actuators)
    }

    @Test
    fun testMode_turnsActuatorOffAfterDuration() {
        val link = Link()
        link.connect()
        link.send(AppCommand.SetMode(OperationMode.TEST))
        link.send(AppCommand.TestActuator(Actuator.BUZZER, 3))
        assertTrue(link.lastState().actuators.buzzerOn)

        now += 3_000
        link.deliverToApp(link.device.tick())
        assertFalse(link.lastState().actuators.buzzerOn)
    }

    @Test
    fun failSafe_returnsToAutoWhenLinkIsLost() {
        val link = Link()
        link.connect()
        link.send(AppCommand.SetMode(OperationMode.MANUAL))
        link.device.onDisconnected()

        now += SimulatedDevice.FAIL_SAFE_DELAY_MILLIS
        link.device.tick()
        assertEquals(OperationMode.AUTO, link.device.mode)
        assertTrue(link.device.failSafeActive)

        // Al reconectar, la app es informada de la contingencia.
        link.connect()
        assertTrue(link.lastState().flags.failSafeActive)
        assertFalse(link.device.failSafeActive)
    }

    @Test
    fun offlineSamples_areBufferedAndSynced() {
        val link = Link()
        link.connect()
        link.device.onDisconnected()

        repeat(3) {
            now += SimulatedDevice.BUFFER_INTERVAL_MILLIS
            link.device.onSensorReading(SensorReadings(20f + it, 40f, 50f))
        }
        assertEquals(3, link.device.bufferedCount())

        link.connect()
        link.send(AppCommand.SyncRequest)
        val samples = link.received.filterIsInstance<DeviceMessage.LogSample>()
        assertEquals(3, samples.size)
        assertEquals(3, link.received.filterIsInstance<DeviceMessage.LogEnd>().last().count)
        assertEquals(120, samples.first().ageSeconds)
        assertEquals(0, link.device.bufferedCount())
    }

    @Test
    fun configuration_isAppliedOnDevice() {
        val link = Link()
        link.connect()
        link.deliverToApp(link.device.onSensorReading(SensorReadings(26f, 50f, 60f)))
        assertTrue(link.device.actuators.greenLedOn)

        link.send(AppCommand.SetConfig(IoTConfiguration(warningTemperature = 25f, criticalTemperature = 27f)))
        assertEquals(AckResult.OK, link.lastAck().result)
        assertTrue(link.device.actuators.redLedOn)
    }

    @Test
    fun ping_isAnswered() {
        val link = Link()
        link.connect()
        link.send(AppCommand.Ping(42))
        assertEquals(42, link.received.filterIsInstance<DeviceMessage.Pong>().last().sequence)
    }

    @Test
    fun identify_isAcknowledgedAndEnds() {
        val link = Link()
        link.connect()
        link.send(AppCommand.Identify(2))
        assertEquals(AckResult.OK, link.lastAck().result)
        assertTrue(link.device.identifying)
        now += 2_000
        link.device.tick()
        assertFalse(link.device.identifying)
    }

    @Test
    fun wifiCredentials_travelInChunksAndAreSaved() {
        val link = Link()
        link.connect()
        WifiProvisioning.commands("MiCasa_5G", "ClaveSegura123").forEach { link.send(it) }
        assertEquals(AckResult.OK, link.lastAck().result)
        assertEquals("MiCasa_5G" to "ClaveSegura123", link.device.savedWifi)
        assertTrue(link.lastState().flags.wifiConfigured)

        link.send(WifiProvisioning.forget())
        assertNull(link.device.savedWifi)
    }

    @Test
    fun wifiValidation_rejectsShortPasswords() {
        assertTrue(WifiProvisioning.commands("Red", "corta").isEmpty())
        assertNull(WifiProvisioning.validate("Red abierta", ""))
    }

    @Test
    fun incompleteWifiTransfer_isRejected() {
        val link = Link()
        link.connect()
        val commands = WifiProvisioning.commands("MiCasa", "ClaveSegura123")
        commands.drop(1).forEach { link.send(it) } // falta el primer fragmento
        assertEquals(AckResult.BAD_VALUE, link.lastAck().result)
        assertNull(link.device.savedWifi)
    }

    @Test
    fun temperatureTest_appliesRealRulesOnlyInTestMode() {
        val link = Link()
        link.connect()
        link.deliverToApp(link.device.onSensorReading(SensorReadings(24f, 50f, 60f)))
        link.send(AppCommand.TestTemperature(38f, 10))
        assertEquals(AckResult.NOT_ALLOWED_IN_MODE, link.lastAck().result)

        link.send(AppCommand.SetMode(OperationMode.TEST))
        link.send(AppCommand.TestTemperature(38f, 10))
        val state = link.lastState()
        assertTrue(state.flags.testTemperatureActive)
        assertTrue(state.actuators.redLedOn && state.actuators.buzzerOn)

        now += 10_000
        link.deliverToApp(link.device.tick())
        assertFalse(link.lastState().flags.testTemperatureActive)
        assertEquals(ActuatorState.ALL_OFF, link.lastState().actuators)
    }

    @Test
    fun rules_withoutReadingsKeepPreviousState() {
        assertNull(AutomationRules.evaluate(SensorReadings(), IoTConfiguration()))
    }

    @Test
    fun rules_lowLightTriggersWarning() {
        val state = AutomationRules.evaluate(SensorReadings(luminosity = 5f), IoTConfiguration())!!
        assertTrue(state.redLedOn)
        assertFalse(state.buzzerOn)
    }
}
