package com.lillink.app.connection

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log

private const val TAG = "LilLink"

/**
 * Asks Android to keep the Wi-Fi radio in a low-latency mode while the app is connected.
 *
 * Small, sparse packets (like mouse movement) are what Wi-Fi power saving delays most. The
 * low-latency mode (API 29+) only takes effect while the app is in the foreground with the
 * screen on, which matches how Lil Link is used. On older versions the high-performance mode
 * is used instead.
 *
 * If the lock cannot be taken (for example the WAKE_LOCK permission is missing) the app keeps
 * working; it just loses this optimization.
 */
class WifiLatencyLock(context: Context) {
    private val wifiLock: WifiManager.WifiLock? = create(context.applicationContext)

    /** Acquires or releases the lock. Safe to call repeatedly and from any thread. */
    @Synchronized
    fun setHeld(held: Boolean) {
        val lock = wifiLock ?: return
        try {
            if (held && !lock.isHeld) {
                lock.acquire()
                Log.d(TAG, "Wi-Fi low-latency lock acquired")
            } else if (!held && lock.isHeld) {
                lock.release()
                Log.d(TAG, "Wi-Fi low-latency lock released")
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Wi-Fi lock unavailable: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        fun create(appContext: Context): WifiManager.WifiLock? {
            val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return null
            return wifi.createWifiLock(lockMode(), "LilLink:movement").apply {
                setReferenceCounted(false)
            }
        }

        @Suppress("DEPRECATION")
        fun lockMode(): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
    }
}