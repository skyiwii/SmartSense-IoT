package cl.smartsense.smartsenseiot.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colores de estado (no dependen de la marca): bien, advertencia, crítico, información. */
@Immutable
data class StatusColors(
    val good: Color,
    val onGood: Color,
    val goodContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val critical: Color,
    val criticalContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val temperature: Color,
    val humidity: Color,
    val light: Color
)

internal val LightStatusColors = StatusColors(
    good = Color(0xFF16A34A),
    onGood = Color.White,
    goodContainer = Color(0xFFDCFCE7),
    warning = Color(0xFFD97706),
    warningContainer = Color(0xFFFEF3C7),
    critical = Color(0xFFDC2626),
    criticalContainer = Color(0xFFFEE2E2),
    info = Color(0xFF2563EB),
    infoContainer = Color(0xFFDBEAFE),
    temperature = Color(0xFFEA580C),
    humidity = Color(0xFF0284C7),
    light = Color(0xFFCA8A04)
)

internal val DarkStatusColors = StatusColors(
    good = Color(0xFF4ADE80),
    onGood = Color(0xFF052E16),
    goodContainer = Color(0xFF14361F),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF3B2A0B),
    critical = Color(0xFFF87171),
    criticalContainer = Color(0xFF3F1616),
    info = Color(0xFF60A5FA),
    infoContainer = Color(0xFF172A4A),
    temperature = Color(0xFFFB923C),
    humidity = Color(0xFF38BDF8),
    light = Color(0xFFFACC15)
)

val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }

/**
 * Acceso corto a los colores del tema activo (claro u oscuro).
 * Solo se puede usar dentro de funciones @Composable.
 */
object AppColors {
    val status: StatusColors
        @Composable @ReadOnlyComposable get() = LocalStatusColors.current

    val Background: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background
    val Surface: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface
    val SurfaceElevated: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceVariant
    val Primary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val Error: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.error
    val Success: Color
        @Composable @ReadOnlyComposable get() = LocalStatusColors.current.good
}
