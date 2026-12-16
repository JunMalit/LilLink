package com.lillink.app.storage

import android.content.Context
import android.content.SharedPreferences

/**
 * [KeyValueStorage] backed by SharedPreferences in the app's private storage.
 *
 * Private storage is not readable by other apps. The manifest sets allowBackup="false", so
 * the contents are also never copied to cloud backups or to another device.
 */
class SharedPreferencesStorage(private val prefs: SharedPreferences) : KeyValueStorage {

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun write(changes: Map<String, String?>) {
        val editor = prefs.edit()
        for ((key, value) in changes) {
            if (value == null) editor.remove(key) else editor.putString(key, value)
        }
        editor.apply()
    }

    companion object {
        private const val FILE_NAME = "lillink_prefs"

        fun create(context: Context): SharedPreferencesStorage = SharedPreferencesStorage(
            context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
        )
    }
}