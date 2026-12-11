package cl.smartsense.smartsenseiot.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.smartsense.smartsenseiot.core.designsystem.components.InfoBanner
import cl.smartsense.smartsenseiot.core.designsystem.components.PrimaryButton
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors

@Composable
fun LoginScreen(
    onRegisterClick: () -> Unit = {},
    authViewModel: AuthViewModel = viewModel()
) {
    // Todo acceso a datos requiere una cuenta con correo verificado (ISO/IEC 27001 A.8.5).
    val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val status = AppColors.status

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BrandHeader(
            title = "SmartSense IoT",
            subtitle = "Monitorea la temperatura, la humedad y la luz de tu espacio desde el teléfono."
        )

        Spacer(Modifier.height(28.dp))

        Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Inicia sesión", style = MaterialTheme.typography.titleLarge)

                AuthTextField(
                    value = uiState.email,
                    onValueChange = authViewModel::onEmailChange,
                    label = "Correo electrónico",
                    icon = Icons.Filled.Email,
                    keyboardType = KeyboardType.Email,
                    enabled = !uiState.isLoading
                )
                PasswordField(
                    value = uiState.password,
                    onValueChange = authViewModel::onPasswordChange,
                    label = "Contraseña",
                    icon = Icons.Filled.Lock,
                    imeAction = ImeAction.Done,
                    onDone = authViewModel::onLoginClick,
                    enabled = !uiState.isLoading
                )

                uiState.errorMessage?.let {
                    InfoBanner(it, Icons.Filled.ErrorOutline, status.critical, status.criticalContainer)
                }
                uiState.infoMessage?.let {
                    InfoBanner(it, Icons.Filled.Info, status.info, status.infoContainer)
                }
                if (uiState.needsEmailVerification) {
                    InfoBanner(
                        text = "¿No te llegó el correo de verificación?",
                        icon = Icons.Filled.MarkEmailRead,
                        color = status.warning,
                        container = status.warningContainer,
                        actionLabel = "Reenviar",
                        onAction = authViewModel::onResendVerificationClick
                    )
                }

                PrimaryButton(
                    text = "Entrar",
                    onClick = authViewModel::onLoginClick,
                    loading = uiState.isLoading
                )

                TextButton(
                    onClick = authViewModel::onForgotPasswordClick,
                    enabled = !uiState.isLoading,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("¿Olvidaste tu contraseña?")
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("¿Primera vez aquí?", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onRegisterClick, enabled = !uiState.isLoading) {
                Text("Crea tu cuenta")
            }
        }
    }
}
