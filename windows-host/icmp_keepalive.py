"""ICMP echo ("ping") keepalive for Lil Link Host.

While a phone is connected, a background thread pings the phone's IPv4 address at a fixed
interval, the same thing `ping -t <phone>` does. In testing, that traffic stopped the mouse
movement from arriving in late bursts. Replies are ignored; a missing reply is not an error.

Uses the Windows IcmpSendEcho API (iphlpapi.dll), which needs no administrator rights.
Does nothing on other platforms.
"""

from __future__ import annotations

import ctypes
import logging
import socket
import sys
import threading
from typing import Final, Optional

logger = logging.getLogger("lillink.icmp")

_PAYLOAD: Final[bytes] = b"lillink!"
_REPLY_BUFFER_BYTES: Final[int] = 256
_REPLY_TIMEOUT_MS: Final[int] = 500
_INVALID_HANDLE: Final[int] = ctypes.c_void_p(-1).value or 0


class IcmpKeepalive:
    """Pings one address every `interval_seconds` until stopped."""

    def __init__(self, address: str, interval_seconds: float) -> None:
        self._address = address
        self._interval = interval_seconds
        self._stop_event = threading.Event()
        self._thread: Optional[threading.Thread] = None

    def start(self) -> None:
        if sys.platform != "win32" or self._interval <= 0:
            return
        self._thread = threading.Thread(target=self._run, name="lillink-icmp", daemon=True)
        self._thread.start()

    def stop(self) -> None:
        """Ask the thread to finish. It closes its own handle, so nothing is left to clean up."""
        self._stop_event.set()

    def _run(self) -> None:
        try:
            iphlpapi = ctypes.WinDLL("iphlpapi", use_last_error=True)
            iphlpapi.IcmpCreateFile.restype = ctypes.c_void_p
            iphlpapi.IcmpCloseHandle.argtypes = (ctypes.c_void_p,)
            iphlpapi.IcmpSendEcho.argtypes = (
                ctypes.c_void_p,  # ICMP handle
                ctypes.c_uint32,  # destination IPv4 address
                ctypes.c_char_p,  # request data
                ctypes.c_uint16,  # request size
                ctypes.c_void_p,  # request options (none)
                ctypes.c_void_p,  # reply buffer
                ctypes.c_uint32,  # reply buffer size
                ctypes.c_uint32,  # timeout in milliseconds
            )
            iphlpapi.IcmpSendEcho.restype = ctypes.c_uint32
            # IPAddr keeps the address bytes in memory order a.b.c.d (little-endian integer).
            destination = int.from_bytes(socket.inet_aton(self._address), "little")
        except (OSError, AttributeError):
            logger.debug("ICMP keepalive unavailable for %r.", self._address)
            return

        handle = iphlpapi.IcmpCreateFile()
        if handle in (None, 0, _INVALID_HANDLE):
            logger.debug("IcmpCreateFile failed (Windows error %d).", ctypes.get_last_error())
            return

        reply = ctypes.create_string_buffer(_REPLY_BUFFER_BYTES)
        try:
            while not self._stop_event.wait(self._interval):
                iphlpapi.IcmpSendEcho(
                    handle,
                    destination,
                    _PAYLOAD,
                    len(_PAYLOAD),
                    None,
                    reply,
                    _REPLY_BUFFER_BYTES,
                    _REPLY_TIMEOUT_MS,
                )
        finally:
            iphlpapi.IcmpCloseHandle(handle)