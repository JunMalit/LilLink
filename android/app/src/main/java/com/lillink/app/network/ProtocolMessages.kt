package com.lillink.app.network

import org.json.JSONException
import org.json.JSONObject

/** A validated message sent by the host. */
sealed interface ServerMessage {
    data class Hello(val nonce: String, val hostName: String) : ServerMessage

    data class AuthOk(
        val sessionId: String,
        val method: String,
        val hostProof: String,
        val resumeTtlSeconds: Long,
    ) : ServerMessage

    data class Error(val code: String, val message: String) : ServerMessage

    data class Bye(val reason: String?) : ServerMessage
}

/** Thrown when a frame from the host is not valid protocol v1. */
class MessageParseException(
    val reason: Reason,
    message: String,
) : Exception(message) {
    enum class Reason { MALFORMED, UNSUPPORTED_VERSION }
}

/**
 * Builds and parses protocol v1 JSON frames (docs/PROTOCOL.md section 3).
 *
 * Uses the org.json classes that ship with Android, so no extra dependency is needed.
 * Nothing here logs frame contents: frames can contain proofs.
 */
object ProtocolMessages {

    private const val MAX_DISPLAY_NAME_LENGTH = 64
    private const val FALLBACK_HOST_NAME = "Host"

    // --- Building frames sent to the host ------------------------------------

    fun buildAuth(
        method: String,
        deviceId: String,
        clientNonce: String,
        clientName: String,
        proof: String,
    ): String = JSONObject()
        .put("v", ProtocolConstants.VERSION)
        .put("type", ProtocolConstants.TYPE_AUTH)
        .put("method", method)
        .put("deviceId", deviceId)
        .put("clientNonce", clientNonce)
        .put("clientName", sanitizeDisplayName(clientName, "Android phone"))
        .put("proof", proof)
        .toString()

    fun buildBye(reason: String): String = JSONObject()
        .put("v", ProtocolConstants.VERSION)
        .put("type", ProtocolConstants.TYPE_BYE)
        .put("reason", reason)
        .toString()

    fun buildMove(dx: Int, dy: Int): String {
        require(dx in -ProtocolConstants.MAX_MOVE_DELTA..ProtocolConstants.MAX_MOVE_DELTA) {
            "dx out of range"
        }
        require(dy in -ProtocolConstants.MAX_MOVE_DELTA..ProtocolConstants.MAX_MOVE_DELTA) {
            "dy out of range"
        }
        return JSONObject()
            .put("v", ProtocolConstants.VERSION)
            .put("type", ProtocolConstants.TYPE_MOVE)
            .put("dx", dx)
            .put("dy", dy)
            .toString()
    }

    fun buildClick(button: String): String {
        requireKnownButton(button)
        return JSONObject()
            .put("v", ProtocolConstants.VERSION)
            .put("type", ProtocolConstants.TYPE_CLICK)
            .put("button", button)
            .toString()
    }

    /**
     * Mouse-wheel scrolling: 120 units is one notch, positive [dy] scrolls up and positive [dx]
     * scrolls right. The host applies the values unchanged.
     */
    fun buildScroll(dx: Int, dy: Int): String {
        require(dx in -ProtocolConstants.MAX_SCROLL_DELTA..ProtocolConstants.MAX_SCROLL_DELTA) {
            "dx out of range"
        }
        require(dy in -ProtocolConstants.MAX_SCROLL_DELTA..ProtocolConstants.MAX_SCROLL_DELTA) {
            "dy out of range"
        }
        return JSONObject()
            .put("v", ProtocolConstants.VERSION)
            .put("type", ProtocolConstants.TYPE_SCROLL)
            .put("dx", dx)
            .put("dy", dy)
            .toString()
    }

    /** Presses or releases a mouse button, for click-and-drag. Every down needs a matching up. */
    fun buildButton(button: String, action: String): String {
        requireKnownButton(button)
        require(action == ProtocolConstants.ACTION_DOWN || action == ProtocolConstants.ACTION_UP) {
            "unknown action"
        }
        return JSONObject()
            .put("v", ProtocolConstants.VERSION)
            .put("type", ProtocolConstants.TYPE_BUTTON)
            .put("button", button)
            .put("action", action)
            .toString()
    }

    private fun requireKnownButton(button: String) {
        require(button == ProtocolConstants.BUTTON_LEFT || button == ProtocolConstants.BUTTON_RIGHT) {
            "unknown button"
        }
    }

    // --- Parsing frames received from the host -------------------------------

    /** Parses one text frame from the host, or throws [MessageParseException]. */
    fun parseServerMessage(raw: String): ServerMessage {
        if (raw.toByteArray(Charsets.UTF_8).size > ProtocolConstants.MAX_MESSAGE_BYTES) {
            throw malformed("Frame is too large.")
        }
        val json = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            throw malformed("Frame is not a JSON object.")
        }

        val version = json.opt("v")
        if (version !is Int) throw malformed("Missing or invalid protocol version.")
        if (version != ProtocolConstants.VERSION) {
            throw MessageParseException(
                MessageParseException.Reason.UNSUPPORTED_VERSION,
                "Unsupported protocol version.",
            )
        }

        return when (requireString(json, "type")) {
            ProtocolConstants.TYPE_HELLO -> ServerMessage.Hello(
                nonce = requireString(json, "nonce"),
                hostName = sanitizeDisplayName(requireString(json, "hostName"), FALLBACK_HOST_NAME),
            )
            ProtocolConstants.TYPE_AUTH_OK -> ServerMessage.AuthOk(
                sessionId = requireString(json, "sessionId"),
                method = requireString(json, "method"),
                hostProof = requireString(json, "hostProof"),
                resumeTtlSeconds = requireWholeNumber(json, "resumeTtlSeconds"),
            )
            ProtocolConstants.TYPE_ERROR -> ServerMessage.Error(
                code = requireString(json, "code"),
                // The text is informational only and is never shown or parsed.
                message = json.opt("message") as? String ?: "",
            )
            ProtocolConstants.TYPE_BYE -> ServerMessage.Bye(reason = json.opt("reason") as? String)
            else -> throw malformed("Unsupported message type.")
        }
    }

    /**
     * Makes untrusted display text safe to show: removes control characters, trims,
     * limits the length, and falls back to [fallback] if nothing is left.
     */
    fun sanitizeDisplayName(value: String, fallback: String): String {
        val cleaned = value.filterNot { it.isISOControl() }.trim()
        return cleaned.take(MAX_DISPLAY_NAME_LENGTH).ifEmpty { fallback }
    }

    private fun requireString(json: JSONObject, key: String): String =
        json.opt(key) as? String ?: throw malformed("Missing or invalid '$key'.")

    private fun requireWholeNumber(json: JSONObject, key: String): Long =
        when (val value = json.opt(key)) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw malformed("Missing or invalid '$key'.")
        }

    private fun malformed(message: String) =
        MessageParseException(MessageParseException.Reason.MALFORMED, message)
}