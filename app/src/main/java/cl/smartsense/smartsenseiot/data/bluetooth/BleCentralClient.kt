
package cl.smartsense.smartsenseiot.data.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import java.util.UUID

data class BleDiscoveredDevice(
    val device: BluetoothDevice,
    val name: String,
    val address: String
)

class BleCentralClient(
    private val context: Context,
    private val onDeviceFound: (BleDiscoveredDevice) -> Unit,
    private val onStatusChanged: (String) -> Unit,
    private val onSensorData: (String) -> Unit,
    private val onActuatorState: (String) -> Unit
) {
    private val manager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    private var gatt: BluetoothGatt? = null
    private var scanning = false

    // Características cuyas notificaciones aún deben configurarse.
    private val notificationQueue =
        ArrayDeque<BluetoothGattCharacteristic>()

    private var descriptorWriteInProgress = false

    private val scanner
        get() = manager.adapter?.bluetoothLeScanner

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(
            callbackType: Int,
            result: ScanResult
        ) {
            val device = result.device

            val name = try {
                device.name
                    ?: result.scanRecord?.deviceName
                    ?: "SmartSense (${device.address.takeLast(5)})"
            } catch (_: SecurityException) {
                result.scanRecord?.deviceName
                    ?: "Dispositivo BLE detectado"
            }

            onDeviceFound(
                BleDiscoveredDevice(
                    device = device,
                    name = name,
                    address = device.address
                )
            )
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            onStatusChanged(
                "Error al buscar dispositivos BLE: $errorCode"
            )
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(
            bluetoothGatt: BluetoothGatt,
            status: Int,
            newState: Int
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                onStatusChanged(
                    "Falló la conexión GATT: $status. " +
                            "Revisa que el Simulador siga anunciando BLE."
                )
                notificationQueue.clear()
                descriptorWriteInProgress = false
                closeGatt(bluetoothGatt)
                return
            }

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    onStatusChanged(
                        "Conectado; buscando el servicio SmartSense..."
                    )

                    val discovered = try {
                        bluetoothGatt.discoverServices()
                    } catch (_: SecurityException) {
                        false
                    }

                    if (!discovered) {
                        onStatusChanged(
                            "No se pudo iniciar la búsqueda de servicios GATT."
                        )
                        closeGatt(bluetoothGatt)
                    }
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    notificationQueue.clear()
                    descriptorWriteInProgress = false
                    onStatusChanged("Dispositivo desconectado")
                    closeGatt(bluetoothGatt)
                }
            }
        }

        override fun onServicesDiscovered(
            bluetoothGatt: BluetoothGatt,
            status: Int
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                onStatusChanged(
                    "No se pudieron consultar los servicios BLE: $status"
                )
                closeGatt(bluetoothGatt)
                return
            }

            val service =
                bluetoothGatt.getService(BleProtocol.SERVICE_UUID)

            if (service == null) {
                onStatusChanged(
                    "El dispositivo no ofrece el servicio SmartSense."
                )
                closeGatt(bluetoothGatt)
                return
            }

            val sensorCharacteristic =
                service.getCharacteristic(BleProtocol.SENSOR_DATA_UUID)

            val actuatorStateCharacteristic =
                service.getCharacteristic(BleProtocol.ACTUATOR_STATE_UUID)

            if (
                sensorCharacteristic == null ||
                actuatorStateCharacteristic == null
            ) {
                onStatusChanged(
                    "Faltan características del servicio SmartSense."
                )
                closeGatt(bluetoothGatt)
                return
            }

            val sensorDescriptor =
                sensorCharacteristic.getDescriptor(BleProtocol.CCCD_UUID)

            val actuatorDescriptor =
                actuatorStateCharacteristic.getDescriptor(BleProtocol.CCCD_UUID)

            if (sensorDescriptor == null || actuatorDescriptor == null) {
                onStatusChanged(
                    "Falta el descriptor CCCD en una característica BLE."
                )
                closeGatt(bluetoothGatt)
                return
            }

            notificationQueue.clear()
            notificationQueue.add(sensorCharacteristic)
            notificationQueue.add(actuatorStateCharacteristic)
            descriptorWriteInProgress = false

            onStatusChanged(
                "Servicio SmartSense encontrado. Configurando notificaciones..."
            )

            configureNextNotification(bluetoothGatt)
        }

        override fun onDescriptorWrite(
            bluetoothGatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            descriptorWriteInProgress = false

            if (status != BluetoothGatt.GATT_SUCCESS) {
                onStatusChanged(
                    "Falló la escritura del descriptor CCCD: $status"
                )
                notificationQueue.clear()
                return
            }

            // Solo después de completar una escritura se inicia la siguiente.
            configureNextNotification(bluetoothGatt)
        }

        @Deprecated("Compatibilidad con versiones anteriores de Android")
        override fun onCharacteristicChanged(
            bluetoothGatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            handleIncomingData(characteristic.uuid, value)
        }

        override fun onCharacteristicChanged(
            bluetoothGatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingData(characteristic.uuid, value)
        }
    }

    @SuppressLint("MissingPermission")
    private fun configureNextNotification(
        bluetoothGatt: BluetoothGatt
    ) {
        if (gatt !== bluetoothGatt) return
        if (descriptorWriteInProgress) return

        if (notificationQueue.isEmpty()) {
            onStatusChanged(
                "Servicio SmartSense verificado. Notificaciones activas."
            )
            return
        }

        val characteristic = notificationQueue.removeFirst()

        val descriptor =
            characteristic.getDescriptor(BleProtocol.CCCD_UUID)

        if (descriptor == null) {
            onStatusChanged(
                "Falta el descriptor CCCD en ${characteristic.uuid}."
            )
            notificationQueue.clear()
            return
        }

        val enabled = try {
            bluetoothGatt.setCharacteristicNotification(
                characteristic,
                true
            )
        } catch (_: SecurityException) {
            false
        }

        if (!enabled) {
            onStatusChanged(
                "Android no pudo habilitar las notificaciones locales."
            )
            notificationQueue.clear()
            return
        }

        descriptorWriteInProgress = true

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val result = bluetoothGatt.writeDescriptor(
                    descriptor,
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                )

                if (result != BluetoothStatusCodes.SUCCESS) {
                    descriptorWriteInProgress = false
                    notificationQueue.clear()
                    onStatusChanged(
                        "Android rechazó la escritura CCCD: código $result."
                    )
                }
            } else {
                @Suppress("DEPRECATION")
                run {
                    descriptor.value =
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

                    @Suppress("DEPRECATION")
                    val started = bluetoothGatt.writeDescriptor(descriptor)

                    if (!started) {
                        descriptorWriteInProgress = false
                        notificationQueue.clear()
                        onStatusChanged(
                            "No se pudo iniciar la escritura del descriptor CCCD."
                        )
                    }
                }
            }
        } catch (_: SecurityException) {
            descriptorWriteInProgress = false
            notificationQueue.clear()
            onStatusChanged(
                "Falta el permiso Bluetooth para escribir el descriptor."
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(): Boolean {
        if (!hasScanPermissions()) {
            onStatusChanged(
                "Faltan permisos para buscar dispositivos BLE."
            )
            return false
        }

        val adapter = manager.adapter

        if (adapter == null || !adapter.isEnabled) {
            onStatusChanged(
                "Activa Bluetooth para buscar dispositivos."
            )
            return false
        }

        val bleScanner = scanner

        if (bleScanner == null) {
            onStatusChanged("El escáner BLE no está disponible.")
            return false
        }

        return try {
            stopScan()

            val filter = ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(BleProtocol.SERVICE_UUID))
                .build()

            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()

            bleScanner.startScan(
                listOf(filter),
                settings,
                scanCallback
            )

            scanning = true
            onStatusChanged("Buscando dispositivos SmartSense...")
            true
        } catch (e: SecurityException) {
            onStatusChanged("Permiso Bluetooth denegado.")
            false
        } catch (e: Exception) {
            onStatusChanged(
                "No se pudo iniciar la búsqueda: ${e.message}"
            )
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!scanning) return

        try {
            scanner?.stopScan(scanCallback)
        } catch (_: SecurityException) {
            // El permiso puede haberse revocado.
        } finally {
            scanning = false
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice): Boolean {
        if (!hasConnectPermissions()) {
            onStatusChanged(
                "Falta el permiso para conectar por Bluetooth."
            )
            return false
        }

        if (manager.adapter?.isEnabled != true) {
            onStatusChanged("Bluetooth está desactivado.")
            return false
        }

        return try {
            stopScan()

            // Cierra cualquier conexión anterior antes de iniciar otra.
            closeGatt()

            notificationQueue.clear()
            descriptorWriteInProgress = false

            onStatusChanged(
                "Conectando a ${device.address}..."
            )

            val newGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(
                    context,
                    false,
                    gattCallback,
                    BluetoothDevice.TRANSPORT_LE
                )
            } else {
                device.connectGatt(
                    context,
                    false,
                    gattCallback
                )
            }

            gatt = newGatt

            if (newGatt == null) {
                onStatusChanged(
                    "Android no pudo iniciar la conexión GATT."
                )
                false
            } else {
                true
            }
        } catch (e: SecurityException) {
            onStatusChanged("Permiso Bluetooth denegado.")
            false
        } catch (e: Exception) {
            onStatusChanged(
                "No se pudo iniciar la conexión: ${e.message}"
            )
            false
        }
    }

    private fun handleIncomingData(
        uuid: UUID,
        value: ByteArray
    ) {
        val data = value.toString(Charsets.UTF_8)

        when (uuid) {
            BleProtocol.SENSOR_DATA_UUID -> onSensorData(data)
            BleProtocol.ACTUATOR_STATE_UUID -> onActuatorState(data)
        }
    }

    @SuppressLint("MissingPermission")
    fun sendActuatorCommand(command: String): Boolean {
        if (!hasConnectPermissions()) return false

        val bluetoothGatt = gatt ?: return false

        val characteristic = bluetoothGatt
            .getService(BleProtocol.SERVICE_UUID)
            ?.getCharacteristic(BleProtocol.ACTUATOR_COMMAND_UUID)
            ?: return false

        val bytes = command.toByteArray(Charsets.UTF_8)

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                bluetoothGatt.writeCharacteristic(
                    characteristic,
                    bytes,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    characteristic.writeType =
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    characteristic.value = bytes

                    @Suppress("DEPRECATION")
                    bluetoothGatt.writeCharacteristic(characteristic)
                }
            }
        } catch (_: SecurityException) {
            onStatusChanged(
                "Permiso Bluetooth denegado al enviar el comando."
            )
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        stopScan()

        val currentGatt = gatt ?: return

        try {
            currentGatt.disconnect()
        } catch (_: SecurityException) {
            closeGatt(currentGatt)
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt(target: BluetoothGatt? = gatt) {
        if (target == null) return

        if (gatt === target) {
            gatt = null
            notificationQueue.clear()
            descriptorWriteInProgress = false
        }

        try {
            target.close()
        } catch (_: SecurityException) {
            // La conexión ya no está disponible.
        }
    }

    private fun hasScanPermissions(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }

        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED &&
                hasConnectPermissions()
    }

    private fun hasConnectPermissions(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true
        }

        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }
}
