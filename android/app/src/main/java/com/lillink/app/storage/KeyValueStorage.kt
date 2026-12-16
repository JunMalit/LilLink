package com.lillink.app.storage

/**
 * The tiny persistence interface the app's stores are written against.
 *
 * Keeping it separate from Android's SharedPreferences lets the store logic run in plain JVM
 * unit tests with an in-memory implementation.
 */
interface KeyValueStorage {
    fun getString(key: String): String?

    /** Applies all [changes] together. A null value removes that key. */
    fun write(changes: Map<String, String?>)
}