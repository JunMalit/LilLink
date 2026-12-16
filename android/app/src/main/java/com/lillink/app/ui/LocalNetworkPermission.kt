package com.lillink.app.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Android 17 (API 37) requires apps that target it to hold the "local network" permission
 * before they may talk to devices on the Wi-Fi network, such as the Lil Link host.
 *
 * On older Android versions the permission does not exist and nothing needs to be asked.
 * [isGranted] asks the system instead of assuming, so it stays correct whether the permission
 * turns out to be granted at install time or at a runtime prompt.
 */
object LocalNetworkPermission {
    const val NAME = "android.permission.ACCESS_LOCAL_NETWORK"

    private const val FIRST_API_LEVEL = 37

    fun isRequired(): Boolean = Build.VERSION.SDK_INT >= FIRST_API_LEVEL

    fun isGranted(context: Context): Boolean =
        !isRequired() ||
            ContextCompat.checkSelfPermission(context, NAME) == PackageManager.PERMISSION_GRANTED
}