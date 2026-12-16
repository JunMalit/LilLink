package com.lillink.app.ui

import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lillink.app.network.CadenceMeter
import com.lillink.app.network.MoveCoalescer
import com.lillink.app.network.ProtocolConstants
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val CADENCE_TAG = "LilLinkCadence"

/** How often the movement worker looks for new movement: ~120 Hz, so a send follows each touch sample within ~8 ms. */
private const val MOVEMENT_POLL_INTERVAL_NANOS = 1_000_000_000L / 120L

/** Logs a cadence report to Logcat when [enabled] (debuggable builds only). */
private fun CadenceMeter.recordAndLog(label: String, nowNanos: Long, enabled: Boolean) {
    if (!enabled) return
    record(nowNanos)?.let { Log.d(CADENCE_TAG, "$label ${it.format()}") }
}

/**
 * A basic trackpad for the first end-to-end test: drag to move the pointer, tap to left-click,
 * plus explicit click buttons. The real gesture system (scrolling, right-click, sensitivity)
 * replaces this in the gestures milestone.
 */
@Composable
fun TestPadScreen(
    hostName: String,
    onMove: (dx: Int, dy: Int) -> Unit,
    onClick: (button: String) -> Unit,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    val cadenceLogging = remember {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    // The worker below already sends at a fixed ~60 Hz, so the coalescer's own rate gate is
    // switched off (interval 0). Two gates with different phases dropped whole send slots.
    val coalescer = remember { MoveCoalescer(intervalNanos = 0L) }
    val inputMeter = remember { CadenceMeter() }
    val sendMeter = remember { CadenceMeter() }
    val movementExecutor = remember {
        Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "lillink-movement").apply { isDaemon = true }
        }
    }
    val movementSendLock = remember { Any() }
    val currentOnMove = remember { AtomicReference(onMove) }
    val currentOnClick by rememberUpdatedState(onClick)

    SideEffect { currentOnMove.set(onMove) }

    DisposableEffect(movementExecutor) {
        onDispose { movementExecutor.shutdownNow() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Connected to $hostName", style = MaterialTheme.typography.titleMedium)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { currentOnClick(ProtocolConstants.BUTTON_LEFT) })
                }
                .pointerInput(Unit) {
                    var movementTicker: ScheduledFuture<*>? = null

                    fun stopTickerAndFlush() {
                        movementTicker?.cancel(false)
                        movementTicker = null
                        synchronized(movementSendLock) {
                            coalescer.flush(SystemClock.uptimeNanos())
                                ?.let { currentOnMove.get()(it.dx, it.dy) }
                        }
                    }

                    detectDragGestures(
                        onDragStart = {
                            synchronized(movementSendLock) {
                                coalescer.reset()
                                inputMeter.reset()
                                sendMeter.reset()
                                movementTicker?.cancel(false)
                                movementTicker = movementExecutor.scheduleAtFixedRate(
                                    {
                                        synchronized(movementSendLock) {
                                            val now = SystemClock.uptimeNanos()
                                            coalescer.poll(now)?.let {
                                                sendMeter.recordAndLog("send ", now, cadenceLogging)
                                                currentOnMove.get()(it.dx, it.dy)
                                            }
                                        }
                                    },
                                    0L,
                                    MOVEMENT_POLL_INTERVAL_NANOS,
                                    TimeUnit.NANOSECONDS,
                                )
                            }
                        },
                        onDragEnd = { stopTickerAndFlush() },
                        onDragCancel = { stopTickerAndFlush() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            inputMeter.recordAndLog("input", SystemClock.uptimeNanos(), cadenceLogging)
                            coalescer.add(dragAmount.x, dragAmount.y)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Drag to move the pointer\nTap to click",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = { currentOnClick(ProtocolConstants.BUTTON_LEFT) },
                modifier = Modifier.weight(1f),
            ) { Text("Left click") }
            Button(
                onClick = { currentOnClick(ProtocolConstants.BUTTON_RIGHT) },
                modifier = Modifier.weight(1f),
            ) { Text("Right click") }
        }

        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
            Text("Disconnect")
        }
    }
}