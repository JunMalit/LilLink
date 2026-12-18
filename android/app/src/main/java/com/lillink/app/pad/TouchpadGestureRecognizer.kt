package com.lillink.app.pad

import kotlin.math.hypot

/**
 * Turns raw finger positions into touchpad gestures. Pure Kotlin with no Compose or Android
 * classes, so the whole behaviour is unit-tested.
 *
 * | Fingers | Gesture | Result |
 * |---|---|---|
 * | 1 | drag | pointer moves |
 * | 1 | quick tap | left click, immediately |
 * | 1 | quick tap, then touch again quickly and drag | left button held while dragging |
 * | 1 | quick tap, then touch again quickly and tap | a second click (double click) |
 * | 2 | quick tap | right click |
 * | 2 | drag together | scroll (vertical and horizontal) |
 *
 * Movement is held back until a finger has travelled [GestureConfig.slopPixels], so a tap that
 * wobbles slightly does not nudge the pointer; the held movement is then released in one step.
 * A third finger ends the two-finger gesture, and extra fingers during a one-finger gesture are
 * ignored. A touch that rests without moving and lifts after [GestureConfig.tapMaxNanos] does
 * nothing, so resting a finger never clicks.
 *
 * Feed it with [onTouches] once per pointer event, passing every finger currently down (an empty
 * list when all have lifted). Call [cancel] if the touch stream is interrupted, so a held button
 * is released. Not thread-safe: call it from one thread (the UI thread).
 */
class TouchpadGestureRecognizer(
    private val actions: PadActions,
    private val config: GestureConfig = GestureConfig(),
) {
    private enum class Mode { IDLE, PENDING, MOVING, DRAG_PENDING, DRAGGING, TWO_FINGER, IGNORING }

    private var mode = Mode.IDLE
    private val touches = LinkedHashMap<Long, TouchPoint>()

    // One-finger state.
    private var primaryId = 0L
    private var startX = 0f
    private var startY = 0f
    private var downTimeNanos = 0L
    private var lastTapUpNanos: Long? = null

    // Two-finger state: how far the fingers' midpoint has moved before scrolling starts.
    private var scrolling = false
    private var midpointDx = 0f
    private var midpointDy = 0f

    /** True while at least one finger is down. */
    val hasTouches: Boolean get() = touches.isNotEmpty()

    /** Reports the fingers that are down right now, at [timeNanos] (any monotonic clock). */
    fun onTouches(points: List<TouchPoint>, timeNanos: Long) {
        val currentIds = HashSet<Long>()
        for (point in points) currentIds += point.id

        for (id in touches.keys.toList()) {
            if (id !in currentIds) {
                touches.remove(id)
                handleUp(id, timeNanos)
            }
        }
        // With two fingers, all movement in one event is combined before it is judged, so fingers
        // spreading apart (equal and opposite steps) cancel out instead of looking like a scroll.
        var twoFingerSumX = 0f
        var twoFingerSumY = 0f
        for (point in points) {
            val previous = touches[point.id]
            touches[point.id] = point
            if (previous == null) {
                handleDown(point, timeNanos)
            } else if (previous.x != point.x || previous.y != point.y) {
                if (mode == Mode.TWO_FINGER) {
                    twoFingerSumX += point.x - previous.x
                    twoFingerSumY += point.y - previous.y
                } else {
                    handleMove(point, previous)
                }
            }
        }
        if (mode == Mode.TWO_FINGER && (twoFingerSumX != 0f || twoFingerSumY != 0f)) {
            // The midpoint moves by half of the summed steps.
            handleTwoFingerMove(twoFingerSumX / 2f, twoFingerSumY / 2f)
        }
    }

    /** Abandons the current gesture, releasing a held button. Call when touch input is interrupted. */
    fun cancel() {
        if (mode == Mode.DRAGGING) actions.buttonUp(PadButton.Left)
        mode = Mode.IDLE
        touches.clear()
        lastTapUpNanos = null
        scrolling = false
    }

    // --- Finger down ---------------------------------------------------------

    private fun handleDown(point: TouchPoint, timeNanos: Long) {
        when (mode) {
            Mode.IDLE -> {
                primaryId = point.id
                startX = point.x
                startY = point.y
                downTimeNanos = timeNanos
                val lastTap = lastTapUpNanos
                lastTapUpNanos = null
                mode = if (lastTap != null && timeNanos - lastTap <= config.dragWindowNanos) {
                    Mode.DRAG_PENDING
                } else {
                    Mode.PENDING
                }
            }
            Mode.PENDING, Mode.DRAG_PENDING -> {
                mode = Mode.TWO_FINGER
                scrolling = false
                midpointDx = 0f
                midpointDy = 0f
            }
            Mode.TWO_FINGER -> mode = Mode.IGNORING
            Mode.MOVING, Mode.DRAGGING, Mode.IGNORING -> Unit
        }
    }

    // --- Finger moved --------------------------------------------------------

    private fun handleMove(point: TouchPoint, previous: TouchPoint) {
        val dx = point.x - previous.x
        val dy = point.y - previous.y
        when (mode) {
            Mode.PENDING -> if (point.id == primaryId && hasTravelledPastSlop(point)) {
                mode = Mode.MOVING
                emitMove(point.x - startX, point.y - startY)
            }
            Mode.DRAG_PENDING -> if (point.id == primaryId && hasTravelledPastSlop(point)) {
                mode = Mode.DRAGGING
                actions.buttonDown(PadButton.Left)
                emitMove(point.x - startX, point.y - startY)
            }
            Mode.MOVING, Mode.DRAGGING -> if (point.id == primaryId) emitMove(dx, dy)
            Mode.TWO_FINGER, Mode.IDLE, Mode.IGNORING -> Unit
        }
    }

    private fun hasTravelledPastSlop(point: TouchPoint): Boolean =
        hypot(point.x - startX, point.y - startY) >= config.slopPixels

    private fun handleTwoFingerMove(dx: Float, dy: Float) {
        if (scrolling) {
            emitScroll(dx, dy)
            return
        }
        midpointDx += dx
        midpointDy += dy
        if (hypot(midpointDx, midpointDy) >= config.slopPixels) {
            scrolling = true
            emitScroll(midpointDx, midpointDy)
        }
    }

    // --- Finger up -----------------------------------------------------------

    private fun handleUp(id: Long, timeNanos: Long) {
        val fingersLeft = touches.size
        val wasTap = timeNanos - downTimeNanos <= config.tapMaxNanos
        when (mode) {
            Mode.PENDING -> if (id == primaryId) {
                if (wasTap) {
                    actions.click(PadButton.Left)
                    lastTapUpNanos = timeNanos
                }
                mode = Mode.IDLE
            }
            Mode.DRAG_PENDING -> if (id == primaryId) {
                // Tap, then tap again: the second click makes a double click.
                if (wasTap) actions.click(PadButton.Left)
                mode = Mode.IDLE
            }
            Mode.MOVING -> if (id == primaryId) mode = endOfGesture(fingersLeft)
            Mode.DRAGGING -> if (id == primaryId) {
                actions.buttonUp(PadButton.Left)
                mode = endOfGesture(fingersLeft)
            }
            Mode.TWO_FINGER -> {
                if (!scrolling && wasTap) actions.click(PadButton.Right)
                mode = endOfGesture(fingersLeft)
            }
            Mode.IGNORING -> if (fingersLeft == 0) mode = Mode.IDLE
            Mode.IDLE -> Unit
        }
    }

    private fun endOfGesture(fingersLeft: Int): Mode = if (fingersLeft > 0) Mode.IGNORING else Mode.IDLE

    // --- Output --------------------------------------------------------------

    private fun emitMove(dx: Float, dy: Float) =
        actions.move(dx * config.moveGain, dy * config.moveGain)

    /** Converts finger travel to protocol units. Positive dy scrolls up, positive dx scrolls right. */
    private fun emitScroll(fingerDx: Float, fingerDy: Float) {
        val units = config.scrollUnitsPerPixel
        val direction = if (config.naturalScrolling) 1f else -1f
        // Natural: the content follows the fingers. Fingers moving down drag the page down (the
        // view scrolls up, +dy); fingers moving right drag it right (the view scrolls left, -dx).
        actions.scroll(-fingerDx * units * direction, fingerDy * units * direction)
    }
}
