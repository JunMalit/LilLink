package com.lillink.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lillink.app.connection.ConnectionUiState
import com.lillink.app.connection.InputError
import com.lillink.app.connection.SavedHost
import com.lillink.app.network.ConnectionState
import com.lillink.app.network.ProtocolConstants

/**
 * Shown while not connected: status, reconnecting to the saved laptop, and pairing with a new
 * one. Deliberately plain: the Lil Link visual design arrives with the design-system milestone.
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Lil Link", style = MaterialTheme.typography.headlineLarge)

        Text(
            text = statusText(connection),
            style = MaterialTheme.typography.bodyLarge,
            color = if (connection is ConnectionState.Failed) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )

        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }

        if (permissionDenied) {
            Text(
                text = "Lil Link needs the \"Nearby devices\" (local network) permission to reach " +
                    "your laptop on Wi-Fi. Allow it when asked, or enable it in the app's settings.",
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (saved != null) {
            SavedHostCard(saved = saved, busy = busy, onReconnect = onReconnect, onForget = onForget)
        }

        HorizontalDivider()

        Text("Pair with a laptop", style = MaterialTheme.typography.titleMedium)

        OutlinedTextField(
            value = host,
            onValueChange = {
                host = it
                inputError = null
            },
            label = { Text("Laptop address (IPv4)") },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = port,
            onValueChange = {
                port = it
                inputError = null
            },
            label = { Text("Port") },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = code,
            onValueChange = {
                code = it
                inputError = null
            },
            label = { Text("Pairing code (6 digits)") },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        inputError?.let { error ->
            Text(error.userMessage(), color = MaterialTheme.colorScheme.error)
        }

        Button(
            onClick = {
                val error = validate(host, port, code)
                inputError = error
                if (error == null) onPair(host, port, code)
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Pair")
        }
    }
}

@Composable
private fun SavedHostCard(
    saved: SavedHost,
    busy: Boolean,
    onReconnect: () -> Unit,
    onForget: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Paired with ${saved.hostName}", style = MaterialTheme.typography.titleMedium)
            Text("${saved.host}:${saved.port}", style = MaterialTheme.typography.bodyMedium)
            if (saved.canResume) {
                Button(onClick = onReconnect, enabled = !busy) { Text("Reconnect") }
            } else {
                Text(
                    "This laptop has probably forgotten this phone. " +
                        "Enter its pairing code below to pair again.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = onForget, enabled = !busy) { Text("Forget this laptop") }
        }
    }
}

private fun statusText(connection: ConnectionState): String = when (connection) {
    ConnectionState.Disconnected -> "Not connected."
    ConnectionState.Connecting -> "Connecting\u2026"
    ConnectionState.Authenticating -> "Authenticating\u2026"
    is ConnectionState.Connected -> "Connected to ${connection.session.hostName}."
    is ConnectionState.Failed -> connection.reason.userMessage()
}