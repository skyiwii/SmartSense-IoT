
package cl.smartsense.smartsenseiot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import cl.smartsense.smartsenseiot.app.SmartSenseNavHost
import cl.smartsense.smartsenseiot.core.designsystem.theme.SmartSenseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SmartSenseTheme {
                SmartSenseNavHost()
            }
        }
    }
}
