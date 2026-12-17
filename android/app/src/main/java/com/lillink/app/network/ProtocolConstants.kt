package com.lillink.app.network

/**
 * Constants of Lil Link wire protocol v1.
 *
 * Mirrors docs/PROTOCOL.md and windows-host/protocol.py + config.py. If a value here
 * changes, PROTOCOL.md and the host must change with it.
 */
object ProtocolConstants {

    // --- Transport -----------------------------------------------------------
    const val VERSION = 1
    const val DEFAULT_PORT = 8765
    const val ENDPOINT_PATH = "/lillink"
    const val MAX_MESSAGE_BYTES = 1024

    // --- Sizes and limits ----------------------------------------------------
    const val NONCE_BYTES = 16
    const val PAIRING_CODE_LENGTH = 6
    const val MAX_MOVE_DELTA = 1000

    /** Largest |dx| or |dy| in one `scroll` message. */
    const val MAX_SCROLL_DELTA = 1200

    /** One mouse-wheel notch, in `scroll` units (Windows' WHEEL_DELTA). */
    const val SCROLL_NOTCH = 120

    // --- Timing (phone side) -------------------------------------------------
    const val CONNECT_TIMEOUT_SECONDS = 5L
    /** The host closes the connection if auth is not completed within 10 s. */
    const val AUTH_TIMEOUT_SECONDS = 10L

    // --- Message types -------------------------------------------------------
    const val TYPE_HELLO = "hello"
    const val TYPE_AUTH = "auth"
    const val TYPE_AUTH_OK = "authOk"
    const val TYPE_ERROR = "error"
    const val TYPE_BYE = "bye"
    const val TYPE_MOVE = "move"
    const val TYPE_CLICK = "click"
    const val TYPE_SCROLL = "scroll"
    const val TYPE_BUTTON = "button"

    // --- Authentication ------------------------------------------------------
    const val METHOD_PAIR = "pair"
    const val METHOD_RESUME = "resume"
    const val ROLE_CLIENT = "client"
    const val ROLE_HOST = "host"

    // --- Mouse buttons -------------------------------------------------------
    const val BUTTON_LEFT = "left"
    const val BUTTON_RIGHT = "right"

    // --- Button actions (the "action" field of a button message) -------------
    const val ACTION_DOWN = "down"
    const val ACTION_UP = "up"

    // --- Error codes (the "code" field of an error message) ------------------
    const val ERROR_AUTH_FAILED = "AUTH_FAILED"
    const val ERROR_BUSY = "BUSY"
    const val ERROR_BAD_MESSAGE = "BAD_MESSAGE"
    const val ERROR_UNSUPPORTED_VERSION = "UNSUPPORTED_VERSION"
    const val ERROR_RATE_LIMITED = "RATE_LIMITED"
    const val ERROR_AUTH_TIMEOUT = "AUTH_TIMEOUT"
    const val ERROR_RESUME_REJECTED = "RESUME_REJECTED"

    // --- WebSocket close codes -----------------------------------------------
    const val CLOSE_NORMAL = 1000
    const val CLOSE_GOING_AWAY = 1001
    const val CLOSE_KEEPALIVE_TIMEOUT = 1011
    const val CLOSE_AUTH_FAILED = 4001
    const val CLOSE_PROTOCOL_ERROR = 4002
    const val CLOSE_BUSY = 4003
    const val CLOSE_RATE_LIMITED = 4004

    // --- "bye" reasons sent by the phone -------------------------------------
    const val BYE_USER_DISCONNECT = "user_disconnect"
    const val BYE_APP_STOPPED = "app_stopped"
}