package com.lillink.app.network

/** Whole-pixel relative mouse movement, ready to send. */
data class Movement(val dx: Int, val dy: Int)

/**
 * Turns a stream of fractional touch movements into a bounded stream of `move` messages.
 *
 * Touch screens report movement far more often than the protocol wants it (at most about 60
 * messages per second; the host drops sessions above 240). This sums movement between sends,
 * only releases whole pixels, and carries the fractional remainder over so nothing is lost.
 *
 * Not thread-safe: use it from one thread (the UI thread).
 */
class MoveCoalescer(private val minIntervalMillis: Long = DEFAULT_INTERVAL_MILLIS) {
    private var pendingX = 0f
    private var pendingY = 0f
    private var lastSentMillis = 0L
    private var hasSent = false

    /** Adds movement in pixels. Non-finite values are ignored. */
    fun add(dx: Float, dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        pendingX += dx
        pendingY += dy
    }

    /** Returns movement to send now, or null if it is too soon or less than one whole pixel. */
    fun poll(nowMillis: Long): Movement? {
        if (hasSent && nowMillis - lastSentMillis < minIntervalMillis) return null
        return take(nowMillis)
    }

    /** Like [poll] but ignores the rate limit. Use when a gesture ends, so nothing is left behind. */
    fun flush(nowMillis: Long): Movement? = take(nowMillis)

    /** Forgets all pending movement, for example when a new gesture starts. */
    fun reset() {
        pendingX = 0f
        pendingY = 0f
    }

    private fun take(nowMillis: Long): Movement? {
        val max = ProtocolConstants.MAX_MOVE_DELTA
        val dx = pendingX.toInt().coerceIn(-max, max)
        val dy = pendingY.toInt().coerceIn(-max, max)
        if (dx == 0 && dy == 0) return null
        pendingX -= dx
        pendingY -= dy
        lastSentMillis = nowMillis
        hasSent = true
        return Movement(dx, dy)
    }

    companion object {
        /** 17 ms is at most about 58 messages per second. */
        const val DEFAULT_INTERVAL_MILLIS = 17L
    }
}