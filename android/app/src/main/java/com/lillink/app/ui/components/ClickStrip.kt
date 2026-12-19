package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.lillink.app.pad.PadButton
import com.lillink.app.ui.theme.LilLinkSizes
import com.lillink.app.ui.theme.LilLinkSpacing

/**
 * The two click keys under the pad: thin, textless, raised keys like the button bar of an old
 * laptop. Each sinks into its shadow while held.
 *
 * A key is held down for exactly as long as it is touched, so it can be held with a thumb while
 * another finger drags on the pad. [onPressedChange] reports each press and release; the matching
 * release is always reported, even if the strip leaves the screen mid-press.
 * [onActivate] is the accessibility action (a TalkBack double-tap), which is a plain click.
 */
@Composable
fun ClickStrip(
    onPressedChange: (button: PadButton, pressed: Boolean) -> Unit,
    onActivate: (button: PadButton) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(LilLinkSizes.ClickStripHeight),
        horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.lg),
    ) {
        ClickKey(
            button = PadButton.Left,
            description = "Left click",
            onPressedChange = onPressedChange,
            onActivate = onActivate,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        ClickKey(
            button = PadButton.Right,
            description = "Right click",
            onPressedChange = onPressedChange,
            onActivate = onActivate,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

@Composable
private fun ClickKey(
    button: PadButton,
    description: String,
    onPressedChange: (PadButton, Boolean) -> Unit,
    onActivate: (PadButton) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    val currentOnPressedChange by rememberUpdatedState(onPressedChange)
    val currentOnActivate by rememberUpdatedState(onActivate)
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val ink = colors.onSurface

    Box(
        modifier = modifier
            // Touch handling sits outside the offset, so the hit area stays put while the key sinks.
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick(label = description) {
                    currentOnActivate(button)
                    true
                }
            }
            .pointerInput(button) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        currentOnPressedChange(button, true)
                        try {
                            awaitRelease()
                        } finally {
                            pressed = false
                            currentOnPressedChange(button, false)
                        }
                    },
                )
            }
            .hardShadow(shape, ink)
            .offset {
                val shift = if (pressed) LilLinkSizes.ShadowOffset.roundToPx() else 0
                IntOffset(shift, shift)
            }
            .clip(shape)
            .background(if (pressed) colors.primary else colors.primaryContainer)
            .bevel(if (pressed) BevelStyle.Sunken else BevelStyle.Raised)
            .border(LilLinkSizes.ButtonBorder, ink, shape),
    )
}
