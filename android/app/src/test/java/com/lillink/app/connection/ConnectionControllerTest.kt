package com.lillink.app.connection

import com.lillink.app.network.AuthCredentials
import com.lillink.app.network.AuthenticatedSession
import com.lillink.app.network.ConnectionFailure
import com.lillink.app.network.ConnectionState
import com.lillink.app.network.ProtocolCrypto
import com.lillink.app.storage.DeviceIdentityStore
import com.lillink.app.storage.InMemoryStorage
import com.lillink.app.storage.TrustStore
import com.lillink.app.storage.TrustedHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionControllerTest {

    private class Harness {
        val storage = InMemoryStorage()
        val trust = TrustStore(storage)
        val identity = DeviceIdentityStore(storage)
        var now = 1_000_000L
        lateinit var fake: FakeHostConnection
        val uiStates = mutableListOf<ConnectionUiState>()

        val controller = ConnectionController(
            connectionFactory = { listener -> FakeHostConnection(listener).also { fake = it } },
            trustStore = trust,
            identityStore = identity,
            clientName = "Pixel 8",
            clock = { now },
            onUiState = { uiStates += it },
        )

        val lastUi get() = uiStates.last()
    }

    private val key = ByteArray(32) { it.toByte() }

    private fun session(method: String, newKey: ByteArray?) =
        AuthenticatedSession("s-1", "MY-LAPTOP", method, 43200L, newKey)

    private fun trusted(lastSeen: Long = 1_000_000L, host: String = "192.168.1.20") =
        TrustedHost(host, 8765, "MY-LAPTOP", key, 43200L, lastSeen)

    /** Pairs successfully so that a trusted host is stored and the state is Connected. */
    private fun Harness.pairedAndConnected() {
        controller.pair("192.168.1.20", "8765", "123456")
        fake.emit(ConnectionState.Connected(session("pair", key)))
    }

    // --- Input validation ----------------------------------------------------

    @Test
    fun invalidInputIsReportedAndNothingStarts() {
        val h = Harness()
        assertEquals(InputError.INVALID_HOST, h.controller.pair("8.8.8.8", "8765", "123456"))
        assertEquals(InputError.INVALID_PORT, h.controller.pair("192.168.1.20", "80", "123456"))
        assertEquals(InputError.INVALID_CODE, h.controller.pair("192.168.1.20", "8765", "12345"))
        assertTrue(h.fake.requests.isEmpty())
    }

    @Test
    fun validateDoesNotStartAnything() {
        val h = Harness()
        assertNull(h.controller.validatePairingInput("192.168.1.20", "8765", "123 456"))
        assertEquals(InputError.INVALID_HOST, h.controller.validatePairingInput("", "8765", "123456"))
        assertTrue(h.fake.requests.isEmpty())
    }

    @Test
    fun pairingStartsAConnectionWithNormalizedInput() {
        val h = Harness()
        assertNull(h.controller.pair(" 192.168.1.20 ", "8765", "123 456"))

        val request = h.fake.requests.single()
        assertEquals("192.168.1.20", request.host)
        assertEquals(8765, request.port)
        assertEquals("Pixel 8", request.clientName)
        assertEquals(h.identity.getOrCreateDeviceId(), request.deviceId)
        val credentials = request.credentials as AuthCredentials.Pairing
        assertEquals("123456", credentials.code)
        assertEquals(ConnectionState.Connecting, h.lastUi.connection)
    }

    // --- Saving trust --------------------------------------------------------

    @Test
    fun successfulPairingSavesTheHostAndOffersReconnect() {
        val h = Harness()
        h.pairedAndConnected()

        val saved = h.trust.load()!!
        assertEquals("192.168.1.20", saved.host)
        assertEquals(8765, saved.port)
        assertEquals("MY-LAPTOP", saved.hostName)
        assertEquals(ProtocolCrypto.encodeHex(key), ProtocolCrypto.encodeHex(saved.resumeKey))
        assertEquals(43200L, saved.resumeTtlSeconds)
        assertEquals(1_000_000L, saved.lastSeenMillis)

        val ui = h.lastUi
        assertTrue(ui.connection is ConnectionState.Connected)
        assertEquals(SavedHost("192.168.1.20", 8765, "MY-LAPTOP", canResume = true), ui.savedHost)
    }

    @Test
    fun resumeKeepsTheStoredKeyAndRefreshesTheTimestamp() {
        val h = Harness()
        h.trust.save(trusted(lastSeen = 1_000_000L))
        h.now = 5_000_000L

        assertTrue(h.controller.reconnect())
        val request = h.fake.requests.single()
        val credentials = request.credentials as AuthCredentials.Resume
        assertEquals(ProtocolCrypto.encodeHex(key), ProtocolCrypto.encodeHex(credentials.resumeKey))

        h.fake.emit(ConnectionState.Connected(session("resume", null)))
        val saved = h.trust.load()!!
        assertEquals(5_000_000L, saved.lastSeenMillis)
        assertEquals(ProtocolCrypto.encodeHex(key), ProtocolCrypto.encodeHex(saved.resumeKey))
    }

    @Test
    fun reconnectDoesNothingWithoutUsableTrust() {
        val h = Harness()
        assertFalse(h.controller.reconnect())

        h.trust.save(trusted(lastSeen = 0L))
        h.now = 43200L * 1000 + 1
        assertFalse(h.controller.reconnect())
        assertTrue(h.fake.requests.isEmpty())
        assertEquals(false, h.controller.initialState().savedHost!!.canResume)
    }

    // --- Failures ------------------------------------------------------------

    @Test
    fun resumeRejectedForgetsTheHost() {
        val h = Harness()
        h.trust.save(trusted())
        h.controller.reconnect()
        h.fake.emit(ConnectionState.Failed(ConnectionFailure.RESUME_REJECTED))

        assertNull(h.trust.load())
        assertNull(h.lastUi.savedHost)
        assertEquals(ConnectionState.Failed(ConnectionFailure.RESUME_REJECTED), h.lastUi.connection)
    }

    @Test
    fun otherFailuresKeepTheHost() {
        val h = Harness()
        h.trust.save(trusted())
        h.controller.reconnect()
        h.fake.emit(ConnectionState.Failed(ConnectionFailure.UNREACHABLE))
        assertNotNull(h.trust.load())
        assertNotNull(h.lastUi.savedHost)
    }

    @Test
    fun endingAConnectedSessionRestartsTheTrustWindow() {
        val h = Harness()
        h.pairedAndConnected()
        h.now = 2_000_000L
        h.fake.emit(ConnectionState.Failed(ConnectionFailure.CONNECTION_LOST))
        assertEquals(2_000_000L, h.trust.load()!!.lastSeenMillis)

        h.controller.reconnect()
        h.fake.emit(ConnectionState.Connected(session("resume", null)))
        h.now = 3_000_000L
        h.controller.disconnect()
        assertEquals(3_000_000L, h.trust.load()!!.lastSeenMillis)
    }

    @Test
    fun forgetHostClearsTrustAndUpdatesTheUi() {
        val h = Harness()
        h.trust.save(trusted())
        h.controller.forgetHost()
        assertNull(h.trust.load())
        assertNull(h.lastUi.savedHost)
    }

    // --- Drop and resume -----------------------------------------------------

    @Test
    fun leavingTheAppDropsTheConnectionAndReturningResumes() {
        val h = Harness()
        h.pairedAndConnected()

        h.controller.onAppStopped()
        assertEquals(1, h.fake.stopCalls)
        assertEquals(ConnectionState.Disconnected, h.lastUi.connection)

        h.controller.onAppStarted()
        assertEquals(2, h.fake.requests.size)
        assertTrue(h.fake.requests.last().credentials is AuthCredentials.Resume)
        assertEquals(ConnectionState.Connecting, h.lastUi.connection)
    }

    @Test
    fun returningTwiceOnlyResumesOnce() {
        val h = Harness()
        h.pairedAndConnected()
        h.controller.onAppStopped()
        h.controller.onAppStarted()
        h.controller.onAppStarted()
        assertEquals(2, h.fake.requests.size)
    }

    @Test
    fun noResumeAfterTheUserDisconnected() {
        val h = Harness()
        h.pairedAndConnected()
        h.controller.disconnect()
        assertEquals(1, h.fake.disconnectCalls)

        h.controller.onAppStopped()
        h.controller.onAppStarted()
        assertEquals(1, h.fake.requests.size)
        assertEquals(0, h.fake.stopCalls)
    }

    @Test
    fun noResumeIfNothingWasActive() {
        val h = Harness()
        h.trust.save(trusted())
        h.controller.onAppStopped()
        h.controller.onAppStarted()
        assertEquals(0, h.fake.stopCalls)
        assertTrue(h.fake.requests.isEmpty())
    }

    @Test
    fun noResumeAfterAFailure() {
        val h = Harness()
        h.pairedAndConnected()
        h.fake.emit(ConnectionState.Failed(ConnectionFailure.CONNECTION_LOST))
        h.controller.onAppStopped()
        h.controller.onAppStarted()
        assertEquals(0, h.fake.stopCalls)
        assertEquals(1, h.fake.requests.size)
    }

    @Test
    fun noResumeOnceTheTrustHasExpired() {
        val h = Harness()
        h.pairedAndConnected()
        h.controller.onAppStopped()
        h.now += 43200L * 1000 + 1
        h.controller.onAppStarted()
        assertEquals(1, h.fake.requests.size)
        // The screen must stop offering a reconnect that can no longer work.
        assertEquals(false, h.lastUi.savedHost!!.canResume)
    }

    @Test
    fun tappingReconnectAfterExpiryRefreshesTheScreen() {
        val h = Harness()
        h.trust.save(trusted(lastSeen = 0L))
        h.uiStates += h.controller.initialState()
        assertEquals(true, h.lastUi.savedHost!!.canResume)

        h.now = 43200L * 1000 + 1
        assertFalse(h.controller.reconnect())
        assertEquals(false, h.lastUi.savedHost!!.canResume)
    }

    @Test
    fun aDroppedPairingAttemptCannotBeResumedWithoutTrust() {
        val h = Harness()
        h.controller.pair("192.168.1.20", "8765", "123456")
        h.controller.onAppStopped()
        assertEquals(1, h.fake.stopCalls)
        h.controller.onAppStarted()
        assertEquals(1, h.fake.requests.size)
    }

    // --- Pass-throughs -------------------------------------------------------

    @Test
    fun commandsAreForwardedAndResultsReturned() {
        val h = Harness()
        assertTrue(h.controller.sendMove(3, -4))
        assertTrue(h.controller.sendClick("right"))
        assertEquals(listOf(3 to -4), h.fake.moves)
        assertEquals(listOf("right"), h.fake.clicks)

        h.fake.sendResult = false
        assertFalse(h.controller.sendMove(1, 1))
    }

    @Test
    fun scrollAndButtonCommandsAreForwardedAndResultsReturned() {
        val h = Harness()
        assertTrue(h.controller.sendScroll(0, -120))
        assertTrue(h.controller.sendButton("left", "down"))
        assertTrue(h.controller.sendButton("left", "up"))
        assertEquals(listOf(0 to -120), h.fake.scrolls)
        assertEquals(listOf("left" to "down", "left" to "up"), h.fake.buttons)

        h.fake.sendResult = false
        assertFalse(h.controller.sendScroll(1, 1))
        assertFalse(h.controller.sendButton("right", "down"))
    }

    @Test
    fun releaseShutsTheConnectionDown() {
        val h = Harness()
        h.controller.release()
        assertEquals(1, h.fake.shutdownCalls)
    }
}