package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.core.designsystem.components.HelperText
import cl.smartsense.smartsenseiot.core.designsystem.components.KeyValueRow
import cl.smartsense.smartsenseiot.core.designsystem.components.LabeledSlider
import cl.smartsense.smartsenseiot.core.designsystem.components.PrimaryButton
import cl.smartsense.smartsenseiot.core.designsystem.components.ScreenScaffold
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.core.designsystem.components.SwitchRow
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import cl.smartsense.smartsenseiot.domain.model.TemperatureUnit
import cl.smartsense.smartsenseiot.domain.model.ThemePreference
import cl.smartsense.smartsenseiot.domain.model.formatTemperature
import cl.smartsense.smartsenseiot.feature.auth.AuthViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    onAboutClick: () -> Unit,
    onLogout: () -> Unit,
    iotViewModel: IoTViewModel,
    authViewModel: AuthViewModel
) {
    val settings by iotViewModel.settings.collectAsStateWithLifecycle()
    val configuration by iotViewModel.configuration.collectAsStateWithLifecycle()
    val pairingConfigured by iotViewModel.pairingConfigured.collectAsStateWithLifecycle()
    val expectedName by iotViewModel.expectedDeviceName.collectAsStateWithLifecycle()
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val unit = settings.temperatureUnit
    val status = AppColors.status

    // Borrador de reglas: se aplican al tocar "Guardar".
    var warning by remember { mutableFloatStateOf(configuration.warningTemperature) }
    var critical by remember { mutableFloatStateOf(configuration.criticalTemperature) }
    var humidity by remember { mutableFloatStateOf(configuration.humidityThreshold) }
    var light by remember { mutableFloatStateOf(configuration.luminosityThreshold) }
    var greenOn by remember { mutableStateOf(configuration.greenLedEnabled) }
    var redOn by remember { mutableStateOf(configuration.redLedEnabled) }
    var buzzerOn by remember { mutableStateOf(configuration.buzzerEnabled) }
    LaunchedEffect(configuration) {
        warning = configuration.warningTemperature
        critical = configuration.criticalTemperature
        humidity = configuration.humidityThreshold
        light = configuration.luminosityThreshold
        greenOn = configuration.greenLedEnabled
        redOn = configuration.redLedEnabled
        buzzerOn = configuration.buzzerEnabled
    }

    var alias by rememberSaveable(settings.deviceAlias) { mutableStateOf(settings.deviceAlias) }
    var confirmUnlink by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    ScreenScaffold(title = "Configuración", subtitle = "Personaliza la app y tu dispositivo", onBack = onBackClick) {

        // ------------------------------------------------------------ Apariencia
        SectionCard(title = "Apariencia", icon = Icons.Filled.Palette) {
            Text("Tema", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = listOf(ThemePreference.SYSTEM to "Sistema", ThemePreference.LIGHT to "Claro", ThemePreference.DARK to "Oscuro")
                options.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = settings.theme == value,
                        onClick = { iotViewModel.updateSettings { it.copy(theme = value) } },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size)
                    ) { Text(label) }
                }
            }
            Text("Unidad de temperatura", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                TemperatureUnit.entries.forEachIndexed { i, value ->
                    SegmentedButton(
                        selected = unit == value,
                        onClick = { iotViewModel.updateSettings { it.copy(temperatureUnit = value) } },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = TemperatureUnit.entries.size)
                    ) { Text(if (value == TemperatureUnit.CELSIUS) "Celsius (°C)" else "Fahrenheit (°F)") }
                }
            }
        }

        // ------------------------------------------------------------ Alertas y conexión
        SectionCard(title = "Alertas y conexión", icon = Icons.Filled.Notifications) {
            SwitchRow(
                title = "Avisarme si llega a nivel crítico",
                description = "Notificación en el teléfono mientras la app está abierta o en segundo plano.",
                checked = settings.criticalAlerts,
                onCheckedChange = { v -> iotViewModel.updateSettings { it.copy(criticalAlerts = v) } }
            )
            SwitchRow(
                title = "Conectar automáticamente",
                description = "Al abrir la app, se conecta sola con tu dispositivo.",
                checked = settings.autoConnect,
                onCheckedChange = { v -> iotViewModel.updateSettings { it.copy(autoConnect = v) } }
            )
        }

        // ------------------------------------------------------------ Reglas automáticas
        SectionCard(
            title = "Reglas automáticas",
            icon = Icons.AutoMirrored.Filled.Rule,
            subtitle = "El dispositivo las aplica incluso sin la app"
        ) {
            LabeledSlider(
                title = "Advertencia (LED rojo)",
                valueText = formatTemperature(warning, unit, 0),
                value = warning,
                range = 0f..60f,
                onValueChange = { warning = it.roundToInt().toFloat() },
                color = status.warning
            )
            LabeledSlider(
                title = "Crítico (buzzer)",
                valueText = formatTemperature(critical, unit, 0),
                value = critical,
                range = 0f..70f,
                onValueChange = { critical = it.roundToInt().toFloat() },
                color = status.critical
            )
            LabeledSlider(
                title = "Humedad alta desde",
                valueText = "${humidity.toInt()} %",
                value = humidity,
                range = 0f..100f,
                onValueChange = { humidity = it.roundToInt().toFloat() },
                color = status.humidity
            )
            LabeledSlider(
                title = "Poca luz bajo",
                valueText = "${light.toInt()} %",
                value = light,
                range = 0f..100f,
                onValueChange = { light = it.roundToInt().toFloat() },
                color = status.light
            )
            SwitchRow("Usar LED verde", greenOn, { greenOn = it })
            SwitchRow("Usar LED rojo", redOn, { redOn = it })
            SwitchRow("Usar buzzer", buzzerOn, { buzzerOn = it }, description = "Si lo apagas, el nivel crítico no sonará.")
            val draft = IoTConfiguration(warning, critical, humidity, light, greenOn, redOn, buzzerOn)
            draft.validate()?.let { HelperText(it, status.critical) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    val d = IoTConfiguration()
                    warning = d.warningTemperature; critical = d.criticalTemperature
                    humidity = d.humidityThreshold; light = d.luminosityThreshold
                    greenOn = true; redOn = true; buzzerOn = true
                }) { Text("Valores de fábrica") }
            }
            PrimaryButton(
                text = "Guardar reglas",
                enabled = draft.validate() == null && draft != configuration,
                onClick = { iotViewModel.saveConfiguration(draft) }
            )
        }

        // ------------------------------------------------------------ Dispositivo
        SectionCard(title = "Mi dispositivo", icon = Icons.Filled.Devices) {
            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it.take(30) },
                label = { Text("Nombre para mostrar (ej.: Dormitorio)") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            if (alias != settings.deviceAlias) {
                TextButton(onClick = { iotViewModel.updateSettings { it.copy(deviceAlias = alias) } }) { Text("Guardar nombre") }
            }
            if (pairingConfigured) {
                expectedName?.let { KeyValueRow("Nombre Bluetooth", it) }
                OutlinedButton(onClick = { confirmUnlink = true }) { Text("Desvincular este dispositivo") }
                HelperText("Úsalo si vas a regalar o vender el dispositivo: lo libera de tu cuenta.")
            } else {
                HelperText("Aún no hay un dispositivo vinculado.")
            }
        }

        // ------------------------------------------------------------ Cuenta
        SectionCard(title = "Cuenta", icon = Icons.Filled.Person) {
            authState.userName?.let { KeyValueRow("Nombre", it) }
            authViewModel.currentEmail()?.let { KeyValueRow("Correo", it) }
            OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
                androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Text("  Cerrar sesión")
            }
            TextButton(onClick = { showDelete = true }) {
                androidx.compose.material3.Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = status.critical)
                Text("  Eliminar mi cuenta y mis datos", color = status.critical)
            }
        }

        SectionCard(title = "Acerca de, términos y privacidad", icon = Icons.Filled.Info, onClick = onAboutClick)
    }

    if (confirmUnlink) {
        AlertDialog(
            onDismissRequest = { confirmUnlink = false },
            title = { Text("¿Desvincular el dispositivo?") },
            text = { Text("Se borrará el código de este teléfono y el dispositivo quedará libre para otra cuenta. Su historial en la nube se conserva mientras tu cuenta exista.") },
            confirmButton = {
                TextButton(onClick = { iotViewModel.forgetPairing(); confirmUnlink = false }) { Text("Desvincular") }
            },
            dismissButton = { TextButton(onClick = { confirmUnlink = false }) { Text("Cancelar") } }
        )
    }

    if (showDelete) {
        DeleteAccountDialog(
            onDismiss = { showDelete = false },
            iotViewModel = iotViewModel,
            authViewModel = authViewModel,
            onDeleted = {
                // La sesión ya se cerró: la navegación vuelve sola al inicio de sesión.
                showDelete = false
                iotViewModel.onLogout()
            }
        )
    }
}

/** Eliminación definitiva: contraseña → borrar datos (nube y teléfono) → borrar cuenta. */
@Composable
private fun DeleteAccountDialog(
    onDismiss: () -> Unit,
    iotViewModel: IoTViewModel,
    authViewModel: AuthViewModel,
    onDeleted: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val status = AppColors.status

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Eliminar cuenta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Se borrarán para siempre tu cuenta, tu historial, tus reglas y la vinculación del dispositivo. No se puede deshacer.")
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(128); error = null },
                    label = { Text("Tu contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !working
                )
                error?.let { Text(it, color = status.critical, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotBlank() && !working,
                onClick = {
                    working = true
                    authViewModel.confirmPassword(password) { authError ->
                        if (authError != null) {
                            working = false
                            error = authError
                            return@confirmPassword
                        }
                        iotViewModel.deleteAccountData { dataError ->
                            if (dataError != null) {
                                working = false
                                error = dataError
                                return@deleteAccountData
                            }
                            authViewModel.deleteAccount { accountError ->
                                working = false
                                if (accountError != null) error = accountError else onDeleted()
                            }
                        }
                    }
                }
            ) { Text(if (working) "Eliminando..." else "Eliminar", color = status.critical) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text("Cancelar") } }
    )
}
