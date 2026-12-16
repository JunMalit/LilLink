package com.lillink.app.storage

import com.lillink.app.network.HostAddressValidator
import com.lillink.app.network.ProtocolCrypto
import com.lillink.app.network.ProtocolMessages

/**
 * A host this phone has paired with, and the key that lets it reconnect without the code.
 *
 * The host forgets trusted phones after [resumeTtlSeconds] without contact (and whenever it
 * restarts), so [isExpired] tells whether trying to resume is still worthwhile.
 */
class TrustedHost(
    val host: String,
    val port: Int,
    val hostName: String,
    val resumeKey: ByteArray,
    val resumeTtlSeconds: Long,
    val lastSeenMillis: Long,
) {
    init {
        require(HostAddressValidator.normalizeHost(host) == host) { "Host is not an allowed address" }
        require(port in HostAddressValidator.MIN_PORT..HostAddressValidator.MAX_PORT) { "Port out of range" }
        require(resumeKey.size == RESUME_KEY_BYTES) { "Resume key must be $RESUME_KEY_BYTES bytes" }
        require(resumeTtlSeconds >= 0) { "TTL must not be negative" }
        require(lastSeenMillis >= 0) { "Timestamp must not be negative" }
    }

    /** True once the host has probably forgotten this phone. */
    fun isExpired(nowMillis: Long): Boolean {
        val ttlMillis = minOf(resumeTtlSeconds, MAX_TTL_SECONDS) * 1000
        return nowMillis - lastSeenMillis > ttlMillis
    }

    fun withLastSeen(nowMillis: Long) =
        TrustedHost(host, port, hostName, resumeKey, resumeTtlSeconds, nowMillis)

    companion object {
        const val RESUME_KEY_BYTES = 32

        /** Never trust a host-supplied lifetime beyond 30 days. */
        const val MAX_TTL_SECONDS = 30L * 24 * 60 * 60
    }
}

/**
 * Stores the single most recently paired host. Reads are validated: anything missing or
 * corrupted is deleted and treated as "not paired".
 */
class TrustStore(private val storage: KeyValueStorage) {

    @Synchronized
    fun load(): TrustedHost? {
        val values = ALL_KEYS.associateWith { storage.getString(it) }
        if (values.values.all { it == null }) return null

        val trusted = parse(values)
        if (trusted == null) clear()
        return trusted
    }

    @Synchronized
    fun save(trusted: TrustedHost) {
        storage.write(
            mapOf(
                KEY_HOST to trusted.host,
                KEY_PORT to trusted.port.toString(),
                KEY_HOST_NAME to trusted.hostName,
                KEY_RESUME_KEY to ProtocolCrypto.encodeHex(trusted.resumeKey),
                KEY_TTL to trusted.resumeTtlSeconds.toString(),
                KEY_LAST_SEEN to trusted.lastSeenMillis.toString(),
            ),
        )
    }

    /** Records contact with the host. Does nothing if no host is stored. */
    @Synchronized
    fun markSeen(nowMillis: Long) {
        val trusted = load() ?: return
        storage.write(mapOf(KEY_LAST_SEEN to trusted.withLastSeen(nowMillis).lastSeenMillis.toString()))
    }

    @Synchronized
    fun clear() {
        storage.write(ALL_KEYS.associateWith { null })
    }

    private fun parse(values: Map<String, String?>): TrustedHost? {
        val host = values[KEY_HOST]?.let { HostAddressValidator.normalizeHost(it) } ?: return null
        val port = values[KEY_PORT]?.let { HostAddressValidator.parsePort(it) } ?: return null
        val hostName = values[KEY_HOST_NAME] ?: return null
        val resumeKey = values[KEY_RESUME_KEY]?.let { ProtocolCrypto.decodeHex(it) } ?: return null
        val ttl = values[KEY_TTL]?.toLongOrNull() ?: return null
        val lastSeen = values[KEY_LAST_SEEN]?.toLongOrNull() ?: return null
        if (resumeKey.size != TrustedHost.RESUME_KEY_BYTES || ttl < 0 || lastSeen < 0) return null

        return TrustedHost(
            host = host,
            port = port,
            hostName = ProtocolMessages.sanitizeDisplayName(hostName, "Host"),
            resumeKey = resumeKey,
            resumeTtlSeconds = ttl,
            lastSeenMillis = lastSeen,
        )
    }

    private companion object {
        const val KEY_HOST = "trust.host"
        const val KEY_PORT = "trust.port"
        const val KEY_HOST_NAME = "trust.hostName"
        const val KEY_RESUME_KEY = "trust.resumeKey"
        const val KEY_TTL = "trust.ttlSeconds"
        const val KEY_LAST_SEEN = "trust.lastSeenMillis"
        val ALL_KEYS = listOf(KEY_HOST, KEY_PORT, KEY_HOST_NAME, KEY_RESUME_KEY, KEY_TTL, KEY_LAST_SEEN)
    }
}