
package cl.smartsense.smartsenseiot.data.repository

import cl.smartsense.smartsenseiot.domain.repository.AuthRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

class FirebaseAuthRepository(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) : AuthRepository {

    override suspend fun signIn(
        email: String,
        password: String
    ) {
        val result = firebaseAuth.signInWithEmailAndPassword(
            email.trim(),
            password
        ).await()

        val user = result.user
            ?: throw IllegalStateException(
                "No se pudo obtener el usuario autenticado."
            )

        val profileReference = firestore.collection("usuarios")
            .document(user.uid)

        val profile = profileReference.get().await()

        if (!profile.exists()) {
            profileReference.set(
                mapOf(
                    "nombre" to (user.displayName ?: ""),
                    "correo" to (user.email ?: email.trim()),
                    "rol" to "usuario"
                )
            ).await()
        }
    }

    override suspend fun register(
        name: String,
        email: String,
        password: String
    ) {
        val result = firebaseAuth.createUserWithEmailAndPassword(
            email.trim(),
            password
        ).await()

        val user = result.user
            ?: throw IllegalStateException(
                "No se pudo obtener el usuario creado."
            )

        firestore.collection("usuarios")
            .document(user.uid)
            .set(
                mapOf(
                    "nombre" to name.trim(),
                    "correo" to (user.email ?: email.trim()),
                    "rol" to "usuario"
                )
            )
            .await()
    }

    override suspend fun signOut() {
        firebaseAuth.signOut()
    }
}
