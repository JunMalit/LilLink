package com.lillink.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.lillink.app.ui.theme.LilLinkSpacing
import com.lillink.app.ui.theme.LilLinkTheme

/*
 * The component "playground": open this file in Android Studio and use Split or Design view.
 * Nothing here is part of the running app. ButtonFace is used instead of LilLinkButton so that
 * the pressed and focused states can be shown.
 */

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun ButtonStates(style: LilLinkButtonStyle) {
    Row(horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.lg)) {
        Labeled("Default") { ButtonFace("Pair", style, enabled = true, pressed = false, focused = false) }
        Labeled("Pressed") { ButtonFace("Pair", style, enabled = true, pressed = true, focused = false) }
        Labeled("Focused") { ButtonFace("Pair", style, enabled = true, pressed = false, focused = true) }
        Labeled("Disabled") { ButtonFace("Pair", style, enabled = false, pressed = false, focused = false) }
    }
}

@Composable
private fun ButtonSheet() {
    LilLinkTheme {
        Column(
            modifier = Modifier.checkerBackground().padding(LilLinkSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.xl),
        ) {
            LilLinkWindow(title = "button.exe") {
                Labeled("Primary (orchid)") { ButtonStates(LilLinkButtonStyle.Primary) }
                Labeled("Peach") { ButtonStates(LilLinkButtonStyle.Peach) }
                Labeled("Secondary (aqua)") { ButtonStates(LilLinkButtonStyle.Secondary) }
                Labeled("Quiet") { ButtonStates(LilLinkButtonStyle.Quiet) }
            }
        }
    }
}

@Composable
private fun PartsSheet() {
    LilLinkTheme {
        Column(
            modifier = Modifier.checkerBackground().padding(LilLinkSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.xl),
        ) {
            LilLinkWindow(title = "lillink.exe", large = true, modifier = Modifier.fillMaxWidth()) {
                RetroStripe()
                Row(horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm)) {
                    StatusChip("Not connected", StatusKind.Idle)
                    StatusChip("Connecting\u2026", StatusKind.Busy)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm)) {
                    StatusChip("Connected", StatusKind.Good)
                    StatusChip("Problem", StatusKind.Problem)
                }
            }
            LilLinkWindow(title = "fields.exe", modifier = Modifier.fillMaxWidth()) {
                LilLinkTextField("192.168.1.20", {}, "Laptop address (IPv4)")
                LilLinkTextField("80", {}, "Port", isError = true)
                LilLinkTextField("8765", {}, "Port (disabled)", enabled = false)
                ErrorBanner("Enter a port between 1024 and 65535 (the host's default is 8765).")
                SegmentedProgress(description = "Connecting")
            }
            MessageBoxBody(
                title = "forget.exe",
                message = "Forget Jun_Laptop? You will need its pairing code to connect again.",
                confirmText = "Forget",
                dismissText = "Keep",
                onConfirm = {},
                onDismiss = {},
            )
            ClickStrip(onPressedChange = { _, _ -> }, onActivate = {})
        }
    }
}

@Preview(name = "Buttons", showBackground = true, widthDp = 520, heightDp = 640)
@Composable
private fun ButtonsPreview() = ButtonSheet()

@Preview(name = "Buttons, large text", showBackground = true, widthDp = 520, heightDp = 760, fontScale = 1.5f)
@Composable
private fun ButtonsLargeTextPreview() = ButtonSheet()

@Preview(name = "Windows, fields, chips, click strip", showBackground = true, widthDp = 390, heightDp = 1100)
@Composable
private fun PartsPreview() = PartsSheet()
