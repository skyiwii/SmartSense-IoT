package cl.smartsense.smartsenseiot.feature.dashboard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.core.designsystem.components.IconBadge
import cl.smartsense.smartsenseiot.core.designsystem.components.InfoBanner
import cl.smartsense.smartsenseiot.core.designsystem.components.MetricTile
import cl.smartsense.smartsenseiot.core.designsystem.components.ScreenScaffold
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.core.designsystem.components.StatusPill
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.OperationMode
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.domain.model.formatTemperature

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    userName: String?,
    onMenuClick: () -> Unit,
    iotViewModel: IoTViewModel,
    onManualClick: () -> Unit,
    onTestClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onConnectionsClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onAboutClick: () -> Unit
) {
    val deviceState by iotViewModel.deviceState.collectAsStateWithLifecycle()
    val configuration by iotViewModel.configuration.collectAsStateWithLifecycle()
    val settings by iotViewModel.settings.collectAsStateWithLifecycle()
    val pairingConfigured by iotViewModel.pairingConfigured.collectAsStateWithLifecycle()
    val cloud by iotViewModel.cloudSnapshot.collectAsStateWithLifecycle()
    val syncStatus by iotViewModel.syncStatus.collectAsStateWithLifecycle()
    val status = AppColors.status
    val unit = settings.temperatureUnit

    val connected = deviceState.isConnected
    // Cerca del dispositivo: lectura en vivo por Bluetooth. Lejos: último dato en la nube.
    val readings: SensorReadings = if (connected) deviceState.sensors else cloud?.readings ?: SensorReadings()
    val level = environmentLevel(readings, configuration)
    val deviceName = settings.deviceAlias.ifBlank {
        if (deviceState.deviceName != "Sin dispositivo") deviceState.deviceName else "Mi SmartSense"
    }

    NotificationPermissionRequest(enabled = settings.criticalAlerts && pairingConfigured)

    ScreenScaffold(
        title = if (userName.isNullOrBlank()) "Bienvenido" else "Bienvenido, $userName",
        subtitle = "Así está tu espacio ahora",
        onMenu = onMenuClick,
        actions = {
            IconButton(onClick = onAboutClick) {
                Icon(Icons.Filled.Info, contentDescription = "Acerca de la app")
            }
        }
    ) {
        if (!pairingConfigured) {
            SetupCard(onConnectionsClick)
            ReadOnlyNotice()
        } else {

        // --------------------------------------------------------------- Resumen principal
        val levelColor = level.color()
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                levelColor.copy(alpha = 0.22f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                            )
                        )
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(deviceName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(level.label, levelColor)
                }
                Text(
                    formatTemperature(readings.temperature, unit),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(level.description, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                SourceLine(
                    connected = connected,
                    connectionStatus = deviceState.connectionStatus,
                    cloudTimestamp = cloud?.readings?.timestamp,
                    cloudOrigin = cloud?.origin
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricTile(
                label = "Temperatura",
                value = formatTemperature(readings.temperature, unit),
                icon = Icons.Filled.Thermostat,
                color = status.temperature,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "Humedad",
                value = formatPercent(readings.humidity),
                icon = Icons.Filled.WaterDrop,
                color = status.humidity,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "Luz",
                value = formatPercent(readings.luminosity),
                icon = Icons.Filled.WbSunny,
                color = status.light,
                modifier = Modifier.weight(1f)
            )
        }

        if (connected && deviceState.flags.testTemperatureActive) {
            InfoBanner(
                "Diagnóstico activo: la temperatura que ves es un valor de prueba y no se guarda.",
                Icons.Filled.Science, status.info, status.infoContainer
            )
        }
        if (connected && deviceState.flags.sensorFault) {
            InfoBanner(
                "El dispositivo no logra leer un sensor. Revisa los cables del sensor DHT11 y del LDR.",
                Icons.Filled.Info, status.critical, status.criticalContainer
            )
        }

        // --------------------------------------------------------------- Conexión
        if (!connected) {
            SectionCard(
                title = connectionStatusLabel(deviceState.connectionStatus),
                icon = if (deviceState.connectionStatus.isBusy) Icons.Filled.BluetoothSearching else Icons.Filled.Bluetooth,
                subtitle = if (deviceState.connectionStatus.isBusy) {
                    "La app reintenta sola mientras esté abierta."
                } else {
                    "Acércate al dispositivo y toca para conectarte."
                },
                onClick = onConnectionsClick
            )
        } else {
            SectionCard(title = "Modo de funcionamiento", icon = Icons.Filled.Tune) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val modes = OperationMode.entries
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = deviceState.operationMode == mode,
                            onClick = { iotViewModel.setOperationMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size)
                        ) { Text(modeLabel(mode)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActuatorChip("LED verde", deviceState.actuators.greenLedOn, status.good)
                    ActuatorChip("LED rojo", deviceState.actuators.redLedOn, status.critical)
                    ActuatorChip("Buzzer", deviceState.actuators.buzzerOn, status.warning)
                }
            }
        }

        // --------------------------------------------------------------- Nube
        CloudCard(
            connected = connected,
            wifiConfigured = deviceState.flags.wifiConfigured,
            cloudSyncOk = deviceState.flags.cloudSyncOk,
            cloudError = deviceState.flags.cloudError,
            pending = syncStatus.pendingCount,
            online = syncStatus.online,
            onConnectionsClick = onConnectionsClick
        )

        // --------------------------------------------------------------- Accesos rápidos
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickAction("Historial", Icons.Filled.History, Modifier.weight(1f), onHistoryClick)
            QuickAction("Manual", Icons.Filled.Lightbulb, Modifier.weight(1f), onManualClick)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickAction("Pruebas", Icons.Filled.Science, Modifier.weight(1f), onTestClick)
            QuickAction("Ajustes", Icons.Filled.Settings, Modifier.weight(1f), onSettingsClick)
        }

        ReadOnlyNotice()
        }
    }
}

@Composable
private fun SourceLine(
    connected: Boolean,
    connectionStatus: ConnectionStatus,
    cloudTimestamp: Long?,
    cloudOrigin: String?
) {
    val text = when {
        connected -> "En vivo por Bluetooth"
        cloudTimestamp != null -> {
            val by = if (cloudOrigin == "dispositivo") "enviada por el dispositivo (WiFi)" else "guardada por la app"
            "Última lectura en la nube ${relativeTime(cloudTimestamp)}, $by"
        }
        connectionStatus.isBusy -> connectionStatusLabel(connectionStatus)
        else -> "Sin datos recientes. Conéctate por Bluetooth o configura el WiFi del dispositivo."
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (connected) Icons.Filled.Bluetooth else Icons.Filled.Cloud,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ActuatorChip(label: String, on: Boolean, color: Color) {
    StatusPill(
        text = if (on) "$label: encendido" else "$label: apagado",
        color = if (on) color else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun CloudCard(
    connected: Boolean,
    wifiConfigured: Boolean,
    cloudSyncOk: Boolean,
    cloudError: Boolean,
    pending: Int,
    online: Boolean,
    onConnectionsClick: () -> Unit
) {
    val status = AppColors.status
    val (icon, title, detail, color) = when {
        !connected -> Quad(
            Icons.Filled.Cloud, "Respaldo en la nube",
            "Si el dispositivo tiene WiFi, sigue enviando datos aunque tu teléfono esté lejos.",
            MaterialTheme.colorScheme.primary
        )
        !wifiConfigured -> Quad(
            Icons.Filled.Wifi, "WiFi del dispositivo sin configurar",
            "Toca para darle tu red WiFi y que envíe datos solo, sin el teléfono.",
            status.warning
        )
        cloudError -> Quad(
            Icons.Filled.CloudOff, "El dispositivo está reintentando subir datos",
            "Revisa que la red WiFi tenga internet. Mientras tanto, la app sube los datos por ti.",
            status.warning
        )
        cloudSyncOk -> Quad(
            Icons.Filled.CloudSync, "Dispositivo enviando datos por WiFi",
            "Tus mediciones llegan a la nube aunque cierres la app.",
            status.good
        )
        else -> Quad(
            Icons.Filled.Wifi, "WiFi configurado",
            "El dispositivo subirá datos cuando no esté conectado por Bluetooth.",
            MaterialTheme.colorScheme.primary
        )
    }
    SectionCard(onClick = onConnectionsClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = icon, tint = color, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pending > 0) {
                    Text(
                        if (online) "$pending mediciones esperando subir desde el teléfono"
                        else "$pending mediciones guardadas en el teléfono (sin internet)",
                        style = MaterialTheme.typography.labelSmall,
                        color = status.warning
                    )
                }
            }
        }
    }
}

private data class Quad(val icon: ImageVector, val title: String, val detail: String, val color: Color)

@Composable
private fun QuickAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    SectionCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = icon, tint = MaterialTheme.colorScheme.secondary, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SetupCard(onConnectionsClick: () -> Unit) {
    SectionCard(
        title = "Configura tu dispositivo",
        icon = Icons.Filled.Bluetooth,
        subtitle = "Te tomará menos de 3 minutos",
        onClick = onConnectionsClick
    ) {
        Text(
            "1. Enchufa tu SmartSense.\n" +
                "2. Ingresa el código impreso en la caja.\n" +
                "3. Conéctate por Bluetooth.\n" +
                "4. (Opcional) Dale tu red WiFi para que envíe datos solo.",
            style = MaterialTheme.typography.bodyMedium
        )
        Text("Toca aquí para comenzar", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}

/** Aviso permanente: la app es de lectura de los datos que mide el dispositivo. */
@Composable
fun ReadOnlyNotice() {
    InfoBanner(
        text = cl.smartsense.smartsenseiot.domain.legal.LegalTexts.DATA_READING_NOTICE,
        icon = Icons.Filled.Info,
        color = MaterialTheme.colorScheme.primary,
        container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    )
}

/** Android 13+: pide permiso de notificaciones una vez (para las alertas críticas). */
@Composable
private fun NotificationPermissionRequest(enabled: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(enabled) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (enabled && !granted && !asked) {
            asked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
