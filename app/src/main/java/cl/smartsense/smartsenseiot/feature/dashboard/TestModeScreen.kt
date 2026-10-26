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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors

private val TestCardShape = RoundedCornerShape(14.dp)

@Composable
fun TestModeScreen(
    onBackClick: () -> Unit,
    iotViewModel: IoTViewModel = viewModel()
) {
    val deviceState by iotViewModel.deviceState.collectAsState()
    val activeTests by iotViewModel.activeTests.collectAsState()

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
                text = "Modo prueba",
                modifier = Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = TestCardShape,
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
                    text = "Utiliza estas pruebas para comprobar cada actuador de forma individual. Cada prueba dura 3 segundos.",
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = AppColors.TextPrimary
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = TestCardShape,
            colors = CardDefaults.cardColors(containerColor = AppColors.Surface)
        ) {
            Column {
                TestActuatorRow(
                    title = "LED verde",
                    subtitle = "Prueba del indicador de estado normal",
                    icon = { Icon(Icons.Default.Lightbulb, contentDescription = null, tint = Color(0xFF00E719), modifier = Modifier.size(28.dp)) },
                    isRunning = activeTests.greenLed,
                    onStart = { iotViewModel.testActuator(TestActuator.GREEN_LED) }
                )
                TestDivider()
                TestActuatorRow(
                    title = "LED rojo",
                    subtitle = "Prueba del indicador de alerta",
                    icon = { Icon(Icons.Default.Lightbulb, contentDescription = null, tint = Color(0xFFFF1010), modifier = Modifier.size(28.dp)) },
                    isRunning = activeTests.redLed,
                    onStart = { iotViewModel.testActuator(TestActuator.RED_LED) }
                )
                TestDivider()
                TestActuatorRow(
                    title = "Buzzer",
                    subtitle = "Prueba de la alarma sonora",
                    icon = { Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AppColors.Primary, modifier = Modifier.size(28.dp)) },
                    isRunning = activeTests.buzzer,
                    onStart = { iotViewModel.testActuator(TestActuator.BUZZER) }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = TestCardShape,
            colors = CardDefaults.cardColors(containerColor = Color(0xFF351A20))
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
                    text = "Las pruebas son simuladas en la aplicación y todavía no controlan un Arduino físico.",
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
private fun TestActuatorRow(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    isRunning: Boolean,
    onStart: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = AppColors.Primary
            )
            Text(
                text = if (isRunning) "Prueba en curso…" else subtitle,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextSecondary
            )
        }
        Button(
            onClick = onStart,
            enabled = !isRunning,
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.Primary,
                contentColor = AppColors.Background
            )
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isRunning) "Probando" else "Probar",
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

@Composable
private fun TestDivider() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp),
        color = AppColors.Background
    ) {}
}
