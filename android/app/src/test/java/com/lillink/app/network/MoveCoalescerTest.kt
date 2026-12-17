package com.lillink.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class MoveCoalescerTest {

    @Test
    fun onlyWholePixelsAreReleasedAndTheRemainderIsCarried() {
        val c = MoveCoalescer(intervalNanos = 0L)
        c.add(0.5f, 0f)
        assertNull(c.poll(0L))
        c.add(1.0f, -1.5f)
        assertEquals(Movement(1, -1), c.poll(1L))
        c.add(0.5f, -0.5f)
        assertEquals(Movement(1, -1), c.poll(2L))
        assertNull(c.poll(3L))
    }

    @Test
    fun nonFiniteValuesAreIgnored() {
        val c = MoveCoalescer(intervalNanos = 0L)
        c.add(Float.NaN, 1f)
        c.add(1f, Float.POSITIVE_INFINITY)
        assertNull(c.poll(0L))
    }

    @Test
    fun oneMessageNeverExceedsTheProtocolLimit() {
        val c = MoveCoalescer(intervalNanos = 0L)
        c.add(2500f, -2500f)
        assertEquals(Movement(1000, -1000), c.poll(0L))
        assertEquals(Movement(1000, -1000), c.poll(1L))
        assertEquals(Movement(500, -500), c.poll(2L))
        assertNull(c.poll(3L))
    }

    @Test
    fun theRateGateHoldsMovementUntilTheNextSlot() {
        val c = MoveCoalescer(intervalNanos = 100L)
        c.add(5f, 0f)
        assertEquals(Movement(5, 0), c.poll(0L))
        c.add(3f, 0f)
        assertNull(c.poll(50L))
        assertEquals(Movement(3, 0), c.poll(100L))
    }

    @Test
    fun flushIgnoresTheRateGate() {
        val c = MoveCoalescer(intervalNanos = 100L)
        c.add(5f, 0f)
        assertEquals(Movement(5, 0), c.poll(0L))
        c.add(2f, 0f)
        assertEquals(Movement(2, 0), c.flush(10L))
    }

    @Test
    fun resetForgetsPendingMovement() {
        val c = MoveCoalescer(intervalNanos = 0L)
        c.add(5f, 5f)
        c.reset()
        assertNull(c.poll(0L))
    }

    @Test
    fun aNegativeIntervalIsRejected() {
        try {
            MoveCoalescer(intervalNanos = -1L)
        } catch (e: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }
}