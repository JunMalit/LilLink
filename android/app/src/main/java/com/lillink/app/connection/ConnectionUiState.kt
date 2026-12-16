package com.lillink.app.connection

import com.lillink.app.network.ConnectionState

/** A paired laptop the phone may be able to reconnect to without the code. */
data class SavedHost(
    val host: String,
    val port: Int,
    val hostName: String,
    /** False once the laptop has probably forgotten this phone (the code is needed again). */
    val canResume: Boolean,
)

/** Everything the UI needs to draw the connection screens. */
data class ConnectionUiState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    val savedHost: SavedHost? = null,
)

/** What is wrong with the address, port or code the user typed. */
enum class InputError { INVALID_HOST, INVALID_PORT, INVALID_CODE }