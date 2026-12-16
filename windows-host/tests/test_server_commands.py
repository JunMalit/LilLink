"""Regression tests for how the server applies validated commands.

A click command has no dx/dy, so the dispatcher must decide by command type before it looks
at any movement fields. These tests call LilLinkServer._apply_command directly with a fake
mouse, so they need no network and never touch the real cursor.
"""

from __future__ import annotations

import time
from types import SimpleNamespace

import config
import protocol
from mouse_controller import MouseControllerError
from server import LilLinkServer


class FakeMouse:
    def __init__(self, fail: bool = False) -> None:
        self.fail = fail
        self.moves: list[tuple[int, int]] = []
        self.clicks: list[str] = []
        self.scrolls: list[tuple[int, int]] = []
        self.events: list[tuple[str, str]] = []  # ("down" | "up", button), in order

    def move_relative(self, dx: int, dy: int) -> None:
        if self.fail:
            raise MouseControllerError("blocked")
        self.moves.append((dx, dy))

    def click(self, button: str) -> None:
        if self.fail:
            raise MouseControllerError("blocked")
        self.clicks.append(button)

    def scroll(self, dx: int, dy: int) -> None:
        if self.fail:
            raise MouseControllerError("blocked")
        self.scrolls.append((dx, dy))

    def button_down(self, button: str) -> None:
        if self.fail:
            raise MouseControllerError("blocked")
        self.events.append(("down", button))

    def button_up(self, button: str) -> None:
        if self.fail:
            raise MouseControllerError("blocked")
        self.events.append(("up", button))


def make_server(mouse: FakeMouse) -> LilLinkServer:
    # Bypass __init__: only the attributes _apply_command uses are needed.
    server = object.__new__(LilLinkServer)
    server._mouse = mouse
    server._last_input_error_log = 0.0
    return server


def make_session() -> SimpleNamespace:
    return SimpleNamespace(move_count=0, click_count=0, scroll_count=0, held_buttons={})


def test_left_click_is_applied_and_counted() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.ClickCommand(button="left"))
    assert mouse.clicks == ["left"]
    assert mouse.moves == []
    assert (session.click_count, session.move_count) == (1, 0)


def test_right_click_is_applied() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.ClickCommand(button="right"))
    assert mouse.clicks == ["right"]
    assert session.click_count == 1


def test_move_is_applied_and_counted() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.MoveCommand(dx=7, dy=-3))
    assert mouse.moves == [(7, -3)]
    assert mouse.clicks == []
    assert (session.move_count, session.click_count) == (1, 0)


def test_zero_move_is_ignored() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.MoveCommand(dx=0, dy=0))
    assert mouse.moves == []
    assert session.move_count == 0


def test_a_mixed_stream_is_handled_in_order() -> None:
    mouse = FakeMouse()
    session = make_session()
    server = make_server(mouse)
    for command in (
        protocol.MoveCommand(dx=1, dy=1),
        protocol.ClickCommand(button="left"),
        protocol.MoveCommand(dx=-2, dy=0),
        protocol.ClickCommand(button="right"),
    ):
        server._apply_command(session, command)
    assert mouse.moves == [(1, 1), (-2, 0)]
    assert mouse.clicks == ["left", "right"]
    assert (session.move_count, session.click_count) == (2, 2)


def test_input_failures_do_not_raise_and_are_not_counted() -> None:
    mouse = FakeMouse(fail=True)
    session = make_session()
    server = make_server(mouse)
    server._apply_command(session, protocol.ClickCommand(button="left"))
    server._apply_command(session, protocol.MoveCommand(dx=1, dy=1))
    assert (session.move_count, session.click_count) == (0, 0)

# --- scroll -----------------------------------------------------------------
def test_scroll_is_applied_and_counted() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.ScrollCommand(dx=0, dy=-120))
    assert mouse.scrolls == [(0, -120)]
    assert (session.scroll_count, session.move_count, session.click_count) == (1, 0, 0)


def test_zero_scroll_is_ignored() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.ScrollCommand(dx=0, dy=0))
    assert mouse.scrolls == []
    assert session.scroll_count == 0


def test_scroll_failure_does_not_raise() -> None:
    mouse = FakeMouse(fail=True)
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.ScrollCommand(dx=5, dy=5))
    assert session.scroll_count == 0


# --- button down / up -------------------------------------------------------
def test_button_down_then_up_is_applied() -> None:
    mouse = FakeMouse()
    session = make_session()
    server = make_server(mouse)
    server._apply_command(session, protocol.ButtonCommand("left", "down"))
    assert session.held_buttons.keys() == {"left"}
    server._apply_command(session, protocol.ButtonCommand("left", "up"))
    assert mouse.events == [("down", "left"), ("up", "left")]
    assert session.held_buttons == {}


def test_duplicate_down_is_ignored() -> None:
    mouse = FakeMouse()
    session = make_session()
    server = make_server(mouse)
    server._apply_command(session, protocol.ButtonCommand("left", "down"))
    server._apply_command(session, protocol.ButtonCommand("left", "down"))
    assert mouse.events == [("down", "left")]


def test_up_without_down_is_ignored() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.ButtonCommand("right", "up"))
    assert mouse.events == []


def test_failed_down_is_not_recorded_as_held() -> None:
    mouse = FakeMouse(fail=True)
    session = make_session()
    make_server(mouse)._apply_command(session, protocol.ButtonCommand("left", "down"))
    assert session.held_buttons == {}


def test_click_on_a_held_button_is_ignored() -> None:
    mouse = FakeMouse()
    session = make_session()
    server = make_server(mouse)
    server._apply_command(session, protocol.ButtonCommand("left", "down"))
    server._apply_command(session, protocol.ClickCommand("left"))
    server._apply_command(session, protocol.ClickCommand("right"))
    assert mouse.clicks == ["right"]
    assert session.click_count == 1


# --- stuck-button safety ----------------------------------------------------
def test_release_all_releases_every_held_button() -> None:
    mouse = FakeMouse()
    session = make_session()
    server = make_server(mouse)
    server._apply_command(session, protocol.ButtonCommand("left", "down"))
    server._apply_command(session, protocol.ButtonCommand("right", "down"))
    server._release_all_buttons(session, "the session ended")
    assert sorted(mouse.events[2:]) == [("up", "left"), ("up", "right")]
    assert session.held_buttons == {}


def test_release_all_with_nothing_held_does_nothing() -> None:
    mouse = FakeMouse()
    session = make_session()
    make_server(mouse)._release_all_buttons(session, "the session ended")
    assert mouse.events == []


def test_release_all_survives_blocked_input() -> None:
    mouse = FakeMouse()
    session = make_session()
    server = make_server(mouse)
    server._apply_command(session, protocol.ButtonCommand("left", "down"))
    mouse.fail = True
    server._release_all_buttons(session, "the session ended")  # must not raise
    assert session.held_buttons == {}


def test_watchdog_releases_only_buttons_held_too_long() -> None:
    mouse = FakeMouse()
    session = make_session()
    server = make_server(mouse)
    server._apply_command(session, protocol.ButtonCommand("left", "down"))
    server._apply_command(session, protocol.ButtonCommand("right", "down"))
    # Pretend the left button went down a long time ago.
    session.held_buttons["left"] = time.monotonic() - config.MAX_BUTTON_HOLD_SECONDS - 1
    server._release_all_buttons(
        session, "it was held too long", only_older_than=config.MAX_BUTTON_HOLD_SECONDS
    )
    assert mouse.events[2:] == [("up", "left")]
    assert session.held_buttons.keys() == {"right"}