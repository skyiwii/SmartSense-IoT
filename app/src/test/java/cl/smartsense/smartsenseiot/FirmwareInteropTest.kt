package cl.smartsense.smartsenseiot

import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AckResult
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AppCommand
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.CentralSecureSession
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceMessage
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.WifiProvisioning
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Interoperabilidad: sesión Kotlin de la app <-> firmware C++ real del Arduino, compilado en el PC.
 *
 * Se omite si no está definida la variable de entorno SMARTSENSE_EMULATOR. Para ejecutarla:
 *   1) Compilar arduino/test/host_emulator.cpp (instrucciones en el archivo).
 *   2) SMARTSENSE_EMULATOR=/ruta/host_emulator  y correr las pruebas unitarias.
 */
class FirmwareInteropTest {
    private val emulator: String? = System.getenv("SMARTSENSE_EMULATOR")
    private val code = "Laboratorio2026"

    private class Emu(code: String, binary: String) {
        val p = ProcessBuilder(binary, "emulate", code).start()
        val w = p.outputStream.bufferedWriter()
        val r = p.inputStream.bufferedReader()
        var status = listOf<Int>()
        var text = ""
        var text2 = ""
        var lastBytes = ByteArray(0)
        fun cmd(c: String): List<ByteArray> {
            w.write(c + "\n"); w.flush()
            val out = mutableListOf<ByteArray>()
            while (true) {
                val line = r.readLine() ?: error("emulador terminó")
                if (line == ".") break
                if (line.startsWith("N ")) out += hex(line.substring(2))
                if (line.startsWith("P ")) out += hex(line.substring(2))
                if (line.startsWith("I ")) text = line.substring(2)
                if (line.startsWith("C ")) text2 = line.substring(2)
                if (line.startsWith("W ")) lastBytes = hex(line.substring(2))
                if (line.startsWith("S ")) status = line.substring(2).split(" ").map { it.toInt() }
            }
            return out
        }
        fun close() { w.write("quit\n"); w.flush(); p.waitFor() }
        companion object { fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }
    }

    private fun Emu.handshake(app: CentralSecureSession, received: MutableList<DeviceMessage>) {
        cmd("connect")
        var frames = cmd("frame " + app.start().toHex())
        while (frames.isNotEmpty()) {
            val next = mutableListOf<ByteArray>()
            for (f in frames) when (val e = app.onFrame(f)) {
                is CentralSecureSession.Event.Send -> next += cmd("frame " + e.frame.toHex())
                is CentralSecureSession.Event.Message -> received += e.message
                is CentralSecureSession.Event.AuthFailed -> fail("auth: ${e.reason}")
                else -> Unit
            }
            frames = next
        }
    }

    private fun Emu.send(app: CentralSecureSession, c: AppCommand, received: MutableList<DeviceMessage>) {
        for (f in cmd("frame " + app.seal(c)!!.frame.toHex())) {
            val e = app.onFrame(f)
            assertTrue("evento $e", e is CentralSecureSession.Event.Message)
            received += (e as CentralSecureSession.Event.Message).message
        }
    }

    @Test fun pskDerivation_matchesFirmware() {
        val emu = Emu(code, emulator ?: return)
        val psk = emu.cmd("psk").first()
        assertArrayEquals(SspHandshake.derivePairingKey(code), psk)
        emu.close()
    }

    @Test fun fullSession_withRealFirmware() {
        val emu = Emu(code, emulator ?: return)
        val app = CentralSecureSession(SspHandshake.derivePairingKey(code))
        val rx = mutableListOf<DeviceMessage>()
        emu.handshake(app, rx)
        assertTrue(app.isEstablished)
        assertEquals(OperationMode.AUTO, (rx.last() as DeviceMessage.State).mode)

        // Sensores -> app (AUTO aplica reglas en el firmware)
        for (f in emu.cmd("readings 400 50 60 1")) rx += (app.onFrame(f) as CentralSecureSession.Event.Message).message
        val sensor = rx.filterIsInstance<DeviceMessage.Sensor>().last()
        assertEquals(40.0f, sensor.temperature!!, 0.01f)
        assertEquals(ActuatorState(redLedOn = true, buzzerOn = true), rx.filterIsInstance<DeviceMessage.State>().last().actuators)

        // Manual
        emu.send(app, AppCommand.SetMode(OperationMode.MANUAL), rx)
        emu.send(app, AppCommand.SetActuators(ActuatorState(greenLedOn = true)), rx)
        assertEquals(AckResult.OK, rx.filterIsInstance<DeviceMessage.Ack>().last().result)
        assertEquals(1, emu.status[0])

        // Config inválida rechazada por el firmware
        emu.send(app, AppCommand.SetConfig(IoTConfiguration(warningTemperature = 30f, criticalTemperature = 30f)), rx)
        // (el codec de la app no valida al cifrar; el firmware responde BAD_VALUE)
        assertEquals(AckResult.BAD_VALUE, rx.filterIsInstance<DeviceMessage.Ack>().last().result)

        // Config válida
        emu.send(app, AppCommand.SetConfig(IoTConfiguration(25f, 45f, 80f, 10f, true, true, false)), rx)
        assertEquals(AckResult.OK, rx.filterIsInstance<DeviceMessage.Ack>().last().result)

        // Prueba de actuador con duración en el firmware
        emu.send(app, AppCommand.SetMode(OperationMode.TEST), rx)
        emu.send(app, AppCommand.TestActuator(Actuator.BUZZER, 2), rx)
        assertEquals(4, emu.status[0])
        emu.cmd("advance 2000")
        for (f in emu.cmd("tick")) rx += (app.onFrame(f) as CentralSecureSession.Event.Message).message
        assertEquals(0, emu.status[0])

        // Ping / RTT
        emu.send(app, AppCommand.Ping(9), rx)
        assertEquals(9, (rx.last() as DeviceMessage.Pong).sequence)

        // Repetición rechazada
        val replay = app.seal(AppCommand.SetMode(OperationMode.MANUAL))!!.frame
        emu.cmd("frame " + replay.toHex())
        assertTrue(emu.cmd("frame " + replay.toHex()).isEmpty())
        emu.close()
    }

    @Test fun deviceIdentity_andIdentifyCommand() {
        val emu = Emu(code, emulator ?: return)
        emu.cmd("deviceid")
        val psk = SspHandshake.derivePairingKey(code)
        assertEquals(SspHandshake.deviceIdFor(psk), emu.text)

        val app = CentralSecureSession(psk)
        val rx = mutableListOf<DeviceMessage>()
        emu.handshake(app, rx)
        emu.send(app, AppCommand.Identify(2), rx)
        assertEquals(AckResult.OK, rx.filterIsInstance<DeviceMessage.Ack>().last().result)
        assertEquals(1, emu.status[5])
        emu.cmd("advance 2000"); emu.cmd("tick")
        assertEquals(0, emu.status[5])
        emu.close()
    }

    @Test fun cloudPassword_wifiProvisioning_andTemperatureTest() {
        val emu = Emu(code, emulator ?: return)
        val psk = SspHandshake.derivePairingKey(code)
        emu.cmd("cloudpass")
        assertEquals(SspHandshake.deviceCloudPassword(psk), emu.text2)

        val app = CentralSecureSession(psk)
        val rx = mutableListOf<DeviceMessage>()
        emu.handshake(app, rx)
        WifiProvisioning.commands("Laboratorio-IoT", "ClaveWifi2026").forEach { emu.send(app, it, rx) }
        assertEquals(AckResult.OK, rx.filterIsInstance<DeviceMessage.Ack>().last().result)
        emu.cmd("wifi")
        val blob = String(emu.lastBytes, Charsets.UTF_8)
        assertTrue(blob.contains("Laboratorio-IoT") && blob.contains("ClaveWifi2026"))

        emu.cmd("readings 240 50 60 1")
        emu.send(app, AppCommand.SetMode(OperationMode.TEST), rx)
        emu.send(app, AppCommand.TestTemperature(38f, 5), rx)
        assertEquals(6, emu.status[0])          // LED rojo + buzzer: reglas reales con 38 °C
        assertEquals(1, emu.status[6])
        emu.cmd("advance 5000"); emu.cmd("tick")
        assertEquals(0, emu.status[0])
        assertEquals(0, emu.status[6])
        emu.close()
    }

    @Test fun wrongCode_isRejectedByBothSides() {
        val emu = Emu(code, emulator ?: return)
        val app = CentralSecureSession(SspHandshake.derivePairingKey("OtroCodigo123"))
        emu.cmd("connect")
        val challenge = emu.cmd("frame " + app.start().toHex()).single()
        assertTrue(app.onFrame(challenge) is CentralSecureSession.Event.AuthFailed)
        assertEquals(0, emu.status[3])
        emu.close()
    }

    @Test fun failSafe_andOfflineBuffer_inFirmware() {
        val emu = Emu(code, emulator ?: return)
        val app = CentralSecureSession(SspHandshake.derivePairingKey(code))
        val rx = mutableListOf<DeviceMessage>()
        emu.handshake(app, rx)
        emu.send(app, AppCommand.SetMode(OperationMode.MANUAL), rx)
        emu.cmd("disconnect")
        emu.cmd("advance 10000"); emu.cmd("tick")
        assertEquals(0, emu.status[1]); assertEquals(1, emu.status[4]) // AUTO + failsafe
        repeat(3) { emu.cmd("advance 60000"); emu.cmd("readings 2${it}0 40 50 0") }
        assertEquals(3, emu.status[2])

        val app2 = CentralSecureSession(SspHandshake.derivePairingKey(code))
        val rx2 = mutableListOf<DeviceMessage>()
        emu.handshake(app2, rx2)
        assertTrue((rx2.last() as DeviceMessage.State).flags.bufferedDataAvailable)
        assertTrue((rx2.last() as DeviceMessage.State).flags.failSafeActive)
        emu.send(app2, AppCommand.SyncRequest, rx2)
        assertEquals(3, rx2.filterIsInstance<DeviceMessage.LogSample>().size)
        assertEquals(3, rx2.filterIsInstance<DeviceMessage.LogEnd>().single().count)
        assertEquals(22.0f, rx2.filterIsInstance<DeviceMessage.LogSample>().last().temperature!!, 0.01f)
        emu.close()
    }
}

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
