package com.lillink.app.network

import java.util.Locale

/**
 * Diagnostic: measures how evenly a stream of events arrives.
 *
 * Feed it a timestamp per event with [record]. About once per window it returns a [Report] of
 * the gaps between consecutive events. Gaps longer than [boundaryNanos] are treated as "the
 * gesture paused or ended" and ignored, so they do not look like stutter.
 *
 * Synchronized because the touch callback and the sender thread each use their own meter but
 * tests and future callers may share one.
 */
class CadenceMeter(
    private val windowNanos: Long = 1_000_000_000L,
    private val boundaryNanos: Long = 500_000_000L,
) {
    data class Report(
        val events: Int,
        val eventsPerSecond: Double,
        val p50Ms: Double,
        val p95Ms: Double,
        val maxMs: Double,
        val over33Ms: Int,
        val over100Ms: Int,
    ) {
        fun format(): String = String.format(
            Locale.US,
            "%.1f/s gap ms p50 %.1f p95 %.1f max %.1f | >33ms: %d >100ms: %d",
            eventsPerSecond, p50Ms, p95Ms, maxMs, over33Ms, over100Ms,
        )
    }

    private val gaps = ArrayList<Long>()
    private var events = 0
    private var lastNanos: Long? = null
    private var windowStartNanos: Long? = null

    /** Records one event. Returns a report when a window has just completed, otherwise null. */
    @Synchronized
    fun record(nowNanos: Long): Report? {
        val previous = lastNanos
        lastNanos = nowNanos
        val start = windowStartNanos ?: nowNanos.also { windowStartNanos = it }
        events++
        if (previous != null && nowNanos - previous <= boundaryNanos) {
            gaps.add(nowNanos - previous)
        }
        val elapsed = nowNanos - start
        if (elapsed < windowNanos) return null
        val report = summarize(elapsed)
        gaps.clear()
        events = 0
        windowStartNanos = nowNanos
        return report
    }

    /** Forgets everything, for example when a new drag starts. */
    @Synchronized
    fun reset() {
        gaps.clear()
        events = 0
        lastNanos = null
        windowStartNanos = null
    }

    private fun summarize(elapsedNanos: Long): Report {
        val sorted = gaps.sorted()
        fun percentileMs(percent: Int): Double =
            if (sorted.isEmpty()) 0.0 else sorted[(sorted.size - 1) * percent / 100] / NANOS_PER_MS
        return Report(
            events = events,
            eventsPerSecond = events * NANOS_PER_SECOND / elapsedNanos,
            p50Ms = percentileMs(50),
            p95Ms = percentileMs(95),
            maxMs = (sorted.lastOrNull() ?: 0L) / NANOS_PER_MS,
            over33Ms = sorted.count { it > 33_000_000L },
            over100Ms = sorted.count { it > 100_000_000L },
        )
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000.0
        const val NANOS_PER_SECOND = 1_000_000_000.0
    }
}