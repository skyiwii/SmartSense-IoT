package cl.smartsense.smartsenseiot

import cl.smartsense.smartsenseiot.domain.model.MeasurementRecord
import cl.smartsense.smartsenseiot.domain.model.TemperatureUnit
import org.junit.Assert.assertEquals
import org.junit.Test

/** Preferencias del usuario y modelo de historial compartido con el firmware. */
class AppSettingsTest {

    @Test
    fun fahrenheitConversion_roundTrips() {
        assertEquals(95f, TemperatureUnit.FAHRENHEIT.fromCelsius(35f), 0.01f)
        assertEquals(35f, TemperatureUnit.FAHRENHEIT.toCelsius(95f), 0.01f)
        assertEquals(21.5f, TemperatureUnit.CELSIUS.fromCelsius(21.5f), 0.0f)
    }

    @Test
    fun historyDocumentId_isTheFiveMinuteBucket_likeTheFirmware() {
        // App y dispositivo escriben el mismo documento para el mismo intervalo de 5 min:
        // reintentar o subir desde ambos lados no duplica mediciones.
        val t = 1_765_000_123_456L
        val record = MeasurementRecord("u", "d", t, 20f, 50f, 40f)
        assertEquals((t / 300_000L).toString(), record.documentId)
        val sameBucket = record.copy(timestamp = (t / 300_000L) * 300_000L + 299_999L)
        assertEquals(record.documentId, sameBucket.documentId)
    }
}
