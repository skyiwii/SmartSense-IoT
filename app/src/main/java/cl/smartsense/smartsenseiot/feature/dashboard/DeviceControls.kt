package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.model.Actuator

/** Tarjeta que se muestra cuando una función necesita el enlace Bluetooth. */
@Composable
fun NotConnectedCard(onConnectionsClick: () -> Unit) {
    SectionCard(
        title = "Dispositivo no conectado",
        icon = Icons.Filled.BluetoothDisabled,
        subtitle = "Esta función se usa cerca del dispositivo, por Bluetooth."
    ) {
        OutlinedButton(onClick = onConnectionsClick) { Text("Ir a Conexión") }
    }
}

fun actuatorLabel(actuator: Actuator): String = when (actuator) {
    Actuator.GREEN_LED -> "LED verde"
    Actuator.RED_LED -> "LED rojo"
    Actuator.BUZZER -> "Buzzer"
}

fun actuatorDescription(actuator: Actuator): String = when (actuator) {
    Actuator.GREEN_LED -> "Indica que todo está en orden."
    Actuator.RED_LED -> "Indica advertencia."
    Actuator.BUZZER -> "Alarma sonora del nivel crítico."
}

fun actuatorIcon(actuator: Actuator): ImageVector = when (actuator) {
    Actuator.BUZZER -> Icons.AutoMirrored.Filled.VolumeUp
    else -> Icons.Filled.Lightbulb
}

@Composable
fun actuatorColor(actuator: Actuator): Color = when (actuator) {
    Actuator.GREEN_LED -> AppColors.status.good
    Actuator.RED_LED -> AppColors.status.critical
    Actuator.BUZZER -> AppColors.status.warning
}

