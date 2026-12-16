package com.lillink.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CadenceMeterTest {
    private val ms = 1_000_000L

    @Test
    fun reportsGapStatisticsOncePerWindow() {
        val meter = CadenceMeter()
        var t = 0L
        repeat(40) {
            assertNull(meter.record(t))
            t += 16 * ms
        }
        // Last event above was at 624 ms; this one follows a 120 ms gap.
        t = 744 * ms
        assertNull(meter.record(t))

        var report: CadenceMeter.Report? = null
        while (report == null) {
            t += 16 * ms
            report = meter.record(t)
        }

        assertEquals(57, report.events)
        assertEquals(16.0, report.p50Ms, 0.001)
        assertEquals(16.0, report.p95Ms, 0.001)
        assertEquals(120.0, report.maxMs, 0.001)
        assertEquals(1, report.over33Ms)
        assertEquals(1, report.over100Ms)
    }

    @Test
    fun ignoresGapsLongerThanTheGestureBoundary() {
        val meter = CadenceMeter()
        assertNull(meter.record(0L))
        val report = meter.record(2_000 * ms)

        assertNotNull(report)
        assertEquals(0.0, report!!.maxMs, 0.001)
        assertEquals(0, report.over100Ms)
    }
}