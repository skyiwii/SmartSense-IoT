package cl.smartsense.smartsenseiot.feature.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.bluetooth.BleDiscoveredDevice
import cl.smartsense.smartsenseiot.data.bluetooth.DeviceLinkController
import cl.smartsense.smartsenseiot.data.bluetooth.DeviceLinkController.LinkEvent
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AppCommand
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceMessage
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCrypto
import cl.smartsense.smartsenseiot.data.local.EncryptedMeasurementStore
import cl.smartsense.smartsenseiot.data.local.LocalPreferences
import cl.smartsense.smartsenseiot.data.repository.FirebaseIoTRepository
import cl.smartsense.smartsenseiot.data.security.SecretStore
import cl.smartsense.smartsenseiot.data.sync.MeasurementSyncManager
import cl.smartsense.smartsenseiot.data.sync.SyncStatus
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.IoTDeviceState
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.domain.repository.DeviceClaimResult
import cl.smartsense.smartsenseiot.domain.repository.IoTRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Pruebas activas en el modo PRUEBA (derivadas del estado real del dispositivo). */
data class ActiveActuatorTests(
    val greenLed: Boolean = false,
    val redLed: Boolean = false,
    val buzzer: Boolean = false
)

/**
 * ViewModel principal del Controlador.
 *
 * Fuente de verdad del estado de sensores y actuadores: el DISPOSITIVO.
 * La app envía comandos cifrados y refleja lo que el dispositivo confirma,
 * de modo que la pantalla nunca muestra un estado que no ocurrió en el hardware.
 */
class IoTViewModel(application: Application) : AndroidViewModel(application) {

    private val auth = FirebaseAuth.getInstance()
    private val repository: IoTRepository = FirebaseIoTRepository()
    private val secretStore = SecretStore(application)
    private val localPreferences = LocalPreferences(application)
    private val link = DeviceLinkController(application, viewModelScope)
    private val sync = MeasurementSyncManager(
        context = application,
        repository = repository,
        store = EncryptedMeasurementStore(application),
        scope = viewModelScope,
        currentUid = { auth.currentUser?.takeIf { it.isEmailVerified }?.uid }
    )

    private val _deviceState = MutableStateFlow(IoTDeviceState())
    val deviceState: StateFlow<IoTDeviceState> = _deviceState.asStateFlow()

    val discoveredDevices: StateFlow<List<BleDiscoveredDevice>> = link.discoveredDevices
    val scanning: StateFlow<Boolean> = link.scanning
    val syncStatus: StateFlow<SyncStatus> = sync.status

    private val _bleStatus = MutableStateFlow("Sin conexión")
    val bleStatus: StateFlow<String> = _bleStatus.asStateFlow()

    private val _configuration = MutableStateFlow(localPreferences.loadConfiguration())
    val configuration: StateFlow<IoTConfiguration> = _configuration.asStateFlow()

    private val _pairingConfigured = MutableStateFlow(secretStore.hasPairingKey())
    val pairingConfigured: StateFlow<Boolean> = _pairingConfigured.asStateFlow()

    private val _activeTests = MutableStateFlow(ActiveActuatorTests())
    val activeTests: StateFlow<ActiveActuatorTests> = _activeTests.asStateFlow()

    /** Mensajes breves para el usuario (resultado de comandos, errores). */
    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    /** Nombre Bluetooth esperado ("SmartSense-XXXX"), calculado a partir del código de la etiqueta. */
    private val _expectedDeviceName = MutableStateFlow(computeExpectedName())
    val expectedDeviceName: StateFlow<String?> = _expectedDeviceName.asStateFlow()

    /** Resultado de vincular el dispositivo a la cuenta (null = aún no se comprueba). */
    private val _ownership = MutableStateFlow<DeviceClaimResult?>(null)
    val ownership: StateFlow<DeviceClaimResult?> = _ownership.asStateFlow()

    private val _lastDevice = MutableStateFlow(secretStore.lastDevice())
    val lastDevice: StateFlow<Pair<String, String>?> = _lastDevice.asStateFlow()

    private val _historyReadings = MutableStateFlow<List<SensorReadings>>(emptyList())
    val historyReadings: StateFlow<List<SensorReadings>> = _historyReadings.asStateFlow()

    private val _historyLoading = MutableStateFlow(false)
    val historyLoading: StateFlow<Boolean> = _historyLoading.asStateFlow()

    private val _historyError = MutableStateFlow<String?>(null)
    val historyError: StateFlow<String?> = _historyError.asStateFlow()

    private val pendingLogSamples = mutableListOf<Pair<Long, SensorReadings>>()
    private var lastPublishedState: Pair<ActuatorState, OperationMode>? = null
    private var sessionStarted = false

    init {
        viewModelScope.launch { link.state.collect(::onLinkState) }
        viewModelScope.launch { link.events.collect(::onLinkEvent) }
        if (auth.currentUser?.isEmailVerified == true) onUserLoggedIn()
    }

    // ====================================================================== Sesión de usuario

    /** Llamar cuando el usuario inicia sesión: carga su configuración y activa la sincronización. */
    fun onUserLoggedIn() {
        if (sessionStarted) return
        sessionStarted = true
        sync.start()
        viewModelScope.launch {
            try {
                val remote = withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.loadConfiguration() }
                applyConfigurationLocally(remote)
            } catch (e: CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) {
                    SecureLog.w(TAG, "Sin respuesta de Firebase; se usa la configuración local")
                } else {
                    throw e
                }
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo cargar la configuración remota", e)
            }
        }
    }

    /** Cierre de sesión: se corta el enlace, se borran claves de sesión y se detiene la sincronización. */
    fun onLogout() {
        link.disconnect("Sesión cerrada")
        sync.stop()
        sessionStarted = false
        _historyReadings.value = emptyList()
        lastPublishedState = null
    }

    // ====================================================================== Emparejamiento

    /** Guarda el código de emparejamiento (derivación PBKDF2 fuera del hilo principal). */
    fun savePairingCode(code: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val error = withContext(Dispatchers.Default) { secretStore.savePairingCode(code) }
            _pairingConfigured.value = secretStore.hasPairingKey()
            _expectedDeviceName.value = computeExpectedName()
            onResult(error)
        }
    }

    /** Desvincula el dispositivo: lo libera en la cuenta y borra el código de este teléfono. */
    fun forgetPairing() {
        val deviceId = currentDeviceId()
        link.disconnect("Dispositivo desvinculado")
        secretStore.clearPairingKey()
        _pairingConfigured.value = false
        _expectedDeviceName.value = null
        _ownership.value = null
        _lastDevice.value = null
        if (deviceId != null && auth.currentUser != null) {
            viewModelScope.launch {
                try {
                    withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.releaseDevice(deviceId) }
                } catch (e: CancellationException) {
                    if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                } catch (e: Exception) {
                    SecureLog.w(TAG, "No se pudo liberar el dispositivo en la nube", e)
                }
            }
        }
    }

    /** Pide al dispositivo que parpadee y suene 5 s: el usuario confirma cuál es físicamente. */
    fun identifyDevice() {
        if (!isConnected()) return
        sendCommand(AppCommand.Identify(IDENTIFY_SECONDS))
        _userMessage.value = "El dispositivo conectado parpadeará y sonará durante $IDENTIFY_SECONDS segundos."
    }

    private fun computeExpectedName(): String? {
        val psk = secretStore.pairingKey() ?: return null
        return try {
            cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake.advertisedNameFor(psk)
        } finally {
            SspCrypto.wipe(psk)
        }
    }

    // ====================================================================== Conexión

    fun startBleScan() {
        link.startScan()
    }

    fun stopBleScan() = link.stopScan()

    fun connectToDevice(device: BleDiscoveredDevice) = connect(device.address, device.name)

    fun reconnectLastDevice() {
        val (address, name) = _lastDevice.value ?: return
        connect(address, name)
    }

    private fun connect(address: String, name: String) {
        val psk = secretStore.pairingKey()
        if (psk == null) {
            _pairingConfigured.value = false
            _userMessage.value = "Configura el código de emparejamiento antes de conectar."
            return
        }
        link.connect(address, name, psk)
        SspCrypto.wipe(psk)
    }

    fun disconnectDevice() = link.disconnect()

    // ====================================================================== Comandos

    fun setOperationMode(mode: OperationMode) {
        if (!isConnected()) return
        if (_deviceState.value.operationMode == mode) return
        sendCommand(AppCommand.SetMode(mode))
    }

    /** Modo MANUAL: cambia un actuador. El interruptor refleja el estado CONFIRMADO por el dispositivo. */
    fun setManualActuator(actuator: Actuator, on: Boolean) {
        val state = _deviceState.value
        if (!state.isConnected) return
        if (state.operationMode != OperationMode.MANUAL) {
            _userMessage.value = "Activa el modo MANUAL para controlar los actuadores."
            return
        }
        sendCommand(AppCommand.SetActuators(state.actuators.with(actuator, on)))
    }

    /** Modo PRUEBA: el dispositivo enciende el actuador y lo apaga solo al terminar. */
    fun testActuator(actuator: Actuator, seconds: Int = TEST_SECONDS) {
        val state = _deviceState.value
        if (!state.isConnected) return
        if (state.operationMode != OperationMode.TEST) {
            _userMessage.value = "Activa el modo PRUEBA para ejecutar pruebas."
            return
        }
        sendCommand(AppCommand.TestActuator(actuator, seconds))
    }

    fun saveConfiguration(configuration: IoTConfiguration) {
        configuration.validate()?.let {
            _userMessage.value = it
            return
        }
        applyConfigurationLocally(configuration)
        if (isConnected()) sendCommand(AppCommand.SetConfig(configuration))

        viewModelScope.launch {
            try {
                withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.saveConfiguration(configuration) }
                _userMessage.value = "Configuración guardada."
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                _userMessage.value = "Guardada en el teléfono y el dispositivo; la nube no respondió."
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo guardar la configuración en Firebase", e)
                _userMessage.value = "Guardada en el teléfono y el dispositivo; no se pudo guardar en la nube."
            }
        }
    }

    fun dismissUserMessage() {
        _userMessage.value = null
    }

    private fun sendCommand(command: AppCommand) {
        if (!link.send(command)) {
            _userMessage.value = "No se pudo enviar el comando: no hay un enlace seguro activo."
        }
    }

    private fun isConnected() = _deviceState.value.isConnected

    private fun applyConfigurationLocally(configuration: IoTConfiguration) {
        _configuration.value = configuration
        localPreferences.saveConfiguration(configuration)
    }

    // ====================================================================== Historial

    fun loadMeasurementHistory(periodDays: Int) {
        val deviceId = _deviceState.value.deviceId ?: currentDeviceId()
        if (deviceId == null) {
            _historyReadings.value = emptyList()
            _historyError.value = "Aún no hay un dispositivo emparejado."
            return
        }
        viewModelScope.launch {
            _historyLoading.value = true
            _historyError.value = null
            try {
                _historyReadings.value = withTimeout(FIREBASE_TIMEOUT_MILLIS) {
                    repository.getMeasurementHistory(deviceId, periodDays)
                }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                _historyError.value = "Firebase no respondió. Revisa tu conexión a internet."
            } catch (e: Exception) {
                SecureLog.w(TAG, "Error al cargar el historial", e)
                _historyError.value = "No se pudo cargar el historial."
            } finally {
                _historyLoading.value = false
            }
        }
    }

    private fun currentDeviceId(): String? {
        val psk = secretStore.pairingKey() ?: return null
        return try {
            cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake.deviceIdFor(psk)
        } finally {
            SspCrypto.wipe(psk)
        }
    }

    // ====================================================================== Eventos del enlace

    private fun onLinkState(state: DeviceLinkController.LinkState) {
        _bleStatus.value = state.message
        _deviceState.update { current ->
            val connected = state.status == ConnectionStatus.CONNECTED
            current.copy(
                connectionStatus = state.status,
                deviceName = state.deviceName ?: "Sin dispositivo",
                deviceId = state.deviceId ?: current.deviceId,
                statistics = state.statistics,
                // Sin enlace no se muestran datos antiguos como si fueran actuales.
                sensors = if (connected) current.sensors else SensorReadings(),
                lastMessageTimestamp = if (connected) current.lastMessageTimestamp else null
            )
        }
        if (state.status != ConnectionStatus.CONNECTED) {
            _activeTests.value = ActiveActuatorTests()
            pendingLogSamples.clear()
        }
    }

    private fun onLinkEvent(event: LinkEvent) {
        when (event) {
            LinkEvent.Established -> onSecureLinkEstablished()
            is LinkEvent.Message -> onDeviceMessage(event.message)
            is LinkEvent.AuthenticationFailed -> _userMessage.value = event.reason
            is LinkEvent.CommandFailed -> {
                if (event.commandType in DeviceLinkController.USER_VISIBLE_COMMANDS) {
                    _userMessage.value = event.reason
                }
            }
        }
    }

    private fun onSecureLinkEstablished() {
        val state = link.state.value
        val address = state.deviceAddress
        val name = state.deviceName ?: "SmartSense"
        if (address != null) {
            secretStore.saveLastDevice(address, name)
            _lastDevice.value = address to name
        }

        // Se sincronizan los umbrales y se piden las mediciones tomadas sin conexión.
        link.send(AppCommand.SetConfig(_configuration.value))
        link.send(AppCommand.SyncRequest)

        val deviceId = state.deviceId ?: return
        if (auth.currentUser == null) return
        viewModelScope.launch {
            // Propiedad del dispositivo: un dispositivo solo puede estar vinculado a una cuenta.
            val claim = try {
                withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.claimDevice(deviceId, name) }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                DeviceClaimResult.UNKNOWN
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo comprobar la propiedad del dispositivo", e)
                DeviceClaimResult.UNKNOWN
            }
            _ownership.value = claim

            when (claim) {
                DeviceClaimResult.OWNED_BY_OTHER -> {
                    link.disconnect("Este dispositivo está vinculado a otra cuenta")
                    _userMessage.value = "Este dispositivo pertenece a otra cuenta. Su dueño debe desvincularlo primero."
                }
                DeviceClaimResult.OWNED_BY_ME -> try {
                    withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.registerDevice(deviceId, name) }
                } catch (e: CancellationException) {
                    if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                } catch (e: Exception) {
                    SecureLog.w(TAG, "No se pudo registrar el dispositivo", e)
                }
                DeviceClaimResult.UNKNOWN -> Unit // sin nube: se vuelve a comprobar en la próxima conexión
            }
        }
    }

    private fun onDeviceMessage(message: DeviceMessage) {
        val now = System.currentTimeMillis()
        val deviceId = _deviceState.value.deviceId

        when (message) {
            is DeviceMessage.Sensor -> {
                val readings = SensorReadings(message.temperature, message.humidity, message.luminosity, now)
                _deviceState.update { it.copy(sensors = readings, lastMessageTimestamp = now) }
                if (deviceId != null && readings.hasAnyValue) sync.onLiveReading(deviceId, readings)
            }

            is DeviceMessage.State -> {
                _deviceState.update {
                    it.copy(
                        actuators = message.actuators,
                        operationMode = message.mode,
                        flags = message.flags,
                        lastMessageTimestamp = now
                    )
                }
                _activeTests.value = if (message.mode == OperationMode.TEST) {
                    ActiveActuatorTests(
                        greenLed = message.actuators.greenLedOn,
                        redLed = message.actuators.redLedOn,
                        buzzer = message.actuators.buzzerOn
                    )
                } else {
                    ActiveActuatorTests()
                }
                if (message.flags.failSafeActive) {
                    _userMessage.value = "El dispositivo volvió a AUTO por pérdida de conexión (contingencia)."
                }
                publishStateIfChanged(deviceId, message.actuators, message.mode)
            }

            is DeviceMessage.LogSample -> {
                val timestamp = now - message.ageSeconds * 1000L
                pendingLogSamples += timestamp to SensorReadings(
                    message.temperature, message.humidity, message.luminosity, timestamp
                )
            }

            is DeviceMessage.LogEnd -> {
                if (deviceId != null && pendingLogSamples.isNotEmpty()) {
                    sync.onBufferedReadings(deviceId, pendingLogSamples.toList())
                    _userMessage.value = "Se recuperaron ${pendingLogSamples.size} mediciones guardadas en el dispositivo."
                }
                pendingLogSamples.clear()
            }

            is DeviceMessage.Ack, is DeviceMessage.Pong -> Unit // gestionados por DeviceLinkController
        }
    }

    /** Publica en Firebase solo cuando el estado cambia (ahorro de datos y batería). */
    private fun publishStateIfChanged(deviceId: String?, actuators: ActuatorState, mode: OperationMode) {
        if (deviceId == null || auth.currentUser == null) return
        val snapshot = actuators to mode
        if (snapshot == lastPublishedState) return
        lastPublishedState = snapshot
        viewModelScope.launch {
            try {
                withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.publishDeviceState(deviceId, actuators, mode) }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                lastPublishedState = null
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo publicar el estado", e)
                lastPublishedState = null
            }
        }
    }

    override fun onCleared() {
        sync.stop()
        link.release()
        super.onCleared()
    }

    companion object {
        private const val TAG = "IoTViewModel"
        private const val FIREBASE_TIMEOUT_MILLIS = 10_000L
        const val TEST_SECONDS = 3
        const val IDENTIFY_SECONDS = 5
    }
}
