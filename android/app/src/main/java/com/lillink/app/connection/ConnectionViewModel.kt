package com.lillink.app.connection

import android.app.Application
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.lillink.app.network.ConnectionState
import com.lillink.app.network.LilLinkClient
import com.lillink.app.network.LilLinkClientConnection
import com.lillink.app.storage.DeviceIdentityStore
import com.lillink.app.storage.SharedPreferencesStorage
import com.lillink.app.storage.TrustStore

private const val TAG = "LilLink"

/**
 * Holds the connection for as long as the app's screen exists, surviving rotation.
 *
 * A thin shell around [ConnectionController]: it wires in the real network client and storage
 * and exposes the controller's state as Compose state. Connection events arrive on a network
 * thread; Compose snapshot state may be written from any thread, so this is safe.
 */
class ConnectionViewModel(application: Application) : AndroidViewModel(application) {

    /** What the screens draw. Read it from composables; it updates them when it changes. */
    var uiState by mutableStateOf(ConnectionUiState())
        private set

    private val wifiLock = WifiLatencyLock(application)
    private val controller: ConnectionController

    init {
        val storage = SharedPreferencesStorage.create(application)
        controller = ConnectionController(
            connectionFactory = { listener ->
                LilLinkClientConnection(
                    LilLinkClient(listener, log = { message -> Log.d(TAG, message) }),
                )
            },
            trustStore = TrustStore(storage),
            identityStore = DeviceIdentityStore(storage),
            clientName = Build.MODEL.orEmpty(),
            onUiState = { state ->
                uiState = state
                wifiLock.setHeld(state.connection is ConnectionState.Connected)
            },
        )
        uiState = controller.initialState()
    }

    fun validatePairingInput(host: String, port: String, code: String): InputError? =
        controller.validatePairingInput(host, port, code)

    fun pair(host: String, port: String, code: String): InputError? =
        controller.pair(host, port, code)

    fun reconnect(): Boolean = controller.reconnect()

    fun disconnect() = controller.disconnect()

    fun forgetHost() = controller.forgetHost()

    fun sendMove(dx: Int, dy: Int): Boolean = controller.sendMove(dx, dy)

    fun sendClick(button: String): Boolean = controller.sendClick(button)

    fun sendScroll(dx: Int, dy: Int): Boolean = controller.sendScroll(dx, dy)

    fun sendButton(button: String, action: String): Boolean = controller.sendButton(button, action)

    fun onAppStarted() = controller.onAppStarted()

    fun onAppStopped() = controller.onAppStopped()

    override fun onCleared() {
        controller.release()
        wifiLock.setHeld(false)
    }
}