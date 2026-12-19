"""WebSocket server for Lil Link Host.

Connection life cycle:
  1. The peer must be on loopback or a private network and must not be a
     browser (no Origin header), and must use the correct path.
  2. The host sends "hello" with a fresh nonce.
  3. The phone must send a valid "auth" within AUTH_TIMEOUT_SECONDS.
  4. PairingManager verifies the proof. Only then is a session created.
  5. Every later message is strictly validated and only "move", "click", "scroll" and
     "button" reach the MouseController.
  6. Buttons held by a "button down" are tracked per session and always released when the
     session ends, or after config.MAX_BUTTON_HOLD_SECONDS, so the mouse can never stay stuck.

Heartbeat uses WebSocket ping/pong, handled by the websockets library using
PING_INTERVAL_SECONDS / PING_TIMEOUT_SECONDS from config.py.

While a session is active the host also pings the phone's address with ICMP
(see icmp_keepalive.py). That is a latency workaround, not part of the protocol.
"""

from __future__ import annotations

import asyncio
import logging
import math
import time
from dataclasses import dataclass, field
from http import HTTPStatus
from typing import Final, Optional

from websockets.asyncio.server import Server, ServerConnection, serve
from websockets.exceptions import ConnectionClosed
from websockets.http11 import Request, Response

import config
import network_info
import protocol
from mouse_controller import MouseController, MouseControllerError
from pairing import PairingManager
from cadence_stats import CadenceStats, run_reporter
from icmp_keepalive import IcmpKeepalive

logger = logging.getLogger(__name__)

# Mouse-injection failures are logged at most this often, so a blocked input
# queue does not flood the console with one warning per movement.
_INPUT_ERROR_LOG_INTERVAL_SECONDS: Final[float] = 5.0

# How often the button-hold watchdog checks for buttons held too long.
_BUTTON_WATCHDOG_INTERVAL_SECONDS: Final[float] = 1.0

# WebSocket close code websockets uses when the keepalive ping gets no reply.
_CLOSE_KEEPALIVE_TIMEOUT: Final[int] = 1011

# Which WebSocket close code accompanies each protocol error code.
_CLOSE_CODE_FOR_ERROR: Final[dict[str, int]] = {
    protocol.ERROR_AUTH_FAILED: protocol.CLOSE_AUTH_FAILED,
    protocol.ERROR_RESUME_REJECTED: protocol.CLOSE_AUTH_FAILED,
    protocol.ERROR_AUTH_TIMEOUT: protocol.CLOSE_AUTH_FAILED,
    protocol.ERROR_RATE_LIMITED: protocol.CLOSE_RATE_LIMITED,
    protocol.ERROR_BUSY: protocol.CLOSE_BUSY,
    protocol.ERROR_BAD_MESSAGE: protocol.CLOSE_PROTOCOL_ERROR,
    protocol.ERROR_UNSUPPORTED_VERSION: protocol.CLOSE_PROTOCOL_ERROR,
}


@dataclass(eq=False)
class _Session:
    """One authenticated phone connection."""

    connection: ServerConnection
    session_id: str
    device_id: str
    client_name: str
    peer: str
    method: str
    finished: asyncio.Event = field(default_factory=asyncio.Event)
    move_count: int = 0
    click_count: int = 0
    scroll_count: int = 0
    # Buttons the phone has pressed and not yet released: button name -> time.monotonic() of press.
    held_buttons: dict[str, float] = field(default_factory=dict)


class _RateLimiter:
    """Allows at most `max_per_second` messages in any one-second window."""

    def __init__(self, max_per_second: int) -> None:
        self._max_per_second = max_per_second
        self._window_start = time.monotonic()
        self._count = 0

    def allow(self) -> bool:
        now = time.monotonic()
        if now - self._window_start >= 1.0:
            self._window_start = now
            self._count = 0
        self._count += 1
        return self._count <= self._max_per_second


def _consume_pong_result(future: "asyncio.Future[float]") -> None:
    """Mark a keepalive pong as handled so a closed connection does not log a stray error."""
    if not future.cancelled():
        future.exception()


def _resolve_move_acceleration(value: object) -> float:
    """Return a usable acceleration exponent.

    The config may be 0/False to disable, 1 for linear, or a number > 1 for
    trackpad-style acceleration. Invalid values fall back to linear movement.
    """
    if value is False or value is None:
        return 1.0
    if not isinstance(value, (int, float)) or isinstance(value, bool):
        logger.warning("Invalid MOUSE_ACCELERATION %r; using linear movement.", value)
        return 1.0
    exponent = float(value)
    if exponent == 0.0:
        return 1.0
    if not math.isfinite(exponent) or exponent < 1.0:
        logger.warning("Invalid MOUSE_ACCELERATION %r; using linear movement.", value)
        return 1.0
    return exponent


def _resolve_move_speed(value: object) -> float:
    """Return a usable pointer speed multiplier.

    1.0 is unchanged. Values below 1 slow the cursor down, above 1 speed it up.
    0/False disables the multiplier (treated as 1.0). Invalid values fall back to 1.0.
    """
    if value is False or value is None:
        return 1.0
    if not isinstance(value, (int, float)) or isinstance(value, bool):
        logger.warning("Invalid MOUSE_SPEED %r; using 1.0.", value)
        return 1.0
    speed = float(value)
    if speed == 0.0:
        return 1.0
    if not math.isfinite(speed) or speed < 0.0:
        logger.warning("Invalid MOUSE_SPEED %r; using 1.0.", value)
        return 1.0
    return speed


def _accelerated_move_delta(dx: int, dy: int, exponent: float, speed: float = 1.0) -> tuple[int, int]:
    """Scale a relative move by an exponential curve, preserving direction.

    The curve is applied to the movement magnitude so the X/Y ratio stays the
    same (no axis bias). exponent=1.0 leaves the curve unchanged; speed scales
    the final result (e.g. 0.25 = quarter speed).
    """
    if (exponent == 1.0 and speed == 1.0) or (dx == 0 and dy == 0):
        return dx, dy
    magnitude = math.hypot(dx, dy)
    if magnitude == 0.0:
        return dx, dy
    scaled = (magnitude ** exponent) * speed
    # Avoid losing tiny intentional movements to rounding when acceleration is on.
    if exponent != 1.0:
        scaled = max(scaled, 1.0)
    scale = scaled / magnitude
    max_delta = 32767  # Win32 LONG-safe cap for a single injected move.
    out_dx = int(max(-max_delta, min(max_delta, round(dx * scale))))
    out_dy = int(max(-max_delta, min(max_delta, round(dy * scale))))
    # Preserve at least 1px when the original delta was non-zero.
    if dx != 0 and out_dx == 0:
        out_dx = 1 if dx > 0 else -1
    if dy != 0 and out_dy == 0:
        out_dy = 1 if dy > 0 else -1
    return out_dx, out_dy


def _peer_host(connection: ServerConnection) -> str:
    remote = connection.remote_address
    if isinstance(remote, tuple) and remote:
        return str(remote[0])
    return ""


def _format_peer(connection: ServerConnection) -> str:
    remote = connection.remote_address
    if isinstance(remote, tuple) and len(remote) >= 2:
        return f"{remote[0]}:{remote[1]}"
    return "unknown"


class LilLinkServer:
    """Accepts authenticated phones and applies their mouse commands."""

    def __init__(
        self,
        pairing: PairingManager,
        mouse: MouseController,
        bind_addresses: list[str],
        port: int,
        host_name: str,
        show_stats: bool = False,
    ) -> None:
        self._pairing = pairing
        self._mouse = mouse
        self._bind_addresses = bind_addresses
        self._port = port
        self._host_name = host_name

        self._server: Optional[Server] = None
        self._active: Optional[_Session] = None
        self._claim_lock = asyncio.Lock()
        self._pending = 0
        self._stopping = False
        self._last_input_error_log = 0.0
        self._stats: Optional[CadenceStats] = CadenceStats() if show_stats else None
        self._stats_task: Optional["asyncio.Task[None]"] = None
        self._move_acceleration = _resolve_move_acceleration(config.MOUSE_ACCELERATION)
        self._move_speed = _resolve_move_speed(getattr(config, "MOUSE_SPEED", 1.0))
        if self._move_acceleration != 1.0 or self._move_speed != 1.0:
            logger.info(
                "Mouse movement: acceleration exponent %.2f, speed %.2f (set MOUSE_ACCELERATION to 0/False/1 to disable acceleration, MOUSE_SPEED to 1.0 for normal speed).",
                self._move_acceleration,
                self._move_speed,
            )

    # --- Start / stop -------------------------------------------------------
    async def start(self) -> None:
        """Start listening. Raises OSError if the port cannot be opened."""
        self._server = await serve(
            self._handle_connection,
            host=self._bind_addresses,
            port=self._port,
            process_request=self._process_request,
            compression=None,  # tiny messages; compression only adds latency
            max_size=config.MAX_MESSAGE_BYTES,
            ping_interval=config.PING_INTERVAL_SECONDS,
            ping_timeout=config.PING_TIMEOUT_SECONDS,
            close_timeout=config.CLOSE_TIMEOUT_SECONDS,
        )
        logger.info(
            "Listening on port %d (addresses: %s).",
            self._port,
            ", ".join(self._bind_addresses),
        )
        if self._stats is not None:
            self._stats_task = asyncio.create_task(run_reporter(self._stats))
            logger.info("Timing statistics are on (--stats).")

    async def stop(self) -> None:
        """Tell the phone we are shutting down, then close everything."""
        if self._stopping:
            return
        self._stopping = True
        if self._stats_task is not None:
            self._stats_task.cancel()

        session = self._active
        if session is not None:
            try:
                await session.connection.send(protocol.build_bye("host_shutdown"))
            except ConnectionClosed:
                pass

        if self._server is not None:
            self._server.close()  # closes remaining connections with code 1001
            await self._server.wait_closed()
        logger.info("Server stopped.")

    # --- HTTP handshake filter ----------------------------------------------
    async def _process_request(
        self, connection: ServerConnection, request: Request
    ) -> Optional[Response]:
        """Refuse anything that is not a native app on the local network."""
        peer_host = _peer_host(connection)
        if not network_info.is_allowed_peer(peer_host):
            logger.warning(
                "Refused a connection from non-local address %s.",
                peer_host or "unknown",
            )
            return connection.respond(HTTPStatus.FORBIDDEN, "Forbidden\n")

        # Browsers always send Origin; the Lil Link app does not. Refusing it
        # prevents a web page from trying to reach this port.
        if request.headers.get("Origin") is not None:
            logger.warning(
                "Refused a browser-originated connection from %s.", peer_host
            )
            return connection.respond(HTTPStatus.FORBIDDEN, "Forbidden\n")

        if request.path.split("?", 1)[0] != config.ENDPOINT_PATH:
            return connection.respond(HTTPStatus.NOT_FOUND, "Not found\n")
        return None

    # --- Connection handling --------------------------------------------------
    async def _handle_connection(self, connection: ServerConnection) -> None:
        peer = _format_peer(connection)
        try:
            session = await self._authenticate_with_limit(connection, peer)
            if session is not None:
                await self._run_session(session)
        except ConnectionClosed:
            logger.debug("%s disconnected.", peer)
        except Exception:
            logger.exception("Unexpected error while handling %s.", peer)
            await self._safe_close(
                connection, _CLOSE_KEEPALIVE_TIMEOUT, "Internal error"
            )

    async def _authenticate_with_limit(
        self, connection: ServerConnection, peer: str
    ) -> Optional[_Session]:
        if self._pending >= config.MAX_PENDING_CONNECTIONS:
            logger.warning("Too many unauthenticated connections; refusing %s.", peer)
            await self._reject(
                connection,
                protocol.ERROR_RATE_LIMITED,
                "Too many connections. Try again shortly.",
                protocol.CLOSE_RATE_LIMITED,
            )
            return None

        self._pending += 1
        try:
            return await self._authenticate(connection, peer)
        finally:
            self._pending -= 1

    async def _authenticate(
        self, connection: ServerConnection, peer: str
    ) -> Optional[_Session]:
        """Run the handshake. Returns a session, or None after rejecting the peer."""
        server_nonce = protocol.generate_nonce()
        await connection.send(protocol.build_hello(server_nonce, self._host_name))

        try:
            raw = await asyncio.wait_for(
                connection.recv(), timeout=config.AUTH_TIMEOUT_SECONDS
            )
        except asyncio.TimeoutError:
            logger.warning("%s did not authenticate in time; disconnecting.", peer)
            await self._reject(
                connection,
                protocol.ERROR_AUTH_TIMEOUT,
                "Authentication timed out.",
                protocol.CLOSE_AUTH_FAILED,
            )
            return None

        try:
            request = protocol.parse_auth_message(raw)
        except protocol.ProtocolError as exc:
            logger.warning("%s sent an invalid first message: %s", peer, exc.message)
            await self._reject(connection, exc.error_code, exc.message, exc.close_code)
            return None

        result = self._pairing.authenticate(request, server_nonce)
        if not result.success:
            error_code = result.error_code or protocol.ERROR_AUTH_FAILED
            logger.warning(
                "Authentication from '%s' (%s) was rejected: %s",
                request.client_name,
                peer,
                error_code,
            )
            await self._reject(
                connection,
                error_code,
                result.error_message or "Authentication failed.",
                _CLOSE_CODE_FOR_ERROR.get(error_code, protocol.CLOSE_AUTH_FAILED),
            )
            return None

        session = _Session(
            connection=connection,
            session_id=protocol.generate_session_id(),
            device_id=request.device_id,
            client_name=request.client_name,
            peer=peer,
            method=request.method,
        )
        if not await self._claim_active_slot(session):
            logger.info(
                "'%s' (%s) was turned away: another phone is already connected.",
                request.client_name,
                peer,
            )
            await self._reject(
                connection,
                protocol.ERROR_BUSY,
                "Another phone is already connected to this host.",
                protocol.CLOSE_BUSY,
            )
            return None

        try:
            await connection.send(
                protocol.build_auth_ok(
                    session.session_id,
                    result.host_proof or "",
                    request.method,
                    result.resume_ttl_seconds,
                )
            )
        except ConnectionClosed:
            self._release_session(session)
            raise
        return session

    async def _claim_active_slot(self, session: _Session) -> bool:
        """Make `session` the active session if the slot is free or replaceable.

        A valid "resume" from the same device replaces a stale session, which
        happens when the phone vanished without closing and the host has not
        noticed yet. Anyone else is turned away while a session is active.
        """
        async with self._claim_lock:
            current = self._active
            if current is not None:
                is_same_device_resume = (
                    session.method == protocol.METHOD_RESUME
                    and session.device_id == current.device_id
                )
                if not is_same_device_resume:
                    return False

                logger.info(
                    "Replacing the previous connection from '%s'.", current.client_name
                )
                await self._safe_close(
                    current.connection,
                    protocol.CLOSE_BUSY,
                    "Replaced by a new connection",
                )
                try:
                    await asyncio.wait_for(
                        current.finished.wait(),
                        timeout=config.CLOSE_TIMEOUT_SECONDS + 1.0,
                    )
                except asyncio.TimeoutError:
                    logger.warning(
                        "The previous connection did not close in time; replacing it anyway."
                    )

            self._active = session
            self._pairing.set_session_active(True)
            return True

    def _release_session(self, session: _Session) -> None:
        """Free the active slot if `session` still owns it."""
        if self._active is session:
            self._active = None
            self._pairing.set_session_active(False)
        # Start the trust window from the moment the phone was last connected.
        self._pairing.touch_device(session.device_id)
        session.finished.set()

    # --- Authenticated session ----------------------------------------------
    async def _run_session(self, session: _Session) -> None:
        connection = session.connection
        limiter = _RateLimiter(config.MAX_MESSAGES_PER_SECOND)
        started = time.monotonic()
        reason = "connection closed"

        how = (
            "paired with the code"
            if session.method == protocol.METHOD_PAIR
            else "resumed"
        )
        logger.info(
            "'%s' connected from %s (%s).", session.client_name, session.peer, how
        )

        # Declared before the try so the finally block can always see them.
        keepalive: Optional["asyncio.Task[None]"] = None
        button_watchdog: Optional["asyncio.Task[None]"] = None
        icmp_keepalive: Optional[IcmpKeepalive] = None
        try:
            keepalive = asyncio.create_task(self._keep_link_awake(connection))
            button_watchdog = asyncio.create_task(self._watch_button_holds(session))
            icmp_keepalive = self._start_icmp_keepalive(connection)
            async for raw in connection:
                if not limiter.allow():
                    logger.warning(
                        "'%s' exceeded the message rate limit; disconnecting.",
                        session.client_name,
                    )
                    await self._reject(
                        connection,
                        protocol.ERROR_RATE_LIMITED,
                        "Too many messages.",
                        protocol.CLOSE_RATE_LIMITED,
                    )
                    reason = "rate limit exceeded"
                    break

                try:
                    command = protocol.parse_command_message(raw)
                except protocol.ProtocolError as exc:
                    logger.warning(
                        "'%s' sent an invalid message (%s); disconnecting.",
                        session.client_name,
                        exc.message,
                    )
                    await self._reject(
                        connection, exc.error_code, exc.message, exc.close_code
                    )
                    reason = "protocol error"
                    break

                if isinstance(command, protocol.ByeMessage):
                    await self._safe_close(connection, protocol.CLOSE_NORMAL, "Goodbye")
                    reason = "phone disconnected"
                    break

                self._apply_command(session, command)
            else:
                reason = self._describe_close(connection)
        except ConnectionClosed:
            reason = self._describe_close(connection)
        finally:
            if keepalive is not None:
                keepalive.cancel()
            if button_watchdog is not None:
                button_watchdog.cancel()
            if icmp_keepalive is not None:
                icmp_keepalive.stop()
            # Whatever ended the session (bye, error, rate limit, timeout, replacement,
            # shutdown), never leave a mouse button pressed on the PC.
            self._release_all_buttons(session, "the session ended")
            self._release_session(session)
            logger.info(
                "'%s' disconnected after %d s: %s. (%d moves, %d clicks, %d scrolls)",
                session.client_name,
                int(time.monotonic() - started),
                reason,
                session.move_count,
                session.click_count,
                session.scroll_count,
            )

    @staticmethod
    def _start_icmp_keepalive(connection: ServerConnection) -> Optional[IcmpKeepalive]:
        """Start pinging the phone (see icmp_keepalive.py). Returns None if disabled."""
        interval = config.ICMP_KEEPALIVE_INTERVAL_SECONDS
        peer_host = _peer_host(connection)
        if interval <= 0 or not peer_host:
            return None
        keepalive = IcmpKeepalive(peer_host, interval)
        keepalive.start()
        return keepalive

    async def _keep_link_awake(self, connection: ServerConnection) -> None:
        """Send small pings for the life of a session so the network path stays awake.

        Disabled by default (config.KEEPALIVE_INTERVAL_SECONDS = 0); the ICMP keepalive
        replaced it. The phone answers pings automatically. Replies are not awaited: the
        library's own keepalive (config.PING_INTERVAL_SECONDS) still detects a dead phone.
        """
        interval = config.KEEPALIVE_INTERVAL_SECONDS
        if interval <= 0:
            return
        try:
            while True:
                await asyncio.sleep(interval)
                pong = await connection.ping()
                asyncio.ensure_future(pong).add_done_callback(_consume_pong_result)
        except ConnectionClosed:
            pass

    def _apply_command(
        self,
        session: _Session,
        command: protocol.MoveCommand
        | protocol.ClickCommand
        | protocol.ScrollCommand
        | protocol.ButtonCommand,
    ) -> None:
        """Perform one validated command. Input failures never end the session."""
        try:
            if isinstance(command, protocol.MoveCommand):
                if command.dx != 0 or command.dy != 0:
                    dx, dy = _accelerated_move_delta(
                        command.dx,
                        command.dy,
                        getattr(self, "_move_acceleration", 1.0),
                        getattr(self, "_move_speed", 1.0),
                    )
                    self._mouse.move_relative(dx, dy)
                    session.move_count += 1
            elif isinstance(command, protocol.ScrollCommand):
                if command.dx != 0 or command.dy != 0:
                    self._mouse.scroll(command.dx, command.dy)
                    session.scroll_count += 1
            elif isinstance(command, protocol.ButtonCommand):
                self._apply_button(session, command)
            elif command.button in session.held_buttons:
                # A click on a button the phone is holding would corrupt the drag.
                logger.debug("Ignored a %s click while that button is held.", command.button)
            else:
                self._mouse.click(command.button)
                session.click_count += 1
        except MouseControllerError as exc:
            self._log_input_failure(exc)

    def _apply_button(self, session: _Session, command: protocol.ButtonCommand) -> None:
        """Press or release a button, ignoring a press already held or a release not held."""
        held = session.held_buttons
        if command.action == protocol.ACTION_DOWN:
            if command.button in held:
                return
            self._mouse.button_down(command.button)
            held[command.button] = time.monotonic()
        elif command.button in held:
            # Forget the button even if the release fails, so it is not retried forever.
            del held[command.button]
            self._mouse.button_up(command.button)

    def _release_all_buttons(
        self, session: _Session, why: str, only_older_than: Optional[float] = None
    ) -> None:
        """Release held buttons (all, or only those held longer than `only_older_than` seconds)."""
        now = time.monotonic()
        for button, pressed_at in list(session.held_buttons.items()):
            if only_older_than is not None and now - pressed_at <= only_older_than:
                continue
            del session.held_buttons[button]
            try:
                self._mouse.button_up(button)
                logger.info("Released the %s mouse button because %s.", button, why)
            except MouseControllerError as exc:
                self._log_input_failure(exc)

    async def _watch_button_holds(self, session: _Session) -> None:
        """Release any button held longer than config.MAX_BUTTON_HOLD_SECONDS."""
        while True:
            await asyncio.sleep(_BUTTON_WATCHDOG_INTERVAL_SECONDS)
            self._release_all_buttons(
                session,
                f"it was held for more than {config.MAX_BUTTON_HOLD_SECONDS:g} s",
                only_older_than=config.MAX_BUTTON_HOLD_SECONDS,
            )

    def _log_input_failure(self, exc: MouseControllerError) -> None:
        now = time.monotonic()
        if now - self._last_input_error_log < _INPUT_ERROR_LOG_INTERVAL_SECONDS:
            return
        self._last_input_error_log = now
        logger.warning(
            "Could not control the mouse: %s. Windows may be blocking input "
            "(for example the lock screen, or a program running as administrator).",
            exc,
        )

    def _describe_close(self, connection: ServerConnection) -> str:
        code = connection.close_code
        if self._stopping:
            return "host shutting down"
        if code in (protocol.CLOSE_NORMAL, protocol.CLOSE_GOING_AWAY):
            return "phone disconnected"
        if code == protocol.CLOSE_BUSY:
            return "replaced by a newer connection"
        if code == _CLOSE_KEEPALIVE_TIMEOUT:
            return "connection timed out (phone stopped responding)"
        return "connection lost"

    # --- Small helpers ------------------------------------------------------
    async def _reject(
        self,
        connection: ServerConnection,
        error_code: str,
        message: str,
        close_code: int,
    ) -> None:
        """Send an error message, then close the connection."""
        try:
            await connection.send(protocol.build_error(error_code, message))
        except ConnectionClosed:
            return
        await self._safe_close(connection, close_code, error_code)

    @staticmethod
    async def _safe_close(connection: ServerConnection, code: int, reason: str) -> None:
        try:
            await connection.close(code=code, reason=reason)
        except (ConnectionClosed, OSError):
            pass