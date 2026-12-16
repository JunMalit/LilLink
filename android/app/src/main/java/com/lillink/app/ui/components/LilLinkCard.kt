package com.lillink.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lillink.app.ui.theme.LilLinkCardSurface
import com.lillink.app.ui.theme.LilLinkInk
import com.lillink.app.ui.theme.LilLinkOrchid
import com.lillink.app.ui.theme.LilLinkSizes
import com.lillink.app.ui.theme.LilLinkSpacing

@Composable
fun LilLinkCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = LilLinkCardSurface,
            contentColor = LilLinkInk,
        ),
        border = BorderStroke(LilLinkSizes.CardBorder, LilLinkOrchid),
    ) {
        Column(
            modifier = Modifier.padding(LilLinkSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.md),
        ) {
            content()
        }
    }
}