package cl.smartsense.smartsenseiot.feature.simulator

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.feature.dashboard.IoTViewModel

@Composable
fun ConnectionsScreen(
    iotViewModel: IoTViewModel,
    onBackClick: () -> Unit = {}
) {
    val deviceState by iotViewModel.deviceState.collectAsState()

    DisposableEffect(iotViewModel) {
        iotViewModel.startListeningSensorReadings()
        iotViewModel.startListeningActuatorState()

        onDispose {
            // Las escuchas se administran desde el ViewModel.
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Conexiones IoT",
            style = MaterialTheme.typography.headlineMedium
        )

        Text(
            text = "Comunicación mediante Cloud Firestore",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Estado de conexión",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = when (deviceState.connectionStatus) {
                        ConnectionStatus.CONNECTED -> "Conectado"
                        ConnectionStatus.CONNECTING -> "Conectando..."
                        ConnectionStatus.DISCONNECTED -> "Desconectado o sin datos"
                    }
                )

                Text("Dispositivo: ${deviceState.deviceName}")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Últimas mediciones recibidas",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "Temperatura: ${
                        deviceState.sensors.temperature?.let { "$it °C" } ?: "Sin datos"
                    }"
                )

                Text(
                    text = "Humedad: ${
                        deviceState.sensors.humidity?.let { "$it %" } ?: "Sin datos"
                    }"
                )

                Text(
                    text = "Luminosidad: ${
                        deviceState.sensors.luminosity?.let { "$it" } ?: "Sin datos"
                    }"
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Estado de los actuadores",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "LED verde: ${if (deviceState.actuators.greenLedOn) "Encendido" else "Apagado"}"
                )

                Text(
                    text = "LED rojo: ${if (deviceState.actuators.redLedOn) "Encendido" else "Apagado"}"
                )

                Text(
                    text = "Buzzer: ${if (deviceState.actuators.buzzerOn) "Activado" else "Desactivado"}"
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    iotViewModel.startListeningSensorReadings()
                    iotViewModel.startListeningActuatorState()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Reconectar")
            }

            OutlinedButton(
                onClick = onBackClick,
                modifier = Modifier.weight(1f)
            ) {
                Text("Volver")
            }
        }
    }
}
