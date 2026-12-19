package com.lillink.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.lillink.app.connection.ConnectionViewModel
import com.lillink.app.network.ConnectionState
import com.lillink.app.pad.PadTransport
import com.lillink.app.ui.components.checkerBackground
import com.lillink.app.ui.theme.LilLinkTheme

/**
 * The root of the UI: chooses between the connect screen and the pad, and makes sure the
 * local-network permission is in place before any connection is started.
 */
@Composable
fun LilLinkApp(viewModel: ConnectionViewModel) {
    val uiState = viewModel.uiState
    val context = LocalContext.current

    var permissionDenied by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionDenied = !granted
        val action = pendingAction
        pendingAction = null
        if (granted) action?.invoke()
    }

    // Runs [action] now if the permission is held, otherwise asks first and runs it on approval.
    val withPermission: (() -> Unit) -> Unit = { action ->
        if (LocalNetworkPermission.isGranted(context)) {
            permissionDenied = false
            action()
        } else {
            pendingAction = action
            permissionLauncher.launch(LocalNetworkPermission.NAME)
        }
    }

    val padTransport = remember(viewModel) {
        object : PadTransport {
            override fun sendMove(dx: Int, dy: Int) = viewModel.sendMove(dx, dy)
            override fun sendClick(button: String) = viewModel.sendClick(button)
            override fun sendScroll(dx: Int, dy: Int) = viewModel.sendScroll(dx, dy)
            override fun sendButton(button: String, action: String) =
                viewModel.sendButton(button, action)
        }
    }

    LilLinkTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            val connection = uiState.connection
            if (connection is ConnectionState.Connected) {
                Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                    PadScreen(
                        hostName = connection.session.hostName,
                        transport = padTransport,
                        onDisconnect = { viewModel.disconnect() },
                    )
                }
            } else {
                // The checkerboard runs under the system bars; the content stays inside them.
                Box(modifier = Modifier.fillMaxSize().checkerBackground().safeDrawingPadding()) {
                    ConnectScreen(
                        state = uiState,
                        permissionDenied = permissionDenied,
                        validate = { host, port, code -> viewModel.validatePairingInput(host, port, code) },
                        onPair = { host, port, code -> withPermission { viewModel.pair(host, port, code) } },
                        onReconnect = { withPermission { viewModel.reconnect() } },
                        onCancel = { viewModel.disconnect() },
                        onForget = { viewModel.forgetHost() },
                    )
                }
            }
        }
    }
}