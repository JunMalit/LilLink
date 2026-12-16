package com.lillink.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import com.lillink.app.connection.ConnectionViewModel
import com.lillink.app.ui.LilLinkApp
import com.lillink.app.ui.LocalNetworkPermission

/**
 * The single activity. Besides hosting the UI it implements "drop and resume": when the app
 * leaves the foreground (minimized or screen off) the connection is closed, and when it comes
 * back it reconnects without the code, unless the user had pressed Disconnect.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is light-only, so the system bars always use dark icons, even if the phone
        // itself is in dark mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        val viewModel = ViewModelProvider(this)[ConnectionViewModel::class.java]

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // Without the permission a resume attempt could only fail; the user is asked
                // when they next tap Pair or Reconnect.
                if (LocalNetworkPermission.isGranted(this@MainActivity)) viewModel.onAppStarted()
            }

            override fun onStop(owner: LifecycleOwner) {
                // A rotation also stops the activity, but the connection should survive it.
                if (!isChangingConfigurations) viewModel.onAppStopped()
            }
        })

        setContent { LilLinkApp(viewModel) }
    }
}