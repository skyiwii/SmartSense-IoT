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
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import cl.smartsense.smartsenseiot.core.logging.SecureLog

data class BleDiscoveredDevice(
    val name: String,
    val address: String,
    val rssi: Int
)

/**
 * Transporte BLE del lado central (la app).
 *
 * Responsabilidades: buscar dispositivos, conectar, descubrir el servicio,
 * activar notificaciones y escribir tramas. No interpreta las tramas: eso
 * lo hace la capa de protocolo seguro (DeviceLinkController).
 *
 * - Todas las operaciones GATT pasan por una cola (Android admite solo una a la vez).
 * - Todos los callbacks se entregan en el hilo principal.
 * - La búsqueda se detiene sola para ahorrar batería.
 */
class BleCentralClient(
    context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onDeviceFound(device: BleDiscoveredDevice)
        fun onScanStopped(error: String?)
        /** Servicio verificado y notificaciones activas: se puede iniciar el handshake. */
        fun onLinkReady()
        fun onLinkLost(reason: String, userInitiated: Boolean)
        fun onFrameReceived(frame: ByteArray)
        fun onWriteFailed(reason: String)
    }

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val manager = appContext.getSystemService(BluetoothManager::class.java)

    private var gatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var userRequestedDisconnect = false
    private var scanning = false

    private val queue = ArrayDeque<GattOperation>()
    private var inFlight: GattOperation? = null

    private sealed interface GattOperation {
        class EnableNotifications(val characteristic: BluetoothGattCharacteristic) : GattOperation
        class Write(val characteristic: BluetoothGattCharacteristic, val value: ByteArray) : GattOperation
    }

    val isBluetoothEnabled: Boolean
        get() = manager?.adapter?.isEnabled == true

    val isBluetoothSupported: Boolean
        get() = manager?.adapter != null &&
                appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    val isConnectedOrConnecting: Boolean
        get() = gatt != null

    // ------------------------------------------------------------------ Búsqueda

    private val stopScanRunnable = Runnable { stopScan(null) }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = safeName(result)
            val device = BleDiscoveredDevice(name, result.device.address, result.rssi)
            main.post { listener.onDeviceFound(device) }
        }

        override fun onScanFailed(errorCode: Int) {
            main.post {
                scanning = false
                main.removeCallbacks(stopScanRunnable)
                listener.onScanStopped("Error de búsqueda BLE (código $errorCode)")
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(durationMillis: Long = SCAN_DURATION_MILLIS): String? {
        if (!isBluetoothSupported) return "Este teléfono no es compatible con Bluetooth LE."
        if (!hasScanPermission()) return "Faltan permisos para buscar dispositivos."
        if (!isBluetoothEnabled) return "Activa Bluetooth para buscar dispositivos."
        val scanner = manager?.adapter?.bluetoothLeScanner ?: return "El escáner BLE no está disponible."

        stopScan(null)
        return try {
            val filters = listOf(
                ScanFilter.Builder().setServiceUuid(ParcelUuid(BleProtocol.SERVICE_UUID)).build()
            )
            // BALANCED: equilibrio entre rapidez de detección y consumo de batería.
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .build()
            scanner.startScan(filters, settings, scanCallback)
            scanning = true
            main.postDelayed(stopScanRunnable, durationMillis)
            null
        } catch (_: SecurityException) {
            "Permiso Bluetooth denegado."
        } catch (e: IllegalStateException) {
            "No se pudo iniciar la búsqueda: Bluetooth no está listo."
        }
    }

    fun stopScan() = stopScan(null)

    @SuppressLint("MissingPermission")
    private fun stopScan(error: String?) {
        main.removeCallbacks(stopScanRunnable)
        if (!scanning) return
        scanning = false
        try {
            if (isBluetoothEnabled) manager?.adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: SecurityException) {
            // El permiso pudo revocarse; la búsqueda ya no está activa.
        } catch (_: IllegalStateException) {
            // Bluetooth se apagó durante la búsqueda.
        }
        listener.onScanStopped(error)
    }

    // ------------------------------------------------------------------ Conexión

    /** Inicia la conexión. Devuelve un mensaje de error o null si se inició. */
    @SuppressLint("MissingPermission")
    fun connect(address: String): String? {
        if (!hasConnectPermission()) return "Falta el permiso para conectar por Bluetooth."
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) return "Bluetooth está desactivado."

        stopScan(null)
        closeGatt()
        userRequestedDisconnect = false

        return try {
            val device: BluetoothDevice = adapter.getRemoteDevice(address)
            val newGatt = device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
                ?: return "Android no pudo iniciar la conexión GATT."
            gatt = newGatt
            null
        } catch (_: IllegalArgumentException) {
            "Dirección Bluetooth inválida."
        } catch (_: SecurityException) {
            "Permiso Bluetooth denegado."
        }
    }

    /**
     * Cierra el enlace. [userInitiated] = false indica que la app reinicia el enlace
     * por su cuenta (p. ej. watchdog) y que la capa superior debe reconectar.
     */
    @SuppressLint("MissingPermission")
    fun disconnect(userInitiated: Boolean = true) {
        userRequestedDisconnect = userInitiated
        val current = gatt
        if (current == null) {
            return
        }
        try {
            current.disconnect()
            // Si la pila no confirma la desconexión, se libera igualmente.
            main.postDelayed({
                if (gatt === current) handleLinkLost(current, "Conexión cerrada")
            }, DISCONNECT_GRACE_MILLIS)
        } catch (_: SecurityException) {
            handleLinkLost(current, "Conexión cerrada")
        }
    }

    /** Encola la escritura de una trama en la característica RX del dispositivo. */
    fun write(frame: ByteArray): Boolean {
        val characteristic = rxCharacteristic ?: return false
        if (gatt == null) return false
        enqueue(GattOperation.Write(characteristic, frame.copyOf()))
        return true
    }

    fun release() {
        stopScan(null)
        userRequestedDisconnect = true
        closeGatt()
        main.removeCallbacksAndMessages(null)
    }

    // ------------------------------------------------------------------ Callbacks GATT

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (g !== gatt) return@post  // callback de una conexión anterior

                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    onConnected(g)
                } else {
                    val reason = if (status == BluetoothGatt.GATT_SUCCESS) {
                        "Dispositivo desconectado"
                    } else {
                        "Se perdió el enlace Bluetooth (código $status)"
                    }
                    handleLinkLost(g, reason)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                if (g !== gatt) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    failAndDisconnect(g, "No se pudieron consultar los servicios BLE ($status)")
                    return@post
                }

                val service = g.getService(BleProtocol.SERVICE_UUID)
                val tx = service?.getCharacteristic(BleProtocol.DEVICE_TX_UUID)
                val rx = service?.getCharacteristic(BleProtocol.DEVICE_RX_UUID)

                when {
                    service == null ->
                        failAndDisconnect(g, "El dispositivo no ofrece el servicio SmartSense.")

                    tx == null || rx == null ->
                        failAndDisconnect(g, "El servicio SmartSense está incompleto.")

                    tx.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0 ->
                        failAndDisconnect(g, "La característica de datos no admite notificaciones.")

                    rx.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                            BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0 ->
                        failAndDisconnect(g, "La característica de comandos no admite escritura.")

                    else -> {
                        rxCharacteristic = rx
                        enqueue(GattOperation.EnableNotifications(tx))
                    }
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            main.post {
                if (g !== gatt) return@post
                val op = inFlight
                completeOperation()
                if (op !is GattOperation.EnableNotifications) return@post

                if (status == BluetoothGatt.GATT_SUCCESS) {
                    listener.onLinkReady()
                } else {
                    failAndDisconnect(g, "No se pudieron activar las notificaciones ($status)")
                }
            }
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            main.post {
                if (g !== gatt) return@post
                completeOperation()
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    listener.onWriteFailed("El dispositivo rechazó la escritura ($status)")
                }
            }
        }

        // Android 13+ (API 33): recibe el valor directamente.
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            deliverNotification(g, characteristic, value.copyOf())
        }

        // Android 12 o anterior. En API 33+ el sistema también puede invocar este método
        // por compatibilidad, así que se ignora para no procesar dos veces la misma trama.
        @Deprecated("Compatibilidad con Android 12 o anterior")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            @Suppress("DEPRECATION")
            val value = characteristic.value?.copyOf() ?: return
            deliverNotification(g, characteristic, value)
        }
    }

    private fun deliverNotification(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        if (characteristic.uuid != BleProtocol.DEVICE_TX_UUID) return
        main.post {
            if (g === gatt) listener.onFrameReceived(value)
        }
    }

    @SuppressLint("MissingPermission")
    private fun onConnected(g: BluetoothGatt) {
        try {
            // Prioridad equilibrada: buena latencia sin el consumo del modo HIGH.
            g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
            if (!g.discoverServices()) {
                failAndDisconnect(g, "No se pudo iniciar la búsqueda de servicios.")
            }
        } catch (_: SecurityException) {
            failAndDisconnect(g, "Permiso Bluetooth denegado.")
        }
    }

    // ------------------------------------------------------------------ Cola de operaciones

    private val operationTimeout = Runnable {
        val g = gatt ?: return@Runnable
        SecureLog.w(TAG, "Operación GATT sin respuesta; se reinicia el enlace")
        failAndDisconnect(g, "El dispositivo dejó de responder.")
    }

    private fun enqueue(op: GattOperation) {
        if (queue.size >= MAX_QUEUE) {
            listener.onWriteFailed("Cola de envío llena: se descartó un comando.")
            return
        }
        queue.addLast(op)
        processQueue()
    }

    private fun completeOperation() {
        main.removeCallbacks(operationTimeout)
        inFlight = null
        processQueue()
    }

    @SuppressLint("MissingPermission")
    private fun processQueue() {
        if (inFlight != null) return
        val g = gatt ?: run { queue.clear(); return }
        val op = queue.removeFirstOrNull() ?: return
        inFlight = op

        val started = try {
            when (op) {
                is GattOperation.EnableNotifications -> startEnableNotifications(g, op.characteristic)
                is GattOperation.Write -> startWrite(g, op.characteristic, op.value)
            }
        } catch (_: SecurityException) {
            false
        }

        if (started) {
            main.postDelayed(operationTimeout, OPERATION_TIMEOUT_MILLIS)
        } else {
            inFlight = null
            when (op) {
                is GattOperation.EnableNotifications ->
                    failAndDisconnect(g, "Android no pudo activar las notificaciones.")
                is GattOperation.Write -> {
                    listener.onWriteFailed("Android no pudo enviar la trama.")
                    main.post { processQueue() }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startEnableNotifications(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic): Boolean {
        if (!g.setCharacteristicNotification(characteristic, true)) return false
        val descriptor = characteristic.getDescriptor(BleProtocol.CCCD_UUID) ?: return false
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = value
            @Suppress("DEPRECATION")
            g.writeDescriptor(descriptor)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray): Boolean {
        // Escritura CON respuesta: el dispositivo confirma la recepción a nivel ATT.
        val writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(characteristic, value, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.writeType = writeType
            @Suppress("DEPRECATION")
            characteristic.value = value
            @Suppress("DEPRECATION")
            g.writeCharacteristic(characteristic)
        }
    }

    // ------------------------------------------------------------------ Limpieza

    @SuppressLint("MissingPermission")
    private fun failAndDisconnect(g: BluetoothGatt, reason: String) {
        if (g !== gatt) return
        try {
            g.disconnect()
        } catch (_: SecurityException) {
            // Se libera de todas formas a continuación.
        }
        handleLinkLost(g, reason)
    }

    private fun handleLinkLost(g: BluetoothGatt, reason: String) {
        if (g !== gatt) return
        val userInitiated = userRequestedDisconnect
        closeGatt()
        listener.onLinkLost(reason, userInitiated)
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        main.removeCallbacks(operationTimeout)
        queue.clear()
        inFlight = null
        rxCharacteristic = null
        val current = gatt ?: return
        gatt = null
        try {
            current.close()
        } catch (_: SecurityException) {
            // La conexión ya no está disponible.
        }
    }

    // ------------------------------------------------------------------ Permisos

    fun hasScanPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            granted(Manifest.permission.BLUETOOTH_SCAN) && granted(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            granted(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || granted(Manifest.permission.BLUETOOTH_CONNECT)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun safeName(result: ScanResult): String {
        val advertised = result.scanRecord?.deviceName
        val system = try {
            if (hasConnectPermission()) result.device.name else null
        } catch (_: SecurityException) {
            null
        }
        return advertised ?: system ?: "SmartSense (${result.device.address.takeLast(5)})"
    }

    companion object {
        private const val TAG = "BleCentralClient"
        const val SCAN_DURATION_MILLIS = 12_000L
        private const val OPERATION_TIMEOUT_MILLIS = 5_000L
        private const val DISCONNECT_GRACE_MILLIS = 1_500L
        private const val MAX_QUEUE = 32
    }
}
