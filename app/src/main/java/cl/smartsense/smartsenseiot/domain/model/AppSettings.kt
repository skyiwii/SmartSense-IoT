package cl.smartsense.smartsenseiot.domain.model

import kotlin.math.roundToInt

enum class TemperatureUnit(val symbol: String) {
    CELSIUS("°C"),
    FAHRENHEIT("°F");

    fun fromCelsius(celsius: Float): Float =
        if (this == CELSIUS) celsius else celsius * 9f / 5f + 32f

    fun toCelsius(value: Float): Float =
        if (this == CELSIUS) value else (value - 32f) * 5f / 9f
}

enum class ThemePreference { SYSTEM, LIGHT, DARK }

/** Preferencias personales del usuario (se guardan solo en el teléfono). */
data class AppSettings(
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    /** Notificación en el teléfono cuando el dispositivo entra en estado crítico. */
    val criticalAlerts: Boolean = true,
    /** Reconectar solo con el último dispositivo al abrir la app. */
    val autoConnect: Boolean = true,
    /** Nombre que el usuario le da a su dispositivo (p. ej. "Dormitorio"). */
    val deviceAlias: String = ""
)

/** Formato de temperatura con la unidad elegida por el usuario. */
fun formatTemperature(celsius: Float?, unit: TemperatureUnit, decimals: Int = 1): String {
    if (celsius == null) return "-- ${unit.symbol}"
    val value = unit.fromCelsius(celsius)
    val text = if (decimals == 0) value.roundToInt().toString()
    else String.format(java.util.Locale.getDefault(), "%.${decimals}f", value)
    return "$text ${unit.symbol}"
}
