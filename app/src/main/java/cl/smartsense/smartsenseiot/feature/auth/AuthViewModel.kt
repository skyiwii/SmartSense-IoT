package cl.smartsense.smartsenseiot.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.repository.FirebaseAuthRepository
import cl.smartsense.smartsenseiot.domain.auth.CredentialPolicy
import cl.smartsense.smartsenseiot.domain.auth.LoginThrottle
import cl.smartsense.smartsenseiot.domain.repository.AuthRepository
import cl.smartsense.smartsenseiot.domain.repository.EmailNotVerifiedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AuthViewModel(
    private val authRepository: AuthRepository = FirebaseAuthRepository(),
    private val clock: () -> Long = System::currentTimeMillis
) : ViewModel() {

    private val throttle = LoginThrottle()
    private var lastEmailSentAt = 0L

    // Solo se entra directamente si hay una sesión válida CON correo verificado.
    private val _uiState = MutableStateFlow(AuthUiState(isLoggedIn = authRepository.currentUserId() != null))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        // Una sesión antigua sin verificar (versiones previas de la app) se cierra.
        if (authRepository.currentUserId() == null) {
            viewModelScope.launch { runCatching { authRepository.signOut() } }
        } else {
            loadUserName()
        }
    }

    private fun loadUserName() {
        viewModelScope.launch {
            val name = try {
                authRepository.currentUserName()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _uiState.update { it.copy(userName = name?.trim()?.take(40)) }
        }
    }

    fun currentEmail(): String? = authRepository.currentUserEmail()

    /**
     * Eliminación de cuenta en dos pasos: [confirmPassword] confirma la identidad;
     * luego se borran los datos (IoTViewModel) y por último [deleteAccount] borra la cuenta.
     */
    fun confirmPassword(password: String, onResult: (String?) -> Unit) {
        if (password.isBlank()) return onResult("Ingresa tu contraseña.")
        viewModelScope.launch {
            val error = try {
                authRepository.reauthenticate(password)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "Reautenticación fallida", e)
                "La contraseña no es correcta."
            }
            onResult(error)
        }
    }

    fun deleteAccount(onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val error = try {
                authRepository.deleteCurrentUser()
                authRepository.signOut()
                _uiState.value = AuthUiState(infoMessage = "Tu cuenta y todos sus datos fueron eliminados.")
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo eliminar la cuenta", e)
                "Tus datos se borraron, pero no se pudo cerrar la cuenta. Inicia sesión e inténtalo de nuevo."
            }
            onResult(error)
        }
    }

    fun onEmailChange(email: String) {
        _uiState.update {
            it.copy(email = email.take(254), errorMessage = null, needsEmailVerification = false)
        }
    }

    fun onPasswordChange(password: String) {
        _uiState.update { it.copy(password = password.take(128), errorMessage = null) }
    }

    fun onLoginClick() {
        val state = _uiState.value
        if (state.isLoading) return

        val locked = throttle.secondsLocked(clock())
        if (locked > 0) {
            setError("Demasiados intentos fallidos. Espera $locked s antes de volver a intentarlo.")
            return
        }

        CredentialPolicy.validateEmail(state.email)?.let { setError(it); return }
        if (state.password.isBlank()) {
            setError("Ingresa tu contraseña.")
            return
        }
        signIn(state.email.trim(), state.password)
    }

    private fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            try {
                authRepository.signIn(email, password)
                throttle.onSuccess()
                // La contraseña no se conserva en memoria después de usarla.
                _uiState.update {
                    it.copy(isLoading = false, isLoggedIn = true, password = "", needsEmailVerification = false)
                }
                loadUserName()
            } catch (e: CancellationException) {
                throw e
            } catch (e: EmailNotVerifiedException) {
                throttle.onSuccess() // la contraseña era correcta
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        needsEmailVerification = true,
                        errorMessage = "Debes verificar tu correo antes de entrar. Abre el enlace que te enviamos " +
                                "(revisa también Spam) y vuelve a iniciar sesión."
                    )
                }
            } catch (e: Exception) {
                SecureLog.w(TAG, "Inicio de sesión fallido", e)
                throttle.onFailure(clock())
                // Mensaje genérico: no revela si el correo existe (evita enumeración de cuentas).
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        password = "",
                        errorMessage = "No se pudo iniciar sesión. Revisa tus credenciales e inténtalo nuevamente."
                    )
                }
            }
        }
    }

    /** Reenvía el correo de verificación usando el correo y la contraseña ya ingresados. */
    fun onResendVerificationClick() {
        val state = _uiState.value
        if (state.isLoading || state.password.isBlank()) return
        val wait = cooldownSeconds()
        if (wait > 0) {
            setError("Espera $wait s antes de pedir otro correo.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                authRepository.resendVerificationEmail(state.email.trim(), state.password)
                lastEmailSentAt = clock()
                _uiState.update {
                    it.copy(isLoading = false, infoMessage = "Te enviamos un nuevo correo de verificación a ${state.email.trim()}.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "No se pudo reenviar la verificación", e)
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "No se pudo enviar el correo. Inténtalo más tarde.")
                }
            }
        }
    }

    /** Envía el enlace para restablecer la contraseña. */
    fun onForgotPasswordClick() {
        val state = _uiState.value
        if (state.isLoading) return
        CredentialPolicy.validateEmail(state.email)?.let {
            setError("Escribe tu correo arriba para enviarte el enlace de recuperación.")
            return
        }
        val wait = cooldownSeconds()
        if (wait > 0) {
            setError("Espera $wait s antes de pedir otro correo.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                authRepository.sendPasswordReset(state.email.trim())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "Restablecimiento no enviado", e)
            }
            lastEmailSentAt = clock()
            // Mismo mensaje exista o no la cuenta (evita enumeración).
            _uiState.update {
                it.copy(
                    isLoading = false,
                    infoMessage = "Si el correo está registrado, recibirás un enlace para crear una nueva contraseña."
                )
            }
        }
    }

    /** Tras registrarse: la cuenta queda creada pero sin sesión hasta verificar el correo. */
    fun onRegistered(email: String) {
        lastEmailSentAt = clock()
        _uiState.value = AuthUiState(
            email = email,
            infoMessage = "Cuenta creada. Te enviamos un correo de verificación a $email. " +
                    "Ábrelo, confirma tu cuenta y luego inicia sesión."
        )
    }

    fun logout() {
        viewModelScope.launch {
            try {
                authRepository.signOut()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "Error al cerrar sesión", e)
            }
            _uiState.value = AuthUiState()
        }
    }

    private fun cooldownSeconds(): Long {
        val elapsed = clock() - lastEmailSentAt
        return if (elapsed < EMAIL_COOLDOWN_MILLIS) (EMAIL_COOLDOWN_MILLIS - elapsed + 999) / 1000 else 0
    }

    private fun setError(message: String) {
        _uiState.update { it.copy(errorMessage = message, infoMessage = null) }
    }

    companion object {
        private const val TAG = "AuthViewModel"
        private const val EMAIL_COOLDOWN_MILLIS = 60_000L
    }
}
