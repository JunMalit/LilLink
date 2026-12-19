package com.lillink.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.lillink.app.connection.ConnectionUiState
import com.lillink.app.connection.SavedHost
import com.lillink.app.network.ConnectionFailure
import com.lillink.app.network.ConnectionState
import com.lillink.app.ui.components.checkerBackground
import com.lillink.app.ui.theme.LilLinkTheme

/* Android Studio previews of the Connect screen states. Not part of the running app. */

private val SavedLaptop = SavedHost("192.168.1.23", 8765, "Jun_Laptop", canResume = true)

@Composable
private fun Frame(state: ConnectionUiState, permissionDenied: Boolean = false) {
    LilLinkTheme {
        Box(modifier = Modifier.fillMaxSize().checkerBackground()) {
            ConnectScreen(
                state = state,
                permissionDenied = permissionDenied,
                validate = { _, _, _ -> null },
                onPair = { _, _, _ -> },
                onReconnect = {},
                onCancel = {},
                onForget = {},
            )
        }
    }
}

@Preview(name = "First run", showBackground = true, widthDp = 390, heightDp = 860)
@Composable
private fun FirstRunPreview() = Frame(ConnectionUiState())

@Preview(name = "Saved laptop", showBackground = true, widthDp = 390, heightDp = 1060)
@Composable
private fun SavedLaptopPreview() = Frame(ConnectionUiState(savedHost = SavedLaptop))

@Preview(name = "Saved laptop, forgotten", showBackground = true, widthDp = 390, heightDp = 1100)
@Composable
private fun ForgottenPreview() = Frame(ConnectionUiState(savedHost = SavedLaptop.copy(canResume = false)))

@Preview(name = "Connecting", showBackground = true, widthDp = 390, heightDp = 960)
@Composable
private fun ConnectingPreview() =
    Frame(ConnectionUiState(connection = ConnectionState.Connecting, savedHost = SavedLaptop))

@Preview(name = "Connection failed", showBackground = true, widthDp = 390, heightDp = 960)
@Composable
private fun FailedPreview() =
    Frame(ConnectionUiState(connection = ConnectionState.Failed(ConnectionFailure.UNREACHABLE)))

@Preview(name = "Permission denied", showBackground = true, widthDp = 390, heightDp = 960)
@Composable
private fun PermissionPreview() = Frame(ConnectionUiState(), permissionDenied = true)
