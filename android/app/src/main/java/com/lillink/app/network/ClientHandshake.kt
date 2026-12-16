package com.lillink.app.network

import java.util.Base64

/** The secret the phone proves knowledge of during authentication. */
sealed interface AuthCredentials {
    val method: String

    /** First-time pairing with the code shown on the host. [code] must be 6 normalized digits. */
    class Pairing(val code: String) : AuthCredentials {
        init {
            require(ProtocolCrypto.normalizePairingCode(code) == code) {
                "Pairing code must be normalized"
            }
        }

        override val method: String = ProtocolConstants.METHOD_PAIR
    }

    /** Reconnecting with the key stored after an earlier successful pairing. */
    class Resume(val resumeKey: ByteArray) : AuthCredentials {
        init {
            require(resumeKey.isNotEmpty()) { "Resume key must not be empty" }
        }

        override val method: String = ProtocolConstants.METHOD_RESUME
    }
}

/** What an authenticated session looks like to the rest of the app. */
class AuthenticatedSession(
    val sessionId: String,
    val hostName: String,
    val method: String,
    val resumeTtlSeconds: Long,
    /** Non-null only after a successful pairing: the key to store for later resumes. */
    val newResumeKey: ByteArray?,
)

/** What the caller must do next after feeding a frame to [ClientHandshake]. */
sealed interface HandshakeStep {
    /** Send this text frame to the host. */
    data class Send(val frame: String) : HandshakeStep

    /** Authentication finished and the host has been verified. Commands may be sent now. */
    data class Success(val session: AuthenticatedSession) : HandshakeStep

    /** The handshake failed. Close the socket (code 1000, no "bye") and report [reason]. */
    data class Failure(val reason: ConnectionFailure) : HandshakeStep
}

/**
 * The phone's side of the authentication handshake (docs/PROTOCOL.md section 4).
 *
 * A pure state machine: no sockets, threads or Android classes. The WebSocket layer feeds it
 * every text frame received until it returns [HandshakeStep.Success] or [HandshakeStep.Failure].
 * One instance serves exactly one connection attempt.
 *
 * Expected flow: hello -> (Send auth) -> authOk -> Success. An `error` or `bye` frame from the
 * host at any point ends the handshake with a failure.
 */
class ClientHandshake(
    private val credentials: AuthCredentials,
    private val deviceId: String,
    private val clientName: String,
    private val generateNonce: () -> String = ProtocolCrypto::generateNonce,
) {
    private enum class Phase { AWAITING_HELLO, AWAITING_AUTH_OK, FINISHED }

    private var phase = Phase.AWAITING_HELLO
    private var serverNonce = ""
    private var clientNonce = ""
    private var hostName = ""

    init {
        require(ProtocolCrypto.isValidDeviceId(deviceId)) { "Invalid deviceId" }
    }

    /** Handles one frame from the host. After [Phase.FINISHED] every frame is a failure. */
    fun onFrame(frame: String): HandshakeStep {
        if (phase == Phase.FINISHED) return fail(ConnectionFailure.PROTOCOL_MISMATCH)

        val message = try {
            ProtocolMessages.parseServerMessage(frame)
        } catch (e: MessageParseException) {
            return fail(ConnectionFailure.PROTOCOL_MISMATCH)
        }

        return when (message) {
            is ServerMessage.Error ->
                fail(ConnectionFailure.fromErrorCode(message.code, credentials.method))
            is ServerMessage.Bye -> fail(ConnectionFailure.HOST_CLOSED)
            is ServerMessage.Hello ->
                if (phase == Phase.AWAITING_HELLO) handleHello(message)
                else fail(ConnectionFailure.PROTOCOL_MISMATCH)
            is ServerMessage.AuthOk ->
                if (phase == Phase.AWAITING_AUTH_OK) handleAuthOk(message)
                else fail(ConnectionFailure.PROTOCOL_MISMATCH)
        }
    }

    private fun handleHello(message: ServerMessage.Hello): HandshakeStep {
        if (!isCanonicalNonce(message.nonce)) return fail(ConnectionFailure.PROTOCOL_MISMATCH)

        serverNonce = message.nonce
        clientNonce = generateNonce()
        hostName = message.hostName

        val proof = ProtocolCrypto.computeProof(
            key = secretKey(),
            role = ProtocolConstants.ROLE_CLIENT,
            method = credentials.method,
            serverNonce = serverNonce,
            clientNonce = clientNonce,
            deviceId = deviceId,
        )
        phase = Phase.AWAITING_AUTH_OK
        return HandshakeStep.Send(
            ProtocolMessages.buildAuth(
                method = credentials.method,
                deviceId = deviceId,
                clientNonce = clientNonce,
                clientName = clientName,
                proof = proof,
            ),
        )
    }

    private fun handleAuthOk(message: ServerMessage.AuthOk): HandshakeStep {
        if (message.method != credentials.method || message.resumeTtlSeconds < 0) {
            return fail(ConnectionFailure.PROTOCOL_MISMATCH)
        }

        val expectedHostProof = ProtocolCrypto.computeProof(
            key = secretKey(),
            role = ProtocolConstants.ROLE_HOST,
            method = credentials.method,
            serverNonce = serverNonce,
            clientNonce = clientNonce,
            deviceId = deviceId,
        )
        if (!ProtocolCrypto.proofsMatch(expectedHostProof, message.hostProof)) {
            return fail(ConnectionFailure.HOST_NOT_VERIFIED)
        }

        val newResumeKey = (credentials as? AuthCredentials.Pairing)?.let {
            ProtocolCrypto.deriveResumeKey(it.code, serverNonce, clientNonce, deviceId)
        }
        phase = Phase.FINISHED
        return HandshakeStep.Success(
            AuthenticatedSession(
                sessionId = message.sessionId,
                hostName = hostName,
                method = credentials.method,
                resumeTtlSeconds = message.resumeTtlSeconds,
                newResumeKey = newResumeKey,
            ),
        )
    }

    /** The HMAC key: the code's UTF-8 bytes for "pair", the stored key for "resume". */
    private fun secretKey(): ByteArray = when (credentials) {
        is AuthCredentials.Pairing -> credentials.code.toByteArray(Charsets.UTF_8)
        is AuthCredentials.Resume -> credentials.resumeKey
    }

    private fun fail(reason: ConnectionFailure): HandshakeStep.Failure {
        phase = Phase.FINISHED
        return HandshakeStep.Failure(reason)
    }

    /** True for standard, padded base64 of exactly NONCE_BYTES bytes (what the host sends). */
    private fun isCanonicalNonce(nonce: String): Boolean {
        if (nonce.length > 64) return false
        val decoded = try {
            Base64.getDecoder().decode(nonce)
        } catch (e: IllegalArgumentException) {
            return false
        }
        return decoded.size == ProtocolConstants.NONCE_BYTES &&
            Base64.getEncoder().encodeToString(decoded) == nonce
    }
}