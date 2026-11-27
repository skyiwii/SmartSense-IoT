package cl.smartsense.smartsenseiot.data.local

import android.content.Context
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration

/**
 * Preferencias no sensibles: copia local de los umbrales para poder aplicarlos
 * al dispositivo aunque no haya internet. No contiene datos personales.
 */
class LocalPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saveConfiguration(config: IoTConfiguration) {
        prefs.edit()
            .putFloat(WARN, config.warningTemperature)
            .putFloat(CRIT, config.criticalTemperature)
            .putFloat(HUM, config.humidityThreshold)
            .putFloat(LUX, config.luminosityThreshold)
            .putBoolean(GREEN, config.greenLedEnabled)
            .putBoolean(RED, config.redLedEnabled)
            .putBoolean(BUZZER, config.buzzerEnabled)
            .apply()
    }

    fun loadConfiguration(): IoTConfiguration {
        if (!prefs.contains(WARN)) return IoTConfiguration()
        val d = IoTConfiguration()
        val config = IoTConfiguration(
            warningTemperature = prefs.getFloat(WARN, d.warningTemperature),
            criticalTemperature = prefs.getFloat(CRIT, d.criticalTemperature),
            humidityThreshold = prefs.getFloat(HUM, d.humidityThreshold),
            luminosityThreshold = prefs.getFloat(LUX, d.luminosityThreshold),
            greenLedEnabled = prefs.getBoolean(GREEN, true),
            redLedEnabled = prefs.getBoolean(RED, true),
            buzzerEnabled = prefs.getBoolean(BUZZER, true)
        )
        return if (config.validate() == null) config else d
    }

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val PREFS = "smartsense_prefs"
        const val WARN = "warn"
        const val CRIT = "crit"
        const val HUM = "hum"
        const val LUX = "lux"
        const val GREEN = "green"
        const val RED = "red"
        const val BUZZER = "buzzer"
    }
}
