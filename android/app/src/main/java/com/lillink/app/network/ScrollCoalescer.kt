package com.lillink.app.network

/** Whole-unit mouse-wheel scrolling, ready to send (120 units = one notch). */
data class ScrollAmount(val dx: Int, val dy: Int)

/**
 * Sums fractional scroll amounts (in protocol units) and releases whole units, carrying the
 * remainder, so slow scrolling is not lost to rounding.
 *
 * It has no rate gate: the caller polls [take] on a fixed schedule of at most about 60 times
 * per second, as docs/PROTOCOL.md section 3.8 asks.
 *
 * Calls are synchronized because scroll is added by the UI and polled by a sender thread.
 */
class ScrollCoalescer {
    private var pendingX = 0f
    private var pendingY = 0f

    /** Adds scroll in protocol units. Non-finite values are ignored. */
    @Synchronized
    fun add(dx: Float, dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        pendingX += dx
        pendingY += dy
    }

    /** Returns the whole units built up since the last call, or null if there are none. */
    @Synchronized
    fun take(): ScrollAmount? {
        val max = ProtocolConstants.MAX_SCROLL_DELTA
        val dx = pendingX.toInt().coerceIn(-max, max)
        val dy = pendingY.toInt().coerceIn(-max, max)
        if (dx == 0 && dy == 0) return null
        pendingX -= dx
        pendingY -= dy
        return ScrollAmount(dx, dy)
    }

    /** Forgets all pending scroll, for example when a new gesture starts. */
    @Synchronized
    fun reset() {
        pendingX = 0f
        pendingY = 0f
    }
}