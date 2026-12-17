package com.lillink.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScrollCoalescerTest {

    @Test
    fun nothingIsReleasedBelowOneWholeUnit() {
        val c = ScrollCoalescer()
        c.add(0.5f, -0.5f)
        assertNull(c.take())
    }

    @Test
    fun remaindersAreCarriedOver() {
        val c = ScrollCoalescer()
        c.add(1.5f, -1.5f)
        assertEquals(ScrollAmount(1, -1), c.take())
        c.add(0.5f, -0.5f)
        assertEquals(ScrollAmount(1, -1), c.take())
        assertNull(c.take())
    }

    @Test
    fun amountsAreSummedBetweenTakes() {
        val c = ScrollCoalescer()
        c.add(0f, 10f)
        c.add(0f, 15f)
        assertEquals(ScrollAmount(0, 25), c.take())
    }

    @Test
    fun oneMessageNeverExceedsTheProtocolLimit() {
        val c = ScrollCoalescer()
        c.add(-2500f, 2500f)
        assertEquals(ScrollAmount(-1200, 1200), c.take())
        assertEquals(ScrollAmount(-1200, 1200), c.take())
        assertEquals(ScrollAmount(-100, 100), c.take())
        assertNull(c.take())
    }

    @Test
    fun nonFiniteValuesAreIgnored() {
        val c = ScrollCoalescer()
        c.add(Float.NaN, 1f)
        c.add(1f, Float.POSITIVE_INFINITY)
        assertNull(c.take())
    }

    @Test
    fun resetForgetsPendingScroll() {
        val c = ScrollCoalescer()
        c.add(5f, 5f)
        c.reset()
        assertNull(c.take())
    }
}