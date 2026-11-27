package cl.smartsense.smartsenseiot.data.bluetooth

import android.content.Context
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AckResult
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AppCommand
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.CentralSecureSession
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceMessage
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.FrameType
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCodec
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCrypto
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.LinkStatistics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Enlace seguro con el dispositivo IoT.
 *
 * Une el transporte BLE (BleCentralClient) con el protocolo seguro
 * (CentralSecureSession) y agrega la continuidad del servicio:
 *
 * - Autenticación mutua y cifrado de cada trama.
 * - Reconexión automática con espera exponencial (1, 2, 4, 8, 15, 30 s).
 * - Watchdog: PING periódico; sin respuesta en 20 s se considera el enlace perdido.
 * - Confirmación de cada comando (ACK) con tiempo de espera.
 * - Métricas de estabilidad (RTT, tramas rechazadas, reconexiones...).
 *
 * Todo el estado se modifica en el hilo principal (scope con Dispatchers.Main).
 */
class DeviceLinkController(
    context: Context,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis
) : BleCentralClient.Listener {

    data class LinkState(
        val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
        val deviceName: String? = null,
        val deviceAddress: String? = null,
        val deviceId: String? = null,
        val message: String = "Sin conexión",
        val statistics: LinkStatistics = LinkStatistics(),
        val lastFrameAt: Long? = null
    )

    sealed interface LinkEvent {
        data class Message(val message: DeviceMessage) : LinkEvent
        data object Established : LinkEvent
        data class CommandFailed(val commandType: Int, val reason: String) : LinkEvent
        data class AuthenticationFailed(val reason: String) : LinkEvent
    }

    private val client = BleCentralClient(context, this)

    private val _state = MutableStateFlow(LinkState())
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<LinkEvent> = _events.asSharedFlow()

    private val _discovered = MutableStateFlow<List<BleDiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<BleDiscoveredDevice>> = _discovered.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private var pairingKey: ByteArray? = null
    private var session: CentralSecureSession? = null
    private var targetAddress: String? = null
    private var targetName: String? = null

    private var wantsConnection = false
    private var wasEstablished = false
    private var reconnectAttempt = 0
    private var reconnectScan = false
    private val reconnectCandidates = mutableListOf<BleDiscoveredDevice>()

    private var connectTimeoutJob: Job? = null
    private var reconnectJob: Job? = null
    private var watchdogJob: Job? = null

    private data class PendingCommand(val type: Int, val sentAt: Long)

    private val pendingCommands = mutableMapOf<Int, PendingCommand>()
    private val pendingPings = mutableMapOf<Int, Long>()
    private var pingSequence = 0
    private var lastPingAt = 0L
    private val rttSamples = ArrayDeque<Long>()

    val isBluetoothEnabled: Boolean get() = client.isBluetoothEnabled
    val isBluetoothSupported: Boolean get() = client.isBluetoothSupported
    fun hasScanPermission() = client.hasScanPermission()
    fun hasConnectPermission() = client.hasConnectPermission()

    // =================================================================== API pública

    fun startScan(): Boolean {
        _discovered.value = emptyList()
        val error = client.startScan()
        if (error != null) {
            setMessage(error)
            _scanning.value = false
            return false
        }
        _scanning.value = true
        if (_state.value.status == ConnectionStatus.DISCONNECTED) setMessage("Buscando dispositivos SmartSense...")
        return true
    }

    fun stopScan() {
        client.stopScan()
        _scanning.value = false
    }

    /** Conecta con un dispositivo usando la clave de emparejamiento indicada. */
    fun connect(address: String, name: String, psk: ByteArray) {
        if (_state.value.status != ConnectionStatus.DISCONNECTED) return

        replacePairingKey(psk)
        targetAddress = address
        targetName = name
        wantsConnection = true
        wasEstablished = false
        reconnectAttempt = 0

        _state.update {
            it.copy(
                deviceName = name,
                deviceAddress = address,
                deviceId = SspHandshake.deviceIdFor(psk),
                statistics = LinkStatistics()
            )
        }
        attemptConnection(ConnectionStatus.CONNECTING)
    }

    /** Desconexión solicitada por el usuario: no se intenta reconectar. */
    fun disconnect(message: String = "Conexión cerrada por el usuario") {
        wantsConnection = false
        cancelJobs()
        stopScan()
        closeSession()
        // La clave solo se mantiene en memoria mientras se desea la conexión.
        pairingKey?.let { SspCrypto.wipe(it) }
        pairingKey = null
        client.disconnect()
        _state.update {
            it.copy(status = ConnectionStatus.DISCONNECTED, message = message, lastFrameAt = null)
        }
    }

    /**
     * Cifra y envía un comando. Devuelve false si no hay un enlace autenticado.
     * El resultado real llega como ACK (LinkEvent.Message) o como CommandFailed.
     */
    fun send(command: AppCommand): Boolean {
        val current = session
        if (current == null || !current.isEstablished) return false

        val sealed = try {
            current.seal(command)
        } catch (e: IllegalStateException) {
            // Contador agotado: se fuerza un nuevo handshake.
            SecureLog.w(TAG, "Sesión agotada; se renegocia", e)
            restartLink("Renovando claves de sesión")
            null
        } ?: return false

        if (!client.write(sealed.frame)) return false

        val type = SspCodec.encodeCommand(command).first
        val now = clock()
        if (command is AppCommand.Ping) {
            pendingPings[command.sequence and 0xFF] = now
        } else {
            pendingCommands[(sealed.counter and 0xFFFF).toInt()] = PendingCommand(type, now)
        }
        _state.update { it.copy(statistics = it.statistics.copy(framesSent = it.statistics.framesSent + 1)) }
        return true
    }

    fun release() {
        wantsConnection = false
        cancelJobs()
        closeSession()
        client.release()
        pairingKey?.let { SspCrypto.wipe(it) }
        pairingKey = null
    }

    // =================================================================== Listener BLE

    override fun onDeviceFound(device: BleDiscoveredDevice) {
        if (reconnectScan) {
            handleReconnectScanResult(device)
            return
        }
        _discovered.update { current ->
            if (current.any { it.address == device.address }) {
                current.map { if (it.address == device.address) device else it }
            } else {
                current + device
            }
        }
    }

    override fun onScanStopped(error: String?) {
        _scanning.value = false
        if (reconnectScan) {
            reconnectScan = false
            // Si la dirección cambió (privacidad BLE), se acepta el único dispositivo SmartSense
            // visible. La autenticación mutua impide conectarse a uno con otra clave.
            val candidate = reconnectCandidates.singleOrNull()
            reconnectCandidates.clear()
            if (!wantsConnection || client.isConnectedOrConnecting) return
            if (candidate != null) {
                targetAddress = candidate.address
                _state.update { it.copy(deviceAddress = candidate.address) }
                attemptConnection(ConnectionStatus.RECONNECTING)
            } else {
                scheduleReconnect("Dispositivo no encontrado")
            }
            return
        }
        if (error != null) setMessage(error)
        else if (_state.value.status == ConnectionStatus.DISCONNECTED) {
            setMessage(
                if (_discovered.value.isEmpty()) "Búsqueda finalizada: no se encontraron dispositivos."
                else "Búsqueda finalizada."
            )
        }
    }

    override fun onLinkReady() {
        val key = pairingKey ?: run {
            disconnect("Falta la clave de emparejamiento")
            return
        }
        closeSession()
        val newSession = CentralSecureSession(key)
        session = newSession
        _state.update { it.copy(status = ConnectionStatus.AUTHENTICATING, message = "Autenticando dispositivo...") }

        if (!client.write(newSession.start())) {
            restartLink("No se pudo iniciar la autenticación")
        }
    }

    override fun onFrameReceived(frame: ByteArray) {
        val current = session ?: return
        val now = clock()

        when (val event = current.onFrame(frame)) {
            is CentralSecureSession.Event.Send -> {
                if (!client.write(event.frame)) restartLink("No se pudo completar la autenticación")
            }

            CentralSecureSession.Event.Established -> onEstablished(now)

            is CentralSecureSession.Event.AuthFailed -> {
                SecureLog.w(TAG, "Autenticación rechazada")
                _events.tryEmit(LinkEvent.AuthenticationFailed(event.reason))
                // No se reintenta: reintentar con una clave errónea bloquearía el dispositivo.
                disconnect(event.reason)
            }

            is CentralSecureSession.Event.Message -> {
                _state.update {
                    it.copy(
                        lastFrameAt = now,
                        statistics = it.statistics.copy(framesReceived = it.statistics.framesReceived + 1)
                    )
                }
                handleMessage(event.message, now)
            }

            is CentralSecureSession.Event.Rejected -> {
                SecureLog.w(TAG, "Trama descartada por el protocolo seguro")
                _state.update {
                    it.copy(statistics = it.statistics.copy(framesRejected = it.statistics.framesRejected + 1))
                }
            }
        }
    }

    override fun onLinkLost(reason: String, userInitiated: Boolean) {
        connectTimeoutJob?.cancel()
        watchdogJob?.cancel()
        closeSession()
        failPendingCommands("Se perdió la conexión antes de la confirmación")

        if (userInitiated || !wantsConnection) {
            _state.update {
                it.copy(status = ConnectionStatus.DISCONNECTED, message = if (userInitiated) it.message else reason)
            }
            return
        }
        scheduleReconnect(reason)
    }

    override fun onWriteFailed(reason: String) {
        SecureLog.w(TAG, "Escritura BLE fallida")
        setMessage(reason)
    }

    // =================================================================== Lógica interna

    private fun handleMessage(message: DeviceMessage, now: Long) {
        when (message) {
            is DeviceMessage.Ack -> {
                val pending = pendingCommands.remove(message.commandCounter)
                if (pending != null) recordRoundTrip(now - pending.sentAt)

                _state.update {
                    val s = it.statistics
                    it.copy(
                        statistics = if (message.result == AckResult.OK) {
                            s.copy(commandsAcknowledged = s.commandsAcknowledged + 1)
                        } else {
                            s.copy(commandsFailed = s.commandsFailed + 1)
                        }
                    )
                }
                if (message.result != AckResult.OK) {
                    _events.tryEmit(LinkEvent.CommandFailed(message.commandType, describe(message.result)))
                }
            }

            is DeviceMessage.Pong -> {
                pendingPings.remove(message.sequence)?.let { recordRoundTrip(now - it) }
            }

            else -> Unit
        }
        _events.tryEmit(LinkEvent.Message(message))
    }

    private fun onEstablished(now: Long) {
        connectTimeoutJob?.cancel()
        val recovered = wasEstablished
        wasEstablished = true
        reconnectAttempt = 0

        _state.update {
            it.copy(
                status = ConnectionStatus.CONNECTED,
                message = if (recovered) "Conexión recuperada (canal cifrado)" else "Conectado (canal cifrado y autenticado)",
                lastFrameAt = now,
                statistics = it.statistics.copy(
                    connectedSinceMillis = now,
                    reconnections = it.statistics.reconnections + if (recovered) 1 else 0
                )
            )
        }
        _events.tryEmit(LinkEvent.Established)
        startWatchdog()
    }

    private fun attemptConnection(status: ConnectionStatus) {
        val address = targetAddress ?: return
        _state.update {
            it.copy(
                status = status,
                message = if (status == ConnectionStatus.RECONNECTING) {
                    "Reconectando (intento $reconnectAttempt de $MAX_RECONNECT_ATTEMPTS)..."
                } else {
                    "Conectando con ${targetName ?: "el dispositivo"}..."
                }
            )
        }

        val error = client.connect(address)
        if (error != null) {
            if (!client.isBluetoothEnabled) {
                // Sin Bluetooth no tiene sentido agotar los intentos: se espera a que se active.
                _state.update { it.copy(status = ConnectionStatus.RECONNECTING, message = "$error Esperando...") }
                reconnectJob?.cancel()
                reconnectJob = scope.launch {
                    while (isActive && wantsConnection && !client.isBluetoothEnabled) delay(BLUETOOTH_POLL_MILLIS)
                    if (wantsConnection) attemptConnection(ConnectionStatus.RECONNECTING)
                }
            } else {
                scheduleReconnect(error)
            }
            return
        }

        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch {
            delay(CONNECT_TIMEOUT_MILLIS)
            if (session?.isEstablished != true) restartLink("Tiempo de espera agotado al conectar")
        }
    }

    private fun scheduleReconnect(reason: String) {
        if (!wantsConnection) return
        reconnectAttempt++

        if (reconnectAttempt > MAX_RECONNECT_ATTEMPTS) {
            wantsConnection = false
            _state.update {
                it.copy(
                    status = ConnectionStatus.DISCONNECTED,
                    message = "No se pudo recuperar la conexión ($reason). Vuelve a conectar manualmente."
                )
            }
            return
        }

        val wait = BACKOFF_MILLIS[minOf(reconnectAttempt - 1, BACKOFF_MILLIS.lastIndex)]
        _state.update {
            it.copy(
                status = ConnectionStatus.RECONNECTING,
                message = "$reason. Reintentando en ${wait / 1000} s..."
            )
        }

        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(wait)
            if (!wantsConnection) return@launch
            // Desde el 3.er intento se busca de nuevo: algunos periféricos cambian su dirección.
            if (reconnectAttempt >= 3 && client.hasScanPermission() && client.isBluetoothEnabled) {
                reconnectCandidates.clear()
                reconnectScan = true
                _scanning.value = true
                val error = client.startScan(RECONNECT_SCAN_MILLIS)
                if (error != null) {
                    reconnectScan = false
                    _scanning.value = false
                    attemptConnection(ConnectionStatus.RECONNECTING)
                }
            } else {
                attemptConnection(ConnectionStatus.RECONNECTING)
            }
        }
    }

    private fun handleReconnectScanResult(device: BleDiscoveredDevice) {
        if (device.address == targetAddress) {
            reconnectScan = false
            reconnectCandidates.clear()
            client.stopScan()
            attemptConnection(ConnectionStatus.RECONNECTING)
            return
        }
        if (reconnectCandidates.none { it.address == device.address }) reconnectCandidates += device
    }

    private fun restartLink(reason: String) {
        SecureLog.w(TAG, "Reiniciando enlace")
        closeSession()
        connectTimeoutJob?.cancel()
        watchdogJob?.cancel()
        if (client.isConnectedOrConnecting) {
            // onLinkLost (userInitiated = false) programará la reconexión.
            _state.update { it.copy(message = reason) }
            client.disconnect(userInitiated = false)
        } else {
            scheduleReconnect(reason)
        }
    }

    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(WATCHDOG_INTERVAL_MILLIS)
                val now = clock()
                val idle = now - (_state.value.lastFrameAt ?: now)

                if (idle > LINK_DEAD_MILLIS) {
                    restartLink("El dispositivo dejó de responder")
                    return@launch
                }
                if (now - lastPingAt >= PING_INTERVAL_MILLIS || idle > IDLE_PING_MILLIS) {
                    lastPingAt = now
                    pingSequence = (pingSequence + 1) and 0xFF
                    send(AppCommand.Ping(pingSequence))
                }
                expirePendingCommands(now)
            }
        }
    }

    private fun expirePendingCommands(now: Long) {
        val expired = pendingCommands.filterValues { now - it.sentAt > COMMAND_TIMEOUT_MILLIS }
        expired.forEach { (key, command) ->
            pendingCommands.remove(key)
            _state.update {
                it.copy(statistics = it.statistics.copy(commandsFailed = it.statistics.commandsFailed + 1))
            }
            _events.tryEmit(LinkEvent.CommandFailed(command.type, "El dispositivo no confirmó el comando a tiempo"))
        }
        pendingPings.entries.removeAll { now - it.value > COMMAND_TIMEOUT_MILLIS }
    }

    private fun failPendingCommands(reason: String) {
        pendingCommands.values.forEach { _events.tryEmit(LinkEvent.CommandFailed(it.type, reason)) }
        if (pendingCommands.isNotEmpty()) {
            val failed = pendingCommands.size
            _state.update {
                it.copy(statistics = it.statistics.copy(commandsFailed = it.statistics.commandsFailed + failed))
            }
        }
        pendingCommands.clear()
        pendingPings.clear()
    }

    private fun recordRoundTrip(rtt: Long) {
        if (rtt < 0) return
        rttSamples.addLast(rtt)
        while (rttSamples.size > RTT_WINDOW) rttSamples.removeFirst()
        _state.update {
            it.copy(
                statistics = it.statistics.copy(
                    lastRoundTripMillis = rtt,
                    averageRoundTripMillis = rttSamples.average().toLong()
                )
            )
        }
    }

    private fun closeSession() {
        session?.close()
        session = null
    }

    private fun replacePairingKey(psk: ByteArray) {
        pairingKey?.let { SspCrypto.wipe(it) }
        pairingKey = psk.copyOf()
    }

    private fun cancelJobs() {
        connectTimeoutJob?.cancel()
        reconnectJob?.cancel()
        watchdogJob?.cancel()
        reconnectScan = false
        reconnectCandidates.clear()
    }

    private fun setMessage(message: String) = _state.update { it.copy(message = message) }

    private fun describe(result: AckResult) = when (result) {
        AckResult.OK -> "OK"
        AckResult.INVALID -> "Comando no reconocido por el dispositivo"
        AckResult.NOT_ALLOWED_IN_MODE -> "El comando no está permitido en el modo actual"
        AckResult.BAD_VALUE -> "El dispositivo rechazó los valores enviados"
    }

    companion object {
        private const val TAG = "DeviceLink"

        private val BACKOFF_MILLIS = longArrayOf(1_000, 2_000, 4_000, 8_000, 15_000, 30_000)
        const val MAX_RECONNECT_ATTEMPTS = 10
        private const val CONNECT_TIMEOUT_MILLIS = 20_000L
        private const val RECONNECT_SCAN_MILLIS = 8_000L
        private const val BLUETOOTH_POLL_MILLIS = 3_000L

        private const val WATCHDOG_INTERVAL_MILLIS = 5_000L
        private const val PING_INTERVAL_MILLIS = 15_000L
        private const val IDLE_PING_MILLIS = 6_000L
        private const val LINK_DEAD_MILLIS = 20_000L
        private const val COMMAND_TIMEOUT_MILLIS = 4_000L
        private const val RTT_WINDOW = 20

        /** Comandos cuyo resultado se informa al usuario. */
        val USER_VISIBLE_COMMANDS = setOf(
            FrameType.SET_MODE, FrameType.SET_ACTUATORS, FrameType.SET_CONFIG, FrameType.TEST_ACTUATOR
        )
    }
}
