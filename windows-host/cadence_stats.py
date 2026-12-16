"""Optional timing statistics for the movement stream (python main.py --stats).

Diagnostic only; nothing here runs unless --stats is given. Once per second, while moves are
arriving, it logs how evenly they were handled, how long the slowest SendInput call took, and
how late the host's event loop woke up (a sign that Windows is starving the process).

Note: "arrival" means the moment the host started handling a move. If the event loop itself was
stalled, that shows up both as a long gap and as a large loop lag.
"""

from __future__ import annotations

import asyncio
import logging
import time
from typing import Final, Optional

logger = logging.getLogger("lillink.stats")

REPORT_INTERVAL_SECONDS: Final[float] = 1.0
# A pause longer than this is the user lifting their finger, not stutter.
DRAG_BOUNDARY_SECONDS: Final[float] = 0.5
PROBE_INTERVAL_SECONDS: Final[float] = 0.01
_SLOW_GAP_SECONDS: Final[float] = 0.033
_STALL_GAP_SECONDS: Final[float] = 0.1


class CadenceStats:
    """Collects timings for the current one-second window."""

    def __init__(self) -> None:
        self._last_move: Optional[float] = None
        self._window_start = time.perf_counter()
        self._gaps: list[float] = []
        self._moves = 0
        self._inject_max = 0.0
        self._lag_max = 0.0

    def record_move(self, now: float) -> None:
        last = self._last_move
        self._last_move = now
        self._moves += 1
        if last is not None and now - last <= DRAG_BOUNDARY_SECONDS:
            self._gaps.append(now - last)

    def record_inject(self, seconds: float) -> None:
        self._inject_max = max(self._inject_max, seconds)

    def record_lag(self, seconds: float) -> None:
        self._lag_max = max(self._lag_max, seconds)

    def maybe_report(self, now: float) -> Optional[str]:
        """Return a summary line once a window has elapsed (None if idle), then start a new one."""
        elapsed = now - self._window_start
        if elapsed < REPORT_INTERVAL_SECONDS:
            return None
        line = self._summarize(elapsed) if self._moves else None
        self._window_start = now
        self._gaps = []
        self._moves = 0
        self._inject_max = 0.0
        self._lag_max = 0.0
        return line

    def _summarize(self, elapsed: float) -> str:
        gaps = sorted(self._gaps)

        def percentile_ms(percent: int) -> float:
            return gaps[(len(gaps) - 1) * percent // 100] * 1000 if gaps else 0.0

        slow = sum(1 for gap in gaps if gap > _SLOW_GAP_SECONDS)
        stalls = sum(1 for gap in gaps if gap > _STALL_GAP_SECONDS)
        max_gap_ms = (gaps[-1] * 1000) if gaps else 0.0
        return (
            f"host: {self._moves / elapsed:5.1f} moves/s | gap ms p50 {percentile_ms(50):.1f} "
            f"p95 {percentile_ms(95):.1f} max {max_gap_ms:.1f} | >33ms: {slow} >100ms: {stalls} | "
            f"SendInput max {self._inject_max * 1000:.2f} ms | loop lag max {self._lag_max * 1000:.1f} ms"
        )


async def run_reporter(stats: CadenceStats) -> None:
    """Measure event-loop lag every 10 ms and log a report each second. Runs until cancelled."""
    while True:
        asked = time.perf_counter()
        await asyncio.sleep(PROBE_INTERVAL_SECONDS)
        now = time.perf_counter()
        stats.record_lag(max(0.0, now - asked - PROBE_INTERVAL_SECONDS))
        line = stats.maybe_report(now)
        if line is not None:
            logger.info(line)