package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import cl.smartsense.smartsenseiot.BuildConfig
import cl.smartsense.smartsenseiot.core.designsystem.components.HelperText
import cl.smartsense.smartsenseiot.core.designsystem.components.KeyValueRow
import cl.smartsense.smartsenseiot.core.designsystem.components.ScreenScaffold
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.domain.legal.LegalTexts
import cl.smartsense.smartsenseiot.feature.auth.TermsDialog

/** Acerca de: qué hace la app (lectura de datos), seguridad, términos y versión. */
@Composable
fun AboutScreen(onBackClick: () -> Unit) {
    var showTerms by remember { mutableStateOf(false) }

    ScreenScaffold(title = "Acerca de SmartSense", subtitle = "Qué hace la app y cómo cuida tus datos", onBack = onBackClick) {
        SectionCard(title = "Una app de lectura", icon = Icons.Filled.Info) {
            Text(LegalTexts.DATA_READING_NOTICE, style = MaterialTheme.typography.bodyMedium)
            HelperText(
                "La app no mide nada por sí misma: recibe, muestra y guarda lo que mide tu dispositivo, " +
                    "y te permite ajustar sus reglas y probar sus indicadores."
            )
        }

        SectionCard(title = "Cómo llegan los datos", icon = Icons.Filled.SettingsInputAntenna) {
            Text(
                "• Cerca del dispositivo: Bluetooth Low Energy con autenticación mutua y cifrado AES-128 + HMAC-SHA256.\n" +
                    "• Lejos del dispositivo: el dispositivo sube sus mediciones por WiFi (HTTPS) cada 5 minutos.\n" +
                    "• Si se corta la conexión, la app y el dispositivo reintentan solos, sin límite.\n" +
                    "• Sin internet, las mediciones se guardan cifradas y se suben después.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        SectionCard(title = "Seguridad", icon = Icons.Filled.Security) {
            Text(
                "• Cuenta con correo verificado; solo tú ves los datos de tu dispositivo.\n" +
                    "• El código de la caja nunca sale del teléfono y se guarda cifrado (Android Keystore).\n" +
                    "• Un dispositivo solo puede estar vinculado a una cuenta.\n" +
                    "• Puedes exportar o eliminar todos tus datos cuando quieras.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        SectionCard(title = LegalTexts.TERMS_TITLE, icon = Icons.Filled.Description) {
            HelperText("Versión ${LegalTexts.TERMS_VERSION}")
            OutlinedButton(onClick = { showTerms = true }) { Text("Leer términos y privacidad") }
        }

        SectionCard {
            KeyValueRow("Versión de la app", BuildConfig.VERSION_NAME)
            KeyValueRow("Hardware compatible", "Arduino UNO R4 WiFi + DHT21 + LDR")
            HelperText("Proyecto SmartSense IoT · TI3042")
        }
    }

    if (showTerms) TermsDialog(onDismiss = { showTerms = false })
}
