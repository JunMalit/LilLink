package com.lillink.app.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * The WebSocket connection to the Lil Link host.
 *
 * A thin layer between OkHttp and [ClientHandshake]: it owns the socket, the deadlines and the
 * state, while all protocol decisions live in the (unit-tested) handshake and message classes.
 * It uses no coroutines and no Android classes; a ViewModel turns [ConnectionListener] callbacks
 * into a StateFlow.
 *
 * Rules enforced here (docs/PROTOCOL.md):
 * - nothing but `auth` is sent before the host has been verified;
 * - a handshake failure closes the socket with 1000 and no `bye`;
 * - an authenticated session ends with `bye` and close 1000;
 * - there is no automatic reconnect. The caller decides when to call [connect] again.
 *
 * Thread safety: every method may be called from any thread. Frames, proofs and keys are never
 * logged; [log] only receives short diagnostics such as exception class names.
 */
class LilLinkClient(
    private val listener: ConnectionListener,
    private val httpClient: OkHttpClient = createHttpClient(),
    private val log: (String) -> Unit = {},
) {
    private val lock = Any()
    private val timer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "lillink-timer").apply { isDaemon = true }
    }

    // Everything below is guarded by [lock].
    private var current: Session? = null
    private var state: ConnectionState = ConnectionState.Disconnected
    private var shutDown = false

    /** The latest published state. */
    val currentState: ConnectionState
        get() = synchronized(lock) { state }

    /**
     * Starts connecting and authenticating. Any earlier attempt or session is ended first (with
     * a goodbye if it was authenticated) and no state is published for it.
     * Progress is reported through the listener.
     */
    fun connect(request: ConnectionRequest) {
        val url = HostAddressValidator.buildUrl(request.host, request.port)
        synchronized(lock) {
            check(!shutDown) { "Client has been shut down" }
            abandonCurrent(ProtocolConstants.BYE_USER_DISCONNECT)

            val session = Session(
                handshake = ClientHandshake(request.credentials, request.deviceId, request.clientName),
                method = request.credentials.method,
            )
            current = session
            publish(ConnectionState.Connecting)
            // One deadline covers opening the socket and authenticating.
            session.deadline = timer.schedule(
                Runnable { onDeadline(session) },
                ProtocolConstants.AUTH_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
            )
            session.socket = httpClient.newWebSocket(Request.Builder().url(url).build(), session)
        }
    }

    /** The user pressed Disconnect: says goodbye if authenticated, then closes. */
    fun disconnect() = endSession(ProtocolConstants.BYE_USER_DISCONNECT)

    /** The app left the foreground: says goodbye if authenticated, then closes. */
    fun stopForBackground() = endSession(ProtocolConstants.BYE_APP_STOPPED)

    /** Sends a relative mouse move. Returns false if there is no authenticated session. */
    fun sendMove(dx: Int, dy: Int): Boolean = send(ProtocolMessages.buildMove(dx, dy))

    /** Sends a click. Returns false if there is no authenticated session. */
    fun sendClick(button: String): Boolean = send(ProtocolMessages.buildClick(button))

    /** Sends mouse-wheel scrolling (120 units = one notch). Returns false if not authenticated. */
    fun sendScroll(dx: Int, dy: Int): Boolean = send(ProtocolMessages.buildScroll(dx, dy))

    /** Presses or releases a button (click-and-drag). Returns false if not authenticated. */
    fun sendButton(button: String, action: String): Boolean =
        send(ProtocolMessages.buildButton(button, action))

    /** Ends any connection (without a state update) and releases the timer thread. The client cannot be reused. */
    fun shutdown() {
        synchronized(lock) {
            if (shutDown) return
            shutDown = true
            abandonCurrent(ProtocolConstants.BYE_APP_STOPPED)
        }
        timer.shutdownNow()
    }

    // --- Internals (call with [lock] held unless stated otherwise) -----------

    private fun send(frame: String): Boolean {
        val socket = synchronized(lock) {
            current?.takeIf { it.authenticated && !it.finished }?.socket
        } ?: return false
        return socket.send(frame)
    }

    private fun endSession(byeReason: String) {
        synchronized(lock) {
            val session = current ?: return
            closeSession(session, byeReason)
            publish(ConnectionState.Disconnected)
        }
    }

    /** Ends [current] without publishing a state: used when it is being replaced or released. */
    private fun abandonCurrent(byeReason: String) {
        val session = current ?: return
        closeSession(session, byeReason)
    }

    /**
     * Ends [session] the way the protocol asks: `bye` and close 1000 if it was authenticated,
     * a plain close 1000 if only the handshake was running, and a hard cancel if the socket
     * never opened.
     */
    private fun closeSession(session: Session, byeReason: String) {
        val socket = session.socket
        val wasAuthenticated = session.authenticated
        val wasOpen = session.opened
        session.finish()
        when {
            wasAuthenticated -> {
                socket?.send(ProtocolMessages.buildBye(byeReason))
                socket?.close(ProtocolConstants.CLOSE_NORMAL, null)
            }
            wasOpen -> socket?.close(ProtocolConstants.CLOSE_NORMAL, null)
            else -> socket?.cancel()
        }
    }

    private fun onDeadline(session: Session) {
        synchronized(lock) {
            if (!session.active || session.authenticated) return
            log("Connect/authenticate deadline passed")
            session.abort(ConnectionFailure.AUTH_TIMEOUT)
        }
    }

    private fun publish(newState: ConnectionState) {
        state = newState
        listener.onStateChanged(newState)
    }

    /** One connection attempt. Callbacks from an attempt that has been replaced are ignored. */
    private inner class Session(
        val handshake: ClientHandshake,
        val method: String,
    ) : WebSocketListener() {
        var socket: WebSocket? = null
        var deadline: ScheduledFuture<*>? = null
        var opened = false
        var authenticated = false
        var finished = false

        val active: Boolean
            get() = !finished && current === this

        fun finish() {
            finished = true
            deadline?.cancel(false)
            if (current === this) current = null
        }

        /** Ends the attempt with a graceful close (code 1000, no bye) and reports [reason]. */
        fun fail(reason: ConnectionFailure) {
            finish()
            socket?.close(ProtocolConstants.CLOSE_NORMAL, null)
            publish(ConnectionState.Failed(reason))
        }

        /** Ends the attempt by dropping the connection immediately and reports [reason]. */
        fun abort(reason: ConnectionFailure) {
            finish()
            socket?.cancel()
            publish(ConnectionState.Failed(reason))
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            synchronized(lock) {
                if (!active) return
                opened = true
                publish(ConnectionState.Authenticating)
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            synchronized(lock) {
                if (!active) return
                if (authenticated) handleAuthenticatedFrame(text) else handleHandshakeFrame(text)
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            synchronized(lock) {
                if (!active) return
                log("Unexpected binary frame")
                fail(ConnectionFailure.PROTOCOL_MISMATCH)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(lock) {
                if (!active) return
                log("Host is closing the connection, code $code")
                // 4003 after authentication means "replaced by a newer session", not "busy".
                val failure =
                    if (authenticated && code == ProtocolConstants.CLOSE_BUSY) {
                        ConnectionFailure.CONNECTION_LOST
                    } else {
                        ConnectionFailure.fromCloseCode(code, method)
                    }
                fail(failure)
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(lock) {
                if (!active) return
                abort(ConnectionFailure.CONNECTION_LOST)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            synchronized(lock) {
                if (!active) return
                log("Transport failure: ${t.javaClass.simpleName}: ${t.message}")
                val failure = when {
                    // Something answered over HTTP but did not accept the WebSocket upgrade.
                    response != null -> ConnectionFailure.PROTOCOL_MISMATCH
                    !opened -> ConnectionFailure.UNREACHABLE
                    else -> ConnectionFailure.CONNECTION_LOST
                }
                abort(failure)
            }
        }

        private fun handleHandshakeFrame(text: String) {
            when (val step = handshake.onFrame(text)) {
                is HandshakeStep.Send -> {
                    if (socket?.send(step.frame) != true) abort(ConnectionFailure.CONNECTION_LOST)
                }
                is HandshakeStep.Success -> {
                    authenticated = true
                    deadline?.cancel(false)
                    publish(ConnectionState.Connected(step.session))
                }
                is HandshakeStep.Failure -> fail(step.reason)
            }
        }

        /** After authentication the host only ever sends `error` or `bye`. */
        private fun handleAuthenticatedFrame(text: String) {
            val message = try {
                ProtocolMessages.parseServerMessage(text)
            } catch (e: MessageParseException) {
                fail(ConnectionFailure.PROTOCOL_MISMATCH)
                return
            }
            when (message) {
                is ServerMessage.Error -> fail(ConnectionFailure.fromErrorCode(message.code, method))
                is ServerMessage.Bye -> fail(ConnectionFailure.HOST_CLOSED)
                is ServerMessage.Hello, is ServerMessage.AuthOk ->
                    fail(ConnectionFailure.PROTOCOL_MISMATCH)
            }
        }
    }

    companion object {
        /**
         * How often this client pings the host. The host pings every 5 s on its side; this
         * detects a host that vanished (laptop asleep, Wi-Fi gone) within about 20 s.
         */
        const val CLIENT_PING_INTERVAL_SECONDS = 10L

        fun createHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .socketFactory(LowLatencySocketFactory())
            .connectTimeout(ProtocolConstants.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .pingInterval(CLIENT_PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}

private class LowLatencySocketFactory : SocketFactory() {
    private val delegate = SocketFactory.getDefault()

    override fun createSocket(): Socket = delegate.createSocket().withNoDelay()

    override fun createSocket(host: String, port: Int): Socket =
        delegate.createSocket(host, port).withNoDelay()

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        delegate.createSocket(host, port, localHost, localPort).withNoDelay()

    override fun createSocket(host: InetAddress, port: Int): Socket =
        delegate.createSocket(host, port).withNoDelay()

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = delegate.createSocket(address, port, localAddress, localPort).withNoDelay()

    private fun Socket.withNoDelay(): Socket = apply {
        tcpNoDelay = true
    }
}