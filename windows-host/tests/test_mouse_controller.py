"""Tests for the platform-independent parts of mouse_controller.py."""

from __future__ import annotations

import pytest

import mouse_controller


@pytest.mark.parametrize(
    ("value", "expected"),
    [
        (0, 0),
        (120, 120),
        (1200, 1200),
        (-1, 0xFFFFFFFF),
        (-120, 0xFFFFFF88),
        (-1200, 0xFFFFFB50),
    ],
)
def test_wheel_amounts_are_converted_to_unsigned_32_bit(value: int, expected: int) -> None:
    assert mouse_controller.to_dword(value) == expected


def test_dry_run_controller_accepts_every_action() -> None:
    mouse = mouse_controller.DryRunMouseController()
    mouse.move_relative(1, 2)
    mouse.click("left")
    mouse.button_down("right")
    mouse.button_up("right")
    mouse.scroll(-15, 120)


@pytest.mark.parametrize("method", ["click", "button_down", "button_up"])
def test_dry_run_controller_rejects_unknown_buttons(method: str) -> None:
    with pytest.raises(ValueError):
        getattr(mouse_controller.DryRunMouseController(), method)("middle")