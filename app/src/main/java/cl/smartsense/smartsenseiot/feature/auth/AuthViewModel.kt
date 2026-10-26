
package cl.smartsense.smartsenseiot.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.smartsense.smartsenseiot.data.repository.FirebaseAuthRepository
import cl.smartsense.smartsenseiot.domain.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AuthViewModel(
    private val authRepository: AuthRepository = FirebaseAuthRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun onEmailChange(email: String) {
        _uiState.update {
            it.copy(email = email, errorMessage = null)
        }
    }

    fun onPasswordChange(password: String) {
        _uiState.update {
            it.copy(password = password, errorMessage = null)
        }
    }

    fun onLoginClick() {
        val state = _uiState.value

        when {
            state.email.isBlank() -> {
                setError("Ingresa tu correo electrónico.")
            }

            !state.email.contains("@") ||
                    !state.email.substringAfter("@").contains(".") -> {
                setError("Ingresa un correo electrónico válido.")
            }

            state.password.isBlank() -> {
                setError("Ingresa tu contraseña.")
            }

            else -> signIn(state.email, state.password)
        }
    }

    private fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null
                )
            }

            try {
                authRepository.signIn(email, password)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoggedIn = true
                    )
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "No se pudo iniciar sesión. Revisa tus credenciales e inténtalo nuevamente."
                    )
                }
            }
        }
    }

    private fun setError(message: String) {
        _uiState.update {
            it.copy(errorMessage = message)
        }
    }




    fun logout() {
        viewModelScope.launch {
            try {
                authRepository.signOut()

                _uiState.update {
                    it.copy(
                        email = "",
                        password = "",
                        isLoading = false,
                        errorMessage = null,
                        isLoggedIn = false
                    )
                }
            } catch (exception: Exception) {
                setError("No se pudo cerrar la sesión.")
            }
        }
    }

}
