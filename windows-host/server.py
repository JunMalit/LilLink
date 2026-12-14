"""WebSocket server for Lil Link Host.

Connection life cycle:
  1. The peer must be on loopback or a private network and must not be a
     browser (no Origin header), and must use the correct path.
  2. The host sends "hello" with a fresh nonce.
  3. The phone must send a valid "auth" within AUTH_TIMEOUT_SECONDS.
  4. PairingManager verifies the proof. Only then is a session created.
  5. Every later message is strictly validated and only "move" and "click"
     reach the MouseController.

Heartbeat uses WebSocket ping/pong, handled by the websockets library using
PING_INTERVAL_SECONDS / PING_TIMEOUT_SECONDS from config.py.
"""

from __future__ import annotations

import asyncio
import logging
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

logger = logging.getLogger(__name__)

# Mouse-injection failures are logged at most this often, so a blocked input
# queue does not flood the console with one warning per movement.
_INPUT_ERROR_LOG_INTERVAL_SECONDS: Final[float] = 5.0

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

    async def stop(self) -> None:
        """Tell the phone we are shutting down, then close everything."""
        if self._stopping:
            return
        self._stopping = True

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
            logger.warning("Refused a connection from non-local address %s.", peer_host or "unknown")
            return connection.respond(HTTPStatus.FORBIDDEN, "Forbidden\n")

        # Browsers always send Origin; the Lil Link app does not. Refusing it
        # prevents a web page from trying to reach this port.
        if request.headers.get("Origin") is not None:
            logger.warning("Refused a browser-originated connection from %s.", peer_host)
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
            await self._safe_close(connection, _CLOSE_KEEPALIVE_TIMEOUT, "Internal error")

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
                "Authentication from '%s' (%s) was rejected: %s", request.client_name, peer, error_code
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

                logger.info("Replacing the previous connection from '%s'.", current.client_name)
                await self._safe_close(
                    current.connection, protocol.CLOSE_BUSY, "Replaced by a new connection"
                )
                try:
                    await asyncio.wait_for(
                        current.finished.wait(),
                        timeout=config.CLOSE_TIMEOUT_SECONDS + 1.0,
                    )
                except asyncio.TimeoutError:
                    logger.warning("The previous connection did not close in time; replacing it anyway.")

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

        how = "paired with the code" if session.method == protocol.METHOD_PAIR else "resumed"
        logger.info("'%s' connected from %s (%s).", session.client_name, session.peer, how)

        try:
            async for raw in connection:
                if not limiter.allow():
                    logger.warning("'%s' exceeded the message rate limit; disconnecting.", session.client_name)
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
                        "'%s' sent an invalid message (%s); disconnecting.", session.client_name, exc.message
                    )
                    await self._reject(connection, exc.error_code, exc.message, exc.close_code)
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
            self._release_session(session)
            logger.info(
                "'%s' disconnected after %d s: %s. (%d moves, %d clicks)",
                session.client_name,
                int(time.monotonic() - started),
                reason,
                session.move_count,
                session.click_count,
            )

    def _apply_command(
        self, session: _Session, command: protocol.MoveCommand | protocol.ClickCommand
    ) -> None:
        """Perform one validated command. Input failures never end the session."""
        try:
            if isinstance(command, protocol.MoveCommand):
                if command.dx != 0 or command.dy != 0:
                    self._mouse.move_relative(command.dx, command.dy)
                    session.move_count += 1
            else:
                self._mouse.click(command.button)
                session.click_count += 1
        except MouseControllerError as exc:
            self._log_input_failure(exc)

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