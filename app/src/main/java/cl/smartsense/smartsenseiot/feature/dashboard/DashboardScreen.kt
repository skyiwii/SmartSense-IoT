package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.collectAsState
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Menu


import androidx.compose.material.icons.automirrored.filled.ShowChart
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CardShape = RoundedCornerShape(16.dp)

@Composable
fun DashboardScreen(
    onLogoutClick: () -> Unit,
    onMenuClick: () -> Unit = {},
    onManualClick: () -> Unit,
    onTestClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onConnectionsClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    iotViewModel: IoTViewModel = viewModel()
) {
    val deviceState by iotViewModel.deviceState.collectAsState()

    val isDeviceConnected =
        deviceState.connectionStatus == ConnectionStatus.CONNECTED

    val lastUpdateText = deviceState.sensors.timestamp?.let { timestamp ->
        SimpleDateFormat(
            "dd/MM/yyyy HH:mm:ss",
            Locale.getDefault()
        ).format(Date(timestamp))
    } ?: "Sin mediciones recibidas"

    val selectedMode = when (deviceState.operationMode) {
        OperationMode.AUTO -> "AUTO"
        OperationMode.MANUAL -> "MANUAL"
        OperationMode.TEST -> "PRUEBA"
    }


    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenuClick) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Abrir menú",
                    tint = AppColors.TextSecondary
                )
            }

            Text(
                text = "Smart",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )

            Text(
                text = "Sense",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = AppColors.Primary
            )

            Spacer(modifier = Modifier.weight(1f))

            IconButton(onClick = onHistoryClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ShowChart,
                    contentDescription = "Historial de datos",
                    tint = AppColors.TextSecondary
                )
            }

            IconButton(onClick = onConnectionsClick) {
                Icon(
                    imageVector = Icons.Default.Bluetooth,
                    contentDescription = "Conexiones Bluetooth",
                    tint = AppColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = "Panel de monitoreo",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextPrimary
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onConnectionsClick),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(58.dp),
                    shape = RoundedCornerShape(15.dp),
                    color = AppColors.Primary.copy(alpha = 0.10f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Bluetooth,
                            contentDescription = "Dispositivo IoT",
                            tint = AppColors.Primary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp)
                ) {
                    Text(
                        text = "Arduino Virtual",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val statusColor = when (deviceState.connectionStatus) {
                            ConnectionStatus.CONNECTED -> AppColors.Success
                            ConnectionStatus.CONNECTING -> AppColors.Primary
                            ConnectionStatus.DISCONNECTED -> AppColors.Error
                        }

                        val statusText = when (deviceState.connectionStatus) {
                            ConnectionStatus.CONNECTED -> "Conectado"
                            ConnectionStatus.CONNECTING -> "Conectando..."
                            ConnectionStatus.DISCONNECTED -> "Desconectado"
                        }

                        StatusDot(color = statusColor)

                        Text(
                            text = statusText,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Text(
                        text = "Última actualización: $lastUpdateText",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.TextSecondary
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = AppColors.TextPrimary
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val hasSensorData = isDeviceConnected && (
                    deviceState.sensors.temperature != null ||
                            deviceState.sensors.humidity != null ||
                            deviceState.sensors.luminosity != null
                    )
            val sensorStatusColor = if (hasSensorData) {
                AppColors.Success
            } else {
                AppColors.Error
            }

            val sensorStatusText = if (hasSensorData) {
                "Datos disponibles"
            } else {
                "Sin datos en tiempo real"
            }

            Text(
                text = "Sensores Ambientales",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )

            StatusDot(color = sensorStatusColor)

            Text(
                text = sensorStatusText,
                style = MaterialTheme.typography.labelSmall,
                color = sensorStatusColor,
                fontWeight = FontWeight.SemiBold
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SensorCard(
                title = "Temperatura",
                value = if (isDeviceConnected) {
                    deviceState.sensors.temperature?.let { "$it °C" } ?: "-- °C"
                } else {
                    "-- °C"
                },
                hasData = isDeviceConnected && deviceState.sensors.temperature != null,
                icon = {
                    Icon(
                        Icons.Default.Thermostat,
                        contentDescription = null,
                        tint = AppColors.Primary,
                        modifier = Modifier.size(30.dp)
                    )
                },
                modifier = Modifier.weight(1f)
            )
            SensorCard(
                title = "Humedad",
                value = if (isDeviceConnected) {
                    deviceState.sensors.humidity?.let { "$it %" } ?: "-- %"
                } else {
                    "-- %"
                },
                hasData = isDeviceConnected && deviceState.sensors.humidity != null,
                icon = {
                    Icon(
                        Icons.Default.WaterDrop,
                        contentDescription = null,
                        tint = AppColors.Primary,
                        modifier = Modifier.size(30.dp)
                    )
                },
                modifier = Modifier.weight(1f)
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LightMode,
                        contentDescription = "Luminosidad",
                        tint = AppColors.Primary,
                        modifier = Modifier.size(34.dp)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp)
                    ) {
                        Text(
                            text = "Luminosidad Relativa",
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isDeviceConnected) {
                                deviceState.sensors.luminosity?.let { "$it %" } ?: "-- %"
                            } else {
                                "-- %"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = AppColors.TextPrimary
                        )
                    }
                    SmallStatus(
                        if (isDeviceConnected && deviceState.sensors.luminosity != null) {
                            "Dato recibido"
                        } else {
                            "Sin datos"
                        }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(
                            AppColors.TextSecondary.copy(alpha = 0.35f),
                            RoundedCornerShape(8.dp)
                        )
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Modo de funcionamiento",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Configuración",
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Row(
                modifier = Modifier.padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf("AUTO", "MANUAL", "PRUEBA").forEach { mode ->
                    val isSelected = selectedMode == mode

                    Button(
                        enabled = isDeviceConnected,
                        onClick = {
                            when (mode) {
                                "AUTO" -> {
                                    iotViewModel.setOperationMode(OperationMode.AUTO)
                                }
                                "MANUAL" -> {
                                    iotViewModel.setOperationMode(OperationMode.MANUAL)
                                    onManualClick()
                                }
                                else -> {
                                    iotViewModel.setOperationMode(OperationMode.TEST)
                                    onTestClick()
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 4.dp
                        ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) {
                                AppColors.Primary
                            } else {
                                AppColors.Background
                            },
                            contentColor = if (isSelected) {
                                AppColors.Background
                            } else {
                                AppColors.TextPrimary
                            }
                        )
                    ) {
                        Text(
                            text = mode,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDot(
                    color = AppColors.Primary,
                    size = 18.dp
                )

                Column(
                    modifier = Modifier.padding(start = 12.dp)
                ) {
                    Text(
                        text = when (selectedMode) {
                            "AUTO" -> "Modo activo: Automático"
                            "MANUAL" -> "Modo activo: Manual"
                            else -> "Modo activo: Prueba"
                        },
                        color = AppColors.Primary,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = if (!isDeviceConnected) {
                            "Conecta el simulador para habilitar los modos de funcionamiento."
                        } else {
                            when (selectedMode) {
                                "AUTO" -> "Los actuadores seguirán las reglas del sistema."
                                "MANUAL" -> "Control manual del dispositivo conectado."
                                else -> "Pruebas disponibles para el simulador conectado."
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.TextPrimary
                    )
                }
            }
        }


        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Estado de Actuadores",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = AppColors.SurfaceElevated
            ) {
                Text(
                    text = if (isDeviceConnected) {
                        "3 dispositivos"
                    } else {
                        "No disponible"
                    },
                    modifier = Modifier.padding(
                        horizontal = 9.dp,
                        vertical = 5.dp
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDeviceConnected) {
                        AppColors.Success
                    } else {
                        AppColors.Error
                    }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Column {
                ActuatorRow(
                    title = "LED verde",
                    subtitle = "Indicador de estado normal",
                    color = Color.Green,
                    isConnected = isDeviceConnected,
                    isOn = deviceState.actuators.greenLedOn
                )
                ActuatorRow(
                    title = "LED rojo",
                    subtitle = "Indicador de estado de alerta",
                    color = Color.Red,
                    isConnected = isDeviceConnected,
                    isOn = deviceState.actuators.redLedOn
                )
                ActuatorRow(
                    title = "Buzzer",
                    subtitle = "Alarma sonora",
                    color = AppColors.TextSecondary,
                    isConnected = isDeviceConnected,
                    isBuzzer = true,
                    isOn = deviceState.actuators.buzzerOn
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(30.dp)
                )
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(
                        text = "Última lectura recibida",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextSecondary
                    )
                    Text(
                        text = lastUpdateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.TextSecondary
                    )
                }
            }
        }

        Button(
            onClick = onLogoutClick,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.SurfaceElevated,
                contentColor = AppColors.TextPrimary
            )
        ) {
            Text("Cerrar sesión")
        }
    }
}


@Composable
private fun SensorCard(
    title: String,
    value: String,
    hasData: Boolean,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = AppColors.Surface
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()

                Text(
                    text = title,
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary
                )
            }

            Text(
                text = value,
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))
            SmallStatus(
                if (hasData) "Dato recibido" else "Sin datos"
            )
        }
    }
}

@Composable
private fun ActuatorRow(
    title: String,
    subtitle: String,
    color: Color,
    isConnected: Boolean,
    isBuzzer: Boolean = false,
    isOn: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isBuzzer) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = AppColors.TextSecondary,
                modifier = Modifier.size(34.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Default.Lightbulb,
                contentDescription = title,
                tint = color,
                modifier = Modifier.size(34.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp)
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                color = AppColors.Primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = AppColors.TextSecondary
            )
        }

        SmallStatus(
            when {
                !isConnected -> "No disponible"
                isOn -> "Encendido"
                else -> "Apagado"
            }
        )
    }
}

@Composable
private fun SmallStatus(text: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppColors.SurfaceElevated
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.TextPrimary
        )
    }
}

@Composable
private fun StatusDot(
    color: Color,
    size: androidx.compose.ui.unit.Dp = 9.dp
) {
    Box(
        modifier = Modifier
            .padding(end = 5.dp)
            .size(size)
            .background(color, RoundedCornerShape(50))
    )
}
