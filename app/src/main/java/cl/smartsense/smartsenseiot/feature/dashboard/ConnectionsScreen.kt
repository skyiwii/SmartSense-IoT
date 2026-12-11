package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.core.designsystem.components.HelperText
import cl.smartsense.smartsenseiot.core.designsystem.components.IconBadge
import cl.smartsense.smartsenseiot.core.designsystem.components.InfoBanner
import cl.smartsense.smartsenseiot.core.designsystem.components.KeyValueRow
import cl.smartsense.smartsenseiot.core.designsystem.components.PrimaryButton
import cl.smartsense.smartsenseiot.core.designsystem.components.ScreenScaffold
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.core.designsystem.components.StatusPill
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.core.permissions.BluetoothRole
import cl.smartsense.smartsenseiot.core.permissions.rememberBluetoothAccess
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.repository.DeviceClaimResult
import java.util.Locale

/**
 * "Mi dispositivo": código de la caja, conexión Bluetooth, verificación de identidad
 * y configuración del WiFi del dispositivo.
 */
@Composable
fun ConnectionsScreen(
    onBackClick: () -> Unit,
    iotViewModel: IoTViewModel
) {
    val deviceState by iotViewModel.deviceState.collectAsStateWithLifecycle()
    val discovered by iotViewModel.discoveredDevices.collectAsStateWithLifecycle()
    val bleStatus by iotViewModel.bleStatus.collectAsStateWithLifecycle()
    val scanning by iotViewModel.scanning.collectAsStateWithLifecycle()
    val pairingConfigured by iotViewModel.pairingConfigured.collectAsStateWithLifecycle()
    val lastDevice by iotViewModel.lastDevice.collectAsStateWithLifecycle()
    val expectedName by iotViewModel.expectedDeviceName.collectAsStateWithLifecycle()
    val ownership by iotViewModel.ownership.collectAsStateWithLifecycle()
    val status = AppColors.status

    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val requestBluetooth = rememberBluetoothAccess(
        role = BluetoothRole.CENTRAL,
        onReady = {
            permissionMessage = null
            pendingAction?.invoke()
            pendingAction = null
        },
        onDenied = {
            permissionMessage = it
            pendingAction = null
        }
    )

    fun withBluetooth(action: () -> Unit) {
        pendingAction = action
        requestBluetooth()
    }

    ScreenScaffold(
        title = "Mi dispositivo",
        subtitle = "Conexión segura por Bluetooth y WiFi",
        onBack = onBackClick
    ) {
        // ----------------------------------------------------------- Paso 1: código de la caja
        if (!pairingConfigured) {
            PairingCodeCard(onSave = iotViewModel::savePairingCode)
        } else {

        // ----------------------------------------------------------- Estado del enlace
        val connStatus = deviceState.connectionStatus
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon = Icons.Filled.Bluetooth, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(connectionStatusLabel(connStatus), style = MaterialTheme.typography.titleMedium)
                    Text(bleStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    connStatus == ConnectionStatus.CONNECTED ->
                        Icon(Icons.Filled.CheckCircle, contentDescription = "Conectado", tint = status.good)
                    connStatus.isBusy ->
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }
            permissionMessage?.let {
                InfoBanner(it, Icons.Filled.ErrorOutline, status.critical, status.criticalContainer)
            }
            if (expectedName != null) {
                HelperText("Tu dispositivo se llama $expectedName (calculado con el código de tu caja).")
            }
            when {
                connStatus == ConnectionStatus.CONNECTED || connStatus.isBusy ->
                    OutlinedButton(onClick = iotViewModel::disconnectDevice, modifier = Modifier.fillMaxWidth()) {
                        Text(if (connStatus.isBusy) "Detener reintentos" else "Desconectar")
                    }
                lastDevice != null ->
                    PrimaryButton(
                        text = "Conectar con ${lastDevice?.second ?: "mi dispositivo"}",
                        onClick = { withBluetooth(iotViewModel::reconnectLastDevice) },
                        icon = Icons.Filled.Bluetooth
                    )
            }
        }

        // ----------------------------------------------------------- Identidad
        if (deviceState.isConnected) {
            SectionCard(title = "Identidad verificada", icon = Icons.Filled.Lock) {
                Text(
                    when (ownership) {
                        DeviceClaimResult.OWNED_BY_ME -> "Autenticado con el código de tu caja y vinculado a tu cuenta."
                        DeviceClaimResult.OWNED_BY_OTHER -> "Este dispositivo pertenece a otra cuenta."
                        else -> "Autenticado con el código de tu caja. La vinculación con tu cuenta se confirma al tener internet."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                deviceState.deviceId?.let { KeyValueRow("ID del dispositivo", it.uppercase(Locale.ROOT)) }
                OutlinedButton(onClick = iotViewModel::identifyDevice) {
                    Text("Hacer parpadear y sonar (${IoTViewModel.IDENTIFY_SECONDS} s)")
                }
            }

            WifiSetupCard(
                configured = deviceState.flags.wifiConfigured,
                cloudOk = deviceState.flags.cloudSyncOk,
                cloudError = deviceState.flags.cloudError,
                iotViewModel = iotViewModel
            )

            LinkQualityCard(deviceState.statistics)
        }

        // ----------------------------------------------------------- Búsqueda
        if (!deviceState.isConnected && !deviceState.connectionStatus.isBusy) {
            SectionCard(
                title = "Buscar dispositivos cercanos",
                icon = Icons.Filled.Sensors,
                trailing = {
                    if (scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { withBluetooth(iotViewModel::startBleScan) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Buscar")
                        }
                    }
                }
            ) {
                if (discovered.isEmpty()) {
                    HelperText(
                        if (scanning) "Buscando... mantén el teléfono cerca del dispositivo encendido."
                        else "Toca el botón de búsqueda para encontrar tu SmartSense."
                    )
                }
                discovered.sortedByDescending { it.name == expectedName }.forEach { device ->
                    val mine = device.name == expectedName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                iotViewModel.stopBleScan()
                                withBluetooth { iotViewModel.connectToDevice(device) }
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(device.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Señal ${signalLabel(device.rssi)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (mine) StatusPill("Tu dispositivo", status.good)
                    }
                    HorizontalDivider()
                }
            }
        }
        }
    }
}

private fun signalLabel(rssi: Int): String = when {
    rssi >= -60 -> "excelente"
    rssi >= -75 -> "buena"
    rssi >= -85 -> "débil"
    else -> "muy débil"
}

@Composable
private fun PairingCodeCard(onSave: (String, (String?) -> Unit) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val status = AppColors.status

    SectionCard(
        title = "Ingresa el código de tu caja",
        icon = Icons.Filled.Key,
        subtitle = "Está impreso en la etiqueta dentro de la caja"
    ) {
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.trim().take(64); error = null },
            label = { Text("Código (ej.: SSIOT-XXXX-XXXX-XXXX)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Ascii,
                autoCorrectEnabled = false
            ),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let { InfoBanner(it, Icons.Filled.ErrorOutline, status.critical, status.criticalContainer) }
        PrimaryButton(
            text = "Guardar código",
            loading = saving,
            enabled = code.isNotBlank(),
            onClick = {
                saving = true
                onSave(code) { result ->
                    saving = false
                    error = result
                    if (result == null) code = ""
                }
            }
        )
        HelperText(
            "El código es la llave de tu dispositivo: con él la app comprueba que se conecta al equipo " +
                "correcto y cifra toda la comunicación. Se guarda cifrado en este teléfono y nunca se envía a internet."
        )
    }
}

@Composable
private fun WifiSetupCard(
    configured: Boolean,
    cloudOk: Boolean,
    cloudError: Boolean,
    iotViewModel: IoTViewModel
) {
    var ssid by rememberSaveable { mutableStateOf("") }
    // La contraseña no se guarda al rotar la pantalla ni se conserva después de enviarla.
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(!configured) }
    var result by remember { mutableStateOf<String?>(null) }
    val busy by iotViewModel.wifiBusy.collectAsStateWithLifecycle()
    val status = AppColors.status

    SectionCard(
        title = "WiFi del dispositivo",
        icon = Icons.Filled.Wifi,
        subtitle = "Para que envíe datos a la nube aunque tu teléfono no esté cerca",
        trailing = {
            when {
                cloudOk -> StatusPill("En línea", status.good)
                cloudError -> StatusPill("Reintentando", status.warning)
                configured -> StatusPill("Configurado", MaterialTheme.colorScheme.primary)
                else -> StatusPill("Sin configurar", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    ) {
        if (!editing) {
            HelperText(
                "El dispositivo alterna entre Bluetooth y WiFi: mientras estás conectado lo lees en vivo; " +
                    "cuando te alejas, cada 5 minutos se conecta a tu red y sube sus mediciones."
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editing = true }) { Text("Cambiar red") }
                TextButton(onClick = iotViewModel::forgetDeviceWifi) { Text("Olvidar red") }
            }
        } else {
            OutlinedTextField(
                value = ssid,
                onValueChange = { ssid = it.take(32); result = null },
                label = { Text("Nombre de la red (2,4 GHz)") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it.take(63); result = null },
                label = { Text("Contraseña de la red") },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showPassword) "Ocultar contraseña" else "Mostrar contraseña"
                        )
                    }
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            result?.let { InfoBanner(it, Icons.Filled.ErrorOutline, status.critical, status.criticalContainer) }
            PrimaryButton(
                text = "Enviar al dispositivo",
                loading = busy,
                enabled = ssid.isNotBlank(),
                icon = Icons.Filled.Lock,
                onClick = {
                    iotViewModel.provisionWifi(ssid.trim(), password) { error ->
                        result = error
                        if (error == null) {
                            password = ""
                            editing = false
                        }
                    }
                }
            )
            HelperText(
                "La red viaja cifrada por Bluetooth y queda guardada cifrada solo en el dispositivo. " +
                    "El Arduino UNO R4 WiFi solo funciona con redes de 2,4 GHz."
            )
            if (configured) TextButton(onClick = { editing = false }) { Text("Cancelar") }
        }
    }
}

@Composable
private fun LinkQualityCard(stats: cl.smartsense.smartsenseiot.domain.model.LinkStatistics) {
    SectionCard(title = "Calidad del enlace", icon = Icons.Filled.NetworkCheck) {
        KeyValueRow("Conectado", relativeTime(stats.connectedSinceMillis).replace("hace", "desde hace"))
        KeyValueRow("Respuesta promedio", stats.averageRoundTripMillis?.let { "$it ms" } ?: "--")
        KeyValueRow("Comandos confirmados", stats.commandSuccessRate?.let { "${it.toInt()} %" } ?: "--")
        KeyValueRow("Reconexiones", stats.reconnections.toString())
        KeyValueRow("Mensajes rechazados", stats.framesRejected.toString())
    }
}
