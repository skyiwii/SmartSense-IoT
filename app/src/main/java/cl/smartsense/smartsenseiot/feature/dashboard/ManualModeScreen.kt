package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.domain.model.Actuator
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors

private val ManualCardShape = RoundedCornerShape(14.dp)

@Composable
fun ManualModeScreen(
    onBackClick: () -> Unit,
    iotViewModel: IoTViewModel = viewModel(),
    onInfoClick: () -> Unit = {}
) {
    val deviceState by iotViewModel.deviceState.collectAsStateWithLifecycle()
    val actuators = deviceState.actuators
    val controlsEnabled = deviceState.isConnected && deviceState.operationMode == OperationMode.MANUAL

    // Al entrar a esta pantalla (también desde el menú) se activa el modo MANUAL en el dispositivo.
    LaunchedEffect(deviceState.isConnected) {
        if (deviceState.isConnected) iotViewModel.setOperationMode(OperationMode.MANUAL)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onBackClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Volver",
                tint = AppColors.TextPrimary
            )
            Text(
                text = "Modo manual",
                modifier = Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onInfoClick),
            shape = ManualCardShape,
            colors = CardDefaults.cardColors(containerColor = AppColors.Surface)
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Información",
                    tint = AppColors.Primary,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = if (deviceState.isConnected) {
                        "En modo manual controlas cada actuador. Cada interruptor muestra el estado confirmado por el dispositivo."
                    } else {
                        "Conecta un dispositivo para usar el modo manual."
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Información del modo manual",
                    tint = AppColors.TextPrimary
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = ManualCardShape,
            colors = CardDefaults.cardColors(containerColor = AppColors.Surface)
        ) {
            Column {
                ManualActuatorRow(
                    title = "LED verde",
                    subtitle = "Se activa en condiciones normales",
                    iconColor = Color(0xFF00E719),
                    checked = actuators.greenLedOn,
                    enabled = controlsEnabled,
                    onCheckedChange = { iotViewModel.setManualActuator(Actuator.GREEN_LED, it) }
                )
                ManualDivider()
                ManualActuatorRow(
                    title = "LED rojo",
                    subtitle = "Se activa en condiciones de alerta",
                    iconColor = Color(0xFFFF1010),
                    checked = actuators.redLedOn,
                    enabled = controlsEnabled,
                    onCheckedChange = { iotViewModel.setManualActuator(Actuator.RED_LED, it) }
                )
                ManualDivider()
                ManualActuatorRow(
                    title = "Buzzer",
                    subtitle = "Se activa en condiciones críticas",
                    iconColor = AppColors.Primary,
                    checked = actuators.buzzerOn,
                    enabled = controlsEnabled,
                    onCheckedChange = { iotViewModel.setManualActuator(Actuator.BUZZER, it) },
                    isBuzzer = true
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = ManualCardShape,
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF351A20)
            )
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = "Advertencia",
                    tint = Color(0xFFF0A5A5),
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "Si se pierde la conexión, el dispositivo vuelve solo al modo AUTO a los 10 segundos (contingencia).",
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF0A5A5)
                )
            }
        }
    }
}

@Composable
private fun ManualActuatorRow(
    title: String,
    subtitle: String,
    iconColor: Color,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isBuzzer: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isBuzzer) {
                Icons.Default.NotificationsActive
            } else {
                Icons.Default.Lightbulb
            },
            contentDescription = title,
            tint = iconColor,
            modifier = Modifier.size(28.dp)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 7.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = AppColors.Primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextSecondary
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun ManualDivider() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp),
        color = AppColors.Background
    ) {}
}
