package cl.smartsense.smartsenseiot.data.bluetooth.protocol

import java.security.SecureRandom

/**
 * Funciones comunes del handshake de autenticación mutua.
 *
 *  App                                   Dispositivo
 *   | HELLO     [A0][ver][nonceApp 16]  ->  |
 *   | <- CHALLENGE [A1][nonceDisp 8][macDisp 8]
 *   | PROOF     [A2][macApp 8]          ->  |
 *   | <- AUTH_OK   [A3][confirmación 8]     |
 *
 *  macDisp = HMAC(PSK, "SSD" | nonceApp | nonceDisp)   -> el dispositivo demuestra conocer la PSK
 *  macApp  = HMAC(PSK, "SSA" | nonceDisp | nonceApp)   -> la app demuestra conocer la PSK
 *  claves  = HMAC(PSK, "SSK" | nonceApp | nonceDisp)   -> Kenc = [0..16), Kmac = [16..32)
 *  confirmación = HMAC(Kmac, "SSOK")                   -> ambos derivaron las mismas claves
 *
 * La PSK nunca viaja por el aire. Cada conexión usa claves nuevas.
 */
object SspHandshake {

    /** Deriva la clave de emparejamiento (PSK) a partir del código que ingresa el usuario. */
    fun derivePairingKey(pairingCode: String): ByteArray =
        SspCrypto.pbkdf2Sha256(
            pairingCode.trim().toByteArray(Charsets.UTF_8),
            Ssp.PBKDF2_SALT,
            Ssp.PBKDF2_ITERATIONS
        )

    /**
     * Nombre con el que se anuncia el dispositivo: "SmartSense-" + 4 caracteres de su ID.
     * La app lo calcula a partir del código de la etiqueta y así sabe cuál es TU dispositivo
     * antes de conectarse (el firmware usa la misma fórmula).
     */
    fun advertisedNameFor(psk: ByteArray): String = "SmartSense-" + deviceIdFor(psk).take(4).uppercase()

    /** Correo de la cuenta de nube del dispositivo (la crea la app al vincularlo). */
    fun deviceCloudEmail(psk: ByteArray): String = deviceIdFor(psk) + "@dispositivos.smartsense-iot.cl"

    /** Contraseña de la cuenta de nube del dispositivo: derivada del código, nunca se guarda ni se muestra. */
    fun deviceCloudPassword(psk: ByteArray): String =
        SspCrypto.hmacSha256(psk, "SSFB".toByteArray(Charsets.US_ASCII))
            .copyOf(16)
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    /** Identificador seudónimo del dispositivo (no expone la dirección MAC). */
    fun deviceIdFor(psk: ByteArray): String =
        SspCrypto.hmacSha256(psk, Ssp.LABEL_DEVICE_ID)
            .copyOf(6)
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    /** Reglas mínimas del código de emparejamiento (sin contraseñas por defecto). */
    fun validatePairingCode(code: String): String? {
        val trimmed = code.trim()
        return when {
            trimmed.length < MIN_PAIRING_CODE_LENGTH ->
                "El código debe tener al menos $MIN_PAIRING_CODE_LENGTH caracteres."
            trimmed.length > 64 -> "El código no puede superar 64 caracteres."
            trimmed.none { it.isLetter() } || trimmed.none { it.isDigit() } ->
                "El código debe combinar letras y números."
            else -> null
        }
    }

    const val MIN_PAIRING_CODE_LENGTH = 10

    internal fun deviceProof(psk: ByteArray, appNonce: ByteArray, deviceNonce: ByteArray) =
        SspCrypto.hmacSha256(psk, Ssp.LABEL_DEVICE_PROOF, appNonce, deviceNonce).copyOf(8)

    internal fun appProof(psk: ByteArray, appNonce: ByteArray, deviceNonce: ByteArray) =
        SspCrypto.hmacSha256(psk, Ssp.LABEL_APP_PROOF, deviceNonce, appNonce).copyOf(8)

    internal fun sessionKeys(psk: ByteArray, appNonce: ByteArray, deviceNonce: ByteArray): Pair<ByteArray, ByteArray> {
        val material = SspCrypto.hmacSha256(psk, Ssp.LABEL_SESSION_KEYS, appNonce, deviceNonce)
        val keys = material.copyOfRange(0, 16) to material.copyOfRange(16, 32)
        SspCrypto.wipe(material)
        return keys
    }

    internal fun confirmation(macKey: ByteArray) =
        SspCrypto.hmacSha256(macKey, Ssp.LABEL_CONFIRM).copyOf(8)
}

/**
 * Sesión segura del lado de la aplicación (rol central BLE).
 * No depende de Android: se prueba en la JVM.
 */
class CentralSecureSession(
    psk: ByteArray,
    private val random: SecureRandom = SecureRandom()
) {
    private val psk = psk.copyOf()
    private var appNonce: ByteArray? = null
    private var pendingKeys: Pair<ByteArray, ByteArray>? = null
    private var channel: SecureChannel? = null

    enum class Phase { IDLE, WAITING_CHALLENGE, WAITING_CONFIRMATION, ESTABLISHED, FAILED, CLOSED }

    var phase: Phase = Phase.IDLE
        private set

    sealed interface Event {
        /** Trama que se debe escribir en el dispositivo. */
        class Send(val frame: ByteArray) : Event
        data object Established : Event
        data class AuthFailed(val reason: String) : Event
        data class Message(val message: DeviceMessage, val counter: Long) : Event
        data class Rejected(val reason: String) : Event
    }

    val isEstablished: Boolean get() = phase == Phase.ESTABLISHED

    /** Inicia el handshake y devuelve la trama HELLO. */
    fun start(): ByteArray {
        check(phase == Phase.IDLE) { "La sesión ya fue iniciada" }
        val nonce = ByteArray(Ssp.APP_NONCE_SIZE).also(random::nextBytes)
        appNonce = nonce
        phase = Phase.WAITING_CHALLENGE
        return byteArrayOf(FrameType.HELLO.toByte(), Ssp.VERSION.toByte()) + nonce
    }

    fun onFrame(frame: ByteArray): Event {
        if (frame.isEmpty()) return Event.Rejected("Trama vacía")
        val type = frame[0].toInt() and 0xFF

        if (type == FrameType.AUTH_FAIL) {
            val reason = if (frame.size >= 2) AuthFailReason.fromCode(frame[1].toInt() and 0xFF)
            else AuthFailReason.PROTOCOL_ERROR
            return fail(describe(reason))
        }

        return when (phase) {
            Phase.WAITING_CHALLENGE -> handleChallenge(type, frame)
            Phase.WAITING_CONFIRMATION -> handleConfirmation(type, frame)
            Phase.ESTABLISHED -> handleSecureFrame(frame)
            else -> Event.Rejected("Trama recibida fuera de una sesión activa")
        }
    }

    /** Cifra un comando. Devuelve null si la sesión no está establecida. */
    fun seal(command: AppCommand): SecureChannel.Sealed? {
        val ch = channel ?: return null
        if (phase != Phase.ESTABLISHED) return null
        val (type, payload) = SspCodec.encodeCommand(command)
        return ch.seal(type, payload)
    }

    fun close() {
        phase = Phase.CLOSED
        channel?.destroy()
        channel = null
        pendingKeys?.let { SspCrypto.wipe(it.first, it.second) }
        pendingKeys = null
        SspCrypto.wipe(psk, appNonce)
    }

    private fun handleChallenge(type: Int, frame: ByteArray): Event {
        if (type != FrameType.CHALLENGE || frame.size != 1 + Ssp.DEVICE_NONCE_SIZE + 8) {
            return fail("Respuesta de autenticación inválida")
        }
        val nonce = appNonce ?: return fail("Handshake no iniciado")
        val deviceNonce = frame.copyOfRange(1, 1 + Ssp.DEVICE_NONCE_SIZE)
        val deviceMac = frame.copyOfRange(1 + Ssp.DEVICE_NONCE_SIZE, frame.size)

        val expected = SspHandshake.deviceProof(psk, nonce, deviceNonce)
        if (!SspCrypto.constantTimeEquals(deviceMac, expected)) {
            return fail("El dispositivo no conoce el código de emparejamiento (posible suplantación)")
        }

        pendingKeys = SspHandshake.sessionKeys(psk, nonce, deviceNonce)
        phase = Phase.WAITING_CONFIRMATION
        val proof = SspHandshake.appProof(psk, nonce, deviceNonce)
        return Event.Send(byteArrayOf(FrameType.PROOF.toByte()) + proof)
    }

    private fun handleConfirmation(type: Int, frame: ByteArray): Event {
        if (type != FrameType.AUTH_OK || frame.size != 9) return fail("Confirmación inválida")
        val keys = pendingKeys ?: return fail("Claves no derivadas")

        val expected = SspHandshake.confirmation(keys.second)
        if (!SspCrypto.constantTimeEquals(frame.copyOfRange(1, 9), expected)) {
            return fail("La confirmación de claves no coincide")
        }

        channel = SecureChannel(keys.first, keys.second, Ssp.DIR_APP_TO_DEVICE, Ssp.DIR_DEVICE_TO_APP)
        SspCrypto.wipe(keys.first, keys.second)
        pendingKeys = null
        phase = Phase.ESTABLISHED
        return Event.Established
    }

    private fun handleSecureFrame(frame: ByteArray): Event {
        val ch = channel ?: return Event.Rejected("Canal no disponible")
        return when (val opened = ch.open(frame)) {
            is SecureChannel.Opened.Rejected -> Event.Rejected("Trama descartada: ${opened.reason}")
            is SecureChannel.Opened.Ok -> {
                if (!FrameType.isDeviceToApp(opened.type)) {
                    Event.Rejected("Tipo de trama no permitido en esta dirección")
                } else {
                    val message = SspCodec.decodeMessage(opened.type, opened.payload)
                    if (message == null) Event.Rejected("Contenido inválido")
                    else Event.Message(message, opened.counter)
                }
            }
        }
    }

    private fun fail(reason: String): Event {
        phase = Phase.FAILED
        channel?.destroy()
        channel = null
        return Event.AuthFailed(reason)
    }

    private fun describe(reason: AuthFailReason) = when (reason) {
        AuthFailReason.UNSUPPORTED_VERSION -> "Versión de protocolo no compatible"
        AuthFailReason.BAD_PROOF -> "El código de emparejamiento no coincide con el del dispositivo"
        AuthFailReason.LOCKED_OUT -> "Dispositivo bloqueado temporalmente por intentos fallidos"
        AuthFailReason.NOT_AUTHENTICATED -> "El dispositivo exige autenticación"
        AuthFailReason.PROTOCOL_ERROR -> "Error de protocolo"
    }
}

/**
 * Sesión segura del lado del dispositivo (rol periférico).
 * Replica la lógica del firmware de Arduino; la usan las pruebas automáticas.
 */
class DeviceSecureSession(
    psk: ByteArray,
    private val random: SecureRandom = SecureRandom(),
    private val lockout: AuthLockout = AuthLockout()
) {
    private val psk = psk.copyOf()
    private var appNonce: ByteArray? = null
    private var deviceNonce: ByteArray? = null
    private var channel: SecureChannel? = null

    enum class Phase { WAITING_HELLO, WAITING_PROOF, ESTABLISHED }

    var phase = Phase.WAITING_HELLO
        private set

    sealed interface Result {
        class Reply(val frame: ByteArray) : Result
        /** Handshake completado: se responde [frame] y se pueden enviar datos. */
        class Authenticated(val frame: ByteArray) : Result
        data class Command(val command: AppCommand, val counter: Long) : Result
        /** Comando con formato correcto y autenticado, pero con valores inválidos. */
        data class InvalidCommand(val type: Int, val counter: Long) : Result
        data class Ignored(val reason: String) : Result
    }

    val isEstablished get() = phase == Phase.ESTABLISHED

    fun onFrame(frame: ByteArray, nowMillis: Long): Result {
        if (frame.isEmpty()) return Result.Ignored("Trama vacía")
        val type = frame[0].toInt() and 0xFF

        return when {
            type == FrameType.HELLO -> handleHello(frame, nowMillis)
            type == FrameType.PROOF && phase == Phase.WAITING_PROOF -> handleProof(frame, nowMillis)
            phase == Phase.ESTABLISHED -> handleSecure(frame)
            else -> Result.Reply(authFail(AuthFailReason.NOT_AUTHENTICATED))
        }
    }

    fun seal(message: DeviceMessage): ByteArray? {
        val ch = channel ?: return null
        val (type, payload) = SspCodec.encodeMessage(message)
        return ch.seal(type, payload).frame
    }

    /** Se llama al desconectarse: borra claves y vuelve a esperar un HELLO. */
    fun reset() {
        channel?.destroy()
        channel = null
        SspCrypto.wipe(appNonce, deviceNonce)
        appNonce = null
        deviceNonce = null
        phase = Phase.WAITING_HELLO
    }

    private fun handleHello(frame: ByteArray, now: Long): Result {
        reset()
        if (lockout.isLocked(now)) return Result.Reply(authFail(AuthFailReason.LOCKED_OUT))
        if (frame.size != 2 + Ssp.APP_NONCE_SIZE) return Result.Reply(authFail(AuthFailReason.PROTOCOL_ERROR))
        if ((frame[1].toInt() and 0xFF) != Ssp.VERSION) {
            return Result.Reply(authFail(AuthFailReason.UNSUPPORTED_VERSION))
        }

        val aNonce = frame.copyOfRange(2, frame.size)
        val dNonce = ByteArray(Ssp.DEVICE_NONCE_SIZE).also(random::nextBytes)
        appNonce = aNonce
        deviceNonce = dNonce
        phase = Phase.WAITING_PROOF

        val mac = SspHandshake.deviceProof(psk, aNonce, dNonce)
        return Result.Reply(byteArrayOf(FrameType.CHALLENGE.toByte()) + dNonce + mac)
    }

    private fun handleProof(frame: ByteArray, now: Long): Result {
        val aNonce = appNonce
        val dNonce = deviceNonce
        if (aNonce == null || dNonce == null || frame.size != 9) {
            reset()
            return Result.Reply(authFail(AuthFailReason.PROTOCOL_ERROR))
        }

        val expected = SspHandshake.appProof(psk, aNonce, dNonce)
        if (!SspCrypto.constantTimeEquals(frame.copyOfRange(1, 9), expected)) {
            lockout.registerFailure(now)
            reset()
            return Result.Reply(authFail(AuthFailReason.BAD_PROOF))
        }

        lockout.registerSuccess()
        val (kEnc, kMac) = SspHandshake.sessionKeys(psk, aNonce, dNonce)
        val confirmation = SspHandshake.confirmation(kMac)
        channel = SecureChannel(kEnc, kMac, Ssp.DIR_DEVICE_TO_APP, Ssp.DIR_APP_TO_DEVICE)
        SspCrypto.wipe(kEnc, kMac)
        phase = Phase.ESTABLISHED
        return Result.Authenticated(byteArrayOf(FrameType.AUTH_OK.toByte()) + confirmation)
    }

    private fun handleSecure(frame: ByteArray): Result {
        val ch = channel ?: return Result.Ignored("Canal no disponible")
        return when (val opened = ch.open(frame)) {
            is SecureChannel.Opened.Rejected -> Result.Ignored("Trama descartada: ${opened.reason}")
            is SecureChannel.Opened.Ok -> {
                if (!FrameType.isAppToDevice(opened.type)) {
                    Result.Ignored("Tipo no permitido en esta dirección")
                } else {
                    val command = SspCodec.decodeCommand(opened.type, opened.payload)
                    if (command == null) Result.InvalidCommand(opened.type, opened.counter)
                    else Result.Command(command, opened.counter)
                }
            }
        }
    }

    private fun authFail(reason: AuthFailReason) =
        byteArrayOf(FrameType.AUTH_FAIL.toByte(), reason.code.toByte())
}

/** Bloqueo temporal tras varios intentos fallidos de autenticación (fuerza bruta). */
class AuthLockout(
    private val maxFailures: Int = 5,
    private val lockMillis: Long = 30_000L
) {
    private var failures = 0
    private var lockedUntil = 0L

    fun isLocked(now: Long) = now < lockedUntil

    fun registerFailure(now: Long) {
        failures++
        if (failures >= maxFailures) {
            failures = 0
            lockedUntil = now + lockMillis
        }
    }

    fun registerSuccess() {
        failures = 0
    }
}
