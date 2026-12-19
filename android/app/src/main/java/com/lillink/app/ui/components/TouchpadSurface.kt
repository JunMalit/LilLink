package com.lillink.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import com.lillink.app.pad.TouchPoint
import com.lillink.app.pad.TouchpadGestureRecognizer
import com.lillink.app.ui.theme.LilLinkSizes

/**
 * The touchpad area, a calm sunken well. It draws the pad and passes every finger on it to [recognizer]; all gesture
 * decisions live in the recognizer, which is unit-tested.
 *
 * [onActiveChanged] is called with true when the first finger touches and false when the last one
 * lifts (or the touch stream is cancelled). [onTouchEvent] is called once per pointer event with a
 * nanosecond timestamp, for diagnostics.
 */
@Composable
fun TouchpadSurface(
    recognizer: TouchpadGestureRecognizer,
    onActiveChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onTouchEvent: (nowNanos: Long) -> Unit = {},
    content: @Composable BoxScope.() -> Unit = {},
) {
    val shape = MaterialTheme.shapes.small
    val currentOnActiveChanged by rememberUpdatedState(onActiveChanged)
    val currentOnTouchEvent by rememberUpdatedState(onTouchEvent)

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .bevel(BevelStyle.Sunken)
            .border(LilLinkSizes.ButtonBorder, MaterialTheme.colorScheme.onSurface, shape)
            .pointerInput(recognizer) {
                var active = false
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val fingers = event.changes
                                .filter { it.pressed }
                                .map { TouchPoint(it.id.value, it.position.x, it.position.y) }
                            val timeNanos = event.changes.maxOf { it.uptimeMillis } * NANOS_PER_MILLI

                            currentOnTouchEvent(System.nanoTime())
                            if (!active && fingers.isNotEmpty()) {
                                active = true
                                currentOnActiveChanged(true)
                            }
                            recognizer.onTouches(fingers, timeNanos)
                            if (active && fingers.isEmpty()) {
                                active = false
                                currentOnActiveChanged(false)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                } finally {
                    // The touch stream ended abnormally (the pad left the screen): never leave a
                    // button held or a worker running.
                    recognizer.cancel()
                    if (active) currentOnActiveChanged(false)
                }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

private const val NANOS_PER_MILLI = 1_000_000L
