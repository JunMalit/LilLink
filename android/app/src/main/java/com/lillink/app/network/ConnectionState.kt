package com.lillink.app.network

/** The state of the connection to the host, as seen by the rest of the app. */
sealed interface ConnectionState {
    /** No connection and no attempt in progress. */
    data object Disconnected : ConnectionState

    /** Opening the WebSocket. */
    data object Connecting : ConnectionState

    /** The socket is open and the handshake is running. */
    data object Authenticating : ConnectionState

    /** Authenticated and verified. Mouse commands can be sent. */
    data class Connected(val session: AuthenticatedSession) : ConnectionState

    /** The attempt or session ended abnormally. */
    data class Failed(val reason: ConnectionFailure) : ConnectionState
}

/**
 * Receives every state change of a [LilLinkClient].
 *
 * Called on a background thread, while the client holds an internal lock so that changes
 * arrive in order. Implementations must return quickly and must not block or wait for other
 * threads (updating a StateFlow is fine).
 */
fun interface ConnectionListener {
    fun onStateChanged(state: ConnectionState)
}

/** Everything needed to open one connection. Validates the address and port on creation. */
class ConnectionRequest(
    val host: String,
    val port: Int,
    val credentials: AuthCredentials,
    val deviceId: String,
    val clientName: String,
) {
    init {
        require(HostAddressValidator.normalizeHost(host) == host) { "Host is not an allowed address" }
        require(port in HostAddressValidator.MIN_PORT..HostAddressValidator.MAX_PORT) {
            "Port out of range"
        }
        require(ProtocolCrypto.isValidDeviceId(deviceId)) { "Invalid deviceId" }
    }
}