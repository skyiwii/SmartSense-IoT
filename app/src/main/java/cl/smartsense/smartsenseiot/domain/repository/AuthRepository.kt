
package cl.smartsense.smartsenseiot.domain.repository

interface AuthRepository {
    suspend fun signIn(
        email: String,
        password: String
    )

    suspend fun register(
        name: String,
        email: String,
        password: String
    )

    suspend fun signOut()
}
