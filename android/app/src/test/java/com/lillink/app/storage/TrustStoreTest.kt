package com.lillink.app.storage

import com.lillink.app.network.ProtocolCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TrustStoreTest {

    private val keyHex = "f0fa599403dad590992aba06e9ba68b64d70432da08116ae0b438c078b1a5d89"

    private fun sample(
        host: String = "192.168.1.20",
        lastSeen: Long = 1_000_000L,
        ttl: Long = 43200L,
    ) = TrustedHost(host, 8765, "MY-LAPTOP", ProtocolCrypto.decodeHex(keyHex)!!, ttl, lastSeen)

    private fun assertRejectedArgument(block: () -> Unit) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }

    @Test
    fun emptyStoreLoadsNothing() {
        assertNull(TrustStore(InMemoryStorage()).load())
    }

    @Test
    fun savedHostRoundTrips() {
        val storage = InMemoryStorage()
        TrustStore(storage).save(sample())

        val loaded = TrustStore(storage).load()
        assertNotNull(loaded)
        loaded!!
        assertEquals("192.168.1.20", loaded.host)
        assertEquals(8765, loaded.port)
        assertEquals("MY-LAPTOP", loaded.hostName)
        assertEquals(keyHex, ProtocolCrypto.encodeHex(loaded.resumeKey))
        assertEquals(43200L, loaded.resumeTtlSeconds)
        assertEquals(1_000_000L, loaded.lastSeenMillis)
    }

    @Test
    fun savingAgainReplacesThePreviousHost() {
        val store = TrustStore(InMemoryStorage())
        store.save(sample(host = "192.168.1.20"))
        store.save(sample(host = "10.0.0.7"))
        assertEquals("10.0.0.7", store.load()!!.host)
    }

    @Test
    fun clearRemovesEverything() {
        val storage = InMemoryStorage()
        val store = TrustStore(storage)
        store.save(sample())
        store.clear()
        assertNull(store.load())
        assertTrue(storage.values.isEmpty())
    }

    @Test
    fun markSeenUpdatesOnlyTheTimestamp() {
        val store = TrustStore(InMemoryStorage())
        store.save(sample(lastSeen = 5L))
        store.markSeen(9_999L)
        val loaded = store.load()!!
        assertEquals(9_999L, loaded.lastSeenMillis)
        assertEquals("192.168.1.20", loaded.host)
        assertEquals(keyHex, ProtocolCrypto.encodeHex(loaded.resumeKey))
    }

    @Test
    fun markSeenWithoutAHostDoesNothing() {
        val storage = InMemoryStorage()
        TrustStore(storage).markSeen(123L)
        assertTrue(storage.values.isEmpty())
    }

    @Test
    fun corruptedEntriesAreTreatedAsNotPairedAndDeleted() {
        val corruptions = listOf<(MutableMap<String, String>) -> Unit>(
            { it["trust.host"] = "8.8.8.8" },
            { it["trust.host"] = "not-an-ip" },
            { it["trust.port"] = "80" },
            { it["trust.port"] = "abc" },
            { it["trust.resumeKey"] = "abcd" },
            { it["trust.resumeKey"] = "zz".repeat(32) },
            { it["trust.ttlSeconds"] = "-5" },
            { it["trust.ttlSeconds"] = "soon" },
            { it["trust.lastSeenMillis"] = "yesterday" },
            { it.remove("trust.hostName") },
            { it.remove("trust.resumeKey") },
        )
        for (corrupt in corruptions) {
            val storage = InMemoryStorage()
            val store = TrustStore(storage)
            store.save(sample())
            corrupt(storage.values)

            assertNull(store.load())
            assertTrue("storage should be cleared", storage.values.isEmpty())
        }
    }

    @Test
    fun loadedHostNameIsSanitized() {
        val storage = InMemoryStorage()
        val store = TrustStore(storage)
        store.save(sample())
        storage.values["trust.hostName"] = "LAP\u0007TOP\n"
        assertEquals("LAPTOP", store.load()!!.hostName)
    }

    @Test
    fun expiryFollowsTheTtl() {
        val host = sample(lastSeen = 1_000L, ttl = 100L)
        assertFalse(host.isExpired(1_000L + 100_000L))
        assertTrue(host.isExpired(1_000L + 100_001L))
        assertFalse(host.isExpired(1_000L))
    }

    @Test
    fun expiryIgnoresAbsurdHostSuppliedLifetimes() {
        val thirtyDaysMillis = 30L * 24 * 60 * 60 * 1000
        val host = sample(lastSeen = 0L, ttl = Long.MAX_VALUE)
        assertFalse(host.isExpired(thirtyDaysMillis))
        assertTrue(host.isExpired(thirtyDaysMillis + 1))
    }

    @Test
    fun trustedHostRejectsInvalidValues() {
        val key = ProtocolCrypto.decodeHex(keyHex)!!
        assertRejectedArgument { TrustedHost("8.8.8.8", 8765, "h", key, 1, 0) }
        assertRejectedArgument { TrustedHost("192.168.1.20", 80, "h", key, 1, 0) }
        assertRejectedArgument { TrustedHost("192.168.1.20", 8765, "h", ByteArray(5), 1, 0) }
        assertRejectedArgument { TrustedHost("192.168.1.20", 8765, "h", key, -1, 0) }
        assertRejectedArgument { TrustedHost("192.168.1.20", 8765, "h", key, 1, -1) }
    }
}