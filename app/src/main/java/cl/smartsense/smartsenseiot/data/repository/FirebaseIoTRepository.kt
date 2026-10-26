package cl.smartsense.smartsenseiot.data.repository

import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await
import java.util.Calendar

class FirebaseIoTRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val deviceReference =
        firestore.collection("dispositivos").document("simulador_1")

    private val measurementsReference =
        deviceReference.collection("mediciones").document("actual")

    private val actuatorsReference =
        deviceReference.collection("actuadores").document("actual")

    private val configurationReference =
        deviceReference.collection("configuracion").document("umbrales")

    private val historyReference =
        deviceReference.collection("historial")

    suspend fun publishSensorReadings(readings: SensorReadings) {
        val timestamp = readings.timestamp ?: System.currentTimeMillis()

        val measurement = mapOf(
            "temperature" to readings.temperature,
            "humidity" to readings.humidity,
            "luminosity" to readings.luminosity,
            "timestamp" to timestamp
        )

        // Mantener la última medición para el dashboard.
            measurementsReference.set(measurement).await()

        // Guardar una medición independiente para el historial.
            historyReference.add(measurement).await()
    }


    suspend fun getMeasurementHistory(
        periodDays: Int
    ): List<SensorReadings> {
        val startCalendar = Calendar.getInstance().apply {
            if (periodDays == 1) {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            } else {
                add(Calendar.DAY_OF_YEAR, -periodDays)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }

        val startTimestamp = startCalendar.timeInMillis

        val snapshot = historyReference
            .whereGreaterThanOrEqualTo("timestamp", startTimestamp)
            .orderBy("timestamp")
            .get()
            .await()

        return snapshot.documents.mapNotNull { document ->
            val temperature = document.getDouble("temperature")
            val humidity = document.getDouble("humidity")
            val luminosity = document.getDouble("luminosity")
            val timestamp = document.getLong("timestamp")

            if (
                temperature != null &&
                humidity != null &&
                luminosity != null &&
                timestamp != null
            ) {
                SensorReadings(
                    temperature = temperature.toFloat(),
                    humidity = humidity.toFloat(),
                    luminosity = luminosity.toFloat(),
                    timestamp = timestamp
                )
            } else {
                null
            }
        }
    }

    fun listenSensorReadings(
        onUpdate: (SensorReadings?) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        return measurementsReference.addSnapshotListener { snapshot, error ->
            if (error != null) {
                onError(error)
                return@addSnapshotListener
            }

            if (snapshot == null || !snapshot.exists()) {
                onUpdate(null)
                return@addSnapshotListener
            }

            val temperature = snapshot.getDouble("temperature")?.toFloat()
            val humidity = snapshot.getDouble("humidity")?.toFloat()
            val luminosity = snapshot.getDouble("luminosity")?.toFloat()
            val timestamp = snapshot.getLong("timestamp")

            onUpdate(
                SensorReadings(
                    temperature = temperature,
                    humidity = humidity,
                    luminosity = luminosity,
                    timestamp = timestamp
                )
            )
        }
    }

    suspend fun publishActuatorState(state: ActuatorState) {
        actuatorsReference.set(
            mapOf(
                "greenLedOn" to state.greenLedOn,
                "redLedOn" to state.redLedOn,
                "buzzerOn" to state.buzzerOn,
                "timestamp" to System.currentTimeMillis()
            )
        ).await()
    }


    suspend fun saveConfiguration(configuration: IoTConfiguration) {
        configurationReference.set(
            mapOf(
                "warningTemperature" to configuration.warningTemperature,
                "criticalTemperature" to configuration.criticalTemperature,
                "humidityThreshold" to configuration.humidityThreshold,
                "luminosityThreshold" to configuration.luminosityThreshold,
                "greenLedEnabled" to configuration.greenLedEnabled,
                "redLedEnabled" to configuration.redLedEnabled,
                "buzzerEnabled" to configuration.buzzerEnabled,
                "updatedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    suspend fun loadConfiguration(): IoTConfiguration {
        val snapshot = configurationReference.get().await()

        if (!snapshot.exists()) {
            return IoTConfiguration()
        }

        return IoTConfiguration(
            warningTemperature =
                snapshot.getDouble("warningTemperature")?.toFloat() ?: 30f,
            criticalTemperature =
                snapshot.getDouble("criticalTemperature")?.toFloat() ?: 35f,
            humidityThreshold =
                snapshot.getDouble("humidityThreshold")?.toFloat() ?: 70f,
            luminosityThreshold =
                snapshot.getDouble("luminosityThreshold")?.toFloat() ?: 20f,
            greenLedEnabled =
                snapshot.getBoolean("greenLedEnabled") ?: true,
            redLedEnabled =
                snapshot.getBoolean("redLedEnabled") ?: true,
            buzzerEnabled =
                snapshot.getBoolean("buzzerEnabled") ?: true
        )
    }


    fun listenConfiguration(
        onUpdate: (IoTConfiguration) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        return configurationReference.addSnapshotListener { snapshot, error ->
            if (error != null) {
                onError(error)
                return@addSnapshotListener
            }

            if (snapshot == null || !snapshot.exists()) {
                onUpdate(IoTConfiguration())
                return@addSnapshotListener
            }

            onUpdate(
                IoTConfiguration(
                    warningTemperature =
                        snapshot.getDouble("warningTemperature")?.toFloat() ?: 30f,
                    criticalTemperature =
                        snapshot.getDouble("criticalTemperature")?.toFloat() ?: 35f,
                    humidityThreshold =
                        snapshot.getDouble("humidityThreshold")?.toFloat() ?: 70f,
                    luminosityThreshold =
                        snapshot.getDouble("luminosityThreshold")?.toFloat() ?: 20f,
                    greenLedEnabled =
                        snapshot.getBoolean("greenLedEnabled") ?: true,
                    redLedEnabled =
                        snapshot.getBoolean("redLedEnabled") ?: true,
                    buzzerEnabled =
                        snapshot.getBoolean("buzzerEnabled") ?: true
                )
            )
        }
    }


    fun listenActuatorState(
        onUpdate: (ActuatorState?) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        return actuatorsReference.addSnapshotListener { snapshot, error ->
            if (error != null) {
                onError(error)
                return@addSnapshotListener
            }

            if (snapshot == null || !snapshot.exists()) {
                onUpdate(null)
                return@addSnapshotListener
            }

            onUpdate(
                ActuatorState(
                    greenLedOn = snapshot.getBoolean("greenLedOn") ?: false,
                    redLedOn = snapshot.getBoolean("redLedOn") ?: false,
                    buzzerOn = snapshot.getBoolean("buzzerOn") ?: false
                )
            )
        }
    }
}
