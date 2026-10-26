package cl.smartsense.smartsenseiot.feature.dashboard

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.smartsense.smartsenseiot.data.bluetooth.BleCentralClient
import cl.smartsense.smartsenseiot.data.bluetooth.BleDiscoveredDevice
import cl.smartsense.smartsenseiot.data.repository.FirebaseIoTRepository
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.IoTDeviceState
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TestActuator {
    GREEN_LED,
    RED_LED,
    BUZZER
}

data class ActiveActuatorTests(
    val greenLed: Boolean = false,
    val redLed: Boolean = false,
    val buzzer: Boolean = false
)

class IoTViewModel(
    private val iotRepository: FirebaseIoTRepository = FirebaseIoTRepository()
) : ViewModel() {

    private var bleClient: BleCentralClient? = null

    private val _discoveredDevices =
        MutableStateFlow<List<BleDiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<BleDiscoveredDevice>> =
        _discoveredDevices.asStateFlow()

    private val _bleStatus = MutableStateFlow("Bluetooth sin inicializar")
    val bleStatus: StateFlow<String> = _bleStatus.asStateFlow()

    private val _deviceState = MutableStateFlow(IoTDeviceState())
    val deviceState: StateFlow<IoTDeviceState> = _deviceState.asStateFlow()

    private val _activeTests = MutableStateFlow(ActiveActuatorTests())
    val activeTests: StateFlow<ActiveActuatorTests> = _activeTests.asStateFlow()

    private val _configuration = MutableStateFlow(IoTConfiguration())
    val configuration: StateFlow<IoTConfiguration> = _configuration.asStateFlow()

    private val testJobs = mutableMapOf<TestActuator, Job>()

    private var sensorListener: ListenerRegistration? = null
    private var actuatorListener: ListenerRegistration? = null
    private var configurationListener: ListenerRegistration? = null

    private var automaticEvaluationJob: Job? = null
    private var connectionTimeoutJob: Job? = null

    init {
        loadConfiguration()
    }

    fun initializeBle(context: Context) {
        if (bleClient != null) return

        bleClient = BleCentralClient(
            context = context.applicationContext,
            onDeviceFound = { device ->
                _discoveredDevices.update { current ->
                    if (current.any { it.address == device.address }) {
                        current.map {
                            if (it.address == device.address) device else it
                        }
                    } else {
                        current + device
                    }
                }
            },
            onStatusChanged = { status ->
                _bleStatus.value = status

                when {
                    status.startsWith("Conectado; comprobando servicio SmartSense") -> {
                        setConnectionStatus(ConnectionStatus.CONNECTING)
                    }

                    status.startsWith("Servicio SmartSense verificado") -> {
                        connectionTimeoutJob?.cancel()
                        connectionTimeoutJob = null
                        setConnectionStatus(ConnectionStatus.CONNECTED)
                    }

                    status.startsWith("Dispositivo desconectado") ||
                            status.startsWith("Conexión cancelada") ||
                            status.startsWith("Error") ||
                            status.startsWith("Falló") ||
                            status.startsWith("No se pudo") ||
                            status.startsWith("No se pudieron") ||
                            status.startsWith("El dispositivo no ofrece") ||
                            status.startsWith("Faltan características") ||
                            status.startsWith("Tiempo de espera agotado") -> {
                        connectionTimeoutJob?.cancel()
                        connectionTimeoutJob = null
                        setConnectionStatus(ConnectionStatus.DISCONNECTED)
                    }
                }
            },
            onSensorData = { data ->
                if (isBleConnected()) {
                    val values = data.split(",")

                    if (values.size == 3) {
                        val temperature = values[0].toFloatOrNull()
                        val humidity = values[1].toFloatOrNull()
                        val luminosity = values[2].toFloatOrNull()

                        if (
                            temperature != null &&
                            humidity != null &&
                            luminosity != null
                        ) {
                            val readings = SensorReadings(
                                temperature = temperature,
                                humidity = humidity,
                                luminosity = luminosity,
                                timestamp = System.currentTimeMillis()
                            )

                            updateSensorReadings(readings)
                            publishSensorReadings(readings)
                        }
                    }
                }
            },
            onActuatorState = { data ->
                if (isBleConnected()) {
                    val values = data.split(";")
                        .mapNotNull { item ->
                            val pair = item.split("=")
                            if (pair.size == 2) {
                                pair[0].trim() to pair[1].trim()
                            } else {
                                null
                            }
                        }
                        .toMap()

                    updateActuators(
                        ActuatorState(
                            greenLedOn = values["G"] == "1",
                            redLedOn = values["R"] == "1",
                            buzzerOn = values["B"] == "1"
                        )
                    )
                }
            }
        )
    }

    private fun isBleConnected(): Boolean =
        _deviceState.value.connectionStatus == ConnectionStatus.CONNECTED

    fun startBleScan() {
        _discoveredDevices.value = emptyList()
        bleClient?.startScan()
    }

    fun stopBleScan() {
        bleClient?.stopScan()
    }

    fun connectToDevice(device: BluetoothDevice, deviceName: String) {
        if (
            _deviceState.value.connectionStatus == ConnectionStatus.CONNECTING ||
            _deviceState.value.connectionStatus == ConnectionStatus.CONNECTED
        ) {
            return
        }

        connectionTimeoutJob?.cancel()

        _deviceState.update {
            it.copy(
                deviceName = deviceName,
                connectionStatus = ConnectionStatus.CONNECTING
            )
        }

        _bleStatus.value = "Conectando con $deviceName..."

        val started = bleClient?.connect(device) ?: false

        if (!started) {
            _bleStatus.value = "No se pudo iniciar la conexión BLE"
            setConnectionStatus(ConnectionStatus.DISCONNECTED)
            return
        }

        connectionTimeoutJob = viewModelScope.launch {
            delay(20_000L)

            if (_deviceState.value.connectionStatus == ConnectionStatus.CONNECTING) {
                _bleStatus.value =
                    "Tiempo de espera agotado. Puedes volver a intentarlo."
                bleClient?.disconnect()
                setConnectionStatus(ConnectionStatus.DISCONNECTED)
            }
        }
    }

    fun sendActuatorCommand(actuators: ActuatorState): Boolean {
        if (!isBleConnected()) return false

        val command = "G=${if (actuators.greenLedOn) 1 else 0};" +
                "R=${if (actuators.redLedOn) 1 else 0};" +
                "B=${if (actuators.buzzerOn) 1 else 0}"

        return bleClient?.sendActuatorCommand(command) ?: false
    }

    fun setOperationMode(mode: OperationMode) {
        if (!isBleConnected()) {
            automaticEvaluationJob?.cancel()
            automaticEvaluationJob = null
            return
        }

        _deviceState.update { it.copy(operationMode = mode) }

        automaticEvaluationJob?.cancel()
        automaticEvaluationJob = null

        if (mode == OperationMode.AUTO) {
            evaluateAutomaticRules(_deviceState.value.sensors)

            automaticEvaluationJob = viewModelScope.launch {
                while (isBleConnected()) {
                    evaluateAutomaticRules(_deviceState.value.sensors)
                    delay(1000L)
                }
            }
        }
    }

    fun updateSensorReadings(readings: SensorReadings) {
        if (!isBleConnected()) return

        _deviceState.update {
            it.copy(
                sensors = readings,
                lastMessageTimestamp = readings.timestamp
            )
        }

        evaluateAutomaticRules(readings)
    }

    fun updateActuators(actuators: ActuatorState) {
        if (!isBleConnected()) return

        _deviceState.update { it.copy(actuators = actuators) }
    }

    private fun evaluateAutomaticRules(readings: SensorReadings) {
        if (!isBleConnected()) return
        if (_deviceState.value.operationMode != OperationMode.AUTO) return

        val tests = _activeTests.value
        if (tests.greenLed || tests.redLed || tests.buzzer) return

        val config = _configuration.value
        val temperature = readings.temperature
        val humidity = readings.humidity
        val luminosity = readings.luminosity

        if (temperature == null && humidity == null && luminosity == null) return

        val criticalTemperatureReached =
            temperature != null && temperature >= config.criticalTemperature

        val warningReached =
            (temperature != null && temperature >= config.warningTemperature) ||
                    (humidity != null && humidity >= config.humidityThreshold) ||
                    (luminosity != null && luminosity <= config.luminosityThreshold)

        val updated = ActuatorState(
            greenLedOn = config.greenLedEnabled && !warningReached,
            redLedOn = config.redLedEnabled && warningReached,
            buzzerOn = config.buzzerEnabled && criticalTemperatureReached
        )

        if (_deviceState.value.actuators == updated) return

        _deviceState.update { it.copy(actuators = updated) }
        publishActuatorState(updated)
    }

    fun loadConfiguration() {
        viewModelScope.launch {
            try {
                _configuration.value = iotRepository.loadConfiguration()

                if (_deviceState.value.operationMode == OperationMode.AUTO && isBleConnected()) {
                    evaluateAutomaticRules(_deviceState.value.sensors)
                }
            } catch (exception: Exception) {
                Log.e("IoTViewModel", "Error al cargar la configuración", exception)
            }
        }
    }

    fun saveConfiguration(configuration: IoTConfiguration) {
        viewModelScope.launch {
            try {
                iotRepository.saveConfiguration(configuration)
                _configuration.value = configuration

                if (_deviceState.value.operationMode == OperationMode.AUTO && isBleConnected()) {
                    evaluateAutomaticRules(_deviceState.value.sensors)
                }
            } catch (exception: Exception) {
                Log.e("IoTViewModel", "Error al guardar la configuración", exception)
            }
        }
    }

    private val _historyReadings =
        MutableStateFlow<List<SensorReadings>>(emptyList())
    val historyReadings: StateFlow<List<SensorReadings>> = _historyReadings.asStateFlow()

    private val _historyLoading = MutableStateFlow(false)
    val historyLoading: StateFlow<Boolean> = _historyLoading.asStateFlow()

    private val _historyError = MutableStateFlow<String?>(null)
    val historyError: StateFlow<String?> = _historyError.asStateFlow()

    fun loadMeasurementHistory(periodDays: Int) {
        viewModelScope.launch {
            _historyLoading.value = true
            _historyError.value = null

            try {
                _historyReadings.value = iotRepository.getMeasurementHistory(periodDays)
            } catch (exception: Exception) {
                Log.e("IoTViewModel", "Error al cargar el historial", exception)
                _historyError.value = "No se pudo cargar el historial."
            } finally {
                _historyLoading.value = false
            }
        }
    }

    fun startListeningConfiguration() {
        configurationListener?.remove()

        configurationListener = iotRepository.listenConfiguration(
            onUpdate = { config ->
                _configuration.value = config

                if (_deviceState.value.operationMode == OperationMode.AUTO && isBleConnected()) {
                    evaluateAutomaticRules(_deviceState.value.sensors)
                }

                Log.d("IoTViewModel", "Configuración recibida: $config")
            },
            onError = { exception ->
                Log.e("IoTViewModel", "Error al recibir la configuración", exception)
            }
        )
    }

    fun setConnectionStatus(status: ConnectionStatus) {
        _deviceState.update { it.copy(connectionStatus = status) }

        if (status != ConnectionStatus.CONNECTED) {
            automaticEvaluationJob?.cancel()
            automaticEvaluationJob = null

            testJobs.values.toList().forEach { it.cancel() }
            testJobs.clear()
            _activeTests.value = ActiveActuatorTests()

            _deviceState.update {
                it.copy(
                    sensors = SensorReadings(),
                    lastMessageTimestamp = null
                )
            }
        }
    }

    fun clearSensorReadings() {
        _deviceState.update {
            it.copy(
                sensors = SensorReadings(),
                lastMessageTimestamp = null
            )
        }
    }

    fun publishSensorReadings(readings: SensorReadings) {
        if (!isBleConnected()) {
            Log.d("IoTViewModel", "Medición ignorada: no hay conexión BLE.")
            return
        }

        viewModelScope.launch {
            if (!isBleConnected()) return@launch

            try {
                iotRepository.publishSensorReadings(readings)
            } catch (exception: Exception) {
                Log.e("IoTViewModel", "Error al publicar las mediciones", exception)
            }
        }
    }

    fun startListeningSensorReadings() {
        sensorListener?.remove()

        sensorListener = iotRepository.listenSensorReadings(
            onUpdate = { readings ->
                // No se usan datos antiguos de Firebase como mediciones en vivo.
                if (readings != null && isBleConnected()) {
                    updateSensorReadings(readings)
                }
            },
            onError = { exception ->
                Log.e("IoTViewModel", "Error al recibir las mediciones", exception)
            }
        )
    }

    fun startListeningActuatorState() {
        actuatorListener?.remove()

        actuatorListener = iotRepository.listenActuatorState(
            onUpdate = { actuators ->
                // El estado de actuadores en vivo proviene del dispositivo BLE.
                if (actuators != null && isBleConnected() &&
                    _deviceState.value.operationMode != OperationMode.AUTO
                ) {
                    updateActuators(actuators)
                }
            },
            onError = { exception ->
                Log.e("IoTViewModel", "Error al recibir el estado de los actuadores", exception)
            }
        )
    }

    fun publishActuatorState(actuators: ActuatorState) {
        if (!isBleConnected()) {
            Log.d("IoTViewModel", "Estado de actuadores no publicado: no hay conexión BLE.")
            return
        }

        viewModelScope.launch {
            if (!isBleConnected()) return@launch

            val sent = sendActuatorCommand(actuators)
            if (!sent) {
                Log.w("IoTViewModel", "No se pudo enviar el comando de actuadores por BLE.")
                return@launch
            }

            if (!isBleConnected()) return@launch

            try {
                iotRepository.publishActuatorState(actuators)
            } catch (exception: Exception) {
                Log.e("IoTViewModel", "Error al enviar el estado de los actuadores", exception)
            }
        }
    }

    fun connectToDevice(deviceName: String) {
        _bleStatus.value =
            "Selecciona un dispositivo BLE detectado para conectarte."
    }

    fun disconnectDevice() {
        connectionTimeoutJob?.cancel()
        connectionTimeoutJob = null

        bleClient?.disconnect()

        sensorListener?.remove()
        sensorListener = null

        actuatorListener?.remove()
        actuatorListener = null

        configurationListener?.remove()
        configurationListener = null

        automaticEvaluationJob?.cancel()
        automaticEvaluationJob = null

        testJobs.values.toList().forEach { it.cancel() }
        testJobs.clear()
        _activeTests.value = ActiveActuatorTests()

        _deviceState.update {
            it.copy(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                deviceName = "Sin dispositivo",
                sensors = SensorReadings(),
                lastMessageTimestamp = null,
                operationMode = OperationMode.MANUAL
            )
        }

        _bleStatus.value = "Conexión desconectada"
    }

    fun testActuator(actuator: TestActuator, durationMillis: Long = 3_000L) {
        if (!isBleConnected()) return
        if (testJobs[actuator]?.isActive == true) return

        setTestActive(actuator, true)
        setActuatorState(actuator, true)

        testJobs[actuator] = viewModelScope.launch {
            try {
                delay(durationMillis)
            } finally {
                setTestActive(actuator, false)
                testJobs.remove(actuator)

                if (isBleConnected()) {
                    if (_deviceState.value.operationMode == OperationMode.AUTO) {
                        evaluateAutomaticRules(_deviceState.value.sensors)
                    } else {
                        setActuatorState(actuator, false)
                    }
                }
            }
        }
    }

    private fun setActuatorState(actuator: TestActuator, enabled: Boolean) {
        if (!isBleConnected()) return

        val current = _deviceState.value.actuators
        val updated = when (actuator) {
            TestActuator.GREEN_LED -> current.copy(greenLedOn = enabled)
            TestActuator.RED_LED -> current.copy(redLedOn = enabled)
            TestActuator.BUZZER -> current.copy(buzzerOn = enabled)
        }

        if (current == updated) return

        _deviceState.update { it.copy(actuators = updated) }
        publishActuatorState(updated)
    }

    private fun setTestActive(actuator: TestActuator, active: Boolean) {
        _activeTests.update { current ->
            when (actuator) {
                TestActuator.GREEN_LED -> current.copy(greenLed = active)
                TestActuator.RED_LED -> current.copy(redLed = active)
                TestActuator.BUZZER -> current.copy(buzzer = active)
            }
        }
    }

    override fun onCleared() {
        automaticEvaluationJob?.cancel()
        connectionTimeoutJob?.cancel()

        sensorListener?.remove()
        actuatorListener?.remove()
        configurationListener?.remove()

        testJobs.values.forEach { it.cancel() }
        testJobs.clear()

        bleClient?.stopScan()
        bleClient?.disconnect()
        bleClient = null

        super.onCleared()
    }
}
