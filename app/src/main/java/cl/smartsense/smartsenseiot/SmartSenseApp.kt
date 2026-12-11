package cl.smartsense.smartsenseiot

import android.app.Application
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.local.SettingsStore
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings

class SmartSenseApp : Application() {

    override fun onCreate() {
        super.onCreate()
        SecureLog.init(this)
        SettingsStore.init(this)
        configureFirestore()
    }

    /**
     * Firestore guarda por defecto una caché en disco sin cifrar. Se usa solo caché en
     * memoria: los datos pendientes viven en EncryptedMeasurementStore (cifrado con Keystore).
     * Debe llamarse antes de cualquier otra operación de Firestore.
     */
    private fun configureFirestore() {
        try {
            FirebaseFirestore.getInstance().firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
        } catch (e: IllegalStateException) {
            SecureLog.w("SmartSenseApp", "Firestore ya estaba inicializado", e)
        }
    }
}
