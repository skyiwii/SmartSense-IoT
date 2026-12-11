package cl.smartsense.smartsenseiot.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.smartsense.smartsenseiot.core.logging.SecureLog
import cl.smartsense.smartsenseiot.data.repository.FirebaseAuthRepository
import cl.smartsense.smartsenseiot.domain.auth.CredentialPolicy
import cl.smartsense.smartsenseiot.domain.legal.LegalTexts
import cl.smartsense.smartsenseiot.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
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

    fun onNameChange(value: String) = _uiState.update { it.copy(name = value.take(60), errorMessage = null) }

    fun onEmailChange(value: String) = _uiState.update { it.copy(email = value.take(254), errorMessage = null) }

    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value.take(128), errorMessage = null) }

    fun onConfirmPasswordChange(value: String) =
        _uiState.update { it.copy(confirmPassword = value.take(128), errorMessage = null) }

    fun onAcceptTermsChange(accepted: Boolean) =
        _uiState.update { it.copy(acceptedTerms = accepted, errorMessage = null) }

    fun onRegisterClick() {
        val state = _uiState.value
        if (state.isLoading) return

        val error = CredentialPolicy.validateName(state.name)
            ?: CredentialPolicy.validateEmail(state.email)
            ?: CredentialPolicy.validateNewPassword(state.password, state.confirmPassword, state.email)
            ?: if (!state.acceptedTerms) "Debes aceptar los Términos de uso y la Política de privacidad." else null

        if (error != null) {
            _uiState.update { it.copy(errorMessage = error) }
            return
        }
        register(state.name.trim(), state.email.trim(), state.password)
    }

    private fun register(name: String, email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                authRepository.register(name, email, password, LegalTexts.TERMS_VERSION)
                _uiState.update {
                    it.copy(isLoading = false, isRegistered = true, password = "", confirmPassword = "")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLog.w(TAG, "Registro fallido", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        password = "",
                        confirmPassword = "",
                        errorMessage = "No se pudo completar el registro. Comprueba la conexión e inténtalo nuevamente."
                    )
                }
            }
        }
    }

    companion object {
        private const val TAG = "RegisterViewModel"
    }
}
