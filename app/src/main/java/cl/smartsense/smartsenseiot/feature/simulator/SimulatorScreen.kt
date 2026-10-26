package cl.smartsense.smartsenseiot.feature.simulator

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.data.bluetooth.BlePeripheralServer
import cl.smartsense.smartsenseiot.domain.model.ActuatorState
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.feature.dashboard.IoTViewModel
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.random.Random

@Composable
fun SimulatorScreen(iotViewModel: IoTViewModel) {
    val context = LocalContext.current

    var temperature by remember { mutableFloatStateOf(24f) }
    var humidity by remember { mutableFloatStateOf(50f) }
    var luminosity by remember { mutableFloatStateOf(60f) }
    var automaticMode by remember { mutableStateOf(false) }
    var lastMessage by remember {
        mutableStateOf("Esperando envío de datos")
    }
    var bleRunning by remember { mutableStateOf(false) }

    val bleServer = remember {
        BlePeripheralServer(
            context = context,
            onActuatorCommand = { command ->
                val parts = command.split(";")
                    .associate { part ->
                        val pair = part.split("=")
                        pair[0].trim() to
                                pair.getOrElse(1) { "0" }.trim()
                    }

                val green = parts["G"] == "1"
                val red = parts["R"] == "1"
                val buzzer = parts["B"] == "1"

                // Se conserva el procesamiento interno de los comandos.
                // Ya no mostramos los actuadores en esta pantalla.
                iotViewModel.updateActuators(
                    ActuatorState(
                        greenLedOn = green,
                        redLedOn = red,
                        buzzerOn = buzzer
                    )
                )
            },
            onStatusChanged = { status ->
                lastMessage = status

                bleRunning =
                    status == "Servicio BLE anunciado" ||
                            status == "Controlador conectado"
            }
        )
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
        ) { results ->
            val granted = results.values.all { it } &&
                    results.isNotEmpty()

            if (granted) {
                val started = bleServer.start()

                if (!started) {
                    bleRunning = false
                    lastMessage =
                        "No se pudo iniciar BLE. Comprueba Bluetooth y los permisos."
                }
            } else {
                bleRunning = false
                lastMessage =
                    "Debes conceder los permisos Bluetooth para iniciar el servicio."
            }
        }

    val bluetoothEnableLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val adapter = BluetoothAdapter.getDefaultAdapter()

            if (
                result.resultCode == Activity.RESULT_OK &&
                adapter?.isEnabled == true
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val permissions = arrayOf(
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_ADVERTISE
                    )

                    val missing = permissions.filter { permission ->
                        ContextCompat.checkSelfPermission(
                            context,
                            permission
                        ) != PackageManager.PERMISSION_GRANTED
                    }

                    if (missing.isNotEmpty()) {
                        permissionLauncher.launch(missing.toTypedArray())
                    } else {
                        val started = bleServer.start()

                        if (!started) {
                            bleRunning = false
                            lastMessage =
                                "No se pudo iniciar el servicio BLE."
                        }
                    }
                } else {
                    val started = bleServer.start()

                    if (!started) {
                        bleRunning = false
                        lastMessage =
                            "No se pudo iniciar el servicio BLE."
                    }
                }
            } else {
                bleRunning = false
                lastMessage =
                    "Bluetooth sigue desactivado. No se inició el servicio BLE."
            }
        }

    fun startBle() {
        val adapter = BluetoothAdapter.getDefaultAdapter()

        if (adapter == null) {
            bleRunning = false
            lastMessage = "Este celular no dispone de Bluetooth."
            return
        }

        if (!adapter.isEnabled) {
            lastMessage = "Solicitando activar Bluetooth..."

            bluetoothEnableLauncher.launch(
                Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            )
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val permissions = arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )

            val missing = permissions.filter { permission ->
                ContextCompat.checkSelfPermission(
                    context,
                    permission
                ) != PackageManager.PERMISSION_GRANTED
            }

            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing.toTypedArray())
                return
            }
        }

        val started = bleServer.start()

        if (!started) {
            bleRunning = false
            lastMessage =
                "No se pudo iniciar BLE. Comprueba Bluetooth y los permisos."
        }
    }

    DisposableEffect(bleServer) {
        iotViewModel.startListeningActuatorState()

        onDispose {
            bleServer.stop()
        }
    }

    fun publishMeasurements() {
        val readings = SensorReadings(
            temperature = temperature,
            humidity = humidity,
            luminosity = luminosity,
            timestamp = System.currentTimeMillis()
        )



        // Envía las mediciones mediante el protocolo BLE.
        val packet = String.format(
            Locale.US,
            "%.1f,%.1f,%.1f",
            temperature,
            humidity,
            luminosity
        )

        bleServer.updateSensorData(packet)

        lastMessage = "Mediciones preparadas para enviarse por BLE."
    }

    LaunchedEffect(automaticMode) {
        while (automaticMode) {
            temperature = Random.nextFloat() * 15f + 15f
            humidity = Random.nextFloat() * 60f + 30f
            luminosity = Random.nextFloat() * 100f

            publishMeasurements()
            delay(3000L)
        }
    }

    val cardColors = CardDefaults.cardColors(
        containerColor = AppColors.Surface
    )

    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = AppColors.Primary,
        contentColor = AppColors.Background
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Encabezado
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Simulador IoT",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )

            Text(
                text = "Genera mediciones y simula un dispositivo IoT conectado.",
                style = MaterialTheme.typography.bodyMedium,
                color = AppColors.TextSecondary
            )
        }

        // Estado y control de Bluetooth BLE
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = cardColors,
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Comunicación Bluetooth",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (bleRunning) {
                            "Servicio activo"
                        } else {
                            "Servicio detenido"
                        },
                        color = if (bleRunning) {
                            AppColors.Success
                        } else {
                            AppColors.TextSecondary
                        },
                        fontWeight = FontWeight.Medium
                    )

                    Text(
                        text = if (bleRunning) "BLE ACTIVO" else "BLE INACTIVO",
                        color = if (bleRunning) {
                            AppColors.Success
                        } else {
                            AppColors.TextSecondary
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Button(
                    onClick = {
                        if (bleRunning) {
                            bleServer.stop()
                            bleRunning = false
                            lastMessage = "Servicio BLE detenido."
                        } else {
                            startBle()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = buttonColors
                ) {
                    Text(
                        text = if (bleRunning) {
                            "Detener servicio BLE"
                        } else {
                            "Iniciar servicio BLE"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Generación automática
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = cardColors,
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Generación automática",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (automaticMode) "Activada" else "Desactivada",
                            color = if (automaticMode) {
                                AppColors.Success
                            } else {
                                AppColors.TextSecondary
                            },
                            fontWeight = FontWeight.Medium
                        )

                        Text(
                            text = "Actualiza y envía los sensores cada 3 segundos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary
                        )
                    }

                    Switch(
                        checked = automaticMode,
                        onCheckedChange = { automaticMode = it }
                    )
                }
            }
        }

        // Valores de los sensores
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = cardColors,
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Sensores",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary
                )

                Text(
                    text = "Ajusta los valores que recibirá el Controlador.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )

                Spacer(Modifier.height(4.dp))

                // Temperatura
                Text(
                    text = "Temperatura",
                    color = AppColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )

                Text(
                    text = "${"%.1f".format(Locale.US, temperature)} °C",
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                Slider(
                    value = temperature,
                    onValueChange = { temperature = it },
                    valueRange = 0f..50f,
                    enabled = !automaticMode
                )

                Spacer(Modifier.height(4.dp))

                // Humedad
                Text(
                    text = "Humedad",
                    color = AppColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )

                Text(
                    text = "${"%.1f".format(Locale.US, humidity)} %",
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                Slider(
                    value = humidity,
                    onValueChange = { humidity = it },
                    valueRange = 0f..100f,
                    enabled = !automaticMode
                )

                Spacer(Modifier.height(4.dp))

                // Luminosidad
                Text(
                    text = "Luminosidad",
                    color = AppColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )

                Text(
                    text = "${"%.1f".format(Locale.US, luminosity)} %",
                    color = AppColors.TextPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                Slider(
                    value = luminosity,
                    onValueChange = { luminosity = it },
                    valueRange = 0f..100f,
                    enabled = !automaticMode
                )

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = { publishMeasurements() },
                    enabled = !automaticMode,
                    modifier = Modifier.fillMaxWidth(),
                    colors = buttonColors
                ) {
                    Text(
                        text = "Enviar mediciones",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (automaticMode) {
                    Text(
                        text = "Desactiva la generación automática para editar los valores manualmente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )
                }
            }
        }

        // Mensajes del sistema
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = AppColors.SurfaceElevated
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Actividad del simulador",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary
                )

                Text(
                    text = lastMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.TextSecondary
                )
            }
        }
    }
}
