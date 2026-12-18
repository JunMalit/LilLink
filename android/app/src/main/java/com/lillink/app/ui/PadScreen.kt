package com.lillink.app.ui

import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lillink.app.network.CadenceMeter
import com.lillink.app.pad.GestureConfig
import com.lillink.app.pad.PadCommandSender
import com.lillink.app.pad.PadTransport
import com.lillink.app.pad.TouchpadGestureRecognizer
import com.lillink.app.ui.components.ClickStrip
import com.lillink.app.ui.components.LilLinkButton
import com.lillink.app.ui.components.LilLinkButtonStyle
import com.lillink.app.ui.components.StatusChip
import com.lillink.app.ui.components.StatusKind
import com.lillink.app.ui.components.TouchpadSurface
import com.lillink.app.ui.theme.LilLinkSpacing

private const val CADENCE_TAG = "LilLinkCadence"

// Gesture thresholds in density-independent units, converted to pixels below. Starting values,
// to be tuned on a real phone.
private val TOUCH_SLOP = 6.dp
private const val SCROLL_UNITS_PER_DP = 2.5f

/** Logs a cadence report to Logcat when [enabled] (debuggable builds only). */
private fun CadenceMeter.recordAndLog(label: String, nowNanos: Long, enabled: Boolean) {
    if (!enabled) return
    record(nowNanos)?.let { Log.d(CADENCE_TAG, "$label ${it.format()}") }
}

/**
 * The touchpad screen: drag to move, tap to click, two-finger tap to right-click, two-finger drag
 * to scroll, tap then touch-and-drag to hold the left button. A thin textless strip below the pad
 * holds the left and right click keys.
 *
 * This composable only wires the pieces together: the gestures are decided by
 * [TouchpadGestureRecognizer] and the messages are produced by [PadCommandSender].
 */
@Composable
fun PadScreen(
    hostName: String,
    transport: PadTransport,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val cadenceLogging = remember {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    val inputMeter = remember { CadenceMeter() }
    val sendMeter = remember { CadenceMeter() }
    val currentTransport by rememberUpdatedState(transport)

    val sender = remember {
        PadCommandSender(
            // Always forwards to the latest transport, even if the caller passes a new one.
            transport = object : PadTransport {
                override fun sendMove(dx: Int, dy: Int) = currentTransport.sendMove(dx, dy)
                override fun sendClick(button: String) = currentTransport.sendClick(button)
                override fun sendScroll(dx: Int, dy: Int) = currentTransport.sendScroll(dx, dy)
                override fun sendButton(button: String, action: String) =
                    currentTransport.sendButton(button, action)
            },
            onMoveSent = { now -> sendMeter.recordAndLog("send ", now, cadenceLogging) },
        )
    }
    val config = remember(density) {
        with(density) {
            GestureConfig(
                slopPixels = TOUCH_SLOP.toPx(),
                scrollUnitsPerPixel = SCROLL_UNITS_PER_DP / this.density,
            )
        }
    }
    val recognizer = remember(sender, config) { TouchpadGestureRecognizer(sender, config) }

    // Stops the worker and releases any button still held when the pad leaves the screen.
    DisposableEffect(sender) {
        onDispose { sender.close() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(LilLinkSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(LilLinkSpacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LilLinkSpacing.sm),
        ) {
            StatusChip(
                label = "Connected to $hostName",
                kind = StatusKind.Good,
                modifier = Modifier.weight(1f, fill = false),
            )
            Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                LilLinkButton(
                    text = "Disconnect",
                    onClick = onDisconnect,
                    style = LilLinkButtonStyle.Quiet,
                )
            }
        }

        TouchpadSurface(
            recognizer = recognizer,
            onActiveChanged = { active ->
                if (active) {
                    inputMeter.reset()
                    sendMeter.reset()
                    sender.gestureStarted()
                } else {
                    sender.gestureEnded()
                }
            },
            onTouchEvent = { now -> inputMeter.recordAndLog("input", now, cadenceLogging) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            Text(
                text = "Drag to move  ·  tap to click\nTwo fingers to scroll or right-click",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ClickStrip(
            onPressedChange = { button, pressed ->
                if (pressed) sender.buttonDown(button) else sender.buttonUp(button)
            },
            onActivate = { button -> sender.click(button) },
        )
    }
}
