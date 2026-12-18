package com.lillink.app.pad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchpadGestureRecognizerTest {

    private class Recorder : PadActions {
        val events = mutableListOf<String>()
        var moveX = 0f
        var moveY = 0f
        var scrollX = 0f
        var scrollY = 0f

        override fun move(dx: Float, dy: Float) {
            events += "move"
            moveX += dx
            moveY += dy
        }

        override fun scroll(dx: Float, dy: Float) {
            events += "scroll"
            scrollX += dx
            scrollY += dy
        }

        override fun click(button: PadButton) {
            events += "click ${button.name}"
        }

        override fun buttonDown(button: PadButton) {
            events += "down ${button.name}"
        }

        override fun buttonUp(button: PadButton) {
            events += "up ${button.name}"
        }

        /** The events with runs of moves (or scrolls) collapsed into one, for order checks. */
        fun order(): List<String> = events.fold(mutableListOf()) { acc, e ->
            if (acc.isEmpty() || acc.last() != e || (e != "move" && e != "scroll")) acc += e
            acc
        }
    }

    private val config = GestureConfig(
        tapMaxNanos = ms(250),
        dragWindowNanos = ms(300),
        slopPixels = 10f,
        moveGain = 1f,
        scrollUnitsPerPixel = 1f,
        naturalScrolling = true,
    )

    private fun rig(c: GestureConfig = config): Pair<Recorder, TouchpadGestureRecognizer> {
        val recorder = Recorder()
        return recorder to TouchpadGestureRecognizer(recorder, c)
    }

    private fun p(id: Int, x: Float, y: Float) = TouchPoint(id.toLong(), x, y)

    private fun TouchpadGestureRecognizer.touch(timeMs: Long, vararg points: TouchPoint) =
        onTouches(points.toList(), ms(timeMs))

    private fun TouchpadGestureRecognizer.liftAll(timeMs: Long) = onTouches(emptyList(), ms(timeMs))

    // --- One finger ---------------------------------------------------------

    @Test
    fun aQuickTapClicksLeftImmediately() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f))
        assertTrue(rec.events.isEmpty())
        r.liftAll(80)
        assertEquals(listOf("click Left"), rec.events)
    }

    @Test
    fun aTapThatWobblesWithinTheSlopStillClicksAndDoesNotMove() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f))
        r.touch(20, p(1, 104f, 103f))
        r.liftAll(90)
        assertEquals(listOf("click Left"), rec.events)
    }

    @Test
    fun aRestingFingerThatLiftsLateDoesNothing() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f))
        r.liftAll(600)
        assertTrue(rec.events.isEmpty())
    }

    @Test
    fun dragMovesThePointerByTheWholeDistanceIncludingTheHeldPart() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f))
        r.touch(10, p(1, 105f, 100f)) // inside the slop: held back
        assertTrue(rec.events.isEmpty())
        r.touch(20, p(1, 112f, 100f)) // past the slop: the full 12 px are released
        assertEquals(12f, rec.moveX, 0.001f)
        r.touch(30, p(1, 130f, 90f))
        r.liftAll(40)
        assertEquals(30f, rec.moveX, 0.001f)
        assertEquals(-10f, rec.moveY, 0.001f)
        assertTrue(rec.events.none { it.startsWith("click") || it.startsWith("down") })
    }

    @Test
    fun moveGainScalesThePointerSpeed() {
        val (rec, r) = rig(config.copy(moveGain = 2f))
        r.touch(0, p(1, 0f, 0f))
        r.touch(10, p(1, 20f, 0f))
        assertEquals(40f, rec.moveX, 0.001f)
    }

    @Test
    fun aFingerThatMovedPastTheSlopDoesNotClickWhenItLifts() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.touch(10, p(1, 50f, 0f))
        r.liftAll(50)
        assertTrue(rec.events.none { it.startsWith("click") })
    }

    // --- Tap and a half -----------------------------------------------------

    @Test
    fun tapThenTouchAndDragHoldsTheLeftButton() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f))
        r.liftAll(60)
        r.touch(150, p(2, 100f, 100f))
        r.touch(170, p(2, 120f, 100f))
        r.touch(190, p(2, 140f, 100f))
        r.liftAll(210)
        assertEquals(listOf("click Left", "down Left", "move", "up Left"), rec.order())
        assertEquals(40f, rec.moveX, 0.001f)
    }

    @Test
    fun theButtonGoesDownBeforeAnyDragMovement() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.liftAll(50)
        r.touch(100, p(2, 0f, 0f))
        r.touch(120, p(2, 30f, 0f))
        assertEquals("down Left", rec.events[1])
        assertEquals("move", rec.events[2])
    }

    @Test
    fun tapThenTapAgainIsADoubleClick() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f))
        r.liftAll(60)
        r.touch(150, p(2, 100f, 100f))
        r.liftAll(200)
        assertEquals(listOf("click Left", "click Left"), rec.events)
    }

    @Test
    fun aTouchAfterTheDragWindowOnlyMoves() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.liftAll(60)
        r.touch(700, p(2, 0f, 0f))
        r.touch(720, p(2, 40f, 0f))
        r.liftAll(760)
        assertEquals(listOf("click Left", "move"), rec.order())
    }

    @Test
    fun aSecondTouchHeldStillForTooLongDoesNothing() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.liftAll(60)
        r.touch(150, p(2, 0f, 0f))
        r.liftAll(700)
        assertEquals(listOf("click Left"), rec.events)
    }

    @Test
    fun afterADragEndsAQuickTouchDoesNotStartAnotherDrag() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.liftAll(60)
        r.touch(100, p(2, 0f, 0f))
        r.touch(120, p(2, 40f, 0f))
        r.liftAll(150)
        rec.events.clear()
        r.touch(200, p(3, 0f, 0f))
        r.touch(220, p(3, 40f, 0f))
        r.liftAll(240)
        assertEquals(listOf("move"), rec.order())
    }

    @Test
    fun aRightClickDoesNotArmTheDrag() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f), p(2, 50f, 0f))
        r.liftAll(60)
        rec.events.clear()
        r.touch(100, p(3, 0f, 0f))
        r.touch(120, p(3, 40f, 0f))
        r.liftAll(150)
        assertEquals(listOf("move"), rec.order())
    }

    @Test
    fun cancelDuringADragReleasesTheButton() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.liftAll(50)
        r.touch(100, p(2, 0f, 0f))
        r.touch(120, p(2, 40f, 0f))
        r.cancel()
        assertEquals("up Left", rec.events.last())
        assertEquals(1, rec.events.count { it == "up Left" })
        assertTrue(!r.hasTouches)
    }

    @Test
    fun cancelWithoutAHeldButtonSendsNothing() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.cancel()
        assertTrue(rec.events.isEmpty())
    }

    @Test
    fun extraFingersDuringADragAreIgnoredAndTheButtonIsReleasedOnce() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.liftAll(50)
        r.touch(100, p(2, 0f, 0f))
        r.touch(120, p(2, 40f, 0f))
        r.touch(130, p(2, 50f, 0f), p(3, 200f, 200f)) // an extra finger lands
        r.touch(140, p(2, 60f, 0f), p(3, 250f, 250f)) // and moves: no effect
        r.touch(150, p(3, 250f, 250f)) // the dragging finger lifts
        r.liftAll(160)
        assertEquals(1, rec.events.count { it == "up Left" })
        assertEquals(60f, rec.moveX, 0.001f)
        assertEquals(0f, rec.moveY, 0.001f)
    }

    // --- Two fingers --------------------------------------------------------

    @Test
    fun aTwoFingerTapRightClicks() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f))
        r.touch(15, p(1, 100f, 100f), p(2, 200f, 100f))
        r.liftAll(90)
        assertEquals(listOf("click Right"), rec.events)
    }

    @Test
    fun twoFingersLiftingOneAfterTheOtherRightClicksOnce() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f), p(2, 200f, 100f))
        r.touch(60, p(2, 200f, 100f))
        r.liftAll(80)
        assertEquals(listOf("click Right"), rec.events)
    }

    @Test
    fun aSlowTwoFingerTouchDoesNotRightClick() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f), p(2, 200f, 100f))
        r.liftAll(600)
        assertTrue(rec.events.isEmpty())
    }

    @Test
    fun twoFingersDraggingDownScrollsUpWithNaturalScrolling() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f), p(2, 200f, 100f))
        r.touch(20, p(1, 100f, 130f), p(2, 200f, 130f))
        r.touch(40, p(1, 100f, 160f), p(2, 200f, 160f))
        assertEquals(60f, rec.scrollY, 0.001f)
        assertEquals(0f, rec.scrollX, 0.001f)
        assertTrue(rec.events.none { it == "move" })
    }

    @Test
    fun twoFingersDraggingUpScrollsDown() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 300f), p(2, 200f, 300f))
        r.touch(20, p(1, 100f, 250f), p(2, 200f, 250f))
        assertEquals(-50f, rec.scrollY, 0.001f)
    }

    @Test
    fun twoFingersDraggingRightScrollsLeftWithNaturalScrolling() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f), p(2, 200f, 100f))
        r.touch(20, p(1, 140f, 100f), p(2, 240f, 100f))
        assertEquals(-40f, rec.scrollX, 0.001f)
        assertEquals(0f, rec.scrollY, 0.001f)
    }

    @Test
    fun reversedScrollingFlipsBothAxes() {
        val (rec, r) = rig(config.copy(naturalScrolling = false))
        r.touch(0, p(1, 100f, 100f), p(2, 200f, 100f))
        r.touch(20, p(1, 140f, 130f), p(2, 240f, 130f))
        assertEquals(40f, rec.scrollX, 0.001f)
        assertEquals(-30f, rec.scrollY, 0.001f)
    }

    @Test
    fun scrollSpeedIsScaledByUnitsPerPixel() {
        val (rec, r) = rig(config.copy(scrollUnitsPerPixel = 2.5f))
        r.touch(0, p(1, 0f, 0f), p(2, 100f, 0f))
        r.touch(20, p(1, 0f, 40f), p(2, 100f, 40f))
        assertEquals(100f, rec.scrollY, 0.001f)
    }

    @Test
    fun scrollingStartsOnlyAfterTheSlopAndThenReleasesTheHeldPart() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f), p(2, 100f, 0f))
        r.touch(10, p(1, 0f, 6f), p(2, 100f, 6f))
        assertTrue(rec.events.isEmpty())
        r.touch(20, p(1, 0f, 14f), p(2, 100f, 14f))
        assertEquals(14f, rec.scrollY, 0.001f)
    }

    @Test
    fun aScrollThatEndsDoesNotRightClick() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f), p(2, 100f, 0f))
        r.touch(20, p(1, 0f, 60f), p(2, 100f, 60f))
        r.liftAll(100)
        assertTrue(rec.events.none { it.startsWith("click") })
    }

    @Test
    fun fingersSpreadingApartDoNotScroll() {
        val (rec, r) = rig()
        r.touch(0, p(1, 100f, 100f), p(2, 200f, 100f))
        r.touch(20, p(1, 60f, 100f), p(2, 240f, 100f))
        assertTrue(rec.events.isEmpty())
    }

    @Test
    fun aThirdFingerEndsTheTwoFingerGesture() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f), p(2, 100f, 0f))
        r.touch(20, p(1, 0f, 30f), p(2, 100f, 30f))
        rec.events.clear()
        r.touch(30, p(1, 0f, 30f), p(2, 100f, 30f), p(3, 50f, 300f))
        r.touch(40, p(1, 0f, 80f), p(2, 100f, 80f), p(3, 50f, 340f))
        r.liftAll(50)
        assertTrue(rec.events.isEmpty())
    }

    @Test
    fun aNewTouchAfterAnIgnoredGestureWorksNormally() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f), p(2, 100f, 0f), p(3, 50f, 50f))
        r.liftAll(40)
        r.touch(500, p(4, 0f, 0f))
        r.liftAll(540)
        assertEquals(listOf("click Left"), rec.events)
    }

    @Test
    fun aSecondFingerWhileMovingIsIgnored() {
        val (rec, r) = rig()
        r.touch(0, p(1, 0f, 0f))
        r.touch(10, p(1, 30f, 0f))
        r.touch(20, p(1, 40f, 0f), p(2, 200f, 200f))
        r.touch(30, p(1, 50f, 0f), p(2, 260f, 260f))
        assertEquals(50f, rec.moveX, 0.001f)
        assertEquals(0f, rec.moveY, 0.001f)
        assertTrue(rec.events.none { it == "scroll" || it.startsWith("click") })
    }

    @Test
    fun hasTouchesFollowsTheFingers() {
        val (_, r) = rig()
        assertTrue(!r.hasTouches)
        r.touch(0, p(1, 0f, 0f))
        assertTrue(r.hasTouches)
        r.liftAll(10)
        assertTrue(!r.hasTouches)
    }

    @Test
    fun invalidConfigIsRejected() {
        try {
            GestureConfig(slopPixels = -1f)
        } catch (e: IllegalArgumentException) {
            return
        }
        org.junit.Assert.fail("expected IllegalArgumentException")
    }

    private companion object {
        fun ms(value: Long) = value * 1_000_000L
    }
}
