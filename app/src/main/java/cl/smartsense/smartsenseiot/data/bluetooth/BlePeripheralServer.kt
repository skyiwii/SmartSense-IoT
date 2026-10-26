
package cl.smartsense.smartsenseiot.data.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import java.util.UUID
import android.util.Log

class BlePeripheralServer(
    private val context: Context,
    private val onActuatorCommand: (String) -> Unit = {},
    private val onStatusChanged: (String) -> Unit = {}
) {
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null

    private var isAdvertising = false
    private var isStarting = false
    private var serviceReady = false

    private val subscribedDevices = mutableSetOf<BluetoothDevice>()

    private val sensorCccd = createCccd()
    private val actuatorStateCccd = createCccd()

    private val sensorCharacteristic = BluetoothGattCharacteristic(
        BleProtocol.SENSOR_DATA_UUID,
        BluetoothGattCharacteristic.PROPERTY_READ or
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
        BluetoothGattCharacteristic.PERMISSION_READ
    ).apply {
        addDescriptor(sensorCccd)
        value = "24.0,50.0,60.0".toByteArray(Charsets.UTF_8)
    }

    private val actuatorCommandCharacteristic = BluetoothGattCharacteristic(
        BleProtocol.ACTUATOR_COMMAND_UUID,
        BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
        BluetoothGattCharacteristic.PERMISSION_WRITE
    )

    private val actuatorStateCharacteristic = BluetoothGattCharacteristic(
        BleProtocol.ACTUATOR_STATE_UUID,
        BluetoothGattCharacteristic.PROPERTY_READ or
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
        BluetoothGattCharacteristic.PERMISSION_READ
    ).apply {
        addDescriptor(actuatorStateCccd)
        value = "G=0;R=0;B=0".toByteArray(Charsets.UTF_8)
    }

    private fun createCccd() = BluetoothGattDescriptor(
        BleProtocol.CCCD_UUID,
        BluetoothGattDescriptor.PERMISSION_READ or
                BluetoothGattDescriptor.PERMISSION_WRITE
    )

    private val gattCallback = object : BluetoothGattServerCallback() {

        override fun onServiceAdded(
            status: Int,
            service: BluetoothGattService
        ) {
            if (service.uuid != BleProtocol.SERVICE_UUID) return

            if (status != BluetoothGatt.GATT_SUCCESS) {
                isStarting = false
                serviceReady = false
                onStatusChanged(
                    "Falló el registro del servicio GATT: $status"
                )
                closeGattServer()
                return
            }

            serviceReady = true
            onStatusChanged("Servicio GATT registrado; iniciando anuncio BLE...")
            startAdvertising()
        }

        override fun onConnectionStateChange(
            device: BluetoothDevice,
            status: Int,
            newState: Int
        ) {
            if (
                status != BluetoothGatt.GATT_SUCCESS ||
                newState == BluetoothProfile.STATE_DISCONNECTED
            ) {
                subscribedDevices.remove(device)

                if (status != BluetoothGatt.GATT_SUCCESS) {
                    onStatusChanged("Conexión GATT finalizada con error: $status")
                } else {
                    onStatusChanged("Controlador desconectado")
                }

                return
            }

            if (newState == BluetoothProfile.STATE_CONNECTED) {
                onStatusChanged("Controlador conectado")
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            val value = characteristic.value ?: byteArrayOf()

            if (offset > value.size) {
                gattServer?.sendResponse(
                    device,
                    requestId,
                    BluetoothGatt.GATT_INVALID_OFFSET,
                    offset,
                    null
                )
                return
            }

            gattServer?.sendResponse(
                device,
                requestId,
                BluetoothGatt.GATT_SUCCESS,
                offset,
                value.copyOfRange(offset, value.size)
            )
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (characteristic.uuid != BleProtocol.ACTUATOR_COMMAND_UUID) {
                if (responseNeeded) {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                        offset,
                        null
                    )
                }
                return
            }

            if (offset != 0 || preparedWrite) {
                if (responseNeeded) {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                        offset,
                        null
                    )
                }
                return
            }

            onActuatorCommand(value.toString(Charsets.UTF_8))

            if (responseNeeded) {
                gattServer?.sendResponse(
                    device,
                    requestId,
                    BluetoothGatt.GATT_SUCCESS,
                    offset,
                    value
                )
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (
                descriptor.uuid != BleProtocol.CCCD_UUID ||
                offset != 0 ||
                preparedWrite
            ) {
                if (responseNeeded) {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                        offset,
                        null
                    )
                }
                return
            }

            val enable = value.contentEquals(
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            )
            val disable = value.contentEquals(
                BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            )

            if (!enable && !disable) {
                if (responseNeeded) {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_FAILURE,
                        offset,
                        null
                    )
                }
                return
            }

            descriptor.value = value

            val hasOtherSubscription =
                isSubscribedToOtherCharacteristic(device, descriptor)

            if (enable || hasOtherSubscription) {
                subscribedDevices.add(device)
            } else {
                subscribedDevices.remove(device)
            }

            if (responseNeeded) {
                gattServer?.sendResponse(
                    device,
                    requestId,
                    BluetoothGatt.GATT_SUCCESS,
                    offset,
                    value
                )
            }
        }
    }

    private fun isSubscribedToOtherCharacteristic(
        device: BluetoothDevice,
        writtenDescriptor: BluetoothGattDescriptor
    ): Boolean {
        // El cliente habilita las notificaciones de ambas características.
        // Si deshabilita una, mantenemos la suscripción si la otra sigue activa.
        val otherDescriptor = if (
            writtenDescriptor.characteristic?.uuid ==
            BleProtocol.SENSOR_DATA_UUID
        ) {
            actuatorStateCccd
        } else {
            sensorCccd
        }

        return device in subscribedDevices &&
                otherDescriptor.value?.contentEquals(
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                ) == true
    }

    private val advertiseCallback = object : AdvertiseCallback() {

        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            isAdvertising = true
            isStarting = false
            onStatusChanged("Servicio BLE anunciado")
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
            isStarting = false

            onStatusChanged(
                "Falló el anuncio BLE: código $errorCode"
            )

            closeGattServer()
        }
    }

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (!hasRequiredPermissions()) {
            onStatusChanged("Faltan permisos Bluetooth")
            return false
        }

        val adapter = bluetoothManager.adapter

        if (adapter == null || !adapter.isEnabled) {
            onStatusChanged("Bluetooth está desactivado")
            return false
        }

        if (isAdvertising || isStarting) {
            onStatusChanged(
                if (isAdvertising) {
                    "Servicio BLE anunciado"
                } else {
                    "El servicio BLE se está iniciando"
                }
            )
            return true
        }

        val bleAdvertiser = adapter.bluetoothLeAdvertiser

        if (bleAdvertiser == null) {
            onStatusChanged(
                "Este celular no admite anuncios BLE"
            )
            return false
        }

        return try {
            isStarting = true
            serviceReady = false
            advertiser = bleAdvertiser

            val server = bluetoothManager.openGattServer(
                context,
                gattCallback
            )

            if (server == null) {
                isStarting = false
                onStatusChanged("No se pudo abrir el servidor GATT")
                return false
            }

            gattServer = server

            val service = BluetoothGattService(
                BleProtocol.SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            ).apply {
                addCharacteristic(sensorCharacteristic)
                addCharacteristic(actuatorCommandCharacteristic)
                addCharacteristic(actuatorStateCharacteristic)
            }

            val accepted = server.addService(service)

            if (!accepted) {
                isStarting = false
                onStatusChanged(
                    "Android rechazó el registro del servicio GATT"
                )
                closeGattServer()
                false
            } else {
                onStatusChanged(
                    "Servicio GATT aceptado; esperando confirmación de Android..."
                )
                true
            }
        } catch (e: SecurityException) {
            isStarting = false
            closeGattServer()
            onStatusChanged("Permiso Bluetooth denegado")
            false
        } catch (e: Exception) {
            isStarting = false
            closeGattServer()
            onStatusChanged("Error al iniciar BLE: ${e.message}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        if (!serviceReady || gattServer == null) return

        if (!hasRequiredPermissions()) {
            isStarting = false
            onStatusChanged("Faltan permisos para anunciar BLE")
            closeGattServer()
            return
        }

        val bleAdvertiser = advertiser

        if (bleAdvertiser == null) {
            isStarting = false
            onStatusChanged("El anunciante BLE no está disponible")
            closeGattServer()
            return
        }

        try {
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(
                    AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                )
                .setConnectable(true)
                .setTimeout(0)
                .setTxPowerLevel(
                    AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM
                )
                .build()

            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(ParcelUuid(BleProtocol.SERVICE_UUID))
                .build()

            bleAdvertiser.startAdvertising(
                settings,
                data,
                advertiseCallback
            )
        } catch (e: SecurityException) {
            isStarting = false
            onStatusChanged("Permiso denegado al anunciar BLE")
            closeGattServer()
        } catch (e: Exception) {
            isStarting = false
            onStatusChanged(
                "Error al anunciar BLE: ${e.message}"
            )
            closeGattServer()
        }
    }

    fun updateSensorData(data: String) {
        sensorCharacteristic.value = data.toByteArray(Charsets.UTF_8)
        notifySubscribers(sensorCharacteristic)
    }

    fun updateActuatorState(data: String) {
        actuatorStateCharacteristic.value =
            data.toByteArray(Charsets.UTF_8)

        notifySubscribers(actuatorStateCharacteristic)
    }



    @SuppressLint("MissingPermission")
    private fun notifySubscribers(
        characteristic: BluetoothGattCharacteristic
    ) {
        if (!hasRequiredPermissions()) return
        if (!serviceReady) return

        val server = gattServer ?: return
        val devices = subscribedDevices.toList()

        for (device in devices) {
            try {
                @Suppress("DEPRECATION")
                val success = server.notifyCharacteristicChanged(
                    device,
                    characteristic,
                    false
                )

                if (!success) {
                    subscribedDevices.remove(device)
                    onStatusChanged(
                        "Se perdió una suscripción BLE; se dejará de enviar a ese dispositivo."
                    )
                }
            } catch (exception: Exception) {
                // Incluye fallos del servicio Bluetooth, como DeadObjectException.
                subscribedDevices.remove(device)

                Log.e(
                    "BlePeripheralServer",
                    "No se pudo notificar a un dispositivo BLE desconectado.",
                    exception
                )

                onStatusChanged(
                    "No se pudo enviar una notificación BLE; se eliminó la suscripción."
                )
            }
        }
    }



    @SuppressLint("MissingPermission")
    fun stop() {
        val currentAdvertiser = advertiser

        try {
            if (hasRequiredPermissions() && isAdvertising) {
                currentAdvertiser?.stopAdvertising(advertiseCallback)
            }
        } catch (_: SecurityException) {
            onStatusChanged("Sin permiso para detener BLE")
        } finally {
            isAdvertising = false
            isStarting = false
            serviceReady = false
            subscribedDevices.clear()
            closeGattServer()
            onStatusChanged("Servicio BLE detenido")
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGattServer() {
        val server = gattServer
        gattServer = null

        try {
            server?.close()
        } catch (_: SecurityException) {
            // El permiso pudo revocarse.
        }

        serviceReady = false
        subscribedDevices.clear()
    }

    private fun hasRequiredPermissions(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true
        }

        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                ) == PackageManager.PERMISSION_GRANTED
    }
}
