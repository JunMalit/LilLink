package com.lillink.app.connection

import com.lillink.app.network.AuthCredentials
import com.lillink.app.network.AuthenticatedSession
import com.lillink.app.network.ConnectionFailure
import com.lillink.app.network.ConnectionListener
import com.lillink.app.network.ConnectionRequest
import com.lillink.app.network.ConnectionState
import com.lillink.app.network.HostAddressValidator
import com.lillink.app.network.HostConnection
import com.lillink.app.network.ProtocolCrypto
import com.lillink.app.storage.DeviceIdentityStore
import com.lillink.app.storage.TrustStore
import com.lillink.app.storage.TrustedHost

/**
 * Decides what the app does with its connection: validating what the user typed, saving trust
 * after pairing, forgetting it when the host no longer knows the phone, and dropping the
 * connection when the app leaves the foreground and resuming it when it returns.
 *
 * Plain Kotlin with no Android classes, so it is unit-tested with a fake [HostConnection]. The
 * ViewModel owns one instance and turns [onUiState] into Compose state.
 *
 * Threading: UI methods are called on the main thread, while connection events arrive on a
 * network thread (while the client holds its lock). This class therefore never calls into the
 * connection while holding its own lock, so the two locks can never deadlock.
 */
class ConnectionController(
    connectionFactory: (ConnectionListener) -> HostConnection,
    private val trustStore: TrustStore,
    private val identityStore: DeviceIdentityStore,
    private val clientName: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onUiState: (ConnectionUiState) -> Unit,
) {
    private class Target(val host: String, val port: Int)

    private sealed interface ParsedInput {
        class Valid(val host: String, val port: Int, val code: String) : ParsedInput
        class Invalid(val error: InputError) : ParsedInput
    }

    private val stateLock = Any()

    // Guarded by [stateLock].
    private var target: Target? = null
    private var lastConnection: ConnectionState = ConnectionState.Disconnected
    private var userDisconnected = false
    private var resumeOnStart = false

    private val connection: HostConnection = connectionFactory(ConnectionListener { onConnectionState(it) })

    /** The state to show before anything has happened. */
    fun initialState(): ConnectionUiState = buildState(ConnectionState.Disconnected)

    /** Checks what the user typed without doing anything. Returns null if it is all valid. */
    fun validatePairingInput(hostInput: String, portInput: String, codeInput: String): InputError? =
        (parse(hostInput, portInput, codeInput) as? ParsedInput.Invalid)?.error

    /** Starts pairing with a new laptop. Returns an [InputError] instead if the input is invalid. */
    fun pair(hostInput: String, portInput: String, codeInput: String): InputError? =
        when (val parsed = parse(hostInput, portInput, codeInput)) {
            is ParsedInput.Invalid -> parsed.error
            is ParsedInput.Valid -> {
                start(parsed.host, parsed.port, AuthCredentials.Pairing(parsed.code))
                null
            }
        }

    /**
     * Reconnects to the saved laptop with its stored key, without the code.
     * Returns false (and does nothing) if no laptop is saved or the host has probably forgotten us.
     */
    fun reconnect(): Boolean {
        val trusted = trustStore.load()
        if (trusted == null || trusted.isExpired(clock())) {
            // Make sure the screen stops offering a reconnect that cannot work.
            refresh()
            return false
        }
        start(trusted.host, trusted.port, AuthCredentials.Resume(trusted.resumeKey))
        return true
    }

    /** The user pressed Disconnect or Cancel. Never resumed automatically afterwards. */
    fun disconnect() {
        synchronized(stateLock) {
            userDisconnected = true
            resumeOnStart = false
        }
        connection.disconnect()
    }

    /** Forgets the saved laptop, so the code is needed next time. */
    fun forgetHost() {
        trustStore.clear()
        refresh()
    }

    /** The app left the foreground: drop the connection but remember to resume it. */
    fun onAppStopped() {
        val active = synchronized(stateLock) {
            val state = lastConnection
            val isActive = state is ConnectionState.Connecting ||
                state is ConnectionState.Authenticating ||
                state is ConnectionState.Connected
            resumeOnStart = isActive && !userDisconnected
            isActive
        }
        if (active) connection.stopForBackground()
    }

    /** The app is visible again: resume if it was dropped by [onAppStopped]. */
    fun onAppStarted() {
        val shouldResume = synchronized(stateLock) {
            val resume = resumeOnStart && !userDisconnected
            resumeOnStart = false
            resume
        }
        if (shouldResume) reconnect() else refresh()
    }

    fun sendMove(dx: Int, dy: Int): Boolean = connection.sendMove(dx, dy)

    fun sendClick(button: String): Boolean = connection.sendClick(button)

    fun sendScroll(dx: Int, dy: Int): Boolean = connection.sendScroll(dx, dy)

    /** Presses or releases a button. The caller must send an "up" for every "down". */
    fun sendButton(button: String, action: String): Boolean = connection.sendButton(button, action)

    /** Releases the connection for good (the ViewModel is being destroyed). */
    fun release() = connection.shutdown()

    // --- Internals -----------------------------------------------------------

    private fun parse(hostInput: String, portInput: String, codeInput: String): ParsedInput {
        val host = HostAddressValidator.normalizeHost(hostInput)
            ?: return ParsedInput.Invalid(InputError.INVALID_HOST)
        val port = HostAddressValidator.parsePort(portInput)
            ?: return ParsedInput.Invalid(InputError.INVALID_PORT)
        val code = ProtocolCrypto.normalizePairingCode(codeInput)
            ?: return ParsedInput.Invalid(InputError.INVALID_CODE)
        return ParsedInput.Valid(host, port, code)
    }

    private fun start(host: String, port: Int, credentials: AuthCredentials) {
        synchronized(stateLock) {
            target = Target(host, port)
            userDisconnected = false
            resumeOnStart = false
        }
        connection.connect(
            ConnectionRequest(host, port, credentials, identityStore.getOrCreateDeviceId(), clientName),
        )
    }

    /** Called by the connection, possibly on a network thread. */
    private fun onConnectionState(state: ConnectionState) {
        val previous = synchronized(stateLock) {
            val before = lastConnection
            lastConnection = state
            before
        }
        val now = clock()
        when (state) {
            is ConnectionState.Connected -> saveTrust(state.session, now)
            is ConnectionState.Failed -> {
                // The host restarted or timed us out: the stored key is worthless now.
                if (state.reason == ConnectionFailure.RESUME_REJECTED) trustStore.clear()
                if (previous is ConnectionState.Connected) trustStore.markSeen(now)
            }
            is ConnectionState.Disconnected ->
                // The host restarts the phone's trust window when a session ends.
                if (previous is ConnectionState.Connected) trustStore.markSeen(now)
            else -> Unit
        }
        publish(state)
    }

    private fun saveTrust(session: AuthenticatedSession, now: Long) {
        val current = synchronized(stateLock) { target } ?: return
        // After pairing the key is new; after a resume the stored key stays the same.
        val key = session.newResumeKey
            ?: trustStore.load()
                ?.takeIf { it.host == current.host && it.port == current.port }
                ?.resumeKey
            ?: return
        trustStore.save(
            TrustedHost(current.host, current.port, session.hostName, key, session.resumeTtlSeconds, now),
        )
    }

    private fun publish(state: ConnectionState) = onUiState(buildState(state))

    /** Re-publishes the current state, recomputing what depends on the clock or on storage. */
    private fun refresh() = publish(synchronized(stateLock) { lastConnection })

    private fun buildState(state: ConnectionState): ConnectionUiState {
        val now = clock()
        val saved = trustStore.load()?.let {
            SavedHost(it.host, it.port, it.hostName, canResume = !it.isExpired(now))
        }
        return ConnectionUiState(connection = state, savedHost = saved)
    }
}