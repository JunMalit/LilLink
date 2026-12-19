package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lillink.app.ui.theme.LilLinkAqua
import com.lillink.app.ui.theme.LilLinkOrchid
import com.lillink.app.ui.theme.LilLinkPeach
import com.lillink.app.ui.theme.LilLinkSizes

/** The three-color accent bar under the logo: orchid, peach, aqua inside an ink outline. */
@Composable
fun RetroStripe(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(LilLinkSizes.StripeHeight)
            .border(LilLinkSizes.ButtonBorder, MaterialTheme.colorScheme.onSurface)
            .padding(LilLinkSizes.ButtonBorder),
    ) {
        for (color in listOf(LilLinkOrchid, LilLinkPeach, LilLinkAqua)) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight().background(color))
        }
    }
}
