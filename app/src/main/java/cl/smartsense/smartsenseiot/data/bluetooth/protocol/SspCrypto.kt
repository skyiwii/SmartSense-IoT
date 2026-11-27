package cl.smartsense.smartsenseiot.data.bluetooth.protocol

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Primitivas criptográficas estándar usadas por el protocolo SmartSense (SSP).
 *
 * - HMAC-SHA256 (FIPS 198-1) para autenticación e integridad.
 * - AES-128 en modo CTR (FIPS 197 / NIST SP 800-38A) para confidencialidad.
 * - PBKDF2-HMAC-SHA256 (RFC 8018) para derivar la clave de emparejamiento.
 *
 * Solo usa javax.crypto/java.security, disponibles en todas las versiones de Android.
 * El microcontrolador implementa las mismas funciones (ss_crypto.cpp).
 */
object SspCrypto {

    fun hmacSha256(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        parts.forEach { mac.update(it) }
        return mac.doFinal()
    }

    /**
     * Cifra o descifra (la operación es simétrica) con AES-128-CTR.
     * [counterBlock] es el bloque inicial de 16 bytes; nunca debe repetirse con la misma clave.
     */
    fun aesCtr(key: ByteArray, counterBlock: ByteArray, data: ByteArray): ByteArray {
        require(key.size == 16) { "AES-128 requiere una clave de 16 bytes" }
        require(counterBlock.size == 16) { "El bloque contador debe tener 16 bytes" }
        if (data.isEmpty()) return ByteArray(0)

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(counterBlock))
        return cipher.doFinal(data)
    }

    /** PBKDF2-HMAC-SHA256 con salida de 32 bytes (un solo bloque, RFC 8018 §5.2). */
    fun pbkdf2Sha256(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        require(iterations >= 1)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))

        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val result = u.copyOf()

        repeat(iterations - 1) {
            u = mac.doFinal(u)
            for (i in result.indices) {
                result[i] = (result[i].toInt() xor u[i].toInt()).toByte()
            }
        }
        return result
    }

    /** Comparación en tiempo constante para evitar ataques de temporización. */
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean =
        MessageDigest.isEqual(a, b)

    fun wipe(vararg arrays: ByteArray?) {
        arrays.forEach { it?.fill(0) }
    }
}
