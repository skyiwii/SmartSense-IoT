package cl.smartsense.smartsenseiot

import cl.smartsense.smartsenseiot.data.bluetooth.protocol.SspCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Vectores de prueba oficiales: garantizan que la app y el Arduino calculan lo mismo. */
class SspCryptoTest {

    @Test
    fun hmacSha256_rfc4231_case2() {
        val mac = SspCrypto.hmacSha256(
            "Jefe".toByteArray(),
            "what do ya want ".toByteArray(),
            "for nothing?".toByteArray()
        )
        assertArrayEquals(
            hex("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"),
            mac
        )
    }

    @Test
    fun aes128_fips197_vectorThroughCtrKeystream() {
        // Con datos en cero, CTR devuelve AES_K(bloque contador): se compara con FIPS-197 C.1.
        val key = hex("000102030405060708090a0b0c0d0e0f")
        val block = hex("00112233445566778899aabbccddeeff")
        val out = SspCrypto.aesCtr(key, block, ByteArray(16))
        assertArrayEquals(hex("69c4e0d86a7b0430d8cdb78070b4c55a"), out)
    }

    @Test
    fun aesCtr_isSymmetric() {
        val key = ByteArray(16) { it.toByte() }
        val block = ByteArray(16) { (it * 3).toByte() }
        val data = "SmartSense".toByteArray()
        val enc = SspCrypto.aesCtr(key, block, data)
        assertFalse(enc.contentEquals(data))
        assertArrayEquals(data, SspCrypto.aesCtr(key, block, enc))
    }

    @Test
    fun aesCtr_matchesEcbKeystream() {
        val key = ByteArray(16) { (it + 7).toByte() }
        val block = ByteArray(16) { (0xF0 + it).toByte() }
        val ecb = Cipher.getInstance("AES/ECB/NoPadding")
        ecb.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val keystream = ecb.doFinal(block)
        assertArrayEquals(keystream.copyOf(7), SspCrypto.aesCtr(key, block, ByteArray(7)))
    }

    @Test
    fun pbkdf2_matchesReferenceImplementation() {
        val password = "Clave2026Segura"
        val salt = "SmartSense-IoT-PSK-v1".toByteArray()
        val reference = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, 1000, 256))
            .encoded
        assertArrayEquals(reference, SspCrypto.pbkdf2Sha256(password.toByteArray(), salt, 1000))
    }

    @Test
    fun pbkdf2_rfc7914_vector() {
        val dk = SspCrypto.pbkdf2Sha256("passwd".toByteArray(), "salt".toByteArray(), 1)
        assertArrayEquals(
            hex("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc"),
            dk
        )
    }

    @Test
    fun constantTimeEquals_works() {
        assertTrue(SspCrypto.constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 2)))
        assertFalse(SspCrypto.constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 3)))
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
