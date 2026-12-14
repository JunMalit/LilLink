"""Mouse input for Lil Link Host.

The host can only do two things to the PC: move the cursor by a relative
amount and click the left or right button. Nothing here can press keys or
execute commands.

WindowsMouseController uses the Win32 SendInput API through ctypes.
DryRunMouseController only logs, and is used for testing without moving the
real cursor (`python main.py --dry-run`).
"""

from __future__ import annotations

import ctypes
import logging
import sys
from abc import ABC, abstractmethod
from typing import Final

import protocol

logger = logging.getLogger(__name__)

# --- Win32 constants --------------------------------------------------------
_INPUT_MOUSE: Final[int] = 0
_MOUSEEVENTF_MOVE: Final[int] = 0x0001
_MOUSEEVENTF_LEFTDOWN: Final[int] = 0x0002
_MOUSEEVENTF_LEFTUP: Final[int] = 0x0004
_MOUSEEVENTF_RIGHTDOWN: Final[int] = 0x0008
_MOUSEEVENTF_RIGHTUP: Final[int] = 0x0010

# Maps a protocol button name to its (press, release) event flags.
_BUTTON_FLAGS: Final[dict[str, tuple[int, int]]] = {
    protocol.BUTTON_LEFT: (_MOUSEEVENTF_LEFTDOWN, _MOUSEEVENTF_LEFTUP),
    protocol.BUTTON_RIGHT: (_MOUSEEVENTF_RIGHTDOWN, _MOUSEEVENTF_RIGHTUP),
}


class MouseControllerError(Exception):
    """Mouse input could not be performed."""


class MouseController(ABC):
    """The complete set of actions the host may perform on the PC."""

    @abstractmethod
    def move_relative(self, dx: int, dy: int) -> None:
        """Move the cursor by (dx, dy) pixels relative to its current position."""

    @abstractmethod
    def click(self, button: str) -> None:
        """Press and release the given button ('left' or 'right')."""


# --- Windows implementation -------------------------------------------------
if sys.platform == "win32":
    from ctypes import wintypes

    # ULONG_PTR is pointer-sized: 8 bytes on 64-bit Python, 4 on 32-bit.
    _ULONG_PTR = ctypes.c_ulonglong if ctypes.sizeof(ctypes.c_void_p) == 8 else ctypes.c_ulong

    class _MOUSEINPUT(ctypes.Structure):
        _fields_ = (
            ("dx", wintypes.LONG),
            ("dy", wintypes.LONG),
            ("mouseData", wintypes.DWORD),
            ("dwFlags", wintypes.DWORD),
            ("time", wintypes.DWORD),
            ("dwExtraInfo", _ULONG_PTR),
        )

    # The keyboard and hardware layouts are declared only so the INPUT union
    # has the exact size Windows expects. They are never used to send input.
    class _KEYBDINPUT(ctypes.Structure):
        _fields_ = (
            ("wVk", wintypes.WORD),
            ("wScan", wintypes.WORD),
            ("dwFlags", wintypes.DWORD),
            ("time", wintypes.DWORD),
            ("dwExtraInfo", _ULONG_PTR),
        )

    class _HARDWAREINPUT(ctypes.Structure):
        _fields_ = (
            ("uMsg", wintypes.DWORD),
            ("wParamL", wintypes.WORD),
            ("wParamH", wintypes.WORD),
        )

    class _INPUT_UNION(ctypes.Union):
        _fields_ = (
            ("mi", _MOUSEINPUT),
            ("ki", _KEYBDINPUT),
            ("hi", _HARDWAREINPUT),
        )

    class _INPUT(ctypes.Structure):
        _anonymous_ = ("u",)
        _fields_ = (
            ("type", wintypes.DWORD),
            ("u", _INPUT_UNION),
        )


class WindowsMouseController(MouseController):
    """Moves and clicks the real mouse using the Win32 SendInput API."""

    def __init__(self) -> None:
        if sys.platform != "win32":
            raise MouseControllerError("Mouse control is only available on Windows.")
        user32 = ctypes.WinDLL("user32", use_last_error=True)
        self._send_input = user32.SendInput
        self._send_input.argtypes = (wintypes.UINT, ctypes.POINTER(_INPUT), ctypes.c_int)
        self._send_input.restype = wintypes.UINT

    def move_relative(self, dx: int, dy: int) -> None:
        self._send((self._mouse_event(_MOUSEEVENTF_MOVE, dx, dy),))

    def click(self, button: str) -> None:
        flags = _BUTTON_FLAGS.get(button)
        if flags is None:
            raise ValueError(f"Unsupported mouse button: {button!r}")
        press, release = flags
        # Press and release go to the OS in a single call so they stay together.
        self._send((self._mouse_event(press), self._mouse_event(release)))

    @staticmethod
    def _mouse_event(flags: int, dx: int = 0, dy: int = 0) -> "_INPUT":
        return _INPUT(
            type=_INPUT_MOUSE,
            mi=_MOUSEINPUT(dx=dx, dy=dy, mouseData=0, dwFlags=flags, time=0, dwExtraInfo=0),
        )

    def _send(self, events: tuple["_INPUT", ...]) -> None:
        count = len(events)
        batch = (_INPUT * count)(*events)
        sent = self._send_input(count, batch, ctypes.sizeof(_INPUT))
        if sent != count:
            # Typically means input is blocked: the secure desktop (lock screen,
            # UAC prompt) or a window running at a higher privilege level.
            error_code = ctypes.get_last_error()
            raise MouseControllerError(
                f"SendInput accepted {sent} of {count} events (Windows error {error_code})"
            )


class DryRunMouseController(MouseController):
    """Logs mouse actions instead of performing them."""

    def move_relative(self, dx: int, dy: int) -> None:
        logger.debug("[dry run] move dx=%d dy=%d", dx, dy)

    def click(self, button: str) -> None:
        if button not in _BUTTON_FLAGS:
            raise ValueError(f"Unsupported mouse button: {button!r}")
        logger.info("[dry run] %s click", button)


def create_mouse_controller(dry_run: bool) -> MouseController:
    """Return the dry-run controller or the real Windows controller."""
    if dry_run:
        return DryRunMouseController()
    return WindowsMouseController()