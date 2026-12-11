package cl.smartsense.smartsenseiot

import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AppCommand
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.CentralSecureSession
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceMessage
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceSecureSession
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.FrameType
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.Ssp
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCodec
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.DeviceFlags
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SecureProtocolTest {

    private val psk = SspHandshake.derivePairingKey("Laboratorio2026")
    private val wrongPsk = SspHandshake.derivePairingKey("OtraClave9999")

    /** Ejecuta el handshake completo y devuelve ambas sesiones establecidas. */
    private fun establish(
        appKey: ByteArray = psk,
        deviceKey: ByteArray = psk
    ): Pair<CentralSecureSession, DeviceSecureSession> {
        val app = CentralSecureSession(appKey)
        val device = DeviceSecureSession(deviceKey)

        val hello = app.start()
        assertTrue(hello.size <= Ssp.MAX_FRAME_SIZE)

        val challenge = device.onFrame(hello, 0L) as DeviceSecureSession.Result.Reply
        assertTrue(challenge.frame.size <= Ssp.MAX_FRAME_SIZE)

        val proof = app.onFrame(challenge.frame)
        if (proof !is CentralSecureSession.Event.Send) return app to device
        assertTrue(proof.frame.size <= Ssp.MAX_FRAME_SIZE)

        when (val r = device.onFrame(proof.frame, 0L)) {
            is DeviceSecureSession.Result.Authenticated -> {
                assertTrue(app.onFrame(r.frame) is CentralSecureSession.Event.Established)
            }
            is DeviceSecureSession.Result.Reply -> app.onFrame(r.frame)
            else -> fail("Respuesta inesperada: $r")
        }
        return app to device
    }

    @Test
    fun handshake_succeedsWithSameCode() {
        val (app, device) = establish()
        assertTrue(app.isEstablished)
        assertTrue(device.isEstablished)
    }

    @Test
    fun handshake_appRejectsImpostorDevice() {
        val app = CentralSecureSession(psk)
        val impostor = DeviceSecureSession(wrongPsk)
        val challenge = impostor.onFrame(app.start(), 0L) as DeviceSecureSession.Result.Reply
        val event = app.onFrame(challenge.frame)
        assertTrue(event is CentralSecureSession.Event.AuthFailed)
        assertTrue(!app.isEstablished)
    }

    @Test
    fun handshake_deviceRejectsUnauthorizedApp() {
        // Una app con otra clave no puede completar el handshake (el propio app detecta al dispositivo,
        // así que se fuerza la prueba enviando una PROOF falsa).
        val device = DeviceSecureSession(psk)
        val app = CentralSecureSession(wrongPsk)
        device.onFrame(app.start(), 0L)
        val fakeProof = byteArrayOf(FrameType.PROOF.toByte()) + ByteArray(8)
        val r = device.onFrame(fakeProof, 0L) as DeviceSecureSession.Result.Reply
        assertEquals(FrameType.AUTH_FAIL, r.frame[0].toInt() and 0xFF)
        assertTrue(!device.isEstablished)
    }

    @Test
    fun device_locksOutAfterRepeatedFailures() {
        val device = DeviceSecureSession(psk)
        repeat(5) {
            device.onFrame(CentralSecureSession(wrongPsk).start(), 1_000L)
            device.onFrame(byteArrayOf(FrameType.PROOF.toByte()) + ByteArray(8), 1_000L)
        }
        val r = device.onFrame(CentralSecureSession(psk).start(), 2_000L) as DeviceSecureSession.Result.Reply
        assertEquals(FrameType.AUTH_FAIL, r.frame[0].toInt() and 0xFF)
        assertEquals(3, r.frame[1].toInt()) // LOCKED_OUT

        // Pasado el bloqueo, vuelve a aceptar.
        val ok = device.onFrame(CentralSecureSession(psk).start(), 40_000L) as DeviceSecureSession.Result.Reply
        assertEquals(FrameType.CHALLENGE, ok.frame[0].toInt() and 0xFF)
    }

    @Test
    fun device_ignoresCommandsBeforeAuthentication() {
        val (app, _) = establish()
        val sealed = app.seal(AppCommand.SetMode(OperationMode.MANUAL))!!
        val fresh = DeviceSecureSession(psk)
        val r = fresh.onFrame(sealed.frame, 0L)
        assertTrue(r is DeviceSecureSession.Result.Reply) // AUTH_FAIL NOT_AUTHENTICATED
    }

    @Test
    fun commands_travelEncryptedAndIntact() {
        val (app, device) = establish()
        val commands = listOf(
            AppCommand.SetMode(OperationMode.MANUAL),
            AppCommand.SetActuators(ActuatorState(greenLedOn = true, buzzerOn = true)),
            AppCommand.SetConfig(IoTConfiguration(28.5f, 33f, 65f, 15f, true, false, true)),
            AppCommand.SyncRequest,
            AppCommand.Ping(200),
            AppCommand.TestActuator(Actuator.BUZZER, 3),
            AppCommand.Identify(5),
            AppCommand.WifiChunk(3, byteArrayOf(1, 2, 3, 4, 5, 6)),
            AppCommand.WifiApply(40),
            AppCommand.TestTemperature(37.5f, 15)
        )
        for (command in commands) {
            val sealed = app.seal(command)!!
            assertTrue("Trama demasiado larga", sealed.frame.size <= Ssp.MAX_FRAME_SIZE)
            val r = device.onFrame(sealed.frame, 0L)
            assertTrue("Resultado: $r", r is DeviceSecureSession.Result.Command)
            assertEquals(command, (r as DeviceSecureSession.Result.Command).command)
        }
    }

    @Test
    fun messages_travelEncryptedAndIntact() {
        val (app, device) = establish()
        val messages = listOf(
            DeviceMessage.Sensor(23.4f, 55f, 80f),
            DeviceMessage.Sensor(null, null, null),
            DeviceMessage.State(ActuatorState(redLedOn = true), OperationMode.TEST, DeviceFlags(bufferedDataAvailable = true)),
            DeviceMessage.Ack(FrameType.SET_MODE, cl.smartsense.smartsenseiot.data.bluetooth.protocol.AckResult.OK, 513),
            DeviceMessage.LogSample(3600, -5.5f, 99f, 0f),
            DeviceMessage.LogEnd(42),
            DeviceMessage.Pong(7)
        )
        for (message in messages) {
            val frame = device.seal(message)!!
            assertTrue(frame.size <= Ssp.MAX_FRAME_SIZE)
            val event = app.onFrame(frame)
            assertTrue("Evento: $event", event is CentralSecureSession.Event.Message)
            assertEquals(message, (event as CentralSecureSession.Event.Message).message)
        }
    }

    @Test
    fun payload_isNotSentInClear() {
        val (_, device) = establish()
        val frame = device.seal(DeviceMessage.Sensor(25.0f, 50f, 50f))!!
        val (_, clear) = SspCodec.encodeMessage(DeviceMessage.Sensor(25.0f, 50f, 50f))
        val cipher = frame.copyOfRange(Ssp.HEADER_SIZE, Ssp.HEADER_SIZE + clear.size)
        assertTrue(!cipher.contentEquals(clear))
    }

    @Test
    fun replayedFrame_isRejected() {
        val (app, device) = establish()
        val sealed = app.seal(AppCommand.SetMode(OperationMode.MANUAL))!!
        assertTrue(device.onFrame(sealed.frame, 0L) is DeviceSecureSession.Result.Command)
        assertTrue(device.onFrame(sealed.frame, 0L) is DeviceSecureSession.Result.Ignored)
    }

    @Test
    fun tamperedFrame_isRejected() {
        val (app, device) = establish()
        val frame = app.seal(AppCommand.SetActuators(ActuatorState(greenLedOn = true)))!!.frame
        for (i in frame.indices) {
            val copy = frame.copyOf()
            copy[i] = (copy[i].toInt() xor 0x01).toByte()
            val r = device.onFrame(copy, 0L)
            assertTrue("Byte $i modificado fue aceptado", r !is DeviceSecureSession.Result.Command)
        }
    }

    @Test
    fun reflectedFrame_isRejected() {
        // Una trama del dispositivo reenviada hacia el propio dispositivo no debe aceptarse.
        val (_, device) = establish()
        val own = device.seal(DeviceMessage.Pong(1))!!
        assertTrue(device.onFrame(own, 0L) is DeviceSecureSession.Result.Ignored)
    }

    @Test
    fun framesFromPreviousSession_areRejected() {
        val (app1, _) = establish()
        val old = app1.seal(AppCommand.SetMode(OperationMode.TEST))!!.frame
        val (_, device2) = establish()
        assertTrue(device2.onFrame(old, 0L) !is DeviceSecureSession.Result.Command)
    }

    @Test
    fun invalidConfiguration_isDetected() {
        val (app, device) = establish()
        // Crítica menor que advertencia: el codec del dispositivo debe rechazarla.
        val sealed = app.seal(AppCommand.SetConfig(IoTConfiguration(warningTemperature = 40f, criticalTemperature = 30f)))!!
        assertTrue(device.onFrame(sealed.frame, 0L) is DeviceSecureSession.Result.InvalidCommand)
    }

    @Test
    fun codec_handlesUnavailableValues() {
        assertNull(SspCodec.decodeTemperature(SspCodec.encodeTemperature(null)))
        assertNull(SspCodec.decodePercent(SspCodec.encodePercent(Float.NaN)))
        assertEquals(-12.3f, SspCodec.decodeTemperature(SspCodec.encodeTemperature(-12.3f))!!, 0.01f)
    }

    @Test
    fun pairingCode_policy() {
        assertNotNull(SspHandshake.validatePairingCode("corta1"))
        assertNotNull(SspHandshake.validatePairingCode("solamenteletras"))
        assertNull(SspHandshake.validatePairingCode("Laboratorio2026"))
    }

    @Test
    fun advertisedName_derivesFromDeviceId() {
        val name = SspHandshake.advertisedNameFor(psk)
        assertTrue(name.startsWith("SmartSense-"))
        assertEquals(SspHandshake.deviceIdFor(psk).take(4).uppercase(), name.removePrefix("SmartSense-"))
    }

    @Test
    fun cloudCredentials_areDerivedFromCode() {
        assertTrue(SspHandshake.deviceCloudEmail(psk).endsWith("@dispositivos.smartsense-iot.cl"))
        assertEquals(32, SspHandshake.deviceCloudPassword(psk).length)
        assertTrue(SspHandshake.deviceCloudPassword(psk) != SspHandshake.deviceCloudPassword(wrongPsk))
    }

    @Test
    fun deviceId_isStableAndPseudonymous() {
        assertEquals(SspHandshake.deviceIdFor(psk), SspHandshake.deviceIdFor(psk.copyOf()))
        assertTrue(SspHandshake.deviceIdFor(psk) != SspHandshake.deviceIdFor(wrongPsk))
        assertEquals(12, SspHandshake.deviceIdFor(psk).length)
    }
}
