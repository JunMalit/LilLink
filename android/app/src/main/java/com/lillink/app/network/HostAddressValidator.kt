package com.lillink.app.network

/**
 * Decides which host addresses the app is willing to connect to.
 *
 * Android's cleartext opt-in (android:usesCleartextTraffic) is app-wide and cannot be limited
 * to the local network by the platform, so this is the code-level guard: only private
 * IPv4 addresses (10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16) and loopback (127.0.0.0/8) are
 * accepted. This mirrors the host, which only listens on and accepts such addresses.
 *
 * v1 takes literal IPv4 addresses only: no host names (no DNS lookup) and no IPv6.
 */
object HostAddressValidator {

    const val MIN_PORT = 1024
    const val MAX_PORT = 65535

    /** Returns the trimmed address if it is an allowed host, otherwise null. */
    fun normalizeHost(input: String): String? {
        val trimmed = input.trim()
        val octets = parseIpv4(trimmed) ?: return null
        return if (isPrivateOrLoopback(octets)) trimmed else null
    }

    /** Returns the port if the text is an integer in [MIN_PORT]..[MAX_PORT], otherwise null. */
    fun parsePort(input: String): Int? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.length > 5 || !trimmed.all { it in '0'..'9' }) return null
        val port = trimmed.toInt()
        return if (port in MIN_PORT..MAX_PORT) port else null
    }

    /** Builds the WebSocket URL. [host] must already have passed [normalizeHost]. */
    fun buildUrl(host: String, port: Int): String {
        require(normalizeHost(host) == host) { "host is not an allowed address" }
        require(port in MIN_PORT..MAX_PORT) { "port out of range" }
        return "ws://$host:$port${ProtocolConstants.ENDPOINT_PATH}"
    }

    /** Strict dotted-quad parser: four decimal parts, 0-255, no leading zeros, ASCII digits only. */
    private fun parseIpv4(text: String): IntArray? {
        val parts = text.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in parts.indices) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3) return null
            if (!part.all { it in '0'..'9' }) return null
            if (part.length > 1 && part[0] == '0') return null
            val value = part.toInt()
            if (value > 255) return null
            octets[i] = value
        }
        return octets
    }

    private fun isPrivateOrLoopback(octets: IntArray): Boolean {
        val first = octets[0]
        val second = octets[1]
        return first == 10 ||
            first == 127 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168)
    }
}