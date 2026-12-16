package com.lillink.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class HostAddressValidatorTest {

    @Test
    fun acceptsPrivateAndLoopbackAddresses() {
        for (host in listOf(
            "192.168.1.20", "192.168.0.1", "10.0.0.5", "10.255.255.255",
            "172.16.0.1", "172.31.255.255", "127.0.0.1",
        )) {
            assertEquals(host, HostAddressValidator.normalizeHost(host))
        }
    }

    @Test
    fun trimsSurroundingWhitespace() {
        assertEquals("192.168.1.20", HostAddressValidator.normalizeHost("  192.168.1.20 \n"))
    }

    @Test
    fun rejectsPublicAndOtherRanges() {
        for (host in listOf(
            "8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.1.1", "11.0.0.1",
            "169.254.1.1", "100.64.0.1", "0.0.0.0", "255.255.255.255",
        )) {
            assertNull(host, HostAddressValidator.normalizeHost(host))
        }
    }

    @Test
    fun rejectsMalformedAddresses() {
        for (host in listOf(
            "", "localhost", "my-laptop.local", "::1", "192.168.1", "192.168.1.1.1",
            "192.168.01.1", "192.168.1.256", "192.168.1.-1", "192.168.1.1:8765",
            "192.168..1", "192.168.1.", " ", "192.168.1.a", "\uFF11\uFF19\uFF12.168.1.1",
        )) {
            assertNull(host, HostAddressValidator.normalizeHost(host))
        }
    }

    @Test
    fun parsesValidPorts() {
        assertEquals(8765, HostAddressValidator.parsePort("8765"))
        assertEquals(8765, HostAddressValidator.parsePort(" 8765 "))
        assertEquals(1024, HostAddressValidator.parsePort("1024"))
        assertEquals(65535, HostAddressValidator.parsePort("65535"))
    }

    @Test
    fun rejectsInvalidPorts() {
        for (port in listOf("", "0", "1023", "65536", "99999", "123456", "-1", "abc", "87 65", "8765.0")) {
            assertNull(port, HostAddressValidator.parsePort(port))
        }
    }

    @Test
    fun buildsTheEndpointUrl() {
        assertEquals(
            "ws://192.168.1.20:8765/lillink",
            HostAddressValidator.buildUrl("192.168.1.20", 8765),
        )
    }

    @Test
    fun buildUrlRefusesDisallowedInput() {
        try {
            HostAddressValidator.buildUrl("8.8.8.8", 8765)
            fail("expected IllegalArgumentException for a public host")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        try {
            HostAddressValidator.buildUrl("192.168.1.20", 80)
            fail("expected IllegalArgumentException for a bad port")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }
}