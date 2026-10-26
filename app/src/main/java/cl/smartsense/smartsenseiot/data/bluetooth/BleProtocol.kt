
package cl.smartsense.smartsenseiot.data.bluetooth

import java.util.UUID

/**
 * Identificadores compartidos por el celular simulador
 * y el celular controlador.
 */
object BleProtocol {

    // Servicio GATT de SmartSense IoT.
    val SERVICE_UUID: UUID =
        UUID.fromString("7b3e0001-7d5a-4f6b-9c2a-1a2b3c4d5e6f")

    // Característica para enviar las mediciones del simulador.
    val SENSOR_DATA_UUID: UUID =
        UUID.fromString("7b3e0002-7d5a-4f6b-9c2a-1a2b3c4d5e6f")

    // Característica para recibir comandos de los actuadores.
    val ACTUATOR_COMMAND_UUID: UUID =
        UUID.fromString("7b3e0003-7d5a-4f6b-9c2a-1a2b3c4d5e6f")

    // Característica para confirmar el estado de los actuadores.
    val ACTUATOR_STATE_UUID: UUID =
        UUID.fromString("7b3e0004-7d5a-4f6b-9c2a-1a2b3c4d5e6f")


    val CCCD_UUID: UUID =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val DEVICE_NAME = "SmartSense-Simulator"
}
