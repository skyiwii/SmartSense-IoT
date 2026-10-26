
package cl.smartsense.smartsenseiot.feature.dashboard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import cl.smartsense.smartsenseiot.data.bluetooth.BleDiscoveredDevice
import cl.smartsense.smartsenseiot.domain.model.ConnectionStatus

private val ConnectionsBackground = Color(0xFF0B1220)
private val ConnectionsCard = Color(0xFF151F30)
private val ConnectionsAccent = Color(0xFF28D7C0)
private val ConnectionsMuted = Color(0xFF9BA9BC)

@Composable
fun ConnectionsScreen(
    onBackClick: () -> Unit,
    iotViewModel: IoTViewModel
) {
    val context = LocalContext.current
    val deviceState by iotViewModel.deviceState.collectAsState()
    val discoveredDevices by iotViewModel.discoveredDevices.collectAsState()
    val bleStatus by iotViewModel.bleStatus.collectAsState()

    val currentStatus = deviceState.connectionStatus

    var selectedDevice by remember {
        mutableStateOf<BleDiscoveredDevice?>(null)
    }
    var isScanning by remember { mutableStateOf(false) }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasPermissions(): Boolean {
        return requiredPermissions().all { permission ->
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = requiredPermissions().all { permission ->
            results[permission] == true ||
                    ContextCompat.checkSelfPermission(
                        context,
                        permission
                    ) == PackageManager.PERMISSION_GRANTED
        }

        if (granted) {
            iotViewModel.initializeBle(context)
            iotViewModel.startBleScan()
            isScanning = true
        } else {
            isScanning = false
        }
    }

    fun startSearch() {
        if (!hasPermissions()) {
            permissionLauncher.launch(requiredPermissions())
        } else {
            iotViewModel.initializeBle(context)
            iotViewModel.startBleScan()
            isScanning = true
        }
    }

    Scaffold(
        containerColor = ConnectionsBackground
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ConnectionsBackground)
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Volver",
                        tint = Color.White
                    )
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

                Icon(
                    Icons.Filled.Bluetooth,
                    contentDescription = null,
                    tint = ConnectionsAccent,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(Modifier.height(22.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = ConnectionsCard
                ),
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
                            .background(
                                ConnectionsAccent.copy(alpha = 0.14f),
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Devices,
                            contentDescription = null,
                            tint = ConnectionsAccent,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Estado de conexión",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when (currentStatus) {
                                ConnectionStatus.CONNECTED -> "Conectado"
                                ConnectionStatus.CONNECTING -> "Conectando..."
                                ConnectionStatus.DISCONNECTED -> "Sin conexión"
                            },
                            color = when (currentStatus) {
                                ConnectionStatus.CONNECTED -> ConnectionsAccent
                                ConnectionStatus.CONNECTING -> Color(0xFFFFC857)
                                ConnectionStatus.DISCONNECTED -> ConnectionsMuted
                            }
                        )
                        Text(
                            text = bleStatus,
                            color = ConnectionsMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (currentStatus == ConnectionStatus.CONNECTED) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Conectado",
                            tint = ConnectionsAccent
                        )
                    } else if (currentStatus == ConnectionStatus.CONNECTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = ConnectionsAccent,
                            strokeWidth = 2.dp
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Dispositivos encontrados",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )

                OutlinedButton(
                    onClick = {
                        if (isScanning) {
                            iotViewModel.stopBleScan()
                            isScanning = false
                        } else {
                            startSearch()
                        }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ConnectionsAccent
                    )
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isScanning) "Detener" else "Buscar")
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = if (isScanning) {
                    "Buscando dispositivos que anuncien el servicio SmartSense..."
                } else {
                    "Solo se mostrarán dispositivos BLE detectados durante la búsqueda."
                },
                color = ConnectionsMuted,
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(Modifier.height(10.dp))

            if (discoveredDevices.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isScanning) {
                            "Esperando dispositivos..."
                        } else {
                            "No hay dispositivos encontrados. Pulsa Buscar."
                        },
                        color = ConnectionsMuted
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(
                        items = discoveredDevices,
                        key = { it.address }
                    ) { device ->
                        val isSelected =
                            selectedDevice?.address == device.address

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (
                                        currentStatus != ConnectionStatus.CONNECTED &&
                                        currentStatus != ConnectionStatus.CONNECTING
                                    ) {
                                        selectedDevice = device
                                    }
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    Color(0xFF1B3542)
                                } else {
                                    ConnectionsCard
                                }
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Sensors,
                                    contentDescription = null,
                                    tint = ConnectionsAccent,
                                    modifier = Modifier.size(28.dp)
                                )

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        device.name,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        device.address,
                                        color = ConnectionsMuted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                if (isSelected) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Seleccionado",
                                        tint = ConnectionsAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))


            Button(
                onClick = {
                    when (currentStatus) {
                        ConnectionStatus.DISCONNECTED -> {
                            selectedDevice?.let { device ->
                                iotViewModel.connectToDevice(
                                    device = device.device,
                                    deviceName = device.name
                                )
                            }
                        }

                        ConnectionStatus.CONNECTING -> {
                            iotViewModel.disconnectDevice()
                            selectedDevice = null
                            isScanning = false
                        }

                        ConnectionStatus.CONNECTED -> {
                            iotViewModel.disconnectDevice()
                            selectedDevice = null
                            isScanning = false
                        }
                    }
                },
                enabled = currentStatus != ConnectionStatus.DISCONNECTED ||
                        selectedDevice != null,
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
                        ConnectionStatus.CONNECTING -> "Cancelar conexión"
                        ConnectionStatus.CONNECTED -> "Desconectar dispositivo"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
