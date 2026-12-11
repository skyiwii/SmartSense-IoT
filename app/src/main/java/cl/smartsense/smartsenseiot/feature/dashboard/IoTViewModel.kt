package cl.smartsense.smartsenseiot.feature.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.core.notifications.AlertNotifier
import cl.smartsense.smartsenseiot.data.bluetooth.BleDiscoveredDevice
import cl.smartsense.smartsenseiot.data.bluetooth.DeviceLinkController
import cl.smartsense.smartsenseiot.data.bluetooth.DeviceLinkController.LinkEvent
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.AppCommand
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.DeviceMessage
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCrypto
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspHandshake
import cl.smartsense.smartsenseiot.data.bluetooth.protocol.WifiProvisioning
import cl.smartsense.smartsenseiot.data.local.EncryptedMeasurementStore
import cl.smartsense.smartsenseiot.data.local.LocalPreferences
import cl.smartsense.smartsenseiot.data.local.SettingsStore
import cl.smartsense.smartsenseiot.data.repository.FirebaseIoTRepository
import cl.smartsense.smartsenseiot.data.security.SecretStore
import cl.smartsense.smartsenseiot.data.sync.MeasurementSyncManager
import cl.smartsense.smartsenseiot.data.sync.SyncStatus
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.AppSettings
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.IoTDeviceState
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.domain.repository.CloudSnapshot
import cl.smartsense.smartsenseiot.domain.repository.DeviceClaimResult
import cl.smartsense.smartsenseiot.domain.repository.IoTRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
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

/** Rango del historial elegido por el usuario. */
data class HistoryRange(val fromMillis: Long, val toMillis: Long)

/**
 * ViewModel principal de la app.
 *
 * Fuente de verdad del estado de sensores y actuadores: el DISPOSITIVO.
 * - Cerca del dispositivo, la app LEE por Bluetooth (cifrado) y reenvía los datos a la nube.
 * - Lejos del dispositivo, se muestra el último estado en la nube, que el propio
 *   dispositivo sube por WiFi cuando tiene internet.
 * La pantalla nunca muestra un estado que no ocurrió en el hardware.
 */
class IoTViewModel(application: Application) : AndroidViewModel(application) {

    private val auth = FirebaseAuth.getInstance()
    private val repository: IoTRepository = FirebaseIoTRepository(application)
    private val secretStore = SecretStore(application)
    private val localPreferences = LocalPreferences(application)
    private val notifier = AlertNotifier(application)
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
    val settings: StateFlow<AppSettings> = SettingsStore.settings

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

    /** Nombre Bluetooth esperado ("SmartSense-XXXX"), calculado a partir del código de la caja. */
    private val _expectedDeviceName = MutableStateFlow(computeExpectedName())
    val expectedDeviceName: StateFlow<String?> = _expectedDeviceName.asStateFlow()

    /** Resultado de vincular el dispositivo a la cuenta (null = aún no se comprueba). */
    private val _ownership = MutableStateFlow<DeviceClaimResult?>(null)
    val ownership: StateFlow<DeviceClaimResult?> = _ownership.asStateFlow()

    private val _lastDevice = MutableStateFlow(secretStore.lastDevice())
    val lastDevice: StateFlow<Pair<String, String>?> = _lastDevice.asStateFlow()

    /** Último estado en la nube (lo que el dispositivo subió por WiFi o la app por Bluetooth). */
    private val _cloudSnapshot = MutableStateFlow<CloudSnapshot?>(null)
    val cloudSnapshot: StateFlow<CloudSnapshot?> = _cloudSnapshot.asStateFlow()

    private val _historyReadings = MutableStateFlow<List<SensorReadings>>(emptyList())
    val historyReadings: StateFlow<List<SensorReadings>> = _historyReadings.asStateFlow()

    private val _historyRange = MutableStateFlow<HistoryRange?>(null)
    val historyRange: StateFlow<HistoryRange?> = _historyRange.asStateFlow()

    private val _historyLoading = MutableStateFlow(false)
    val historyLoading: StateFlow<Boolean> = _historyLoading.asStateFlow()

    private val _historyError = MutableStateFlow<String?>(null)
    val historyError: StateFlow<String?> = _historyError.asStateFlow()

    /** Envío de la red WiFi al dispositivo en curso. */
    private val _wifiBusy = MutableStateFlow(false)
    val wifiBusy: StateFlow<Boolean> = _wifiBusy.asStateFlow()

    private val pendingLogSamples = mutableListOf<Pair<Long, SensorReadings>>()
    private var lastPublishedState: Pair<ActuatorState, OperationMode>? = null
    private var sessionStarted = false
    private var autoConnectTried = false
    private var wasCritical = false
    private var lastCriticalAlertAt = 0L
    /** Hasta cuándo las lecturas pueden ser de diagnóstico (el estado del dispositivo llega después). */
    private var testOverrideUntil = 0L

    init {
        viewModelScope.launch { link.state.collect(::onLinkState) }
        viewModelScope.launch { link.events.collect(::onLinkEvent) }
        if (auth.currentUser?.isEmailVerified == true) onUserLoggedIn()
    }

    // ====================================================================== Sesión de usuario

    /** Al iniciar sesión: carga la configuración, activa la sincronización y reconecta. */
    fun onUserLoggedIn() {
        if (sessionStarted) return
        sessionStarted = true
        sync.start()
        viewModelScope.launch {
            try {
                val remote = withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.loadConfiguration() }
                applyConfigurationLocally(remote)
            } catch (e: TimeoutCancellationException) {
                SecureLog.w(TAG, "Sin respuesta de Firebase; se usa la configuración local")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo cargar la configuración remota", e)
            }
        }
        refreshCloudSnapshot()
        autoConnectIfPossible()
    }

    /** Cierre de sesión: se corta el enlace, se borran claves de sesión y se detiene la sincronización. */
    fun onLogout() {
        link.disconnect("Sesión cerrada")
        sync.stop()
        sessionStarted = false
        autoConnectTried = false
        _historyReadings.value = emptyList()
        _cloudSnapshot.value = null
        lastPublishedState = null
    }

    /**
     * Elimina la cuenta y TODOS sus datos (nube y teléfono). Requiere la contraseña.
     * Derecho de supresión (Ley 19.628 / 21.719, ISO/IEC 27701).
     */
    fun deleteAccountData(onDone: (String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: return onDone("No hay una sesión iniciada.")
        val deviceId = currentDeviceId()
        link.disconnect("Cuenta eliminada")
        viewModelScope.launch {
            try {
                withTimeout(DELETE_TIMEOUT_MILLIS) { repository.deleteUserData(deviceId) }
                sync.clearLocal(uid)
                sync.stop()
                secretStore.wipeAll()
                SettingsStore.reset()
                localPreferences.saveConfiguration(IoTConfiguration())
                _pairingConfigured.value = false
                _expectedDeviceName.value = null
                _lastDevice.value = null
                _ownership.value = null
                _cloudSnapshot.value = null
                _historyReadings.value = emptyList()
                sessionStarted = false
                onDone(null)
            } catch (e: TimeoutCancellationException) {
                onDone("La nube no respondió. Revisa tu conexión e inténtalo de nuevo.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudieron borrar los datos", e)
                onDone("No se pudieron borrar los datos. Inténtalo de nuevo.")
            }
        }
    }

    // ====================================================================== Preferencias

    fun updateSettings(transform: (AppSettings) -> AppSettings) = SettingsStore.update(transform)

    /** Nombre visible del dispositivo: alias del usuario o nombre Bluetooth. */
    fun deviceDisplayName(): String =
        settings.value.deviceAlias.ifBlank { _deviceState.value.deviceName }

    // ====================================================================== Emparejamiento

    /** Guarda el código de la caja (derivación PBKDF2 fuera del hilo principal). */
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
        _cloudSnapshot.value = null
        if (deviceId != null && auth.currentUser != null) {
            viewModelScope.launch {
                runFirebase("No se pudo liberar el dispositivo en la nube") { repository.releaseDevice(deviceId) }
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
            SspHandshake.advertisedNameFor(psk)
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

    /** Al abrir la app se reconecta solo con el último dispositivo (si el usuario lo permite). */
    fun autoConnectIfPossible() {
        if (autoConnectTried || !settings.value.autoConnect) return
        if (auth.currentUser?.isEmailVerified != true) return
        if (_lastDevice.value == null || !secretStore.hasPairingKey()) return
        if (!link.hasConnectPermission()) return
        autoConnectTried = true
        reconnectLastDevice()
    }

    private fun connect(address: String, name: String) {
        val psk = secretStore.pairingKey()
        if (psk == null) {
            _pairingConfigured.value = false
            _userMessage.value = "Ingresa el código de la caja antes de conectar."
            return
        }
        link.connect(address, name, psk)
        SspCrypto.wipe(psk)
    }

    fun disconnectDevice() = link.disconnect()

    // ====================================================================== WiFi del dispositivo

    /**
     * Envía la red WiFi al dispositivo por el canal Bluetooth cifrado. El dispositivo la
     * guarda cifrada y desde ese momento sube sus datos a la nube por sí mismo.
     */
    fun provisionWifi(ssid: String, password: String, onResult: (String?) -> Unit) {
        if (!isConnected()) return onResult("Conéctate al dispositivo por Bluetooth primero.")
        WifiProvisioning.validate(ssid, password)?.let { return onResult(it) }
        _wifiBusy.value = true
        val commands = WifiProvisioning.commands(ssid, password)
        val sentAll = commands.all { link.send(it) }
        _wifiBusy.value = false
        if (sentAll) {
            _userMessage.value = "Red enviada. El dispositivo la usará cuando no estés conectado por Bluetooth."
            onResult(null)
        } else {
            onResult("Se perdió la conexión al enviar la red. Inténtalo de nuevo.")
        }
    }

    fun forgetDeviceWifi() {
        if (!isConnected()) return
        sendCommand(WifiProvisioning.forget())
        _userMessage.value = "El dispositivo olvidará la red WiFi."
    }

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
        if (!requireTestMode()) return
        sendCommand(AppCommand.TestActuator(actuator, seconds))
    }

    /**
     * Modo PRUEBA: diagnóstico de reglas. El dispositivo usa [celsius] como si fuera la
     * temperatura medida durante [seconds] s y aplica sus reglas reales (LED y buzzer).
     * Ese valor no se guarda en el historial.
     */
    fun testTemperature(celsius: Float, seconds: Int = TEST_TEMPERATURE_SECONDS) {
        if (!requireTestMode()) return
        if (celsius < -40f || celsius > 80f) {
            _userMessage.value = "Elige una temperatura entre -40 y 80 °C."
            return
        }
        testOverrideUntil = System.currentTimeMillis() + seconds * 1000L + TEST_GRACE_MILLIS
        sendCommand(AppCommand.TestTemperature(celsius, seconds))
    }

    private fun requireTestMode(): Boolean {
        val state = _deviceState.value
        if (!state.isConnected) return false
        if (state.operationMode != OperationMode.TEST) {
            _userMessage.value = "Activa el modo PRUEBA para ejecutar pruebas."
            return false
        }
        return true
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
            } catch (e: TimeoutCancellationException) {
                _userMessage.value = "Guardada en el teléfono y el dispositivo; la nube no respondió."
            } catch (e: CancellationException) {
                throw e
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

    // ====================================================================== Nube e historial

    /** Lee el último estado en la nube (útil cuando el teléfono no está cerca del dispositivo). */
    fun refreshCloudSnapshot() {
        val deviceId = _deviceState.value.deviceId ?: currentDeviceId() ?: return
        if (auth.currentUser?.isEmailVerified != true) return
        viewModelScope.launch {
            try {
                _cloudSnapshot.value = withTimeout(FIREBASE_TIMEOUT_MILLIS) { repository.loadCloudSnapshot(deviceId) }
            } catch (e: TimeoutCancellationException) {
                SecureLog.w(TAG, "La nube no respondió al leer el último estado")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo leer el último estado en la nube", e)
            }
        }
    }

    fun loadMeasurementHistory(periodDays: Int) {
        val now = System.currentTimeMillis()
        loadMeasurementHistory(HistoryRange(now - periodDays * DAY_MILLIS, now))
    }

    fun loadMeasurementHistory(range: HistoryRange) {
        val deviceId = _deviceState.value.deviceId ?: currentDeviceId()
        _historyRange.value = range
        if (deviceId == null) {
            _historyReadings.value = emptyList()
            _historyError.value = "Aún no hay un dispositivo vinculado."
            return
        }
        if (range.toMillis <= range.fromMillis || range.toMillis - range.fromMillis > MAX_HISTORY_RANGE_MILLIS) {
            _historyError.value = "Elige un rango válido de hasta 31 días."
            return
        }
        viewModelScope.launch {
            _historyLoading.value = true
            _historyError.value = null
            try {
                _historyReadings.value = withTimeout(FIREBASE_TIMEOUT_MILLIS) {
                    repository.getMeasurementHistory(deviceId, range.fromMillis, range.toMillis)
                }
            } catch (e: TimeoutCancellationException) {
                _historyError.value = "La nube no respondió. Revisa tu conexión a internet."
            } catch (e: CancellationException) {
                throw e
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
            SspHandshake.deviceIdFor(psk)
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
        if (state.status == ConnectionStatus.DISCONNECTED) refreshCloudSnapshot()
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
        val psk = secretStore.pairingKey() ?: return
        val cloudEmail: String
        val cloudPassword: String
        try {
            cloudEmail = SspHandshake.deviceCloudEmail(psk)
            cloudPassword = SspHandshake.deviceCloudPassword(psk)
        } finally {
            SspCrypto.wipe(psk)
        }

        viewModelScope.launch {
            // Propiedad: un dispositivo solo puede estar vinculado a una cuenta.
            val claim = try {
                withTimeout(CLAIM_TIMEOUT_MILLIS) {
                    repository.claimDevice(deviceId, name, cloudEmail, cloudPassword)
                }
            } catch (e: TimeoutCancellationException) {
                DeviceClaimResult.UNKNOWN
            } catch (e: CancellationException) {
                throw e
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
                DeviceClaimResult.OWNED_BY_ME ->
                    runFirebase("No se pudo registrar el dispositivo") { repository.registerDevice(deviceId, name) }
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
                val testValue = _deviceState.value.flags.testTemperatureActive || now < testOverrideUntil
                // Un valor de diagnóstico NO es una medición real: no se guarda ni alerta.
                if (!testValue) {
                    if (deviceId != null && readings.hasAnyValue) sync.onLiveReading(deviceId, readings)
                    checkCriticalAlert(readings)
                }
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
                if (!message.flags.testTemperatureActive) {
                    publishStateIfChanged(deviceId, message.actuators, message.mode)
                }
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

    /** Notifica (una vez por episodio y máximo cada 10 min) cuando la temperatura llega al nivel crítico. */
    private fun checkCriticalAlert(readings: SensorReadings) {
        val temperature = readings.temperature ?: return
        val critical = temperature >= _configuration.value.criticalTemperature
        val now = System.currentTimeMillis()
        if (critical && !wasCritical && settings.value.criticalAlerts &&
            now - lastCriticalAlertAt >= ALERT_COOLDOWN_MILLIS
        ) {
            lastCriticalAlertAt = now
            notifier.showCritical(deviceDisplayName())
        }
        wasCritical = critical
    }

    /** Publica en Firebase solo cuando el estado cambia (ahorro de datos y batería). */
    private fun publishStateIfChanged(deviceId: String?, actuators: ActuatorState, mode: OperationMode) {
        if (deviceId == null || auth.currentUser == null) return
        val snapshot = actuators to mode
        if (snapshot == lastPublishedState) return
        lastPublishedState = snapshot
        viewModelScope.launch {
            val ok = runFirebase("No se pudo publicar el estado") {
                repository.publishDeviceState(deviceId, actuators, mode)
            }
            if (!ok) lastPublishedState = null
        }
    }

    /** Ejecuta una operación de Firebase con tiempo límite; devuelve false si falló. */
    private suspend fun runFirebase(errorMessage: String, block: suspend () -> Unit): Boolean =
        try {
            withTimeout(FIREBASE_TIMEOUT_MILLIS) { block() }
            true
        } catch (e: TimeoutCancellationException) {
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SecureLog.w(TAG, errorMessage, e)
            false
        }

    override fun onCleared() {
        sync.stop()
        link.release()
        super.onCleared()
    }

    companion object {
        private const val TAG = "IoTViewModel"
        private const val FIREBASE_TIMEOUT_MILLIS = 10_000L
        private const val CLAIM_TIMEOUT_MILLIS = 20_000L
        private const val DELETE_TIMEOUT_MILLIS = 60_000L
        private const val ALERT_COOLDOWN_MILLIS = 10 * 60_000L
        private const val DAY_MILLIS = 24 * 60 * 60_000L
        private const val MAX_HISTORY_RANGE_MILLIS = 31 * DAY_MILLIS
        const val TEST_SECONDS = 3
        const val IDENTIFY_SECONDS = 5
        const val TEST_TEMPERATURE_SECONDS = 15
        private const val TEST_GRACE_MILLIS = 3_000L
    }
}
