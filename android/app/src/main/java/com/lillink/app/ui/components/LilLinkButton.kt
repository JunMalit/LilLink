package com.lillink.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.lillink.app.ui.theme.LilLinkAqua
import com.lillink.app.ui.theme.LilLinkBlush
import com.lillink.app.ui.theme.LilLinkInk
import com.lillink.app.ui.theme.LilLinkInkMuted
import com.lillink.app.ui.theme.LilLinkOrchid
import com.lillink.app.ui.theme.LilLinkPink
import com.lillink.app.ui.theme.LilLinkSizes

enum class LilLinkButtonStyle { Primary, Secondary, Quiet }

@Composable
fun LilLinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: LilLinkButtonStyle = LilLinkButtonStyle.Primary,
    enabled: Boolean = true,
) {
    when (style) {
        LilLinkButtonStyle.Primary -> FilledStyleButton(text, onClick, modifier, enabled, LilLinkPink)
        LilLinkButtonStyle.Secondary -> FilledStyleButton(text, onClick, modifier, enabled, LilLinkAqua)
        LilLinkButtonStyle.Quiet -> TextButton(
            onClick = onClick,
            modifier = modifier.heightIn(min = LilLinkSizes.MinTouchTarget),
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(
                contentColor = LilLinkInk,
                disabledContentColor = LilLinkInkMuted,
            ),
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun FilledStyleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    container: Color,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = LilLinkSizes.ButtonHeight),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = LilLinkInk,
            disabledContainerColor = LilLinkBlush,
            disabledContentColor = LilLinkInkMuted,
        ),
        border = BorderStroke(
            LilLinkSizes.ButtonBorder,
            if (enabled) LilLinkInk else LilLinkOrchid,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}