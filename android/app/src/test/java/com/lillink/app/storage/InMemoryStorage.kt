package com.lillink.app.storage

/** A [KeyValueStorage] that lives in memory, for unit tests. */
class InMemoryStorage : KeyValueStorage {
    val values = mutableMapOf<String, String>()
    var writeCount = 0
        private set

    override fun getString(key: String): String? = values[key]

    override fun write(changes: Map<String, String?>) {
        writeCount++
        for ((key, value) in changes) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }
}