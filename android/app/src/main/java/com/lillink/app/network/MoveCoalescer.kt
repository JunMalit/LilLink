package com.lillink.app.network

/** Whole-pixel relative mouse movement, ready to send. */
data class Movement(val dx: Int, val dy: Int)

/**
 * Turns a stream of fractional touch movements into whole-pixel `move` messages.
 *
 * This sums movement between polls, only releases whole pixels, and carries the fractional
 * remainder over so nothing is lost.
 *
 * It has an optional rate gate: with the default interval it releases at most about 60
 * messages per second. The app passes an interval of 0, which turns the gate off, because its
 * fixed-rate sender thread (about 120 Hz) already sets the cadence. Two gates with different
 * phases dropped whole send slots.
 *
 * Calls are synchronized because movement is added by the UI and polled by a sender thread.
 */
class MoveCoalescer(private val intervalNanos: Long = DEFAULT_INTERVAL_NANOS) {
    private var pendingX = 0f
    private var pendingY = 0f
    private var nextSendNanos: Long? = null

    init {
        require(intervalNanos >= 0L) { "intervalNanos must not be negative" }
    }

    /** Adds movement in pixels. Non-finite values are ignored. */
    @Synchronized
    fun add(dx: Float, dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        pendingX += dx
        pendingY += dy
    }

    /** Returns movement to send now, or null if it is too soon or less than one whole pixel. */
    @Synchronized
    fun poll(nowNanos: Long): Movement? {
        val next = nextSendNanos
        if (next != null && nowNanos < next) return null
        return take(nowNanos, next ?: nowNanos)
    }

    /** Like [poll] but ignores the rate limit. Use when a gesture ends, so nothing is left behind. */
    @Synchronized
    fun flush(nowNanos: Long): Movement? = take(nowNanos, nextSendNanos ?: nowNanos, force = true)

    /** Forgets all pending movement, for example when a new gesture starts. */
    @Synchronized
    fun reset() {
        pendingX = 0f
        pendingY = 0f
    }

    private fun take(nowNanos: Long, scheduledNanos: Long, force: Boolean = false): Movement? {
        val max = ProtocolConstants.MAX_MOVE_DELTA
        val dx = pendingX.toInt().coerceIn(-max, max)
        val dy = pendingY.toInt().coerceIn(-max, max)
        if (dx == 0 && dy == 0) return null
        pendingX -= dx
        pendingY -= dy
        if (intervalNanos == 0L) {
            nextSendNanos = null
        } else if (force) {
            nextSendNanos = maxOf(nextSendNanos ?: nowNanos, nowNanos + intervalNanos)
        } else {
            var next = scheduledNanos + intervalNanos
            if (next <= nowNanos) {
                val missedIntervals = (nowNanos - next) / intervalNanos + 1
                next += missedIntervals * intervalNanos
            }
            nextSendNanos = next
        }
        return Movement(dx, dy)
    }

    companion object {
        /** One message interval at 60 messages per second. */
        const val DEFAULT_INTERVAL_NANOS = 1_000_000_000L / 60L
    }
}