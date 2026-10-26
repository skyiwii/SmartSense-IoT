
package cl.smartsense.smartsenseiot.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SmartSenseColorScheme = darkColorScheme(
    primary = AppColors.Primary,
    onPrimary = AppColors.Background,
    background = AppColors.Background,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.Surface,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.SurfaceElevated,
    onSurfaceVariant = AppColors.TextSecondary,
    error = AppColors.Error
)

@Composable
fun SmartSenseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SmartSenseColorScheme,
        content = content
    )
}
