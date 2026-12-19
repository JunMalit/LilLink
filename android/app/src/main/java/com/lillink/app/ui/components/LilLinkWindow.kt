package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lillink.app.ui.theme.LilLinkPeach
import com.lillink.app.ui.theme.LilLinkOrchid
import com.lillink.app.ui.theme.LilLinkSizes
import com.lillink.app.ui.theme.LilLinkSpacing

/**
 * A 90s desktop window: title bar (orchid to peach), ink outline, hard shadow, raised body.
 * Replaces LilLinkCard. [large] gives the taller title bar used by the logo window. The shadow
 * paints outside the bounds, so leave at least [LilLinkSizes.ShadowOffset] of room around it.
 */
@Composable
fun LilLinkWindow(
    title: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    icon: @Composable () -> Unit = {
        PixelStar(size = 14.dp, color = MaterialTheme.colorScheme.onSurface)
    },
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val ink = colors.onSurface

    Column(
        modifier = modifier
            .hardShadow(shape, ink)
            .clip(shape)
            .background(colors.surface)
            .border(LilLinkSizes.ButtonBorder, ink, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (large) LilLinkSizes.TitleBarHeightLarge else LilLinkSizes.TitleBarHeight)
                .background(Brush.horizontalGradient(listOf(LilLinkOrchid, LilLinkPeach)))
                .padding(horizontal = LilLinkSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm),
        ) {
            icon()
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(LilLinkSizes.ButtonBorder)
                .background(ink),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bevel(BevelStyle.Raised)
                .padding(LilLinkSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.md),
            content = content,
        )
    }
}
