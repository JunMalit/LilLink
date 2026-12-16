package com.lillink.app.network

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic helpers for the Lil Link handshake (docs/PROTOCOL.md section 4).
 *
 * Pure JVM code with no Android dependencies, so it is unit-tested against the
 * host-generated vectors in PROTOCOL.md section 12.
 *
 * Secrets (pairing code, resume key, proofs) must never be logged by callers.
 */
object ProtocolCrypto {

    private const val DOMAIN_LABEL = "LL1"
    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val RESUME_KEY_LABEL = "resume-key"

    private val secureRandom = SecureRandom()
    private val deviceIdPattern =
        Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    /** A fresh nonce: standard padded base64 of [ProtocolConstants.NONCE_BYTES] random bytes. */
    fun generateNonce(): String {
        val bytes = ByteArray(ProtocolConstants.NONCE_BYTES)
        secureRandom.nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    /** A new random device id: lowercase hyphenated UUID, as the host requires. */
    fun generateDeviceId(): String = UUID.randomUUID().toString().lowercase()

    fun isValidDeviceId(value: String): Boolean = deviceIdPattern.matches(value)

    /**
     * Turns what the user typed into a pairing code, or null if it is not exactly
     * [ProtocolConstants.PAIRING_CODE_LENGTH] ASCII digits once all whitespace is removed
     * (the host displays the code as "123 456").
     */
    fun normalizePairingCode(input: String): String? {
        val stripped = input.filterNot { it.isWhitespace() }
        val valid = stripped.length == ProtocolConstants.PAIRING_CODE_LENGTH &&
                stripped.all { it in '0'..'9' }
        return if (valid) stripped else null
    }

    /**
     * Proof = lowercase hex HMAC-SHA256(key, "LL1|role|method|serverNonce|clientNonce|deviceId").
     *
     * Use the UTF-8 bytes of the pairing code as [key] for "pair", and the 32-byte
     * resume key for "resume". Nonces are used as the transmitted base64 text.
     */
    fun computeProof(
        key: ByteArray,
        role: String,
        method: String,
        serverNonce: String,
        clientNonce: String,
        deviceId: String,
    ): String {
        val message = listOf(DOMAIN_LABEL, role, method, serverNonce, clientNonce, deviceId)
            .joinToString("|")
        return encodeHex(hmacSha256(key, message))
    }

    /** The 32-byte resume key both sides derive after a successful pairing. Never transmitted. */
    fun deriveResumeKey(
        pairingCode: String,
        serverNonce: String,
        clientNonce: String,
        deviceId: String,
    ): ByteArray {
        val message = listOf(DOMAIN_LABEL, RESUME_KEY_LABEL, serverNonce, clientNonce, deviceId)
            .joinToString("|")
        return hmacSha256(pairingCode.toByteArray(Charsets.UTF_8), message)
    }

    /** Constant-time comparison of two proof strings. */
    fun proofsMatch(expected: String, received: String): Boolean =
        MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            received.toByteArray(Charsets.UTF_8),
        )

    /** Lowercase hex encoding, used for proofs and for storing the resume key. */
    fun encodeHex(bytes: ByteArray): String =
        bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** Decodes lowercase or uppercase hex, or returns null if the text is not valid hex. */
    fun decodeHex(text: String): ByteArray? {
        if (text.length % 2 != 0) return null
        val out = ByteArray(text.length / 2)
        for (i in out.indices) {
            val high = Character.digit(text[2 * i], 16)
            val low = Character.digit(text[2 * i + 1], 16)
            if (high < 0 || low < 0) return null
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }

    private fun hmacSha256(key: ByteArray, message: String): ByteArray {
        require(key.isNotEmpty()) { "HMAC key must not be empty" }
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(key, HMAC_ALGORITHM))
        return mac.doFinal(message.toByteArray(Charsets.UTF_8))
    }
}