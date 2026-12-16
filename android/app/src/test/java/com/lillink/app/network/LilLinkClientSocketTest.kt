package com.lillink.app.network

import org.junit.Assert.assertTrue
import org.junit.Test

class LilLinkClientSocketTest {

    @Test
    fun clientSocketEnablesTcpNoDelay() {
        val socket = LilLinkClient.createHttpClient().socketFactory.createSocket()
        try {
            assertTrue(socket.tcpNoDelay)
        } finally {
            socket.close()
        }
    }
}
