package cl.smartsense.smartsenseiot

import cl.smartsense.smartsenseiot.domain.auth.CredentialPolicy
import cl.smartsense.smartsenseiot.domain.auth.LoginThrottle
import cl.smartsense.smartsenseiot.domain.model.IoTConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialPolicyTest {

    @Test
    fun weakPasswords_areRejected() {
        assertNotNull(CredentialPolicy.validateNewPassword("abc123", "abc123", "a@b.cl"))
        assertNotNull(CredentialPolicy.validateNewPassword("sololetrasAA", "sololetrasAA", "a@b.cl"))
        assertNotNull(CredentialPolicy.validateNewPassword("minuscula12", "minuscula12", "a@b.cl"))
        assertNotNull(CredentialPolicy.validateNewPassword("Pablo2026xx", "Pablo2026xx", "pablo@correo.cl"))
        assertNotNull(CredentialPolicy.validateNewPassword("Segura2026", "Distinta2026", "a@b.cl"))
    }

    @Test
    fun strongPassword_isAccepted() {
        assertNull(CredentialPolicy.validateNewPassword("Segura2026", "Segura2026", "usuario@correo.cl"))
    }

    @Test
    fun emailValidation() {
        assertNull(CredentialPolicy.validateEmail("persona@dominio.cl"))
        assertNotNull(CredentialPolicy.validateEmail("persona@dominio"))
        assertNotNull(CredentialPolicy.validateEmail(""))
    }

    @Test
    fun loginThrottle_locksAfterFiveFailures() {
        val throttle = LoginThrottle()
        repeat(4) { throttle.onFailure(0L) }
        assertEquals(0L, throttle.secondsLocked(0L))
        throttle.onFailure(0L)
        assertEquals(30L, throttle.secondsLocked(0L))
        assertEquals(0L, throttle.secondsLocked(30_000L))
    }

    @Test
    fun configurationValidation() {
        assertNull(IoTConfiguration().validate())
        assertNotNull(IoTConfiguration(warningTemperature = 35f, criticalTemperature = 30f).validate())
        assertNotNull(IoTConfiguration(humidityThreshold = 120f).validate())
        assertTrue(IoTConfiguration(greenLedEnabled = false).enabledBits() == 0x06)
    }
}
