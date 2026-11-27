package cl.smartsense.smartsenseiot.domain.repository

/** La cuenta existe y la contraseña es correcta, pero el correo aún no fue verificado. */
class EmailNotVerifiedException : Exception("Correo no verificado")

interface AuthRepository {
    /** Inicia sesión solo si el correo está verificado; si no, lanza [EmailNotVerifiedException]. */
    suspend fun signIn(email: String, password: String)

    /** Crea la cuenta, envía el correo de verificación y deja la sesión CERRADA hasta verificar. */
    suspend fun register(name: String, email: String, password: String)

    /** Reenvía el correo de verificación (requiere las credenciales de la cuenta). */
    suspend fun resendVerificationEmail(email: String, password: String)

    /** Envía el enlace para restablecer la contraseña. */
    suspend fun sendPasswordReset(email: String)

    suspend fun signOut()

    /** UID del usuario con sesión activa Y correo verificado, o null. */
    fun currentUserId(): String?
}
