package com.lillink.app.pad

import com.lillink.app.network.MoveCoalescer
import com.lillink.app.network.ProtocolConstants
import com.lillink.app.network.ScrollCoalescer
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Where the pad's messages go. The view model's send methods, in production. */
interface PadTransport {
    fun sendMove(dx: Int, dy: Int): Boolean
    fun sendClick(button: String): Boolean
    fun sendScroll(dx: Int, dy: Int): Boolean
    fun sendButton(button: String, action: String): Boolean
}

/**
 * Turns the recognizer's [PadActions] into protocol messages.
 *
 * - Movement and scrolling are summed and sent by a fixed-rate worker thread while a gesture is
 *   in progress (about 120 Hz for movement, at most about 60 per second for scrolling), so the
 *   send rate does not depend on Compose frames. Whole pixels or units only; remainders carry.
 * - Buttons are reference-counted: the pad and the click strip may both hold the left button, and
 *   the host sees one `down` when the first holder presses and one `up` when the last releases.
 * - Order is preserved: pending movement is sent before any click or button message, so the pointer
 *   is where the user left it when the click happens.
 * - [close] releases every button still held, so the PC's mouse can never stay pressed because
 *   this screen went away. (The host also releases buttons when the session ends.)
 *
 * [gestureStarted], [gestureEnded] and [close] are for the UI thread. Everything else is safe to
 * call from any thread.
 */
class PadCommandSender(
    private val transport: PadTransport,
    private val clockNanos: () -> Long = System::nanoTime,
    private val onMoveSent: (nowNanos: Long) -> Unit = {},
) : PadActions, AutoCloseable {

    private val lock = Any()
    private val moves = MoveCoalescer(intervalNanos = 0L)
    private val scrolls = ScrollCoalescer()
    private val holders = IntArray(PadButton.entries.size)
    private var lastScrollSendNanos: Long? = null

    private var executor: ScheduledExecutorService? = null
    private var ticker: ScheduledFuture<*>? = null

    // --- PadActions ----------------------------------------------------------

    override fun move(dx: Float, dy: Float) = moves.add(dx, dy)

    override fun scroll(dx: Float, dy: Float) = scrolls.add(dx, dy)

    override fun click(button: PadButton) = synchronized(lock) {
        // A click on a button that is being held would corrupt the drag; the host ignores it too.
        if (holders[button.ordinal] > 0) return@synchronized
        flushLocked(clockNanos())
        transport.sendClick(button.wireName())
        Unit
    }

    override fun buttonDown(button: PadButton) = synchronized(lock) {
        holders[button.ordinal]++
        if (holders[button.ordinal] == 1) {
            flushLocked(clockNanos())
            transport.sendButton(button.wireName(), ProtocolConstants.ACTION_DOWN)
        }
        Unit
    }

    override fun buttonUp(button: PadButton) = synchronized(lock) {
        if (holders[button.ordinal] == 0) return@synchronized
        holders[button.ordinal]--
        if (holders[button.ordinal] == 0) {
            flushLocked(clockNanos())
            transport.sendButton(button.wireName(), ProtocolConstants.ACTION_UP)
        }
        Unit
    }

    // --- Sending -------------------------------------------------------------

    /** Sends whatever movement and scrolling has built up. Called by the worker; public for tests. */
    fun pump(nowNanos: Long = clockNanos()) = synchronized(lock) {
        moves.poll(nowNanos)?.let { sendMoveLocked(it, nowNanos) }
        val lastScroll = lastScrollSendNanos
        if (lastScroll == null || nowNanos - lastScroll >= SCROLL_INTERVAL_NANOS) {
            scrolls.take()?.let {
                transport.sendScroll(it.dx, it.dy)
                lastScrollSendNanos = nowNanos
            }
        }
    }

    /** Sends everything pending now, ignoring the scroll rate limit. */
    fun flush(nowNanos: Long = clockNanos()) = synchronized(lock) { flushLocked(nowNanos) }

    private fun flushLocked(nowNanos: Long) {
        moves.flush(nowNanos)?.let { sendMoveLocked(it, nowNanos) }
        scrolls.take()?.let {
            transport.sendScroll(it.dx, it.dy)
            lastScrollSendNanos = nowNanos
        }
    }

    private fun sendMoveLocked(movement: com.lillink.app.network.Movement, nowNanos: Long) {
        transport.sendMove(movement.dx, movement.dy)
        onMoveSent(nowNanos)
    }

    // --- Gesture lifecycle (UI thread) ---------------------------------------

    /** The first finger touched the pad: forget leftovers and start the worker. */
    fun gestureStarted() {
        synchronized(lock) {
            moves.reset()
            scrolls.reset()
            lastScrollSendNanos = null
        }
        val pool = executor ?: Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "lillink-pad").apply { isDaemon = true }
        }.also { executor = it }
        ticker?.cancel(false)
        ticker = pool.scheduleAtFixedRate(
            { pump() },
            0L,
            POLL_INTERVAL_NANOS,
            TimeUnit.NANOSECONDS,
        )
    }

    /** The last finger lifted: stop the worker and send what is left. */
    fun gestureEnded() {
        ticker?.cancel(false)
        ticker = null
        flush()
    }

    /** Stops the worker and releases every held button. The sender must not be used afterwards. */
    override fun close() {
        ticker?.cancel(false)
        ticker = null
        executor?.shutdownNow()
        executor = null
        releaseAll()
    }

    /** Releases every button this sender holds down. */
    fun releaseAll() = synchronized(lock) {
        for (button in PadButton.entries) {
            if (holders[button.ordinal] > 0) {
                holders[button.ordinal] = 0
                transport.sendButton(button.wireName(), ProtocolConstants.ACTION_UP)
            }
        }
    }

    private fun PadButton.wireName(): String = when (this) {
        PadButton.Left -> ProtocolConstants.BUTTON_LEFT
        PadButton.Right -> ProtocolConstants.BUTTON_RIGHT
    }

    companion object {
        /** The worker looks for new movement about 120 times per second. */
        const val POLL_INTERVAL_NANOS = 1_000_000_000L / 120L

        /** At most about 60 scroll messages per second (docs/PROTOCOL.md section 3.8). */
        const val SCROLL_INTERVAL_NANOS = 1_000_000_000L / 60L
    }
}
