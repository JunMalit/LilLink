package com.lillink.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.lillink.app.ui.theme.LilLinkCardSurface
import com.lillink.app.ui.theme.LilLinkInk
import com.lillink.app.ui.theme.LilLinkInkMuted
import com.lillink.app.ui.theme.LilLinkOrchid
import com.lillink.app.ui.theme.LilLinkOutline

@Composable
fun LilLinkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        shape = MaterialTheme.shapes.medium,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = LilLinkInk,
            unfocusedTextColor = LilLinkInk,
            disabledTextColor = LilLinkInkMuted,
            focusedContainerColor = LilLinkCardSurface,
            unfocusedContainerColor = LilLinkCardSurface,
            disabledContainerColor = LilLinkCardSurface,
            cursorColor = LilLinkInk,
            focusedBorderColor = LilLinkInk,
            unfocusedBorderColor = LilLinkOutline,
            disabledBorderColor = LilLinkOrchid,
            focusedLabelColor = LilLinkInk,
            unfocusedLabelColor = LilLinkInkMuted,
            disabledLabelColor = LilLinkInkMuted,
        ),
    )
}