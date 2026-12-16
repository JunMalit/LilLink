package com.lillink.app.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Replays the host-generated vectors (docs/PROTOCOL.md section 12) through the handshake
 * state machine, plus every failure path.
 */
class ClientHandshakeTest {

    private val pairingCode = "123456"
    private val deviceId = "123e4567-e89b-12d3-a456-426614174000"

    private val serverNonceA = "AAECAwQFBgcICQoLDA0ODw=="
    private val clientNonceA = "EBESExQVFhcYGRobHB0eHw=="
    private val pairClientProof = "2521eeed25b9b2e9ad8a9b10eda6db41e05375496de850fc21a2847ed7323caa"
    private val pairHostProof = "8e90773a81de437bb45043fece5f69973b629109dd21336e107151b1e9f32f5f"
    private val resumeKeyHex = "f0fa599403dad590992aba06e9ba68b64d70432da08116ae0b438c078b1a5d89"

    private val serverNonceB = "ICEiIyQlJicoKSorLC0uLw=="
    private val clientNonceB = "MDEyMzQ1Njc4OTo7PD0+Pw=="
    private val resumeClientProof = "c935262e3accdcc2c1c9bfe811e768e616e9acb7caf2db7b97041b777ea2f1be"
    private val resumeHostProof = "eca5796d529a3c8a5c32cc42d1dc551b156abfbbfd74eea7156b39bc78b5df8e"

    // --- Helpers -------------------------------------------------------------

    private fun pairingHandshake() = ClientHandshake(
        AuthCredentials.Pairing(pairingCode), deviceId, "Pixel 8", { clientNonceA },
    )

    private fun resumeHandshake() = ClientHandshake(
        AuthCredentials.Resume(ProtocolCrypto.decodeHex(resumeKeyHex)!!),
        deviceId, "Pixel 8", { clientNonceB },
    )

    private fun hello(nonce: String, hostName: String = "MY-LAPTOP") =
        """{"v":1,"type":"hello","nonce":"$nonce","hostName":"$hostName"}"""

    private fun authOk(method: String, hostProof: String, ttl: Long = 43200) =
        """{"v":1,"type":"authOk","sessionId":"s-91c2","method":"$method","hostProof":"$hostProof","resumeTtlSeconds":$ttl}"""

    private fun errorFrame(code: String) =
        """{"v":1,"type":"error","code":"$code","message":"text"}"""

    private fun assertFailure(expected: ConnectionFailure, step: HandshakeStep) {
        assertTrue("expected Failure but was $step", step is HandshakeStep.Failure)
        assertEquals(expected, (step as HandshakeStep.Failure).reason)
    }

    private fun failFor(expected: ConnectionFailure, handshake: ClientHandshake, frame: String) =
        assertFailure(expected, handshake.onFrame(frame))

    private fun assertRejectedArgument(block: () -> Unit) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }

    // --- Success paths -------------------------------------------------------

    @Test
    fun pairingProducesTheHostVectorAuthFrame() {
        val step = pairingHandshake().onFrame(hello(serverNonceA))
        assertTrue(step is HandshakeStep.Send)
        val json = JSONObject((step as HandshakeStep.Send).frame)
        assertEquals("auth", json.getString("type"))
        assertEquals("pair", json.getString("method"))
        assertEquals(deviceId, json.getString("deviceId"))
        assertEquals(clientNonceA, json.getString("clientNonce"))
        assertEquals("Pixel 8", json.getString("clientName"))
        assertEquals(pairClientProof, json.getString("proof"))
    }

    @Test
    fun pairingSucceedsAndYieldsTheResumeKey() {
        val handshake = pairingHandshake()
        handshake.onFrame(hello(serverNonceA))
        val step = handshake.onFrame(authOk("pair", pairHostProof))
        assertTrue("expected Success but was $step", step is HandshakeStep.Success)
        val session = (step as HandshakeStep.Success).session
        assertEquals("s-91c2", session.sessionId)
        assertEquals("MY-LAPTOP", session.hostName)
        assertEquals("pair", session.method)
        assertEquals(43200L, session.resumeTtlSeconds)
        assertEquals(resumeKeyHex, ProtocolCrypto.encodeHex(session.newResumeKey!!))
    }

    @Test
    fun resumeProducesTheHostVectorAuthFrameAndSucceeds() {
        val handshake = resumeHandshake()
        val send = handshake.onFrame(hello(serverNonceB))
        assertTrue(send is HandshakeStep.Send)
        val json = JSONObject((send as HandshakeStep.Send).frame)
        assertEquals("resume", json.getString("method"))
        assertEquals(resumeClientProof, json.getString("proof"))

        val step = handshake.onFrame(authOk("resume", resumeHostProof))
        assertTrue("expected Success but was $step", step is HandshakeStep.Success)
        assertNull((step as HandshakeStep.Success).session.newResumeKey)
    }

    // --- Host verification ---------------------------------------------------

    @Test
    fun wrongHostProofIsRejectedAndEndsTheHandshake() {
        val handshake = pairingHandshake()
        handshake.onFrame(hello(serverNonceA))
        failFor(ConnectionFailure.HOST_NOT_VERIFIED, handshake, authOk("pair", pairClientProof))
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, handshake, authOk("pair", pairHostProof))
    }

    @Test
    fun authOkWithAnotherMethodIsRejected() {
        val handshake = pairingHandshake()
        handshake.onFrame(hello(serverNonceA))
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, handshake, authOk("resume", pairHostProof))
    }

    @Test
    fun negativeTtlIsRejected() {
        val handshake = pairingHandshake()
        handshake.onFrame(hello(serverNonceA))
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, handshake, authOk("pair", pairHostProof, ttl = -1))
    }

    // --- Errors reported by the host -----------------------------------------

    @Test
    fun errorCodesMapToFailuresWhilePairing() {
        val expectations = mapOf(
            "AUTH_FAILED" to ConnectionFailure.WRONG_CODE,
            "RESUME_REJECTED" to ConnectionFailure.RESUME_REJECTED,
            "BUSY" to ConnectionFailure.HOST_BUSY,
            "RATE_LIMITED" to ConnectionFailure.RATE_LIMITED,
            "AUTH_TIMEOUT" to ConnectionFailure.AUTH_TIMEOUT,
            "UNSUPPORTED_VERSION" to ConnectionFailure.PROTOCOL_MISMATCH,
            "BAD_MESSAGE" to ConnectionFailure.PROTOCOL_MISMATCH,
            "SOMETHING_NEW" to ConnectionFailure.PROTOCOL_MISMATCH,
        )
        for ((code, failure) in expectations) {
            val handshake = pairingHandshake()
            handshake.onFrame(hello(serverNonceA))
            failFor(failure, handshake, errorFrame(code))
        }
    }

    @Test
    fun authFailedWhileResumingMeansTheStoredKeyIsNoGood() {
        val handshake = resumeHandshake()
        handshake.onFrame(hello(serverNonceB))
        failFor(ConnectionFailure.RESUME_REJECTED, handshake, errorFrame("AUTH_FAILED"))
    }

    @Test
    fun errorBeforeHelloIsHandled() {
        failFor(ConnectionFailure.HOST_BUSY, pairingHandshake(), errorFrame("BUSY"))
        failFor(ConnectionFailure.RATE_LIMITED, pairingHandshake(), errorFrame("RATE_LIMITED"))
    }

    @Test
    fun byeEndsTheHandshakeAsHostClosed() {
        failFor(
            ConnectionFailure.HOST_CLOSED,
            pairingHandshake(),
            """{"v":1,"type":"bye","reason":"host_shutdown"}""",
        )
        val handshake = pairingHandshake()
        handshake.onFrame(hello(serverNonceA))
        failFor(ConnectionFailure.HOST_CLOSED, handshake, """{"v":1,"type":"bye"}""")
    }

    // --- Protocol violations -------------------------------------------------

    @Test
    fun malformedFramesAreProtocolMismatches() {
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, pairingHandshake(), "garbage")
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, pairingHandshake(), """{"v":2,"type":"hello"}""")
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, pairingHandshake(), """{"v":1,"type":"move","dx":1,"dy":1}""")
    }

    @Test
    fun badServerNoncesAreRejected() {
        for (nonce in listOf(
            "AAECAwQFBgcICQoLDA0ODw", // padding stripped
            "AAECAwQFBgcICQoL", // 12 bytes
            "!!!!!!!!!!!!!!!!!!!!!!==", // not base64
            "", // empty
            "A".repeat(100), // far too long
            "AAECAwQFBgcICQoLDA0ODx==", // non-canonical trailing bits
        )) {
            failFor(ConnectionFailure.PROTOCOL_MISMATCH, pairingHandshake(), hello(nonce))
        }
    }

    @Test
    fun authOkBeforeHelloIsRejected() {
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, pairingHandshake(), authOk("pair", pairHostProof))
    }

    @Test
    fun secondHelloIsRejected() {
        val handshake = pairingHandshake()
        handshake.onFrame(hello(serverNonceA))
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, handshake, hello(serverNonceA))
    }

    @Test
    fun framesAfterSuccessAreNotAcceptedByTheHandshake() {
        val handshake = pairingHandshake()
        handshake.onFrame(hello(serverNonceA))
        handshake.onFrame(authOk("pair", pairHostProof))
        failFor(ConnectionFailure.PROTOCOL_MISMATCH, handshake, hello(serverNonceA))
    }

    // --- Construction rules --------------------------------------------------

    @Test
    fun constructorsRejectInvalidInput() {
        assertRejectedArgument { AuthCredentials.Pairing("123 456") }
        assertRejectedArgument { AuthCredentials.Pairing("12345") }
        assertRejectedArgument { AuthCredentials.Resume(ByteArray(0)) }
        assertRejectedArgument {
            ClientHandshake(AuthCredentials.Pairing(pairingCode), "NOT-A-UUID", "Pixel 8")
        }
    }

    @Test
    fun defaultNonceGeneratorProducesAValidAuthFrame() {
        val handshake = ClientHandshake(AuthCredentials.Pairing(pairingCode), deviceId, "Pixel 8")
        val step = handshake.onFrame(hello(serverNonceA)) as HandshakeStep.Send
        val json = JSONObject(step.frame)
        assertEquals(24, json.getString("clientNonce").length)
        assertTrue(json.getString("proof").matches(Regex("[0-9a-f]{64}")))
    }
}