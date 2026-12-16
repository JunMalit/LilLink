package com.lillink.app.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * Checks the Android crypto against the test vectors generated from the host's own
 * protocol.py (docs/PROTOCOL.md section 12).
 */
class ProtocolCryptoTest {

    private val pairingCode = "123456"
    private val deviceId = "123e4567-e89b-12d3-a456-426614174000"

    // Vector A: pairing
    private val serverNonceA = "AAECAwQFBgcICQoLDA0ODw=="
    private val clientNonceA = "EBESExQVFhcYGRobHB0eHw=="
    private val pairClientProof = "2521eeed25b9b2e9ad8a9b10eda6db41e05375496de850fc21a2847ed7323caa"
    private val pairHostProof = "8e90773a81de437bb45043fece5f69973b629109dd21336e107151b1e9f32f5f"
    private val resumeKeyHex = "f0fa599403dad590992aba06e9ba68b64d70432da08116ae0b438c078b1a5d89"

    // Vector B: resume
    private val serverNonceB = "ICEiIyQlJicoKSorLC0uLw=="
    private val clientNonceB = "MDEyMzQ1Njc4OTo7PD0+Pw=="
    private val resumeClientProof = "c935262e3accdcc2c1c9bfe811e768e616e9acb7caf2db7b97041b777ea2f1be"
    private val resumeHostProof = "eca5796d529a3c8a5c32cc42d1dc551b156abfbbfd74eea7156b39bc78b5df8e"

    private val codeKey = pairingCode.toByteArray(Charsets.UTF_8)

    @Test
    fun pairClientProofMatchesHostVector() {
        val proof = ProtocolCrypto.computeProof(
            codeKey, ProtocolConstants.ROLE_CLIENT, ProtocolConstants.METHOD_PAIR,
            serverNonceA, clientNonceA, deviceId,
        )
        assertEquals(pairClientProof, proof)
    }

    @Test
    fun pairHostProofMatchesHostVector() {
        val proof = ProtocolCrypto.computeProof(
            codeKey, ProtocolConstants.ROLE_HOST, ProtocolConstants.METHOD_PAIR,
            serverNonceA, clientNonceA, deviceId,
        )
        assertEquals(pairHostProof, proof)
    }

    @Test
    fun resumeKeyMatchesHostVector() {
        val key = ProtocolCrypto.deriveResumeKey(pairingCode, serverNonceA, clientNonceA, deviceId)
        assertEquals(32, key.size)
        assertEquals(resumeKeyHex, ProtocolCrypto.encodeHex(key))
    }

    @Test
    fun resumeProofsMatchHostVectors() {
        val key = ProtocolCrypto.decodeHex(resumeKeyHex)!!
        val clientProof = ProtocolCrypto.computeProof(
            key, ProtocolConstants.ROLE_CLIENT, ProtocolConstants.METHOD_RESUME,
            serverNonceB, clientNonceB, deviceId,
        )
        val hostProof = ProtocolCrypto.computeProof(
            key, ProtocolConstants.ROLE_HOST, ProtocolConstants.METHOD_RESUME,
            serverNonceB, clientNonceB, deviceId,
        )
        assertEquals(resumeClientProof, clientProof)
        assertEquals(resumeHostProof, hostProof)
    }

    @Test
    fun differentRoleGivesDifferentProof() {
        assertNotEquals(pairClientProof, pairHostProof)
    }

    @Test
    fun nonceIsPaddedBase64Of16Bytes() {
        val nonce = ProtocolCrypto.generateNonce()
        assertEquals(24, nonce.length)
        assertTrue(nonce.endsWith("=="))
        assertEquals(ProtocolConstants.NONCE_BYTES, Base64.getDecoder().decode(nonce).size)
    }

    @Test
    fun noncesAreDifferentEachTime() {
        assertNotEquals(ProtocolCrypto.generateNonce(), ProtocolCrypto.generateNonce())
    }

    @Test
    fun generatedDeviceIdIsLowercaseUuid() {
        val id = ProtocolCrypto.generateDeviceId()
        assertTrue(ProtocolCrypto.isValidDeviceId(id))
        assertEquals(id, id.lowercase())
    }

    @Test
    fun deviceIdValidationRejectsBadValues() {
        assertTrue(ProtocolCrypto.isValidDeviceId(deviceId))
        assertFalse(ProtocolCrypto.isValidDeviceId(deviceId.uppercase()))
        assertFalse(ProtocolCrypto.isValidDeviceId("not-a-uuid"))
        assertFalse(ProtocolCrypto.isValidDeviceId(""))
    }

    @Test
    fun pairingCodeNormalizationStripsWhitespace() {
        assertEquals("123456", ProtocolCrypto.normalizePairingCode("123456"))
        assertEquals("123456", ProtocolCrypto.normalizePairingCode("123 456"))
        assertEquals("123456", ProtocolCrypto.normalizePairingCode("  123 456 \n"))
        assertEquals("123456", ProtocolCrypto.normalizePairingCode("123\u00A0456"))
    }

    @Test
    fun pairingCodeNormalizationRejectsInvalidInput() {
        assertNull(ProtocolCrypto.normalizePairingCode(""))
        assertNull(ProtocolCrypto.normalizePairingCode("12345"))
        assertNull(ProtocolCrypto.normalizePairingCode("1234567"))
        assertNull(ProtocolCrypto.normalizePairingCode("12a456"))
        assertNull(ProtocolCrypto.normalizePairingCode("12-456"))
        assertNull(ProtocolCrypto.normalizePairingCode("\u0661\u0662\u0663\u0664\u0665\u0666"))
    }

    @Test
    fun proofsMatchComparesCorrectly() {
        assertTrue(ProtocolCrypto.proofsMatch(pairHostProof, pairHostProof))
        assertFalse(ProtocolCrypto.proofsMatch(pairHostProof, pairClientProof))
        assertFalse(ProtocolCrypto.proofsMatch(pairHostProof, pairHostProof.dropLast(1)))
        assertFalse(ProtocolCrypto.proofsMatch(pairHostProof, ""))
    }

    @Test
    fun hexRoundTrips() {
        val bytes = byteArrayOf(0x00, 0x01, 0x7F, 0x80.toByte(), 0xFF.toByte())
        val hex = ProtocolCrypto.encodeHex(bytes)
        assertEquals("00017f80ff", hex)
        assertArrayEquals(bytes, ProtocolCrypto.decodeHex(hex))
    }

    @Test
    fun decodeHexRejectsInvalidText() {
        assertNull(ProtocolCrypto.decodeHex("abc"))
        assertNull(ProtocolCrypto.decodeHex("zz"))
        assertArrayEquals(ByteArray(0), ProtocolCrypto.decodeHex(""))
    }
}