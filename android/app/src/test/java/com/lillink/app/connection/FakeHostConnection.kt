package com.lillink.app.connection

import com.lillink.app.network.ConnectionListener
import com.lillink.app.network.ConnectionRequest
import com.lillink.app.network.ConnectionState
import com.lillink.app.network.HostConnection

/** A [HostConnection] for tests: records calls and lets the test emit connection states. */
class FakeHostConnection(private val listener: ConnectionListener) : HostConnection {
    val requests = mutableListOf<ConnectionRequest>()
    var disconnectCalls = 0
    var stopCalls = 0
    var shutdownCalls = 0
    val moves = mutableListOf<Pair<Int, Int>>()
    val clicks = mutableListOf<String>()
    val scrolls = mutableListOf<Pair<Int, Int>>()
    val buttons = mutableListOf<Pair<String, String>>()
    var sendResult = true

    override fun connect(request: ConnectionRequest) {
        requests += request
        listener.onStateChanged(ConnectionState.Connecting)
    }

    override fun disconnect() {
        disconnectCalls++
        listener.onStateChanged(ConnectionState.Disconnected)
    }

    override fun stopForBackground() {
        stopCalls++
        listener.onStateChanged(ConnectionState.Disconnected)
    }

    override fun sendMove(dx: Int, dy: Int): Boolean {
        moves += dx to dy
        return sendResult
    }

    override fun sendClick(button: String): Boolean {
        clicks += button
        return sendResult
    }

    override fun sendScroll(dx: Int, dy: Int): Boolean {
        scrolls += dx to dy
        return sendResult
    }

    override fun sendButton(button: String, action: String): Boolean {
        buttons += button to action
        return sendResult
    }

    override fun shutdown() {
        shutdownCalls++
    }

    /** Pretend the connection reported [state]. */
    fun emit(state: ConnectionState) = listener.onStateChanged(state)
}