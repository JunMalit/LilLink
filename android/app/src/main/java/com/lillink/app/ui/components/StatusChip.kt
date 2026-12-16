package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lillink.app.ui.theme.LilLinkAqua
import com.lillink.app.ui.theme.LilLinkBlush
import com.lillink.app.ui.theme.LilLinkError
import com.lillink.app.ui.theme.LilLinkErrorContainer
import com.lillink.app.ui.theme.LilLinkInk
import com.lillink.app.ui.theme.LilLinkInkMuted
import com.lillink.app.ui.theme.LilLinkPeach
import com.lillink.app.ui.theme.LilLinkSpacing

enum class StatusKind { Idle, Busy, Good, Problem }

@Composable
fun StatusChip(label: String, kind: StatusKind, modifier: Modifier = Modifier) {
    val container = when (kind) {
        StatusKind.Idle -> LilLinkBlush
        StatusKind.Busy -> LilLinkPeach
        StatusKind.Good -> LilLinkAqua
        StatusKind.Problem -> LilLinkErrorContainer
    }
    val dot = when (kind) {
        StatusKind.Idle -> LilLinkInkMuted
        StatusKind.Busy, StatusKind.Good -> LilLinkInk
        StatusKind.Problem -> LilLinkError
    }
    val text = if (kind == StatusKind.Problem) LilLinkError else LilLinkInk

    Surface(modifier = modifier, shape = CircleShape, color = container, contentColor = text) {
        Row(
            modifier = Modifier.padding(horizontal = LilLinkSpacing.md, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm),
        ) {
            Box(modifier = Modifier.size(8.dp).background(dot, CircleShape))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}