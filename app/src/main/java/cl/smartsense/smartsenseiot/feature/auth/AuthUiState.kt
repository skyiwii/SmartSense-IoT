package cl.smartsense.smartsenseiot.feature.auth

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** Mensajes informativos (correo enviado, cuenta creada...). */
    val infoMessage: String? = null,
    /** La contraseña era correcta pero falta verificar el correo: se ofrece reenviarlo. */
    val needsEmailVerification: Boolean = false,
    val isLoggedIn: Boolean = false,
    /** Nombre para el saludo "Bienvenido, ...". */
    val userName: String? = null
)
