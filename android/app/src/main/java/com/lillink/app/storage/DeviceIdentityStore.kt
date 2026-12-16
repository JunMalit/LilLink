package com.lillink.app.storage

import com.lillink.app.network.ProtocolCrypto

/**
 * Remembers this phone's device id: a random lowercase UUID, created once and then kept.
 * The host uses it to recognise the phone when it reconnects without the pairing code.
 */
class DeviceIdentityStore(private val storage: KeyValueStorage) {

    /** Returns the stored device id, creating and saving one if there is none or it is invalid. */
    @Synchronized
    fun getOrCreateDeviceId(): String {
        val existing = storage.getString(KEY_DEVICE_ID)
        if (existing != null && ProtocolCrypto.isValidDeviceId(existing)) return existing

        val created = ProtocolCrypto.generateDeviceId()
        storage.write(mapOf(KEY_DEVICE_ID to created))
        return created
    }

    private companion object {
        const val KEY_DEVICE_ID = "identity.deviceId"
    }
}