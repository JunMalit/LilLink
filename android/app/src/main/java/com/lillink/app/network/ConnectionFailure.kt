package com.lillink.app.network

/**
 * Why a connection attempt or session ended abnormally.
 *
 * The UI maps each value to a user-facing message (docs/PROTOCOL.md section 7.3).
 * Messages are deliberately not stored here, so wording and translation stay in the UI layer.
 */
enum class ConnectionFailure {
    /** The pairing code was wrong (AUTH_FAILED while pairing). */
    WRONG_CODE,

    /** The host does not know this phone (any more): delete the resume key and ask for the code. */
    RESUME_REJECTED,

    /** Another phone is connected to the host. */
    HOST_BUSY,

    /** Too many attempts: the host is locked out for about 30 seconds. */
    RATE_LIMITED,

    /** The host gave up waiting for authentication, or the phone's own deadline passed. */
    AUTH_TIMEOUT,

    /** Version mismatch, a malformed frame, or any other violation of the protocol. */
    PROTOCOL_MISMATCH,

    /** The host's proof did not verify, so it does not know the secret. Possible impostor. */
    HOST_NOT_VERIFIED,

    /** The host said goodbye (for example because it is shutting down). */
    HOST_CLOSED,

    /** An established connection dropped, or the keepalive timed out. */
    CONNECTION_LOST,

    /** The host could not be reached at all. */
    UNREACHABLE;

    companion object {
        /**
         * Maps an `error.code` from the host to a failure.
         *
         * [method] is the authentication method that was in use: AUTH_FAILED means "wrong code"
         * while pairing, but while resuming it means the stored key is no longer good, so the
         * phone must fall back to asking for the code.
         */
        fun fromErrorCode(code: String, method: String): ConnectionFailure = when (code) {
            ProtocolConstants.ERROR_AUTH_FAILED ->
                if (method == ProtocolConstants.METHOD_RESUME) RESUME_REJECTED else WRONG_CODE
            ProtocolConstants.ERROR_RESUME_REJECTED -> RESUME_REJECTED
            ProtocolConstants.ERROR_BUSY -> HOST_BUSY
            ProtocolConstants.ERROR_RATE_LIMITED -> RATE_LIMITED
            ProtocolConstants.ERROR_AUTH_TIMEOUT -> AUTH_TIMEOUT
            // UNSUPPORTED_VERSION, BAD_MESSAGE and any code this app does not know.
            else -> PROTOCOL_MISMATCH
        }

        /**
         * Maps a WebSocket close code received from the host to a failure.
         *
         * This is a fallback for when no `error` frame explained the close: the host sends the
         * frame first, so normally [fromErrorCode] has already decided. The 4001 code covers
         * several causes (wrong code, unknown device, timeout), so it is mapped by [method].
         */
        fun fromCloseCode(code: Int, method: String): ConnectionFailure = when (code) {
            ProtocolConstants.CLOSE_NORMAL, ProtocolConstants.CLOSE_GOING_AWAY -> HOST_CLOSED
            ProtocolConstants.CLOSE_AUTH_FAILED ->
                if (method == ProtocolConstants.METHOD_RESUME) RESUME_REJECTED else WRONG_CODE
            ProtocolConstants.CLOSE_PROTOCOL_ERROR -> PROTOCOL_MISMATCH
            ProtocolConstants.CLOSE_BUSY -> HOST_BUSY
            ProtocolConstants.CLOSE_RATE_LIMITED -> RATE_LIMITED
            // Includes 1011 (keepalive timeout) and anything unexpected.
            else -> CONNECTION_LOST
        }
    }
}