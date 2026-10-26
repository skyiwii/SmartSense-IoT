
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

class RegisterViewModel(
    private val authRepository: AuthRepository = FirebaseAuthRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(RegisterUiState())
    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    fun onNameChange(value: String) {
        _uiState.update {
            it.copy(name = value, errorMessage = null)
        }
    }

    fun onEmailChange(value: String) {
        _uiState.update {
            it.copy(email = value, errorMessage = null)
        }
    }

    fun onPasswordChange(value: String) {
        _uiState.update {
            it.copy(password = value, errorMessage = null)
        }
    }

    fun onConfirmPasswordChange(value: String) {
        _uiState.update {
            it.copy(confirmPassword = value, errorMessage = null)
        }
    }

    fun onRegisterClick() {
        val state = _uiState.value

        when {
            state.name.isBlank() ->
                setError("Ingresa tu nombre.")

            state.email.isBlank() ||
                    !state.email.contains("@") ||
                    !state.email.substringAfter("@").contains(".") ->
                setError("Ingresa un correo electrónico válido.")

            state.password.length < 6 ->
                setError("La contraseña debe tener al menos 6 caracteres.")

            state.password != state.confirmPassword ->
                setError("Las contraseñas no coinciden.")

            else -> register(state.name, state.email, state.password)
        }
    }

    private fun register(
        name: String,
        email: String,
        password: String
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, errorMessage = null)
            }

            try {
                authRepository.register(name, email, password)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRegistered = true
                    )
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "No se pudo completar el registro. Comprueba la conexión e inténtalo nuevamente."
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
}
