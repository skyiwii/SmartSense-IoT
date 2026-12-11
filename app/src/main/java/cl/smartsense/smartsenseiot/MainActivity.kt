package cl.smartsense.smartsenseiot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.app.SmartSenseNavHost
import cl.smartsense.smartsenseiot.core.designsystem.theme.SmartSenseTheme
import cl.smartsense.smartsenseiot.data.local.SettingsStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val settings by SettingsStore.settings.collectAsStateWithLifecycle()
            SmartSenseTheme(preference = settings.theme) {
                // Respeta barras del sistema y recortes de pantalla (edge-to-edge obligatorio en Android 15+).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .safeDrawingPadding()
                ) {
                    SmartSenseNavHost()
                }
            }
        }
    }
}
