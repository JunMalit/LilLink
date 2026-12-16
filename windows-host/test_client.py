"""Lil Link Host test client.

A stand-in for the Android app, used to exercise a RUNNING host. The host must
already be started in another terminal (python main.py --dry-run).

It deliberately does NOT import protocol.py. It implements the wire protocol
from the specification on its own, so a mistake in the host's protocol code
(or in this file) shows up as a failed check instead of cancelling out.

Examples:
    python test_client.py all --code 123456
    python test_client.py pair --code 123456
    python test_client.py square --code 123456     (moves your REAL cursor)
    python test_client.py scroll --code 123456     (scrolls the window under your REAL cursor)
    python test_client.py stuck-button --code 123456  (presses a REAL button, then vanishes)

Use the 6 digits shown by the host (without the space).
"""

from __future__ import annotations

import argparse
import asyncio
import base64
import hashlib
import hmac
import json
import secrets
import sys
from typing import Any, Awaitable, Callable, Optional
import uuid

from websockets.asyncio.client import ClientConnection, connect
from websockets.exceptions import ConnectionClosed, WebSocketException

DEFAULT_URI = "ws://127.0.0.1:8765/lillink"
PROTOCOL_VERSION = 1
DOMAIN_LABEL = "LL1"

OPEN_TIMEOUT = 5.0
RECV_TIMEOUT = 5.0
AUTH_TIMEOUT_WAIT = 15.0  # the host gives up on silent clients after 10 s
SETTLE_SECONDS = 0.5  # lets the host finish cleaning up between scenarios

CLOSE_NORMAL = 1000
CLOSE_AUTH_FAILED = 4001
CLOSE_PROTOCOL_ERROR = 4002
CLOSE_BUSY = 4003
CLOSE_RATE_LIMITED = 4004


# --- Result tracking --------------------------------------------------------
class Checker:
    """Counts and prints PASS / FAIL lines."""

    def __init__(self) -> None:
        self.passed = 0
        self.failed = 0

    def expect(self, condition: bool, description: str, quiet: bool = False) -> bool:
        """Record a check. With quiet=True, only failures are printed."""
        if condition:
            self.passed += 1
            if not quiet:
                print(f"  PASS  {description}")
        else:
            self.failed += 1
            print(f"  FAIL  {description}")
        return condition


# --- Independent protocol implementation (from the spec) --------------------
def new_nonce() -> str:
    return base64.b64encode(secrets.token_bytes(16)).decode("ascii")


def new_device_id() -> str:
    return str(uuid.uuid4())


def compute_proof(
    key: bytes, role: str, method: str, server_nonce: str, client_nonce: str, device_id: str
) -> str:
    message = "|".join((DOMAIN_LABEL, role, method, server_nonce, client_nonce, device_id))
    return hmac.new(key, message.encode("utf-8"), hashlib.sha256).hexdigest()


def derive_resume_key(code: str, server_nonce: str, client_nonce: str, device_id: str) -> bytes:
    message = "|".join((DOMAIN_LABEL, "resume-key", server_nonce, client_nonce, device_id))
    return hmac.new(code.encode("utf-8"), message.encode("utf-8"), hashlib.sha256).digest()


def move_message(dx: int, dy: int) -> dict[str, Any]:
    return {"v": PROTOCOL_VERSION, "type": "move", "dx": dx, "dy": dy}


def click_message(button: str) -> dict[str, Any]:
    return {"v": PROTOCOL_VERSION, "type": "click", "button": button}


def scroll_message(dx: int, dy: int) -> dict[str, Any]:
    return {"v": PROTOCOL_VERSION, "type": "scroll", "dx": dx, "dy": dy}


def button_message(button: str, action: str) -> dict[str, Any]:
    return {"v": PROTOCOL_VERSION, "type": "button", "button": button, "action": action}


def bye_message() -> dict[str, Any]:
    return {"v": PROTOCOL_VERSION, "type": "bye"}


def wrong_code(code: str) -> str:
    """A 6-digit code that is guaranteed to differ from the real one."""
    return f"{(int(code) + 1) % 1_000_000:06d}"


# --- Connection helpers -----------------------------------------------------
def open_connection(uri: str) -> Any:
    """Return an async context manager for a new connection."""
    return connect(uri, open_timeout=OPEN_TIMEOUT, compression=None)


async def send_json(ws: ClientConnection, payload: dict[str, Any]) -> None:
    await ws.send(json.dumps(payload))


async def recv_json(ws: ClientConnection, timeout: float = RECV_TIMEOUT) -> dict[str, Any]:
    raw = await asyncio.wait_for(ws.recv(), timeout=timeout)
    message = json.loads(raw)
    if not isinstance(message, dict):
        raise ValueError("host sent a message that is not a JSON object")
    return message


async def wait_for_close(ws: ClientConnection, timeout: float = RECV_TIMEOUT) -> Optional[int]:
    """Wait for the connection to close and return its close code (None on timeout)."""
    try:
        await asyncio.wait_for(ws.wait_closed(), timeout=timeout)
    except asyncio.TimeoutError:
        return None
    return ws.close_code


async def handshake(
    ws: ClientConnection, method: str, key: bytes, device_id: str
) -> tuple[dict[str, Any], dict[str, Any], str]:
    """Receive hello, send auth, and return (hello, reply, client_nonce)."""
    hello = await recv_json(ws)
    client_nonce = new_nonce()
    await send_json(
        ws,
        {
            "v": PROTOCOL_VERSION,
            "type": "auth",
            "method": method,
            "deviceId": device_id,
            "clientNonce": client_nonce,
            "clientName": "Test Client",
            "proof": compute_proof(
                key, "client", method, hello["nonce"], client_nonce, device_id
            ),
        },
    )
    reply = await recv_json(ws)
    return hello, reply, client_nonce


async def authenticate_ok(
    ws: ClientConnection,
    method: str,
    key: bytes,
    device_id: str,
    check: Checker,
    label: str,
    quiet: bool = False,
) -> Optional[tuple[str, str]]:
    """Authenticate and verify the host's proof. Returns (server_nonce, client_nonce)."""
    hello, reply, client_nonce = await handshake(ws, method, key, device_id)
    check.expect(
        hello.get("type") == "hello" and hello.get("v") == PROTOCOL_VERSION,
        f"{label}: host sent hello",
        quiet,
    )
    accepted = reply.get("type") == "authOk"
    detail = "" if accepted else f" (got {reply.get('type')} / {reply.get('code')})"
    if not check.expect(accepted, f"{label}: host accepted authentication{detail}", quiet):
        return None

    expected_host_proof = compute_proof(
        key, "host", method, hello["nonce"], client_nonce, device_id
    )
    check.expect(
        hmac.compare_digest(expected_host_proof, str(reply.get("hostProof", ""))),
        f"{label}: host proved it knows the secret (hostProof is correct)",
        quiet,
    )
    check.expect(reply.get("method") == method, f"{label}: authOk reports method '{method}'", quiet)
    return hello["nonce"], client_nonce


async def expect_error(
    ws: ClientConnection, check: Checker, error_code: str, close_code: int, label: str
) -> None:
    """Expect an error message with the given code, then a close with the given code."""
    reply = await recv_json(ws)
    got = f"{reply.get('type')} / {reply.get('code')}"
    check.expect(
        reply.get("type") == "error" and reply.get("code") == error_code,
        f"{label}: host answered with error {error_code} (got {got})",
    )
    actual = await wait_for_close(ws)
    check.expect(actual == close_code, f"{label}: connection closed with code {close_code} (got {actual})")


# --- Scenarios --------------------------------------------------------------
async def scenario_pair(uri: str, code: str, check: Checker) -> None:
    device_id = new_device_id()
    async with open_connection(uri) as ws:
        if await authenticate_ok(ws, "pair", code.encode(), device_id, check, "pairing") is None:
            return
        await send_json(ws, move_message(10, 0))
        await send_json(ws, move_message(0, 10))
        await send_json(ws, click_message("left"))
        await send_json(ws, click_message("right"))
        await send_json(ws, bye_message())
        closed = await wait_for_close(ws)
        check.expect(closed == CLOSE_NORMAL, f"commands accepted and clean close with code 1000 (got {closed})")


async def scenario_input(uri: str, code: str, check: Checker) -> None:
    """Scroll and click-and-drag messages are accepted (nothing is checked beyond that)."""
    async with open_connection(uri) as ws:
        if await authenticate_ok(ws, "pair", code.encode(), new_device_id(), check, "pairing") is None:
            return
        await send_json(ws, scroll_message(0, 120))
        await send_json(ws, scroll_message(-15, -15))
        await send_json(ws, scroll_message(0, 0))
        await send_json(ws, button_message("left", "down"))
        await send_json(ws, button_message("left", "down"))  # duplicate: ignored, not an error
        await send_json(ws, move_message(10, 10))
        await send_json(ws, button_message("left", "up"))
        await send_json(ws, button_message("right", "up"))  # not held: ignored, not an error
        await send_json(ws, bye_message())
        closed = await wait_for_close(ws)
        check.expect(closed == CLOSE_NORMAL, f"scroll and button messages accepted, clean close (got {closed})")


async def scenario_resume(uri: str, code: str, check: Checker) -> None:
    device_id = new_device_id()
    async with open_connection(uri) as ws:
        result = await authenticate_ok(ws, "pair", code.encode(), device_id, check, "pairing")
        if result is None:
            return
        server_nonce, client_nonce = result
        resume_key = derive_resume_key(code, server_nonce, client_nonce, device_id)
        await send_json(ws, bye_message())
        await wait_for_close(ws)

    await asyncio.sleep(SETTLE_SECONDS)

    async with open_connection(uri) as ws:
        if await authenticate_ok(ws, "resume", resume_key, device_id, check, "resume") is None:
            return
        await send_json(ws, click_message("left"))
        await send_json(ws, bye_message())
        closed = await wait_for_close(ws)
        check.expect(closed == CLOSE_NORMAL, f"resumed session ended with code 1000 (got {closed})")


async def scenario_resume_unknown(uri: str, code: str, check: Checker) -> None:
    async with open_connection(uri) as ws:
        _, reply, _ = await handshake(ws, "resume", secrets.token_bytes(32), new_device_id())
        check.expect(
            reply.get("type") == "error" and reply.get("code") == "RESUME_REJECTED",
            f"unknown device is told to enter the code (got {reply.get('type')} / {reply.get('code')})",
        )
        closed = await wait_for_close(ws)
        check.expect(closed == CLOSE_AUTH_FAILED, f"connection closed with code 4001 (got {closed})")


async def scenario_wrong_code(uri: str, code: str, check: Checker) -> None:
    async with open_connection(uri) as ws:
        _, reply, _ = await handshake(ws, "pair", wrong_code(code).encode(), new_device_id())
        check.expect(
            reply.get("type") == "error" and reply.get("code") == "AUTH_FAILED",
            f"wrong code is rejected with AUTH_FAILED (got {reply.get('type')} / {reply.get('code')})",
        )
        closed = await wait_for_close(ws)
        check.expect(closed == CLOSE_AUTH_FAILED, f"connection closed with code 4001 (got {closed})")


async def scenario_unauth_move(uri: str, code: str, check: Checker) -> None:
    async with open_connection(uri) as ws:
        hello = await recv_json(ws)
        check.expect(hello.get("type") == "hello", "host sent hello")
        await send_json(ws, move_message(50, 50))  # no authentication first
        await expect_error(ws, check, "BAD_MESSAGE", CLOSE_PROTOCOL_ERROR, "move before authenticating")


BAD_PAYLOADS: list[tuple[str, dict[str, Any], str]] = [
    ("move with dx too large", {"v": 1, "type": "move", "dx": 99999, "dy": 0}, "BAD_MESSAGE"),
    ("move with decimal dx", {"v": 1, "type": "move", "dx": 1.5, "dy": 0}, "BAD_MESSAGE"),
    ("move with text dx", {"v": 1, "type": "move", "dx": "5", "dy": 0}, "BAD_MESSAGE"),
    ("move with true/false dx", {"v": 1, "type": "move", "dx": True, "dy": 0}, "BAD_MESSAGE"),
    ("move with dy missing", {"v": 1, "type": "move", "dx": 1}, "BAD_MESSAGE"),
    ("click with unsupported button", {"v": 1, "type": "click", "button": "middle"}, "BAD_MESSAGE"),
    ("scroll with dy too large", {"v": 1, "type": "scroll", "dx": 0, "dy": 1201}, "BAD_MESSAGE"),
    ("scroll with decimal dy", {"v": 1, "type": "scroll", "dx": 0, "dy": 1.5}, "BAD_MESSAGE"),
    ("scroll with dx missing", {"v": 1, "type": "scroll", "dy": 120}, "BAD_MESSAGE"),
    ("button without action", {"v": 1, "type": "button", "button": "left"}, "BAD_MESSAGE"),
    ("button with unknown action", {"v": 1, "type": "button", "button": "left", "action": "toggle"}, "BAD_MESSAGE"),
    ("button with unsupported button", {"v": 1, "type": "button", "button": "middle", "action": "down"}, "BAD_MESSAGE"),
    ("unknown message type", {"v": 1, "type": "shell", "cmd": "echo hello"}, "BAD_MESSAGE"),
    ("wrong protocol version", {"v": 2, "type": "move", "dx": 1, "dy": 1}, "UNSUPPORTED_VERSION"),
]


async def scenario_bad_values(uri: str, code: str, check: Checker) -> None:
    for label, payload, expected_code in BAD_PAYLOADS:
        async with open_connection(uri) as ws:
            authenticated = await authenticate_ok(
                ws, "pair", code.encode(), new_device_id(), check, label, quiet=True
            )
            if authenticated is None:
                return
            await send_json(ws, payload)
            await expect_error(ws, check, expected_code, CLOSE_PROTOCOL_ERROR, label)
        await asyncio.sleep(0.3)


async def scenario_busy(uri: str, code: str, check: Checker) -> None:
    async with open_connection(uri) as ws_a:
        if await authenticate_ok(ws_a, "pair", code.encode(), new_device_id(), check, "first phone") is None:
            return
        async with open_connection(uri) as ws_b:
            _, reply, _ = await handshake(ws_b, "pair", code.encode(), new_device_id())
            check.expect(
                reply.get("type") == "error" and reply.get("code") == "BUSY",
                f"second phone is turned away with BUSY (got {reply.get('type')} / {reply.get('code')})",
            )
            closed = await wait_for_close(ws_b)
            check.expect(closed == CLOSE_BUSY, f"second phone closed with code 4003 (got {closed})")

        await send_json(ws_a, click_message("left"))
        await send_json(ws_a, bye_message())
        closed = await wait_for_close(ws_a)
        check.expect(closed == CLOSE_NORMAL, f"first phone was unaffected (closed cleanly with 1000, got {closed})")


async def scenario_replace(uri: str, code: str, check: Checker) -> None:
    device_id = new_device_id()
    async with open_connection(uri) as ws_old:
        result = await authenticate_ok(ws_old, "pair", code.encode(), device_id, check, "original connection")
        if result is None:
            return
        server_nonce, client_nonce = result
        resume_key = derive_resume_key(code, server_nonce, client_nonce, device_id)

        async with open_connection(uri) as ws_new:
            if await authenticate_ok(ws_new, "resume", resume_key, device_id, check, "replacement") is None:
                return
            closed = await wait_for_close(ws_old)
            check.expect(closed == CLOSE_BUSY, f"original connection was closed with code 4003 (got {closed})")
            await send_json(ws_new, bye_message())
            await wait_for_close(ws_new)


async def scenario_timeout(uri: str, code: str, check: Checker) -> None:
    async with open_connection(uri) as ws:
        hello = await recv_json(ws)
        check.expect(hello.get("type") == "hello", "host sent hello")
        print("  ... staying silent; the host should give up after about 10 seconds")
        reply = await recv_json(ws, timeout=AUTH_TIMEOUT_WAIT)
        check.expect(
            reply.get("type") == "error" and reply.get("code") == "AUTH_TIMEOUT",
            f"silent client gets AUTH_TIMEOUT (got {reply.get('type')} / {reply.get('code')})",
        )
        closed = await wait_for_close(ws)
        check.expect(closed == CLOSE_AUTH_FAILED, f"connection closed with code 4001 (got {closed})")


async def scenario_lockout(uri: str, code: str, check: Checker) -> None:
    bad = wrong_code(code).encode()
    seen_rate_limited = False
    for attempt in range(1, 8):
        async with open_connection(uri) as ws:
            _, reply, _ = await handshake(ws, "pair", bad, new_device_id())
            outcome = reply.get("code") if reply.get("type") == "error" else reply.get("type")
            print(f"  attempt {attempt}: host answered {outcome}")
            await wait_for_close(ws)
        if outcome == "RATE_LIMITED":
            seen_rate_limited = True
            break
        await asyncio.sleep(0.2)
    check.expect(seen_rate_limited, "host locks out a client that keeps sending wrong codes")
    print("  NOTE: the host has rotated its pairing code. Read the NEW code from the host")
    print("        console, and wait 30 seconds before running more tests.")


async def scenario_square(uri: str, code: str, check: Checker) -> None:
    print("  Watch your cursor: it should trace a square and end where it started.")
    async with open_connection(uri) as ws:
        if await authenticate_ok(ws, "pair", code.encode(), new_device_id(), check, "pairing") is None:
            return
        for dx, dy in ((5, 0), (0, 5), (-5, 0), (0, -5)):
            for _ in range(40):
                await send_json(ws, move_message(dx, dy))
                await asyncio.sleep(0.016)
        await send_json(ws, bye_message())
        await wait_for_close(ws)
    print("  (Start the host WITHOUT --dry-run for the cursor to actually move.)")


async def scenario_scroll(uri: str, code: str, check: Checker) -> None:
    print("  Put your cursor over a long web page or document NOW. It should scroll down,")
    print("  then back up, then sideways if the page is wide. (Host WITHOUT --dry-run.)")
    await asyncio.sleep(3)
    async with open_connection(uri) as ws:
        if await authenticate_ok(ws, "pair", code.encode(), new_device_id(), check, "pairing") is None:
            return
        for dx, dy in ((0, -120), (0, 120), (-120, 0), (120, 0)):
            for _ in range(5):
                await send_json(ws, scroll_message(dx, dy))
                await asyncio.sleep(0.1)
        await send_json(ws, bye_message())
        await wait_for_close(ws)


async def scenario_stuck_button(uri: str, code: str, check: Checker) -> None:
    print("  The client presses the left button, then closes WITHOUT releasing it.")
    print("  The host console should log: Released the left mouse button because the session ended.")
    print("  (With the host WITHOUT --dry-run, click normally afterwards: nothing may stay held.)")
    async with open_connection(uri) as ws:
        if await authenticate_ok(ws, "pair", code.encode(), new_device_id(), check, "pairing") is None:
            return
        await send_json(ws, button_message("left", "down"))
        await asyncio.sleep(0.5)
    # Leaving the "async with" closed the socket without sending "up" or "bye".
    print("  Socket closed. Check the host console for the 'Released' line.")


Scenario = Callable[[str, str, Checker], Awaitable[None]]

SCENARIOS: dict[str, tuple[str, Scenario]] = {
    "pair": ("Pair with the code, send moves and clicks, say goodbye", scenario_pair),
    "input": ("Send scroll and click-and-drag messages (including harmless duplicates)", scenario_input),
    "resume": ("Pair, disconnect, then reconnect WITHOUT the code", scenario_resume),
    "resume-unknown": ("Resume as a device the host has never seen", scenario_resume_unknown),
    "wrong-code": ("Authenticate with a wrong pairing code", scenario_wrong_code),
    "unauth-move": ("Send a move command without authenticating", scenario_unauth_move),
    "bad-values": ("Send invalid or dangerous messages after authenticating", scenario_bad_values),
    "busy": ("A second phone connects while the first is active", scenario_busy),
    "replace": ("The same phone reconnects and replaces its stale session", scenario_replace),
    "timeout": ("Connect and stay silent (takes ~10 seconds)", scenario_timeout),
    "lockout": ("Wrong codes until lockout (ROTATES the host's code)", scenario_lockout),
    "square": ("Move the REAL cursor in a square (host without --dry-run)", scenario_square),
    "scroll": ("Scroll the window under the REAL cursor (host without --dry-run)", scenario_scroll),
    "stuck-button": ("Press a button, then vanish: the host must release it", scenario_stuck_button),
}

# "all" runs these, in this order. lockout, square, scroll and stuck-button are run separately.
ALL_SEQUENCE = [
    "pair",
    "input",
    "resume",
    "resume-unknown",
    "wrong-code",
    "unauth-move",
    "bad-values",
    "busy",
    "replace",
    "timeout",
]
SCENARIOS_WITHOUT_CODE = {"resume-unknown", "unauth-move", "timeout"}


async def run_scenario(name: str, uri: str, code: str, check: Checker) -> None:
    description, scenario = SCENARIOS[name]
    print(f"\n[{name}] {description}")
    try:
        await scenario(uri, code, check)
    except ConnectionClosed as exc:
        check.expect(False, f"connection closed unexpectedly: {exc}")
    except asyncio.TimeoutError:
        check.expect(False, "timed out waiting for the host")
    except ConnectionRefusedError:
        check.expect(False, "connection refused: is the host running (python main.py --dry-run)?")
    except (OSError, WebSocketException) as exc:
        check.expect(False, f"could not talk to the host: {exc}")
    except (KeyError, ValueError, TypeError) as exc:
        check.expect(False, f"unexpected reply from the host: {exc!r}")
    await asyncio.sleep(SETTLE_SECONDS)


async def run_all(names: list[str], uri: str, code: str, check: Checker) -> None:
    for name in names:
        await run_scenario(name, uri, code, check)


def main() -> int:
    listing = "\n".join(f"  {name:<15} {desc}" for name, (desc, _) in SCENARIOS.items())
    parser = argparse.ArgumentParser(
        description="Test client for a running Lil Link Host.",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=f"scenarios:\n{listing}\n  all             Everything above except lockout, square, scroll and stuck-button",
    )
    parser.add_argument("scenario", choices=[*SCENARIOS, "all"])
    parser.add_argument("--code", help="the 6-digit pairing code shown by the host")
    parser.add_argument("--uri", default=DEFAULT_URI, help=f"host address (default: {DEFAULT_URI})")
    args = parser.parse_args()

    names = ALL_SEQUENCE if args.scenario == "all" else [args.scenario]
    code = (args.code or "").replace(" ", "")
    if any(name not in SCENARIOS_WITHOUT_CODE for name in names):
        if not (code.isdigit() and len(code) == 6):
            parser.error("--code must be the 6-digit pairing code shown by the host")

    check = Checker()
    asyncio.run(run_all(names, args.uri, code, check))

    print()
    total = check.passed + check.failed
    if check.failed == 0:
        print(f"RESULT: all {total} checks passed.")
        return 0
    print(f"RESULT: {check.failed} of {total} checks FAILED.")
    return 1


if __name__ == "__main__":
    sys.exit(main())