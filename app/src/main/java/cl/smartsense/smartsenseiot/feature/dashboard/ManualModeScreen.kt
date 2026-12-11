package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.core.designsystem.components.IconBadge
import cl.smartsense.smartsenseiot.core.designsystem.components.InfoBanner
import cl.smartsense.smartsenseiot.core.designsystem.components.PrimaryButton
import cl.smartsense.smartsenseiot.core.designsystem.components.ScreenScaffold
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.OperationMode

/** Control manual de LED y buzzer. Cada interruptor muestra el estado CONFIRMADO por el dispositivo. */
@Composable
fun ManualModeScreen(
    onBackClick: () -> Unit,
    onConnectionsClick: () -> Unit,
    iotViewModel: IoTViewModel
) {
    val deviceState by iotViewModel.deviceState.collectAsStateWithLifecycle()
    val status = AppColors.status
    val isManual = deviceState.operationMode == OperationMode.MANUAL

    ScreenScaffold(
        title = "Control manual",
        subtitle = "Enciende o apaga los indicadores a tu gusto",
        onBack = onBackClick
    ) {
        if (!deviceState.isConnected) {
            NotConnectedCard(onConnectionsClick)
        } else {

        if (!isManual) {
            SectionCard(
                title = "El dispositivo está en modo ${modeLabel(deviceState.operationMode)}",
                icon = Icons.Filled.TouchApp,
                subtitle = "En modo Manual tú decides qué se enciende. Las reglas automáticas se pausan."
            ) {
                PrimaryButton("Cambiar a modo Manual", onClick = { iotViewModel.setOperationMode(OperationMode.MANUAL) })
            }
        }

        SectionCard(title = "Indicadores", subtitle = "Lo que ves aquí es lo que el dispositivo confirmó") {
            Actuator.entries.forEach { actuator ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = actuatorIcon(actuator), tint = actuatorColor(actuator), size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(actuatorLabel(actuator), style = MaterialTheme.typography.titleSmall)
                        Text(
                            actuatorDescription(actuator),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = deviceState.actuators.isOn(actuator),
                        onCheckedChange = { iotViewModel.setManualActuator(actuator, it) },
                        enabled = isManual
                    )
                }
            }
        }

        InfoBanner(
            "Si se pierde la conexión por más de 10 segundos, el dispositivo vuelve solo al modo Automático por seguridad.",
            Icons.Filled.Info, status.info, status.infoContainer
        )

        if (isManual) {
            PrimaryButton("Volver al modo Automático", onClick = { iotViewModel.setOperationMode(OperationMode.AUTO) })
        }
        }
    }
}
