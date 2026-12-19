package com.lillink.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lillink.app.ui.theme.LilLinkSpacing

/**
 * A 90s-style message box for confirming an action. Cancelling (back button, tapping outside or
 * the dismiss button) calls [onDismiss]; the confirm button calls [onConfirm]. The caller closes it.
 */
@Composable
fun LilLinkMessageBox(
    title: String,
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        MessageBoxBody(
            title = title,
            message = message,
            confirmText = confirmText,
            dismissText = dismissText,
            onConfirm = onConfirm,
            onDismiss = onDismiss,
            modifier = modifier.fillMaxWidth().padding(horizontal = LilLinkSpacing.xl),
        )
    }
}

/** The box itself, separate from the dialog so previews can show it. */
@Composable
internal fun MessageBoxBody(
    title: String,
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LilLinkWindow(title = title, modifier = modifier) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.lg),
        ) {
            LilLinkButton(
                text = dismissText,
                onClick = onDismiss,
                style = LilLinkButtonStyle.Secondary,
                modifier = Modifier.weight(1f),
            )
            LilLinkButton(
                text = confirmText,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
