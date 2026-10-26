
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration

private val SettingsCardShape = RoundedCornerShape(18.dp)

private val WarningColor = Color(0xFFFFB547)
private val CriticalColor = Color(0xFFFF5252)
private val GreenColor = Color(0xFF00E51B)

@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    iotViewModel: IoTViewModel
) {
    val configuration by iotViewModel.configuration.collectAsState()

    var warningTemperature by remember { mutableFloatStateOf(30f) }
    var criticalTemperature by remember { mutableFloatStateOf(35f) }

    var humidityThreshold by remember { mutableFloatStateOf(70f) }
    var luminosityThreshold by remember { mutableFloatStateOf(20f) }

    var greenLedEnabled by remember { mutableStateOf(true) }
    var redLedEnabled by remember { mutableStateOf(true) }
    var buzzerEnabled by remember { mutableStateOf(true) }

    LaunchedEffect(configuration) {
        warningTemperature = configuration.warningTemperature
        criticalTemperature = configuration.criticalTemperature
        humidityThreshold = configuration.humidityThreshold
        luminosityThreshold = configuration.luminosityThreshold
        greenLedEnabled = configuration.greenLedEnabled
        redLedEnabled = configuration.redLedEnabled
        buzzerEnabled = configuration.buzzerEnabled
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Encabezado
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = AppColors.TextPrimary
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
            ) {
                Text(
                    text = "Configuración",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = "Personaliza las reglas de monitoreo",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )
            }

            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = null,
                tint = AppColors.Primary,
                modifier = Modifier.size(25.dp)
            )
        }

        // Resumen de la configuración
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = SettingsCardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.size(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.SurfaceElevated
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = AppColors.Primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Reglas automáticas",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = "Los umbrales se utilizarán en el modo automático.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )
                }
            }
        }

        // Temperatura
        SettingsSectionTitle(
            title = "Temperatura",
            subtitle = "Define cuándo se activa cada nivel de alerta."
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = SettingsCardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Column(
                modifier = Modifier.padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ThresholdRow(
                    title = "Advertencia",
                    subtitle = "Activa el LED rojo",
                    valueText = "${warningTemperature.toInt()} °C",
                    icon = {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = WarningColor,
                            modifier = Modifier.size(25.dp)
                        )
                    },
                    sliderValue = warningTemperature,
                    sliderRange = 0f..59f,
                    onValueChange = {
                        warningTemperature = it
                        if (criticalTemperature <= it) {
                            criticalTemperature = (it + 1f).coerceAtMost(60f)
                        }
                    },
                    accentColor = WarningColor
                )

                SettingsDivider()

                ThresholdRow(
                    title = "Temperatura crítica",
                    subtitle = "Activa el LED rojo y el buzzer",
                    valueText = "${criticalTemperature.toInt()} °C",
                    icon = {
                        Icon(
                            imageVector = Icons.Default.DeviceThermostat,
                            contentDescription = null,
                            tint = CriticalColor,
                            modifier = Modifier.size(25.dp)
                        )
                    },
                    sliderValue = criticalTemperature,
                    sliderRange = 1f..60f,
                    onValueChange = {
                        criticalTemperature = it.coerceAtLeast(
                            warningTemperature + 1f
                        )
                    },
                    accentColor = CriticalColor
                )

                Text(
                    text = "La temperatura crítica siempre debe superar la de advertencia.",
                    modifier = Modifier.padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 12.dp
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextSecondary
                )
            }
        }

        // Otros sensores
        SettingsSectionTitle(
            title = "Otros sensores",
            subtitle = "Umbrales disponibles para futuras reglas."
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = SettingsCardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Column {
                ThresholdRow(
                    title = "Humedad",
                    subtitle = "Umbral de referencia",
                    valueText = "${humidityThreshold.toInt()} %",
                    icon = {
                        Icon(
                            imageVector = Icons.Default.WaterDrop,
                            contentDescription = null,
                            tint = AppColors.Primary,
                            modifier = Modifier.size(25.dp)
                        )
                    },
                    sliderValue = humidityThreshold,
                    sliderRange = 0f..100f,
                    onValueChange = { humidityThreshold = it }
                )

                SettingsDivider()

                ThresholdRow(
                    title = "Luminosidad",
                    subtitle = "Umbral de referencia",
                    valueText = "${luminosityThreshold.toInt()} %",
                    icon = {
                        Icon(
                            imageVector = Icons.Default.LightMode,
                            contentDescription = null,
                            tint = AppColors.Primary,
                            modifier = Modifier.size(25.dp)
                        )
                    },
                    sliderValue = luminosityThreshold,
                    sliderRange = 0f..100f,
                    onValueChange = { luminosityThreshold = it }
                )
            }
        }

        // Actuadores
        SettingsSectionTitle(
            title = "Actuadores",
            subtitle = "Habilita o deshabilita cada indicador."
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = SettingsCardShape,
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Column {
                ActuatorSettingRow(
                    title = "LED verde",
                    subtitle = "Indica condiciones normales",
                    indicatorColor = GreenColor,
                    checked = greenLedEnabled,
                    onCheckedChange = { greenLedEnabled = it },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = GreenColor
                        )
                    }
                )

                SettingsDivider()

                ActuatorSettingRow(
                    title = "LED rojo",
                    subtitle = "Indica una condición de alerta",
                    indicatorColor = CriticalColor,
                    checked = redLedEnabled,
                    onCheckedChange = { redLedEnabled = it },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = CriticalColor
                        )
                    }
                )

                SettingsDivider()

                ActuatorSettingRow(
                    title = "Buzzer",
                    subtitle = "Alarma sonora en estado crítico",
                    indicatorColor = AppColors.Primary,
                    checked = buzzerEnabled,
                    onCheckedChange = { buzzerEnabled = it },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = AppColors.Primary
                        )
                    }
                )
            }
        }

        // Restablecer
        Button(
            onClick = {
                val defaultConfiguration = IoTConfiguration()

                warningTemperature = defaultConfiguration.warningTemperature
                criticalTemperature = defaultConfiguration.criticalTemperature
                humidityThreshold = defaultConfiguration.humidityThreshold
                luminosityThreshold = defaultConfiguration.luminosityThreshold

                greenLedEnabled = defaultConfiguration.greenLedEnabled
                redLedEnabled = defaultConfiguration.redLedEnabled
                buzzerEnabled = defaultConfiguration.buzzerEnabled

                iotViewModel.saveConfiguration(defaultConfiguration)
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.SurfaceElevated,
                contentColor = AppColors.TextPrimary
            )
        ) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(20.dp)
            )
            Text(
                text = "Restablecer valores por defecto",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))


        Button(
            onClick = {
                iotViewModel.saveConfiguration(
                    IoTConfiguration(
                        warningTemperature = warningTemperature,
                        criticalTemperature = criticalTemperature,
                        humidityThreshold = humidityThreshold,
                        luminosityThreshold = luminosityThreshold,
                        greenLedEnabled = greenLedEnabled,
                        redLedEnabled = redLedEnabled,
                        buzzerEnabled = buzzerEnabled
                    )
                )
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = "Guardar configuración",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun SettingsSectionTitle(
    title: String,
    subtitle: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextPrimary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.TextSecondary
        )
    }
}

@Composable
private fun ThresholdRow(
    title: String,
    subtitle: String,
    valueText: String,
    icon: @Composable () -> Unit,
    sliderValue: Float,
    sliderRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    accentColor: Color = AppColors.Primary
) {
    Column(
        modifier = Modifier.padding(
            horizontal = 14.dp,
            vertical = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(12.dp),
                color = AppColors.SurfaceElevated
            ) {
                Box(contentAlignment = Alignment.Center) {
                    icon()
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 11.dp)
            ) {
                Text(
                    text = title,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = subtitle,
                    color = AppColors.TextSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Text(
                text = valueText,
                color = accentColor,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall
            )
        }

        Slider(
            value = sliderValue,
            onValueChange = onValueChange,
            valueRange = sliderRange,
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
        )
    }
}

@Composable
private fun ActuatorSettingRow(
    title: String,
    subtitle: String,
    indicatorColor: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(42.dp),
            shape = RoundedCornerShape(12.dp),
            color = AppColors.SurfaceElevated
        ) {
            Box(contentAlignment = Alignment.Center) {
                icon()
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 11.dp)
        ) {
            Text(
                text = title,
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = subtitle,
                color = AppColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(1.dp)
            .background(AppColors.Background)
    )
}
