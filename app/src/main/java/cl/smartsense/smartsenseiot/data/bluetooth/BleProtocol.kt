package cl.smartsense.smartsenseiot.data.bluetooth

import java.util.UUID

/**
 * Identificadores GATT del servicio SmartSense. Los comparten la app
 * y el firmware de Arduino (SmartSenseArduino.ino).
 *
 * Se usa un esquema tipo "UART": una característica para cada dirección.
 * Todo lo que viaja por ellas son tramas del protocolo seguro SSP
 * (ver data/bluetooth/protocol y docs/PROTOCOLO_BLE.md).
 */
object BleProtocol {

    val SERVICE_UUID: UUID =
        UUID.fromString("7b3e0001-7d5a-4f6b-9c2a-1a2b3c4d5e6f")

    /** Dispositivo -> app (NOTIFY): sensores, estado, confirmaciones y handshake. */
    val DEVICE_TX_UUID: UUID =
        UUID.fromString("7b3e0002-7d5a-4f6b-9c2a-1a2b3c4d5e6f")

    /** App -> dispositivo (WRITE con respuesta): comandos y handshake. */
    val DEVICE_RX_UUID: UUID =
        UUID.fromString("7b3e0003-7d5a-4f6b-9c2a-1a2b3c4d5e6f")

    /** Descriptor estándar para activar notificaciones. */
    val CCCD_UUID: UUID =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}
