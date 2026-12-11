package cl.smartsense.smartsenseiot.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cl.smartsense.smartsenseiot.MainActivity
import cl.smartsense.smartsenseiot.R

/**
 * Alertas locales del teléfono cuando el dispositivo entra en estado crítico.
 * El texto no incluye datos personales ni valores exactos en la pantalla de bloqueo
 * (visibilidad PRIVATE: en pantalla bloqueada solo se ve "SmartSense").
 */
class AlertNotifier(context: Context) {

    private val appContext = context.applicationContext

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alertas del dispositivo",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Avisos cuando la temperatura llega al nivel crítico configurado."
            }
            appContext.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    fun showCritical(deviceName: String) {
        if (!canNotify()) return
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            appContext, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_smartsense)
            .setContentTitle("Alerta crítica en $deviceName")
            .setContentText("La temperatura superó el nivel crítico. Revisa el ambiente.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permiso revocado mientras la app estaba abierta.
        }
    }

    companion object {
        private const val CHANNEL_ID = "smartsense_alerts"
        private const val NOTIFICATION_ID = 1001
    }
}
