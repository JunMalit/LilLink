package com.lillink.app.pad

/** A mouse button the pad can press. */
enum class PadButton { Left, Right }

/**
 * What the gesture recognizer asks for. [PadCommandSender] is the real implementation, which turns
 * these into protocol messages; tests use a recording fake.
 */
interface PadActions {
    /** Moves the pointer by pad pixels. Fractional values are expected. */
    fun move(dx: Float, dy: Float)

    /**
     * Scrolls by protocol units (120 = one wheel notch). Signs already follow docs/PROTOCOL.md
     * section 3.8: positive [dy] scrolls up, positive [dx] scrolls right.
     */
    fun scroll(dx: Float, dy: Float)

    /** A quick press and release. */
    fun click(button: PadButton)

    /** Presses and holds [button] (click-and-drag). Always followed later by [buttonUp]. */
    fun buttonDown(button: PadButton)

    fun buttonUp(button: PadButton)
}

/** One finger on the pad: a stable [id] for as long as it touches, and its position in pixels. */
data class TouchPoint(val id: Long, val x: Float, val y: Float)

/**
 * Thresholds and scaling of the gestures. Everything here is a starting point to be tuned on a
 * real phone (batch 12d).
 */
data class GestureConfig(
    /** A touch shorter than this, with little movement, counts as a tap. */
    val tapMaxNanos: Long = 250_000_000L,
    /** A new touch within this long after a tap can start a click-and-drag ("tap-and-a-half"). */
    val dragWindowNanos: Long = 255_000_000L,
    /** Finger travel below this is treated as a still finger (tap), not movement. */
    val slopPixels: Float = 12f,
    /** Pointer speed: host pixels per pad pixel. */
    val moveGain: Float = 1f,
    /** Scroll speed: protocol units per pixel the two fingers travel together. */
    val scrollUnitsPerPixel: Float = 1f,
    /** True: content follows the fingers, like on a phone. False: reversed, like a mouse wheel. */
    val naturalScrolling: Boolean = true,
) {
    init {
        require(tapMaxNanos > 0L && dragWindowNanos >= 0L) { "durations must be positive" }
        require(slopPixels >= 0f) { "slopPixels must not be negative" }
        require(moveGain > 0f && scrollUnitsPerPixel > 0f) { "gains must be positive" }
    }
}
