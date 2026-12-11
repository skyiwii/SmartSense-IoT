package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.automation.AutomationRules
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Nivel del ambiente según las mismas reglas que usa el dispositivo. */
enum class EnvironmentLevel(val label: String, val description: String) {
    UNKNOWN("Sin datos", "Esperando mediciones del dispositivo."),
    NORMAL("Todo en orden", "Los valores están dentro de tus límites."),
    WARNING("Atención", "Algún valor superó el límite de advertencia."),
    CRITICAL("Crítico", "La temperatura llegó al nivel crítico.")
}

fun environmentLevel(readings: SensorReadings, config: IoTConfiguration): EnvironmentLevel {
    if (!readings.hasAnyValue) return EnvironmentLevel.UNKNOWN
    val t = readings.temperature
    if (t != null && t >= config.criticalTemperature) return EnvironmentLevel.CRITICAL
    // Se evalúa con todos los actuadores habilitados para saber si hay advertencia.
    val state = AutomationRules.evaluate(readings, config.copy(redLedEnabled = true)) ?: return EnvironmentLevel.UNKNOWN
    return if (state.redLedOn) EnvironmentLevel.WARNING else EnvironmentLevel.NORMAL
}

@Composable
fun EnvironmentLevel.color(): Color = when (this) {
    EnvironmentLevel.UNKNOWN -> AppColors.TextSecondary
    EnvironmentLevel.NORMAL -> AppColors.status.good
    EnvironmentLevel.WARNING -> AppColors.status.warning
    EnvironmentLevel.CRITICAL -> AppColors.status.critical
}

fun connectionStatusLabel(status: ConnectionStatus): String = when (status) {
    ConnectionStatus.DISCONNECTED -> "Sin conexión Bluetooth"
    ConnectionStatus.CONNECTING -> "Conectando..."
    ConnectionStatus.AUTHENTICATING -> "Verificando el dispositivo..."
    ConnectionStatus.CONNECTED -> "Conectado por Bluetooth"
    ConnectionStatus.RECONNECTING -> "Reconectando..."
}

fun modeLabel(mode: OperationMode): String = when (mode) {
    OperationMode.AUTO -> "Automático"
    OperationMode.MANUAL -> "Manual"
    OperationMode.TEST -> "Prueba"
}

fun formatPercent(value: Float?): String = value?.let { "${it.toInt()} %" } ?: "-- %"

/** "hace 3 min", "hace 2 h", "ayer 18:40"... */
fun relativeTime(timestamp: Long?, now: Long = System.currentTimeMillis()): String {
    if (timestamp == null) return "sin registro"
    val diff = (now - timestamp).coerceAtLeast(0)
    return when {
        diff < 60_000 -> "hace unos segundos"
        diff < 3_600_000 -> "hace ${diff / 60_000} min"
        diff < 86_400_000 -> "hace ${diff / 3_600_000} h"
        else -> formatDateTime(timestamp)
    }
}

fun formatDateTime(timestamp: Long): String =
    SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))

fun formatTime(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))

fun formatDate(timestamp: Long): String =
    SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(timestamp))
