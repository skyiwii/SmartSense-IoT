package cl.smartsense.smartsenseiot.domain.auth

/**
 * Política de credenciales (ISO/IEC 27001 A.5.17 "Información de autenticación").
 * Sin dependencias de Android para poder probarse en la JVM.
 */
object CredentialPolicy {

    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_FAILED_LOGINS = 5
    const val LOGIN_LOCK_MILLIS = 30_000L

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validateEmail(email: String): String? = when {
        email.isBlank() -> "Ingresa tu correo electrónico."
        email.length > 254 || !EMAIL_REGEX.matches(email.trim()) -> "Ingresa un correo electrónico válido."
        else -> null
    }

    fun validateName(name: String): String? = when {
        name.isBlank() -> "Ingresa tu nombre."
        name.trim().length > 60 -> "El nombre no puede superar 60 caracteres."
        else -> null
    }

    /** Contraseña robusta: largo mínimo y combinación de letras, números y mayúsculas. */
    fun validateNewPassword(password: String, confirmation: String, email: String): String? = when {
        password.length < MIN_PASSWORD_LENGTH ->
            "La contraseña debe tener al menos $MIN_PASSWORD_LENGTH caracteres."
        password.length > 128 -> "La contraseña es demasiado larga."
        password.none { it.isDigit() } || password.none { it.isLetter() } ->
            "La contraseña debe combinar letras y números."
        password.none { it.isUpperCase() } || password.none { it.isLowerCase() } ->
            "La contraseña debe incluir mayúsculas y minúsculas."
        email.substringBefore("@").length >= 4 && password.contains(email.substringBefore("@"), ignoreCase = true) ->
            "La contraseña no debe contener tu correo."
        password != confirmation -> "Las contraseñas no coinciden."
        else -> null
    }
}

/** Limita los intentos de inicio de sesión para dificultar ataques de fuerza bruta. */
class LoginThrottle(
    private val maxFailures: Int = CredentialPolicy.MAX_FAILED_LOGINS,
    private val lockMillis: Long = CredentialPolicy.LOGIN_LOCK_MILLIS
) {
    private var failures = 0
    private var lockedUntil = 0L

    /** Segundos restantes de bloqueo, o 0 si se puede intentar. */
    fun secondsLocked(now: Long): Long = if (now < lockedUntil) (lockedUntil - now + 999) / 1000 else 0

    fun onFailure(now: Long) {
        failures++
        if (failures >= maxFailures) {
            failures = 0
            lockedUntil = now + lockMillis
        }
    }

    fun onSuccess() {
        failures = 0
        lockedUntil = 0
    }
}
