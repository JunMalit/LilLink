package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.lillink.app.ui.theme.LilLinkAqua
import com.lillink.app.ui.theme.LilLinkOrchid
import com.lillink.app.ui.theme.LilLinkPeach

@Composable
fun RetroStripe(modifier: Modifier = Modifier) {
    Brush.horizontalGradient(listOf(LilLinkOrchid, LilLinkPeach, LilLinkAqua)).let { brush ->
        androidx.compose.foundation.layout.Box(
            modifier = modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(brush),
        )
    }
}