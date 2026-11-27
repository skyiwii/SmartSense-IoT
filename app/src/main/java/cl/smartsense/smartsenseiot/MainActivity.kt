package cl.smartsense.smartsenseiot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import cl.smartsense.smartsenseiot.app.SmartSenseNavHost
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.core.designsystem.theme.SmartSenseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            SmartSenseTheme {
                // Respeta barras del sistema y recortes de pantalla en Android 15+ (edge-to-edge obligatorio).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AppColors.Background)
                        .safeDrawingPadding()
                ) {
                    SmartSenseNavHost()
                }
            }
        }
    }
}
