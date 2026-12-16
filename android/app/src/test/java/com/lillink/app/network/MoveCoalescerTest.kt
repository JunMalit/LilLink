package com.lillink.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoveCoalescerTest {

    @Test
    fun firstPollSendsWholePixels() {
        val c = MoveCoalescer()
        c.add(3.7f, -2.2f)
        assertEquals(Movement(3, -2), c.poll(0))
    }

    @Test
    fun fractionsAreCarriedOver() {
        val c = MoveCoalescer(minIntervalMillis = 0)
        c.add(0.6f, 0f)
        assertNull(c.poll(0))
        c.add(0.6f, 0f)
        assertEquals(Movement(1, 0), c.poll(1))
        c.add(0.9f, 0f)
        assertEquals(Movement(1, 0), c.poll(2))
    }

    @Test
    fun noMovementMeansNothingToSend() {
        val c = MoveCoalescer()
        assertNull(c.poll(0))
        assertNull(c.flush(0))
    }

    @Test
    fun rateLimitHoldsMovementUntilTheIntervalPasses() {
        val c = MoveCoalescer(minIntervalMillis = 17)
        c.add(5f, 0f)
        assertEquals(Movement(5, 0), c.poll(100))
        c.add(2f, 0f)
        assertNull(c.poll(110))
        c.add(2f, 0f)
        assertNull(c.poll(116))
        assertEquals(Movement(4, 0), c.poll(117))
    }

    @Test
    fun flushIgnoresTheRateLimit() {
        val c = MoveCoalescer(minIntervalMillis = 17)
        c.add(5f, 0f)
        c.poll(100)
        c.add(3f, 0f)
        assertNull(c.poll(101))
        assertEquals(Movement(3, 0), c.flush(101))
    }

    @Test
    fun largeMovementIsSplitAtTheProtocolLimit() {
        val c = MoveCoalescer(minIntervalMillis = 0)
        c.add(2500f, -1500f)
        assertEquals(Movement(1000, -1000), c.poll(0))
        assertEquals(Movement(1000, -500), c.poll(1))
        assertEquals(Movement(500, 0), c.poll(2))
        assertNull(c.poll(3))
    }

    @Test
    fun nonFiniteValuesAreIgnored() {
        val c = MoveCoalescer()
        c.add(Float.NaN, 1f)
        c.add(1f, Float.POSITIVE_INFINITY)
        assertNull(c.poll(0))
        c.add(2f, 2f)
        assertEquals(Movement(2, 2), c.poll(1))
    }

    @Test
    fun resetForgetsPendingMovement() {
        val c = MoveCoalescer()
        c.add(0.9f, 0.9f)
        c.reset()
        c.add(0.2f, 0.2f)
        assertNull(c.flush(0))
    }

    @Test
    fun everyMovementStaysWithinProtocolBounds() {
        val c = MoveCoalescer(minIntervalMillis = 0)
        c.add(1e9f, -1e9f)
        val m = c.poll(0)!!
        assertEquals(1000, m.dx)
        assertEquals(-1000, m.dy)
        ProtocolMessages.buildMove(m.dx, m.dy)
    }
}