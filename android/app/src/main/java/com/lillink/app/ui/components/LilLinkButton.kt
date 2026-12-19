package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import com.lillink.app.ui.theme.LilLinkSizes
import com.lillink.app.ui.theme.LilLinkSpacing

enum class LilLinkButtonStyle {
    /** The main action of a screen: orchid (the title bar color), raised. */
    Primary,

    /** The same weight in peach, for a second action that should not compete with Primary. */
    Peach,

    /** A supporting action: aqua, raised. */
    Secondary,

    /** A low-emphasis action: underlined text, like a link. */
    Quiet,
}

/**
 * A 90s-style button: raised with a hard shadow, and it sinks into the shadow while pressed.
 * Quiet buttons are plain underlined text. Every button is at least [LilLinkSizes.MinTouchTarget]
 * tall. Colors come from the theme's color scheme.
 */
@Composable
fun LilLinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: LilLinkButtonStyle = LilLinkButtonStyle.Primary,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()

    ButtonFace(
        text = text,
        style = style,
        enabled = enabled,
        pressed = pressed,
        focused = focused,
        modifier = modifier.clickable(
            interactionSource = interactionSource,
            indication = null, // the face draws its own pressed and focused states
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        ),
    )
}

/**
 * How a button looks in a given state. Separate from [LilLinkButton] so that previews can show
 * the pressed and focused states, which cannot be reached without touching the screen.
 */
@Composable
internal fun ButtonFace(
    text: String,
    style: LilLinkButtonStyle,
    enabled: Boolean,
    pressed: Boolean,
    focused: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val ink = colors.onSurface
    val quiet = style == LilLinkButtonStyle.Quiet
    val raised = !quiet && enabled

    val fill = when {
        quiet -> if (pressed && enabled) colors.primaryContainer else Color.Transparent
        !enabled -> colors.primaryContainer
        style == LilLinkButtonStyle.Primary -> colors.primary
        style == LilLinkButtonStyle.Peach -> colors.tertiary
        else -> colors.secondary
    }
    val textColor = if (enabled) ink else colors.onSurfaceVariant

    var face = modifier.heightIn(min = if (quiet) LilLinkSizes.MinTouchTarget else LilLinkSizes.ButtonHeight)
    if (raised) {
        // Drawn at the resting position. A pressed button moves exactly over it, hiding it.
        face = face.hardShadow(shape, ink)
            .offset {
                val shift = if (pressed) LilLinkSizes.ShadowOffset.roundToPx() else 0
                IntOffset(shift, shift)
            }
    }
    face = face.clip(shape).background(fill)
    if (raised) face = face.bevel(if (pressed) BevelStyle.Sunken else BevelStyle.Raised)
    if (!quiet) face = face.border(LilLinkSizes.ButtonBorder, if (enabled) ink else colors.outline, shape)

    Box(
        modifier = face
            .dottedFocusRing(visible = focused && enabled, color = ink)
            .padding(horizontal = LilLinkSpacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            textAlign = TextAlign.Center,
            textDecoration = if (quiet) TextDecoration.Underline else TextDecoration.None,
        )
    }
}
