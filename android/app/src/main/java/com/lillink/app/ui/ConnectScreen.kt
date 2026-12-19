package com.lillink.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lillink.app.connection.ConnectionUiState
import com.lillink.app.connection.InputError
import com.lillink.app.connection.SavedHost
import com.lillink.app.network.ConnectionState
import com.lillink.app.network.ProtocolConstants
import com.lillink.app.ui.components.ErrorBanner
import com.lillink.app.ui.components.LilLinkButton
import com.lillink.app.ui.components.LilLinkButtonStyle
import com.lillink.app.ui.components.LilLinkMessageBox
import com.lillink.app.ui.components.LilLinkTextField
import com.lillink.app.ui.components.LilLinkWindow
import com.lillink.app.ui.components.PixelStar
import com.lillink.app.ui.components.RetroStripe
import com.lillink.app.ui.components.SegmentedProgress
import com.lillink.app.ui.components.StatusChip
import com.lillink.app.ui.components.StatusKind
import com.lillink.app.ui.theme.LilLinkAqua
import com.lillink.app.ui.theme.LilLinkInk
import com.lillink.app.ui.theme.LilLinkPink
import com.lillink.app.ui.theme.LilLinkSpacing

/**
 * Shown while not connected: status, reconnecting to the saved laptop, and pairing with a new
 * one. Drawn as windows; the checkerboard wallpaper is supplied by the caller (LilLinkApp).
 */
@Composable
fun ConnectScreen(
    state: ConnectionUiState,
    permissionDenied: Boolean,
    validate: (host: String, port: String, code: String) -> InputError?,
    onPair: (host: String, port: String, code: String) -> Unit,
    onReconnect: () -> Unit,
    onCancel: () -> Unit,
    onForget: () -> Unit,
) {
    val saved = state.savedHost
    var host by rememberSaveable(saved?.host) { mutableStateOf(saved?.host ?: "") }
    var port by rememberSaveable(saved?.port) {
        mutableStateOf((saved?.port ?: ProtocolConstants.DEFAULT_PORT).toString())
    }
    // The pairing code is deliberately not saved across rotation or process death.
    var code by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<InputError?>(null) }

    val connection = state.connection
    val busy = connection is ConnectionState.Connecting || connection is ConnectionState.Authenticating
    val (chipLabel, chipKind) = statusChipFor(connection)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(LilLinkSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.lg),
    ) {
        BrandWindow(chipLabel = chipLabel, chipKind = chipKind)

        if (connection is ConnectionState.Failed) {
            ErrorBanner(connection.reason.userMessage())
        }

        if (busy) {
            SegmentedProgress(description = chipLabel)
            LilLinkButton(
                text = "Cancel",
                onClick = onCancel,
                style = LilLinkButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (permissionDenied) {
            ErrorBanner(
                "Lil Link needs the \"Nearby devices\" (local network) permission to reach " +
                    "your laptop on Wi-Fi. Allow it when asked, or enable it in the app's settings.",
            )
        }

        if (saved != null) {
            SavedHostWindow(saved = saved, busy = busy, onReconnect = onReconnect, onForget = onForget)
        }

        LilLinkWindow(title = "pair.exe", modifier = Modifier.fillMaxWidth()) {
            Text("Pair with a laptop", style = MaterialTheme.typography.titleMedium)

            LilLinkTextField(
                value = host,
                onValueChange = {
                    host = it
                    inputError = null
                },
                label = "Laptop address (IPv4)",
                enabled = !busy,
                isError = inputError == InputError.INVALID_HOST,
                keyboardType = KeyboardType.Uri,
            )
            LilLinkTextField(
                value = port,
                onValueChange = {
                    port = it
                    inputError = null
                },
                label = "Port",
                enabled = !busy,
                isError = inputError == InputError.INVALID_PORT,
                keyboardType = KeyboardType.Number,
            )
            LilLinkTextField(
                value = code,
                onValueChange = {
                    code = it
                    inputError = null
                },
                label = "Pairing code (6 digits)",
                enabled = !busy,
                isError = inputError == InputError.INVALID_CODE,
                keyboardType = KeyboardType.Number,
            )

            inputError?.let { error -> ErrorBanner(error.userMessage()) }

            LilLinkButton(
                text = "Pair",
                onClick = {
                    val error = validate(host, port, code)
                    inputError = error
                    if (error == null) onPair(host, port, code)
                },
                enabled = !busy,
                // With a saved laptop, Reconnect is the lead action, so Pair takes the quieter peach.
                style = if (saved != null) LilLinkButtonStyle.Peach else LilLinkButtonStyle.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The logo window: wordmark with its two stars, the stripe, the tagline and the status. */
@Composable
private fun BrandWindow(chipLabel: String, chipKind: StatusKind) {
    LilLinkWindow(
        title = "lillink.exe",
        modifier = Modifier.fillMaxWidth(),
        large = true,
        icon = { PixelStar(size = 18.dp, color = LilLinkInk) },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.md),
        ) {
            Text(
                text = "Lil Link",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.weight(1f, fill = false),
            )
            PixelStar(size = 34.dp, color = LilLinkPink)
            PixelStar(size = 20.dp, color = LilLinkAqua)
        }
        RetroStripe()
        Text(
            text = "Your phone, your laptop's trackpad.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StatusChip(label = chipLabel, kind = chipKind)
    }
}

@Composable
private fun SavedHostWindow(
    saved: SavedHost,
    busy: Boolean,
    onReconnect: () -> Unit,
    onForget: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }

    // The Box keeps the dialog out of the parent's spacing.
    Box(modifier = Modifier.fillMaxWidth()) {
        LilLinkWindow(title = saved.hostName, modifier = Modifier.fillMaxWidth()) {
            Text("Paired with ${saved.hostName}", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "${saved.host}:${saved.port}",
                style = MaterialTheme.typography.bodyMedium.copy(letterSpacing = 1.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (saved.canResume) {
                LilLinkButton(
                    text = "Reconnect",
                    onClick = onReconnect,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    "This laptop has probably forgotten this phone. " +
                        "Enter its pairing code below to pair again.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            LilLinkButton(
                text = "Forget this laptop",
                onClick = { confirming = true },
                enabled = !busy,
                style = LilLinkButtonStyle.Quiet,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (confirming) {
            LilLinkMessageBox(
                title = "forget.exe",
                message = "Forget ${saved.hostName}? You will need its pairing code to connect again.",
                confirmText = "Forget",
                dismissText = "Keep",
                onConfirm = {
                    confirming = false
                    onForget()
                },
                onDismiss = { confirming = false },
            )
        }
    }
}

private fun statusChipFor(connection: ConnectionState): Pair<String, StatusKind> = when (connection) {
    ConnectionState.Disconnected -> "Not connected" to StatusKind.Idle
    ConnectionState.Connecting -> "Connecting\u2026" to StatusKind.Busy
    ConnectionState.Authenticating -> "Authenticating\u2026" to StatusKind.Busy
    is ConnectionState.Connected -> "Connected" to StatusKind.Good
    is ConnectionState.Failed -> "Connection problem" to StatusKind.Problem
}
