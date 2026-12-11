package cl.smartsense.smartsenseiot.data.local

import android.content.Context
import cl.smartsense.smartsenseiot.domain.model.AppSettings
import cl.smartsense.smartsenseiot.domain.model.TemperatureUnit
import cl.smartsense.smartsenseiot.domain.model.ThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Preferencias personales (unidades, tema, alertas, alias). No son datos sensibles y
 * solo viven en el teléfono. Se exponen como StateFlow para que toda la app reaccione.
 */
object SettingsStore {

    private const val PREFS = "smartsense_settings"
    private const val UNIT = "unit"
    private const val THEME = "theme"
    private const val ALERTS = "alerts"
    private const val AUTO_CONNECT = "auto_connect"
    private const val ALIAS = "alias"

    private var context: Context? = null
    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(appContext: Context) {
        context = appContext.applicationContext
        val prefs = prefs() ?: return
        _settings.value = AppSettings(
            temperatureUnit = enumValue(prefs.getString(UNIT, null), TemperatureUnit.CELSIUS),
            theme = enumValue(prefs.getString(THEME, null), ThemePreference.SYSTEM),
            criticalAlerts = prefs.getBoolean(ALERTS, true),
            autoConnect = prefs.getBoolean(AUTO_CONNECT, true),
            deviceAlias = prefs.getString(ALIAS, "").orEmpty()
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value).let { it.copy(deviceAlias = it.deviceAlias.trim().take(30)) }
        _settings.value = updated
        prefs()?.edit()
            ?.putString(UNIT, updated.temperatureUnit.name)
            ?.putString(THEME, updated.theme.name)
            ?.putBoolean(ALERTS, updated.criticalAlerts)
            ?.putBoolean(AUTO_CONNECT, updated.autoConnect)
            ?.putString(ALIAS, updated.deviceAlias)
            ?.apply()
    }

    /** Al cerrar sesión o borrar la cuenta. */
    fun reset() {
        prefs()?.edit()?.clear()?.apply()
        _settings.value = AppSettings()
    }

    private fun prefs() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> enumValue(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
