package cl.smartsense.smartsenseiot.data.bluetooth.protocol

/**
 * Canal seguro establecido tras la autenticación mutua.
 *
 * Formato de una trama cifrada (≤ 20 bytes):
 *
 *   [tipo 1][contador 4][contenido cifrado 0..7][etiqueta 8]
 *
 * - Confidencialidad: AES-128-CTR. Bloque contador = dirección | tipo | 0x00×10 | contador.
 * - Integridad y autenticidad: HMAC-SHA256(Kmac, dirección | cabecera | cifrado), truncado a 8 bytes
 *   (encrypt-then-MAC). La dirección evita que una trama se refleje hacia su emisor.
 * - Anti-repetición: el contador debe ser estrictamente creciente en cada dirección.
 * - Las claves son de sesión: se derivan de nuevo en cada conexión y se borran al cerrar.
 */
class SecureChannel(
    encryptionKey: ByteArray,
    macKey: ByteArray,
    private val txDirection: Byte,
    private val rxDirection: Byte
) {
    private val kEnc = encryptionKey.copyOf()
    private val kMac = macKey.copyOf()

    private var txCounter = 0L
    private var lastRxCounter = 0L
    private var destroyed = false

    data class Sealed(val frame: ByteArray, val counter: Long)

    sealed interface Opened {
        data class Ok(val type: Int, val payload: ByteArray, val counter: Long) : Opened
        data class Rejected(val reason: RejectReason) : Opened
    }

    enum class RejectReason { BAD_LENGTH, UNKNOWN_TYPE, BAD_TAG, REPLAY, CLOSED }

    val isOpen: Boolean get() = !destroyed

    fun seal(type: Int, payload: ByteArray): Sealed {
        check(!destroyed) { "Canal cerrado" }
        require(FrameType.payloadSize(type) == payload.size) { "Contenido inválido para el tipo $type" }
        check(txCounter < MAX_COUNTER) { "Contador agotado: se requiere un nuevo handshake" }

        val counter = ++txCounter
        val frame = ByteArray(Ssp.HEADER_SIZE + payload.size + Ssp.TAG_SIZE)
        frame[0] = type.toByte()
        SspCodec.putUInt32(frame, 1, counter)

        val cipherText = SspCrypto.aesCtr(kEnc, counterBlock(txDirection, type, counter), payload)
        cipherText.copyInto(frame, Ssp.HEADER_SIZE)

        val tag = computeTag(txDirection, frame, Ssp.HEADER_SIZE + payload.size)
        tag.copyInto(frame, Ssp.HEADER_SIZE + payload.size)
        return Sealed(frame, counter)
    }

    fun open(frame: ByteArray): Opened {
        if (destroyed) return Opened.Rejected(RejectReason.CLOSED)
        if (frame.size < Ssp.HEADER_SIZE + Ssp.TAG_SIZE || frame.size > Ssp.MAX_FRAME_SIZE) {
            return Opened.Rejected(RejectReason.BAD_LENGTH)
        }

        val type = frame[0].toInt() and 0xFF
        val expectedPayload = FrameType.payloadSize(type)
            ?: return Opened.Rejected(RejectReason.UNKNOWN_TYPE)

        val payloadLength = frame.size - Ssp.HEADER_SIZE - Ssp.TAG_SIZE
        if (payloadLength != expectedPayload) return Opened.Rejected(RejectReason.BAD_LENGTH)

        // 1) Integridad primero (encrypt-then-MAC): nada se descifra si la etiqueta no coincide.
        val receivedTag = frame.copyOfRange(Ssp.HEADER_SIZE + payloadLength, frame.size)
        val expectedTag = computeTag(rxDirection, frame, Ssp.HEADER_SIZE + payloadLength)
        if (!SspCrypto.constantTimeEquals(receivedTag, expectedTag)) {
            return Opened.Rejected(RejectReason.BAD_TAG)
        }

        // 2) Anti-repetición.
        val counter = SspCodec.uint32(frame, 1)
        if (counter <= lastRxCounter) return Opened.Rejected(RejectReason.REPLAY)
        lastRxCounter = counter

        // 3) Descifrado.
        val cipherText = frame.copyOfRange(Ssp.HEADER_SIZE, Ssp.HEADER_SIZE + payloadLength)
        val payload = SspCrypto.aesCtr(kEnc, counterBlock(rxDirection, type, counter), cipherText)
        return Opened.Ok(type, payload, counter)
    }

    /** Borra las claves de la memoria. */
    fun destroy() {
        destroyed = true
        SspCrypto.wipe(kEnc, kMac)
    }

    private fun computeTag(direction: Byte, frame: ByteArray, length: Int): ByteArray =
        SspCrypto.hmacSha256(kMac, byteArrayOf(direction), frame.copyOfRange(0, length))
            .copyOf(Ssp.TAG_SIZE)

    companion object {
        private const val MAX_COUNTER = 0xFFFF_FFFFL

        fun counterBlock(direction: Byte, type: Int, counter: Long): ByteArray {
            val block = ByteArray(16)
            block[0] = direction
            block[1] = type.toByte()
            SspCodec.putUInt32(block, 12, counter)
            return block
        }
    }
}
