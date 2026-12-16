package com.lillink.app.storage

import com.lillink.app.network.ProtocolCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceIdentityStoreTest {

    @Test
    fun createsAValidIdAndKeepsIt() {
        val storage = InMemoryStorage()
        val store = DeviceIdentityStore(storage)

        val first = store.getOrCreateDeviceId()
        assertTrue(ProtocolCrypto.isValidDeviceId(first))
        assertEquals(first, store.getOrCreateDeviceId())
        assertEquals(1, storage.writeCount)
    }

    @Test
    fun aNewStoreOnTheSameStorageSeesTheSameId() {
        val storage = InMemoryStorage()
        val first = DeviceIdentityStore(storage).getOrCreateDeviceId()
        assertEquals(first, DeviceIdentityStore(storage).getOrCreateDeviceId())
    }

    @Test
    fun replacesACorruptedId() {
        val storage = InMemoryStorage()
        storage.values["identity.deviceId"] = "NOT-A-UUID"

        val id = DeviceIdentityStore(storage).getOrCreateDeviceId()
        assertTrue(ProtocolCrypto.isValidDeviceId(id))
        assertNotEquals("NOT-A-UUID", id)
        assertEquals(id, storage.values["identity.deviceId"])
    }

    @Test
    fun replacesAnUppercaseId() {
        val storage = InMemoryStorage()
        storage.values["identity.deviceId"] = "123E4567-E89B-12D3-A456-426614174000"
        val id = DeviceIdentityStore(storage).getOrCreateDeviceId()
        assertEquals(id.lowercase(), id)
        assertNotEquals("123E4567-E89B-12D3-A456-426614174000", id)
    }
}