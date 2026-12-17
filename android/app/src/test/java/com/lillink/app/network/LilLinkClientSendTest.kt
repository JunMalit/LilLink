package com.lillink.app.network

import org.junit.Assert.assertFalse
import org.junit.Test

class LilLinkClientSendTest {

    @Test
    fun nothingCanBeSentWithoutAnAuthenticatedSession() {
        val client = LilLinkClient(ConnectionListener { })
        try {
            assertFalse(client.sendMove(1, 1))
            assertFalse(client.sendClick("left"))
            assertFalse(client.sendScroll(0, 120))
            assertFalse(client.sendButton("left", "down"))
        } finally {
            client.shutdown()
        }
    }
}