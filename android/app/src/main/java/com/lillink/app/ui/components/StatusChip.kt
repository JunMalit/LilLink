package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lillink.app.ui.theme.LilLinkSizes
import com.lillink.app.ui.theme.LilLinkSpacing

enum class StatusKind { Idle, Busy, Good, Problem }

/** A small sunken status box. The state is always spelled out in words, never color alone. */
@Composable
fun StatusChip(label: String, kind: StatusKind, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val container = when (kind) {
        StatusKind.Idle -> colors.primaryContainer
        StatusKind.Busy -> colors.tertiary
        StatusKind.Good -> colors.secondary
        StatusKind.Problem -> colors.errorContainer
    }
    val mark = when (kind) {
        StatusKind.Idle -> colors.onSurfaceVariant
        StatusKind.Problem -> colors.error
        else -> colors.onSurface
    }
    val text = if (kind == StatusKind.Problem) colors.error else colors.onSurface

    Row(
        modifier = modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .clip(shape)
            .background(container)
            .bevel(BevelStyle.Sunken)
            .border(LilLinkSizes.ButtonBorder, if (kind == StatusKind.Problem) colors.error else colors.onSurface, shape)
            .padding(horizontal = LilLinkSpacing.md, vertical = LilLinkSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm),
    ) {
        Box(modifier = Modifier.size(12.dp).border(LilLinkSizes.ButtonBorder, mark))
        Text(label, style = MaterialTheme.typography.labelMedium, color = text)
    }
}
