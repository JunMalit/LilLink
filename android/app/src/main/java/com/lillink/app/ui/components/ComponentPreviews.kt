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
import com.lillink.app.ui.theme.LilLinkInkMuted
import com.lillink.app.ui.theme.LilLinkSpacing
import com.lillink.app.ui.theme.LilLinkTheme

/*
 * The component "playground": open this file in Android Studio and use Split or Design view.
 * Nothing here is part of the running app. ButtonFace is used instead of LilLinkButton so that
 * the pressed and focused states can be shown.
 */

private const val PAGE_COLOR = 0xFFFFF7F5

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LilLinkInkMuted)
        content()
    }
}

@Composable
private fun ButtonStates(style: LilLinkButtonStyle) {
    Row(horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.lg)) {
        Labeled("Default") {
            ButtonFace("Pair", style, enabled = true, pressed = false, focused = false)
        }
        Labeled("Pressed") {
            ButtonFace("Pair", style, enabled = true, pressed = true, focused = false)
        }
        Labeled("Focused") {
            ButtonFace("Pair", style, enabled = true, pressed = false, focused = true)
        }
        Labeled("Disabled") {
            ButtonFace("Pair", style, enabled = false, pressed = false, focused = false)
        }
    }
}

@Composable
private fun ButtonSheet() {
    LilLinkTheme {
        Column(
            modifier = Modifier.padding(LilLinkSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.xl),
        ) {
            Labeled("Primary") { ButtonStates(LilLinkButtonStyle.Primary) }
            Labeled("Secondary") { ButtonStates(LilLinkButtonStyle.Secondary) }
            Labeled("Quiet") { ButtonStates(LilLinkButtonStyle.Quiet) }
            Labeled("Full width, side by side") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.lg),
                ) {
                    ButtonFace(
                        "Reconnect", LilLinkButtonStyle.Primary,
                        enabled = true, pressed = false, focused = false,
                        modifier = Modifier.weight(1f),
                    )
                    ButtonFace(
                        "Cancel", LilLinkButtonStyle.Secondary,
                        enabled = true, pressed = false, focused = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Preview(name = "Buttons", showBackground = true, backgroundColor = PAGE_COLOR, widthDp = 420)
@Composable
private fun ButtonsPreview() = ButtonSheet()

@Preview(
    name = "Buttons, large text",
    showBackground = true,
    backgroundColor = PAGE_COLOR,
    widthDp = 420,
    fontScale = 1.5f,
)
@Composable
private fun ButtonsLargeTextPreview() = ButtonSheet()
