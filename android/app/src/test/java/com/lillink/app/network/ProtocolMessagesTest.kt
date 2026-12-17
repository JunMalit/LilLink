package com.lillink.app.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProtocolMessagesTest {

    private val deviceId = "123e4567-e89b-12d3-a456-426614174000"
    private val nonce = "EBESExQVFhcYGRobHB0eHw=="
    private val proof = "2521eeed25b9b2e9ad8a9b10eda6db41e05375496de850fc21a2847ed7323caa"

    private fun assertRejectedArgument(block: () -> Unit) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }

    private fun assertParseFails(raw: String, reason: MessageParseException.Reason) {
        try {
            ProtocolMessages.parseServerMessage(raw)
        } catch (e: MessageParseException) {
            assertEquals(reason, e.reason)
            return
        }
        fail("expected MessageParseException for: $raw")
    }

    // --- Building ------------------------------------------------------------

    @Test
    fun authFrameHasExactlyTheDocumentedFields() {
        val json = JSONObject(ProtocolMessages.buildAuth("pair", deviceId, nonce, "Pixel 8", proof))
        assertEquals(7, json.length())
        assertEquals(1, json.get("v"))
        assertEquals("auth", json.getString("type"))
        assertEquals("pair", json.getString("method"))
        assertEquals(deviceId, json.getString("deviceId"))
        assertEquals(nonce, json.getString("clientNonce"))
        assertEquals("Pixel 8", json.getString("clientName"))
        assertEquals(proof, json.getString("proof"))
    }

    @Test
    fun authFrameSanitizesClientName() {
        val withControl = JSONObject(
            ProtocolMessages.buildAuth("pair", deviceId, nonce, "Pi\u0000xel\n 8", proof),
        )
        assertEquals("Pixel 8", withControl.getString("clientName"))

        val tooLong = JSONObject(
            ProtocolMessages.buildAuth("pair", deviceId, nonce, "x".repeat(200), proof),
        )
        assertEquals(64, tooLong.getString("clientName").length)

        val empty = JSONObject(ProtocolMessages.buildAuth("pair", deviceId, nonce, "  ", proof))
        assertEquals("Android phone", empty.getString("clientName"))
    }

    @Test
    fun authFrameWithLongestNameFitsTheFrameLimit() {
        val frame = ProtocolMessages.buildAuth("resume", deviceId, nonce, "\u00E9".repeat(64), proof)
        assertTrue(frame.toByteArray(Charsets.UTF_8).size <= ProtocolConstants.MAX_MESSAGE_BYTES)
    }

    @Test
    fun moveFrameUsesJsonIntegers() {
        val json = JSONObject(ProtocolMessages.buildMove(12, -5))
        assertEquals(1, json.get("v"))
        assertEquals("move", json.getString("type"))
        assertTrue(json.get("dx") is Int)
        assertTrue(json.get("dy") is Int)
        assertEquals(12, json.getInt("dx"))
        assertEquals(-5, json.getInt("dy"))
    }

    @Test
    fun moveAcceptsTheLimitsAndRejectsBeyond() {
        ProtocolMessages.buildMove(1000, -1000)
        assertRejectedArgument { ProtocolMessages.buildMove(1001, 0) }
        assertRejectedArgument { ProtocolMessages.buildMove(0, -1001) }
    }

    @Test
    fun clickFrame() {
        val left = JSONObject(ProtocolMessages.buildClick("left"))
        assertEquals("click", left.getString("type"))
        assertEquals("left", left.getString("button"))
        assertEquals("right", JSONObject(ProtocolMessages.buildClick("right")).getString("button"))
        assertRejectedArgument { ProtocolMessages.buildClick("middle") }
    }

    @Test
    fun scrollFrameUsesJsonIntegers() {
        val json = JSONObject(ProtocolMessages.buildScroll(-15, 120))
        assertEquals(4, json.length())
        assertEquals(1, json.get("v"))
        assertEquals("scroll", json.getString("type"))
        assertTrue(json.get("dx") is Int)
        assertTrue(json.get("dy") is Int)
        assertEquals(-15, json.getInt("dx"))
        assertEquals(120, json.getInt("dy"))
    }

    @Test
    fun scrollAcceptsTheLimitsAndRejectsBeyond() {
        ProtocolMessages.buildScroll(1200, -1200)
        assertRejectedArgument { ProtocolMessages.buildScroll(1201, 0) }
        assertRejectedArgument { ProtocolMessages.buildScroll(0, -1201) }
    }

    @Test
    fun buttonFrameHasExactlyTheDocumentedFields() {
        val json = JSONObject(ProtocolMessages.buildButton("left", "down"))
        assertEquals(4, json.length())
        assertEquals(1, json.get("v"))
        assertEquals("button", json.getString("type"))
        assertEquals("left", json.getString("button"))
        assertEquals("down", json.getString("action"))
        assertEquals("up", JSONObject(ProtocolMessages.buildButton("right", "up")).getString("action"))
    }

    @Test
    fun buttonRejectsUnknownButtonsAndActions() {
        assertRejectedArgument { ProtocolMessages.buildButton("middle", "down") }
        assertRejectedArgument { ProtocolMessages.buildButton("left", "toggle") }
    }

    @Test
    fun byeFrame() {
        val json = JSONObject(ProtocolMessages.buildBye("user_disconnect"))
        assertEquals("bye", json.getString("type"))
        assertEquals("user_disconnect", json.getString("reason"))
    }

    // --- Parsing -------------------------------------------------------------

    @Test
    fun parsesHello() {
        val message = ProtocolMessages.parseServerMessage(
            """{"v":1,"type":"hello","nonce":"$nonce","hostName":"MY-LAPTOP"}""",
        )
        assertEquals(ServerMessage.Hello(nonce, "MY-LAPTOP"), message)
    }

    @Test
    fun helloHostNameIsSanitized() {
        val cleaned = ProtocolMessages.parseServerMessage(
            """{"v":1,"type":"hello","nonce":"$nonce","hostName":"  LAP\u0007TOP\n"}""",
        ) as ServerMessage.Hello
        assertEquals("LAPTOP", cleaned.hostName)

        val empty = ProtocolMessages.parseServerMessage(
            """{"v":1,"type":"hello","nonce":"$nonce","hostName":"\n\t"}""",
        ) as ServerMessage.Hello
        assertEquals("Host", empty.hostName)
    }

    @Test
    fun parsesAuthOk() {
        val message = ProtocolMessages.parseServerMessage(
            """{"v":1,"type":"authOk","sessionId":"s-1","method":"pair","hostProof":"$proof","resumeTtlSeconds":43200}""",
        )
        assertEquals(ServerMessage.AuthOk("s-1", "pair", proof, 43200L), message)
    }

    @Test
    fun authOkAcceptsLargeIntegersAsLong() {
        val message = ProtocolMessages.parseServerMessage(
            """{"v":1,"type":"authOk","sessionId":"s","method":"pair","hostProof":"$proof","resumeTtlSeconds":3000000000}""",
        ) as ServerMessage.AuthOk
        assertEquals(3000000000L, message.resumeTtlSeconds)
    }

    @Test
    fun parsesErrorWithAndWithoutMessage() {
        assertEquals(
            ServerMessage.Error("BUSY", "in use"),
            ProtocolMessages.parseServerMessage("""{"v":1,"type":"error","code":"BUSY","message":"in use"}"""),
        )
        assertEquals(
            ServerMessage.Error("BUSY", ""),
            ProtocolMessages.parseServerMessage("""{"v":1,"type":"error","code":"BUSY"}"""),
        )
    }

    @Test
    fun parsesByeWithAndWithoutReason() {
        assertEquals(
            ServerMessage.Bye("host_shutdown"),
            ProtocolMessages.parseServerMessage("""{"v":1,"type":"bye","reason":"host_shutdown"}"""),
        )
        assertEquals(
            ServerMessage.Bye(null),
            ProtocolMessages.parseServerMessage("""{"v":1,"type":"bye"}"""),
        )
    }

    @Test
    fun unknownExtraFieldsAreIgnored() {
        val message = ProtocolMessages.parseServerMessage(
            """{"v":1,"type":"bye","reason":"x","future":123}""",
        )
        assertEquals(ServerMessage.Bye("x"), message)
    }

    @Test
    fun rejectsNonJsonAndNonObjects() {
        assertParseFails("not json", MessageParseException.Reason.MALFORMED)
        assertParseFails("[1,2,3]", MessageParseException.Reason.MALFORMED)
        assertParseFails("", MessageParseException.Reason.MALFORMED)
    }

    @Test
    fun rejectsBadVersionField() {
        assertParseFails("""{"type":"bye"}""", MessageParseException.Reason.MALFORMED)
        assertParseFails("""{"v":"1","type":"bye"}""", MessageParseException.Reason.MALFORMED)
        assertParseFails("""{"v":true,"type":"bye"}""", MessageParseException.Reason.MALFORMED)
        assertParseFails("""{"v":1.0,"type":"bye"}""", MessageParseException.Reason.MALFORMED)
    }

    @Test
    fun otherVersionIsReportedAsUnsupportedVersion() {
        assertParseFails("""{"v":2,"type":"bye"}""", MessageParseException.Reason.UNSUPPORTED_VERSION)
    }

    @Test
    fun rejectsUnknownTypeAndMissingFields() {
        assertParseFails("""{"v":1,"type":"move","dx":1,"dy":1}""", MessageParseException.Reason.MALFORMED)
        assertParseFails("""{"v":1}""", MessageParseException.Reason.MALFORMED)
        assertParseFails("""{"v":1,"type":"hello","hostName":"A"}""", MessageParseException.Reason.MALFORMED)
        assertParseFails("""{"v":1,"type":"hello","nonce":5,"hostName":"A"}""", MessageParseException.Reason.MALFORMED)
        assertParseFails("""{"v":1,"type":"error"}""", MessageParseException.Reason.MALFORMED)
    }

    @Test
    fun rejectsBadTtl() {
        assertParseFails(
            """{"v":1,"type":"authOk","sessionId":"s","method":"pair","hostProof":"$proof","resumeTtlSeconds":"43200"}""",
            MessageParseException.Reason.MALFORMED,
        )
        assertParseFails(
            """{"v":1,"type":"authOk","sessionId":"s","method":"pair","hostProof":"$proof","resumeTtlSeconds":1.5}""",
            MessageParseException.Reason.MALFORMED,
        )
        assertParseFails(
            """{"v":1,"type":"authOk","sessionId":"s","method":"pair","hostProof":"$proof"}""",
            MessageParseException.Reason.MALFORMED,
        )
    }

    @Test
    fun rejectsOversizedFrames() {
        val big = """{"v":1,"type":"bye","reason":"${"a".repeat(1100)}"}"""
        assertParseFails(big, MessageParseException.Reason.MALFORMED)
    }
}