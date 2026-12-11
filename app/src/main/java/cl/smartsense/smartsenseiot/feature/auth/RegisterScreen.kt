package cl.smartsense.smartsenseiot.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.smartsense.smartsenseiot.core.designsystem.components.HelperText
import cl.smartsense.smartsenseiot.core.designsystem.components.InfoBanner
import cl.smartsense.smartsenseiot.core.designsystem.components.PrimaryButton
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.legal.LegalTexts

@Composable
fun RegisterScreen(
    onBackClick: () -> Unit = {},
    onLoginClick: () -> Unit = {},
    registerViewModel: RegisterViewModel = viewModel()
) {
    val uiState by registerViewModel.uiState.collectAsStateWithLifecycle()
    var showTerms by rememberSaveable { mutableStateOf(false) }
    val status = AppColors.status

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
        }

        BrandHeader(
            title = "Crea tu cuenta",
            subtitle = "Con tu cuenta podrás ver tu dispositivo SmartSense desde cualquier lugar."
        )

        Spacer(Modifier.height(20.dp))

        Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AuthTextField(
                    value = uiState.name,
                    onValueChange = registerViewModel::onNameChange,
                    label = "Nombre",
                    icon = Icons.Filled.Person,
                    enabled = !uiState.isLoading
                )
                AuthTextField(
                    value = uiState.email,
                    onValueChange = registerViewModel::onEmailChange,
                    label = "Correo electrónico",
                    icon = Icons.Filled.Email,
                    keyboardType = KeyboardType.Email,
                    enabled = !uiState.isLoading
                )
                PasswordField(
                    value = uiState.password,
                    onValueChange = registerViewModel::onPasswordChange,
                    label = "Contraseña",
                    icon = Icons.Filled.Lock,
                    enabled = !uiState.isLoading
                )
                PasswordField(
                    value = uiState.confirmPassword,
                    onValueChange = registerViewModel::onConfirmPasswordChange,
                    label = "Repite la contraseña",
                    icon = Icons.Filled.LockReset,
                    imeAction = ImeAction.Done,
                    enabled = !uiState.isLoading
                )
                HelperText("Mínimo 8 caracteres, con mayúscula, minúscula y número. Mejor si es una frase larga.")

                // Cláusula de términos y privacidad: obligatoria, nunca marcada por defecto.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) {
                            registerViewModel.onAcceptTermsChange(!uiState.acceptedTerms)
                        },
                    verticalAlignment = Alignment.Top
                ) {
                    Checkbox(checked = uiState.acceptedTerms, onCheckedChange = null, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.padding(start = 8.dp))
                    Text(LegalTexts.CONSENT_CLAUSE, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { showTerms = true }) {
                    Text("Leer términos y privacidad")
                }

                uiState.errorMessage?.let {
                    InfoBanner(it, Icons.Filled.ErrorOutline, status.critical, status.criticalContainer)
                }

                PrimaryButton(
                    text = "Crear cuenta",
                    onClick = registerViewModel::onRegisterClick,
                    enabled = uiState.acceptedTerms,
                    loading = uiState.isLoading
                )
                HelperText("Te enviaremos un correo para confirmar que es tuyo.")
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
            Text("¿Ya tienes cuenta?", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onLoginClick, enabled = !uiState.isLoading) { Text("Inicia sesión") }
        }
    }

    if (showTerms) {
        TermsDialog(
            onDismiss = { showTerms = false },
            onAccept = {
                registerViewModel.onAcceptTermsChange(true)
                showTerms = false
            }
        )
    }
}

/** Texto completo de los términos (también se muestra desde "Acerca de"). */
@Composable
fun TermsDialog(onDismiss: () -> Unit, onAccept: (() -> Unit)? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(LegalTexts.TERMS_TITLE) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LegalTexts.TERMS_SECTIONS.forEach { (heading, body) ->
                    Text(heading, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Versión ${LegalTexts.TERMS_VERSION}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            if (onAccept != null) {
                TextButton(onClick = onAccept) { Text("Acepto") }
            } else {
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        },
        dismissButton = if (onAccept != null) {
            { TextButton(onClick = onDismiss) { Text("Cerrar") } }
        } else {
            null
        }
    )
}
