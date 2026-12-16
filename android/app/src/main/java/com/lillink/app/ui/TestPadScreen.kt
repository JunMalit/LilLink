package com.lillink.app.ui

import android.os.SystemClock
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lillink.app.network.MoveCoalescer
import com.lillink.app.network.ProtocolConstants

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
    val coalescer = remember { MoveCoalescer() }
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnClick by rememberUpdatedState(onClick)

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
                    detectDragGestures(
                        onDragStart = { coalescer.reset() },
                        onDragEnd = {
                            coalescer.flush(SystemClock.uptimeMillis())
                                ?.let { currentOnMove(it.dx, it.dy) }
                        },
                        onDragCancel = {
                            coalescer.flush(SystemClock.uptimeMillis())
                                ?.let { currentOnMove(it.dx, it.dy) }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            coalescer.add(dragAmount.x, dragAmount.y)
                            coalescer.poll(SystemClock.uptimeMillis())
                                ?.let { currentOnMove(it.dx, it.dy) }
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