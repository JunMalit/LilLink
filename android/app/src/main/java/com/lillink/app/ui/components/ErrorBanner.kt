package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.lillink.app.ui.theme.LilLinkSizes
import com.lillink.app.ui.theme.LilLinkSpacing

/** What went wrong and what to do, in an error-colored box. Screen readers announce it when it appears. */
@Composable
fun ErrorBanner(message: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.error,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .clip(shape)
            .background(colors.errorContainer)
            .border(LilLinkSizes.ButtonBorder, colors.error, shape)
            .padding(LilLinkSpacing.md),
    )
}
