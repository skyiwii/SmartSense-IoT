package cl.smartsense.smartsenseiot.domain.automation

import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.SensorReadings

/**
 * Reglas del modo automático.
 *
 * El microcontrolador ejecuta exactamente las mismas reglas (ver
 * arduino/SmartSenseArduino/ss_rules.h), de modo que el sistema sigue
 * funcionando aunque se pierda la conexión con la aplicación.
 *
 * - Advertencia: temperatura >= advertencia, humedad >= umbral o luminosidad <= umbral.
 * - Crítico: temperatura >= crítica.
 * - LED verde: sin advertencia. LED rojo: advertencia. Buzzer: crítico.
 */
object AutomationRules {

    /** Devuelve null cuando no hay ninguna medición válida (se conserva el estado anterior). */
    fun evaluate(readings: SensorReadings, config: IoTConfiguration): ActuatorState? {
        if (!readings.hasAnyValue) return null

        val temperature = readings.temperature
        val humidity = readings.humidity
        val luminosity = readings.luminosity

        val critical = temperature != null && temperature >= config.criticalTemperature

        val warning = critical ||
                (temperature != null && temperature >= config.warningTemperature) ||
                (humidity != null && humidity >= config.humidityThreshold) ||
                (luminosity != null && luminosity <= config.luminosityThreshold)

        return ActuatorState(
            greenLedOn = config.greenLedEnabled && !warning,
            redLedOn = config.redLedEnabled && warning,
            buzzerOn = config.buzzerEnabled && critical
        )
    }
}
