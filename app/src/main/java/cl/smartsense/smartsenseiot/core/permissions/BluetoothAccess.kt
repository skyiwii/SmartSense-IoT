package cl.smartsense.smartsenseiot.core.permissions

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** Rol Bluetooth de la app: central (busca y se conecta al dispositivo IoT). */
enum class BluetoothRole { CENTRAL }

/**
 * Permisos mínimos según la versión de Android (principio de mínimo privilegio):
 * - Android 12+: BLUETOOTH_SCAN (sin ubicación) y BLUETOOTH_CONNECT.
 * - Android 6–11: la búsqueda BLE exige ubicación precisa (requisito del sistema).
 */
fun requiredBluetoothPermissions(role: BluetoothRole): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        when (role) {
            BluetoothRole.CENTRAL -> arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        }
    } else {
        when (role) {
            BluetoothRole.CENTRAL -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

fun hasBluetoothPermissions(context: Context, role: BluetoothRole): Boolean =
    requiredBluetoothPermissions(role).all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

fun isBluetoothEnabled(context: Context): Boolean =
    context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

fun isBluetoothAvailable(context: Context): Boolean =
    context.getSystemService(BluetoothManager::class.java)?.adapter != null

/**
 * Devuelve una acción que: 1) pide los permisos que falten, 2) pide activar
 * Bluetooth si está apagado y 3) llama a [onReady]. Si algo falla, llama a [onDenied].
 */
@Composable
fun rememberBluetoothAccess(
    role: BluetoothRole,
    onReady: () -> Unit,
    onDenied: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val ready by rememberUpdatedState(onReady)
    val denied by rememberUpdatedState(onDenied)

    val enableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (isBluetoothEnabled(context)) ready() else denied("Bluetooth sigue desactivado.")
    }

    val ensureEnabled: () -> Unit = {
        when {
            !isBluetoothAvailable(context) -> denied("Este teléfono no tiene Bluetooth.")
            isBluetoothEnabled(context) -> ready()
            else -> try {
                enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } catch (_: SecurityException) {
                denied("No se pudo solicitar la activación de Bluetooth.")
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasBluetoothPermissions(context, role)) {
            ensureEnabled()
        } else {
            denied("Sin los permisos de Bluetooth no es posible comunicarse con el dispositivo.")
        }
    }

    return {
        if (hasBluetoothPermissions(context, role)) {
            ensureEnabled()
        } else {
            permissionLauncher.launch(requiredBluetoothPermissions(role))
        }
    }
}
