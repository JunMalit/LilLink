package com.lillink.app.network

/**
 * What the app needs from a connection to the host.
 *
 * [LilLinkClient] is the real implementation. The interface exists so the connection
 * orchestration (saving trust, drop-and-resume) can be unit-tested with a fake that needs
 * no sockets.
 */
interface HostConnection {
    fun connect(request: ConnectionRequest)
    fun disconnect()
    fun stopForBackground()
    fun sendMove(dx: Int, dy: Int): Boolean
    fun sendClick(button: String): Boolean
    fun sendScroll(dx: Int, dy: Int): Boolean
    fun sendButton(button: String, action: String): Boolean
    fun shutdown()
}

/** Adapts a [LilLinkClient] to [HostConnection]. */
class LilLinkClientConnection(private val client: LilLinkClient) : HostConnection {
    override fun connect(request: ConnectionRequest) = client.connect(request)
    override fun disconnect() = client.disconnect()
    override fun stopForBackground() = client.stopForBackground()
    override fun sendMove(dx: Int, dy: Int): Boolean = client.sendMove(dx, dy)
    override fun sendClick(button: String): Boolean = client.sendClick(button)
    override fun sendScroll(dx: Int, dy: Int): Boolean = client.sendScroll(dx, dy)
    override fun sendButton(button: String, action: String): Boolean =
        client.sendButton(button, action)
    override fun shutdown() = client.shutdown()
}