package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.core.designsystem.components.IconBadge
import cl.smartsense.smartsenseiot.core.designsystem.components.InfoBanner
import cl.smartsense.smartsenseiot.core.designsystem.components.LabeledSlider
import cl.smartsense.smartsenseiot.core.designsystem.components.PrimaryButton
import cl.smartsense.smartsenseiot.core.designsystem.components.ScreenScaffold
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.core.designsystem.components.StatusPill
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.formatTemperature
import kotlin.math.roundToInt

/**
 * Modo PRUEBA (diagnóstico del producto):
 * - prueba de cada actuador durante unos segundos;
 * - diagnóstico de reglas: el dispositivo usa una temperatura elegida como si la midiera
 *   y aplica sus reglas reales durante 15 s. Ese valor no se guarda en el historial.
 */
@Composable
fun TestModeScreen(
    onBackClick: () -> Unit,
    onConnectionsClick: () -> Unit,
    iotViewModel: IoTViewModel
) {
    val deviceState by iotViewModel.deviceState.collectAsStateWithLifecycle()
    val activeTests by iotViewModel.activeTests.collectAsStateWithLifecycle()
    val configuration by iotViewModel.configuration.collectAsStateWithLifecycle()
    val settings by iotViewModel.settings.collectAsStateWithLifecycle()
    val status = AppColors.status
    val unit = settings.temperatureUnit
    val isTest = deviceState.operationMode == OperationMode.TEST

    var customCelsius by rememberSaveable { mutableFloatStateOf(25f) }

    ScreenScaffold(
        title = "Pruebas y diagnóstico",
        subtitle = "Comprueba que todo funcione bien",
        onBack = onBackClick
    ) {
        if (!deviceState.isConnected) {
            NotConnectedCard(onConnectionsClick)
        } else {
            if (!isTest) {
                SectionCard(
                    title = "Activa el modo Prueba",
                    icon = Icons.Filled.Science,
                    subtitle = "Las reglas automáticas se pausan mientras pruebas."
                ) {
                    PrimaryButton("Cambiar a modo Prueba", onClick = { iotViewModel.setOperationMode(OperationMode.TEST) })
                }
            }

            // ------------------------------------------------------- Actuadores
            SectionCard(title = "Probar indicadores", subtitle = "Cada uno se enciende ${IoTViewModel.TEST_SECONDS} s y se apaga solo") {
                Actuator.entries.forEach { actuator ->
                    val running = when (actuator) {
                        Actuator.GREEN_LED -> activeTests.greenLed
                        Actuator.RED_LED -> activeTests.redLed
                        Actuator.BUZZER -> activeTests.buzzer
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(icon = actuatorIcon(actuator), tint = actuatorColor(actuator), size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(actuatorLabel(actuator), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        if (running) {
                            StatusPill("Encendido", actuatorColor(actuator))
                        } else {
                            OutlinedButton(onClick = { iotViewModel.testActuator(actuator) }, enabled = isTest) {
                                Text("Probar")
                            }
                        }
                    }
                }
            }

            // ------------------------------------------------------- Diagnóstico de temperatura
            SectionCard(
                title = "Simular una temperatura",
                icon = Icons.Filled.Thermostat,
                subtitle = "El dispositivo reacciona como si midiera ese valor durante ${IoTViewModel.TEST_TEMPERATURE_SECONDS} s"
            ) {
                if (deviceState.flags.testTemperatureActive) {
                    StatusPill("Diagnóstico en curso", status.info)
                }
                val normal = configuration.warningTemperature - 5f
                val warning = (configuration.warningTemperature + configuration.criticalTemperature) / 2f
                val critical = configuration.criticalTemperature + 2f
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    PresetButton("Normal", normal, unit, isTest, Modifier.weight(1f)) { iotViewModel.testTemperature(it) }
                    PresetButton("Advertencia", warning, unit, isTest, Modifier.weight(1f)) { iotViewModel.testTemperature(it) }
                    PresetButton("Crítico", critical, unit, isTest, Modifier.weight(1f)) { iotViewModel.testTemperature(it) }
                }
                LabeledSlider(
                    title = "Otra temperatura",
                    valueText = formatTemperature(customCelsius, unit, decimals = 0),
                    value = customCelsius,
                    range = -10f..60f,
                    onValueChange = { customCelsius = it.roundToInt().toFloat() }
                )
                PrimaryButton(
                    text = "Simular ${formatTemperature(customCelsius, unit, decimals = 0)}",
                    onClick = { iotViewModel.testTemperature(customCelsius) },
                    enabled = isTest && !deviceState.flags.testTemperatureActive
                )
                Column {
                    Text(
                        "Qué esperar con tus límites actuales:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        "• Bajo ${formatTemperature(configuration.warningTemperature, unit, 0)}: LED verde.\n" +
                            "• Desde ${formatTemperature(configuration.warningTemperature, unit, 0)}: LED rojo.\n" +
                            "• Desde ${formatTemperature(configuration.criticalTemperature, unit, 0)}: LED rojo y buzzer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            InfoBanner(
                "Las temperaturas simuladas no se guardan en el historial ni generan alertas.",
                Icons.Filled.Info, status.info, status.infoContainer
            )

            if (isTest) {
                PrimaryButton("Terminar pruebas (volver a Automático)", onClick = { iotViewModel.setOperationMode(OperationMode.AUTO) })
            }
        }
    }
}

@Composable
private fun PresetButton(
    label: String,
    celsius: Float,
    unit: cl.smartsense.smartsenseiot.domain.model.TemperatureUnit,
    enabled: Boolean,
    modifier: Modifier,
    onClick: (Float) -> Unit
) {
    val value = celsius.coerceIn(-40f, 80f).roundToInt().toFloat()
    FilledTonalButton(onClick = { onClick(value) }, enabled = enabled, modifier = modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(formatTemperature(value, unit, 0), style = MaterialTheme.typography.labelSmall)
        }
    }
}
