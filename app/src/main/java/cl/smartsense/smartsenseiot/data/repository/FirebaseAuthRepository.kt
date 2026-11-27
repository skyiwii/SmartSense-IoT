package cl.smartsense.smartsenseiot.data.repository

import cl.smartsense.smartsenseiot.domain.repository.AuthRepository
import cl.smartsense.smartsenseiot.domain.repository.EmailNotVerifiedException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

/**
 * Autenticación con Firebase Authentication.
 *
 * - Verificación de correo obligatoria: una cuenta sin verificar no puede iniciar sesión
 *   ni acceder a Firestore (las reglas exigen email_verified). Así se comprueba que el
 *   correo existe y pertenece a quien se registró.
 * - Las contraseñas nunca se guardan en el teléfono ni en Firestore (las gestiona Firebase).
 * - El perfil guarda solo los datos mínimos necesarios.
 */
class FirebaseAuthRepository(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) : AuthRepository {

    init {
        // Los correos de Firebase (verificación y restablecimiento) se envían en el idioma del teléfono.
        firebaseAuth.useAppLanguage()
    }

    override suspend fun signIn(email: String, password: String) {
        val user = authenticate(email, password)

        // Se recarga para conocer el estado real (el usuario pudo verificar hace segundos).
        user.reload().await()
        val refreshed = firebaseAuth.currentUser ?: throw IllegalStateException("Sesión no disponible")
        if (!refreshed.isEmailVerified) {
            firebaseAuth.signOut()
            throw EmailNotVerifiedException()
        }
        // Token nuevo para que las reglas de Firestore vean email_verified = true.
        refreshed.getIdToken(true).await()

        val profile = firestore.collection("usuarios").document(refreshed.uid)
        if (!profile.get().await().exists()) {
            profile.set(profileData(refreshed.displayName ?: "", refreshed.email ?: email.trim())).await()
        }
    }

    override suspend fun register(name: String, email: String, password: String) {
        val result = firebaseAuth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: throw IllegalStateException("No se pudo obtener el usuario creado.")
        try {
            firestore.collection("usuarios").document(user.uid)
                .set(profileData(name.trim(), user.email ?: email.trim()), SetOptions.merge())
                .await()
            user.sendEmailVerification().await()
        } finally {
            // Hasta verificar el correo, la cuenta no queda con sesión iniciada.
            firebaseAuth.signOut()
        }
    }

    override suspend fun resendVerificationEmail(email: String, password: String) {
        val user = authenticate(email, password)
        try {
            user.reload().await()
            if (firebaseAuth.currentUser?.isEmailVerified != true) {
                firebaseAuth.currentUser?.sendEmailVerification()?.await()
            }
        } finally {
            firebaseAuth.signOut()
        }
    }

    override suspend fun sendPasswordReset(email: String) {
        firebaseAuth.sendPasswordResetEmail(email.trim()).await()
    }

    override suspend fun signOut() {
        firebaseAuth.signOut()
    }

    override fun currentUserId(): String? =
        firebaseAuth.currentUser?.takeIf { it.isEmailVerified }?.uid

    private suspend fun authenticate(email: String, password: String): FirebaseUser =
        firebaseAuth.signInWithEmailAndPassword(email.trim(), password).await().user
            ?: throw IllegalStateException("No se pudo obtener el usuario autenticado.")

    private fun profileData(name: String, email: String) = mapOf(
        "nombre" to name,
        "correo" to email,
        "rol" to "usuario",
        "creado" to System.currentTimeMillis()
    )
}
