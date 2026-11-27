package cl.smartsense.smartsenseiot.feature.dashboard

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.core.permissions.BluetoothRole
import cl.smartsense.smartsenseiot.core.permissions.rememberBluetoothAccess
import cl.smartsense.smartsenseiot.data.bluetooth.BleDiscoveredDevice
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus
import cl.smartsense.smartsenseiot.domain.model.LinkStatistics
import cl.smartsense.smartsenseiot.domain.repository.DeviceClaimResult
import java.util.Locale

private val ConnectionsBackground = Color(0xFF0B1220)
private val ConnectionsCard = Color(0xFF151F30)
private val ConnectionsAccent = Color(0xFF28D7C0)
private val ConnectionsMuted = Color(0xFF9BA9BC)

@Composable
fun ConnectionsScreen(
    onBackClick: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    iotViewModel: IoTViewModel
) {
    val deviceState by iotViewModel.deviceState.collectAsStateWithLifecycle()
    val discoveredDevices by iotViewModel.discoveredDevices.collectAsStateWithLifecycle()
    val bleStatus by iotViewModel.bleStatus.collectAsStateWithLifecycle()
    val isScanning by iotViewModel.scanning.collectAsStateWithLifecycle()
    val pairingConfigured by iotViewModel.pairingConfigured.collectAsStateWithLifecycle()
    val lastDevice by iotViewModel.lastDevice.collectAsStateWithLifecycle()
    val expectedName by iotViewModel.expectedDeviceName.collectAsStateWithLifecycle()
    val ownership by iotViewModel.ownership.collectAsStateWithLifecycle()
    // "Tu dispositivo" primero: es el que coincide con el código de la etiqueta.
    val sortedDevices = discoveredDevices.sortedByDescending { it.name == expectedName }

    val currentStatus = deviceState.connectionStatus
    var selectedDevice by remember { mutableStateOf<BleDiscoveredDevice?>(null) }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ConnectionsBackground)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Conexiones",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Busca y administra dispositivos IoT",
                    color = ConnectionsMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = ConnectionsAccent, modifier = Modifier.size(28.dp))
        }

        Spacer(Modifier.height(16.dp))

        // Estado de la conexión
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = ConnectionsCard),
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(ConnectionsAccent.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Devices, contentDescription = null, tint = ConnectionsAccent, modifier = Modifier.size(26.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text("Estado de conexión", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = connectionStatusLabel(currentStatus),
                        color = when (currentStatus) {
                            ConnectionStatus.CONNECTED -> ConnectionsAccent
                            ConnectionStatus.DISCONNECTED -> ConnectionsMuted
                            else -> Color(0xFFFFC857)
                        }
                    )
                    Text(text = bleStatus, color = ConnectionsMuted, style = MaterialTheme.typography.bodySmall)
                    permissionMessage?.let {
                        Text(text = it, color = Color(0xFFF87171), style = MaterialTheme.typography.bodySmall)
                    }
                }

                when {
                    currentStatus == ConnectionStatus.CONNECTED ->
                        Icon(Icons.Filled.CheckCircle, contentDescription = "Conectado", tint = ConnectionsAccent)
                    currentStatus.isBusy ->
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = ConnectionsAccent,
                            strokeWidth = 2.dp
                        )
                }
            }
        }

        // Seguridad del enlace
        if (!pairingConfigured) {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSecuritySettings),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF351A20)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = Color(0xFFF0A5A5))
                    Text(
                        text = "Configura el código de emparejamiento del dispositivo antes de conectar. Toca aquí.",
                        modifier = Modifier.padding(start = 10.dp),
                        color = Color(0xFFF0A5A5),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Identidad del dispositivo (lógica de producto)
        if (pairingConfigured && expectedName != null) {
            Spacer(Modifier.height(12.dp))
            DeviceIdentityCard(
                expectedName = expectedName!!,
                connected = currentStatus == ConnectionStatus.CONNECTED,
                ownership = ownership,
                onIdentify = iotViewModel::identifyDevice
            )
        }

        // Métricas de estabilidad
        if (currentStatus == ConnectionStatus.CONNECTED || deviceState.statistics.framesReceived > 0) {
            Spacer(Modifier.height(12.dp))
            StabilityCard(deviceState.statistics)
        }

        Spacer(Modifier.height(16.dp))

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Dispositivos encontrados",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = {
                    if (isScanning) iotViewModel.stopBleScan()
                    else withBluetooth { iotViewModel.startBleScan() }
                },
                enabled = !currentStatus.isBusy,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ConnectionsAccent)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isScanning) "Detener" else "Buscar")
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                isScanning -> "Buscando dispositivos que anuncien el servicio SmartSense (máx. 12 s)..."
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S ->
                    "En Android 11 o anterior, la ubicación del teléfono debe estar activada para buscar."
                else -> "Solo se muestran dispositivos con el servicio SmartSense."
            },
            color = ConnectionsMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(10.dp))

        if (discoveredDevices.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isScanning) "Esperando dispositivos..." else "No hay dispositivos encontrados. Pulsa Buscar.",
                        color = ConnectionsMuted
                    )
                    val last = lastDevice
                    if (last != null && currentStatus == ConnectionStatus.DISCONNECTED && pairingConfigured) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { withBluetooth { iotViewModel.reconnectLastDevice() } },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ConnectionsAccent)
                        ) {
                            Text("Reconectar con ${last.second}")
                        }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                items(items = sortedDevices, key = { it.address }) { device ->
                    val isSelected = selectedDevice?.address == device.address
                    val isMine = device.name == expectedName
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (currentStatus == ConnectionStatus.DISCONNECTED) selectedDevice = device
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) Color(0xFF1B3542) else ConnectionsCard
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.Sensors, contentDescription = null, tint = ConnectionsAccent, modifier = Modifier.size(28.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(device.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                if (isMine) {
                                    Text(
                                        "Tu dispositivo (coincide con tu código)",
                                        color = ConnectionsAccent,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    "Señal: ${device.rssi} dBm",
                                    color = ConnectionsMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (isSelected) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Seleccionado", tint = ConnectionsAccent)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Button(
            onClick = {
                if (currentStatus == ConnectionStatus.DISCONNECTED) {
                    selectedDevice?.let { device -> withBluetooth { iotViewModel.connectToDevice(device) } }
                } else {
                    iotViewModel.disconnectDevice()
                    selectedDevice = null
                }
            },
            enabled = currentStatus != ConnectionStatus.DISCONNECTED || (selectedDevice != null && pairingConfigured),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = ConnectionsAccent,
                contentColor = Color(0xFF06131B),
                disabledContainerColor = Color(0xFF263342),
                disabledContentColor = ConnectionsMuted
            )
        ) {
            Text(
                text = when (currentStatus) {
                    ConnectionStatus.DISCONNECTED -> "Conectar dispositivo"
                    ConnectionStatus.CONNECTED -> "Desconectar dispositivo"
                    else -> "Cancelar conexión"
                },
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Cómo sabe el usuario que su dispositivo es el correcto:
 * 1) El nombre "SmartSense-XXXX" se calcula del código de la etiqueta: la app sabe cuál buscar.
 * 2) La autenticación mutua demuestra que el dispositivo conoce ese código (no se puede imitar).
 * 3) "Identificar" lo hace parpadear y sonar: confirmación física.
 * 4) La nube lo vincula a una sola cuenta.
 */
@Composable
private fun DeviceIdentityCard(
    expectedName: String,
    connected: Boolean,
    ownership: DeviceClaimResult?,
    onIdentify: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = ConnectionsCard),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Tu dispositivo: $expectedName", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(
                text = when {
                    !connected -> "Busca este nombre en la lista. Debe coincidir con la etiqueta del dispositivo."
                    ownership == DeviceClaimResult.OWNED_BY_ME -> "Verificado: autenticado con tu código y vinculado a tu cuenta."
                    ownership == DeviceClaimResult.OWNED_BY_OTHER -> "Este dispositivo pertenece a otra cuenta."
                    else -> "Autenticado con tu código. Vinculación con la cuenta pendiente (sin internet)."
                },
                color = ConnectionsMuted,
                style = MaterialTheme.typography.bodySmall
            )
            if (connected) {
                OutlinedButton(
                    onClick = onIdentify,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ConnectionsAccent)
                ) {
                    Text("Identificar (parpadea y suena)")
                }
            }
        }
    }
}

/** Evaluación de la estabilidad de la comunicación bidireccional. */
@Composable
private fun StabilityCard(stats: LinkStatistics) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = ConnectionsCard),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Estabilidad del enlace", color = Color.White, fontWeight = FontWeight.SemiBold)
            MetricRow("Latencia (RTT)", stats.lastRoundTripMillis?.let { "$it ms (prom. ${stats.averageRoundTripMillis ?: it} ms)" } ?: "midiendo...")
            MetricRow("Tramas recibidas / enviadas", "${stats.framesReceived} / ${stats.framesSent}")
            MetricRow("Tramas rechazadas (integridad)", "${stats.framesRejected}")
            MetricRow(
                "Comandos confirmados",
                stats.commandSuccessRate?.let {
                    String.format(Locale.getDefault(), "%.0f %% (%d fallidos)", it, stats.commandsFailed)
                } ?: "sin comandos aún"
            )
            MetricRow("Reconexiones automáticas", "${stats.reconnections}")
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = ConnectionsMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(value, color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}
