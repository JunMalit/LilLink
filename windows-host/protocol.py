"""Lil Link wire protocol (host side).

This module is the single authority for message formats on the host. It
performs no network I/O and has no Windows dependencies.

Messages are JSON text frames. Every message carries "v" (protocol version)
and "type". Every client message is validated strictly: wrong types, unknown
types, out-of-range numbers and oversized frames are rejected with a
ProtocolError.
"""

from __future__ import annotations

import base64
import binascii
import hashlib
import hmac
import json
import re
import secrets
import uuid
from dataclasses import dataclass
from typing import Any, Final, Union

import config

PROTOCOL_VERSION: Final[int] = 1

# Domain-separation label mixed into every HMAC so proofs cannot be reused
# for any other purpose.
DOMAIN_LABEL: Final[str] = "LL1"

# --- Message types ----------------------------------------------------------
TYPE_HELLO: Final[str] = "hello"
TYPE_AUTH: Final[str] = "auth"
TYPE_AUTH_OK: Final[str] = "authOk"
TYPE_ERROR: Final[str] = "error"
TYPE_BYE: Final[str] = "bye"
TYPE_MOVE: Final[str] = "move"
TYPE_CLICK: Final[str] = "click"
TYPE_SCROLL: Final[str] = "scroll"
TYPE_BUTTON: Final[str] = "button"

# --- Authentication methods and proof roles ---------------------------------
METHOD_PAIR: Final[str] = "pair"
METHOD_RESUME: Final[str] = "resume"
ROLE_CLIENT: Final[str] = "client"
ROLE_HOST: Final[str] = "host"
_VALID_METHODS: Final[frozenset[str]] = frozenset({METHOD_PAIR, METHOD_RESUME})

# --- Mouse buttons ----------------------------------------------------------
BUTTON_LEFT: Final[str] = "left"
BUTTON_RIGHT: Final[str] = "right"
_VALID_BUTTONS: Final[frozenset[str]] = frozenset({BUTTON_LEFT, BUTTON_RIGHT})

# --- Button actions (the "action" field of a "button" message) ---------------
ACTION_DOWN: Final[str] = "down"
ACTION_UP: Final[str] = "up"
_VALID_ACTIONS: Final[frozenset[str]] = frozenset({ACTION_DOWN, ACTION_UP})

# --- Error codes (sent in "error" messages) ---------------------------------
ERROR_AUTH_FAILED: Final[str] = "AUTH_FAILED"
ERROR_BUSY: Final[str] = "BUSY"
ERROR_BAD_MESSAGE: Final[str] = "BAD_MESSAGE"
ERROR_UNSUPPORTED_VERSION: Final[str] = "UNSUPPORTED_VERSION"
ERROR_RATE_LIMITED: Final[str] = "RATE_LIMITED"
ERROR_AUTH_TIMEOUT: Final[str] = "AUTH_TIMEOUT"
ERROR_RESUME_REJECTED: Final[str] = "RESUME_REJECTED"

# --- WebSocket close codes --------------------------------------------------
CLOSE_NORMAL: Final[int] = 1000
CLOSE_GOING_AWAY: Final[int] = 1001
CLOSE_AUTH_FAILED: Final[int] = 4001  # also used for AUTH_TIMEOUT / RESUME_REJECTED
CLOSE_PROTOCOL_ERROR: Final[int] = 4002
CLOSE_BUSY: Final[int] = 4003  # also used when a session is replaced
CLOSE_RATE_LIMITED: Final[int] = 4004

_DEVICE_ID_PATTERN: Final[re.Pattern[str]] = re.compile(
    r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
)
_PROOF_PATTERN: Final[re.Pattern[str]] = re.compile(r"[0-9a-f]{64}")


class ProtocolError(Exception):
    """A client message violated the protocol.

    Carries the error code to send back and the WebSocket close code to use.
    """

    def __init__(
        self,
        error_code: str,
        message: str,
        close_code: int = CLOSE_PROTOCOL_ERROR,
    ) -> None:
        super().__init__(message)
        self.error_code = error_code
        self.message = message
        self.close_code = close_code


@dataclass(frozen=True)
class AuthRequest:
    """A validated "auth" message from the phone."""

    method: str
    device_id: str
    client_nonce: str
    client_name: str
    proof: str


@dataclass(frozen=True)
class MoveCommand:
    """Relative cursor movement in pixels."""

    dx: int
    dy: int


@dataclass(frozen=True)
class ClickCommand:
    """A single click of the left or right mouse button."""

    button: str


@dataclass(frozen=True)
class ScrollCommand:
    """Mouse-wheel scrolling. 120 units equal one wheel notch (Windows' WHEEL_DELTA).

    Positive dy: wheel rolled away from the user (scrolls up). Positive dx: scrolls right.
    """

    dx: int
    dy: int


@dataclass(frozen=True)
class ButtonCommand:
    """Press or release a mouse button, used for click-and-drag."""

    button: str
    action: str


@dataclass(frozen=True)
class ByeMessage:
    """The client is disconnecting cleanly."""


ClientCommand = Union[MoveCommand, ClickCommand, ScrollCommand, ButtonCommand, ByeMessage]


# --- Parsing ----------------------------------------------------------------
def _decode_envelope(raw: Union[str, bytes]) -> dict[str, Any]:
    """Decode a frame and check the fields common to every message."""
    if isinstance(raw, (bytes, bytearray)):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Binary frames are not supported.")
    if len(raw.encode("utf-8")) > config.MAX_MESSAGE_BYTES:
        raise ProtocolError(ERROR_BAD_MESSAGE, "Message is too large.")
    try:
        message = json.loads(raw)
    except (ValueError, RecursionError):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Message is not valid JSON.") from None
    if not isinstance(message, dict):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Message must be a JSON object.")

    version = message.get("v")
    if isinstance(version, bool) or not isinstance(version, int):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Missing or invalid protocol version.")
    if version != PROTOCOL_VERSION:
        raise ProtocolError(
            ERROR_UNSUPPORTED_VERSION,
            f"Unsupported protocol version. This host speaks version {PROTOCOL_VERSION}.",
        )
    if not isinstance(message.get("type"), str):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Missing or invalid message type.")
    return message


def _validate_nonce(value: Any, field: str) -> str:
    """Return the nonce string if it is base64 of exactly NONCE_BYTES bytes."""
    if not isinstance(value, str) or len(value) > 64:
        raise ProtocolError(ERROR_BAD_MESSAGE, f"Invalid '{field}'.")
    try:
        decoded = base64.b64decode(value, validate=True)
    except (binascii.Error, ValueError):
        raise ProtocolError(ERROR_BAD_MESSAGE, f"Invalid '{field}'.") from None
    if len(decoded) != config.NONCE_BYTES:
        raise ProtocolError(ERROR_BAD_MESSAGE, f"Invalid '{field}'.")
    return value


def _sanitize_name(value: Any) -> str:
    """Return a safe, printable, length-limited device name for display/logs."""
    if not isinstance(value, str):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Invalid 'clientName'.")
    cleaned = "".join(ch for ch in value if ch.isprintable()).strip()
    return cleaned[: config.MAX_NAME_LENGTH] or "Unknown device"


def _require_bounded_int(message: dict[str, Any], key: str, limit: int) -> int:
    """Return message[key] if it is a real integer within +/-limit."""
    value = message.get(key)
    # bool is a subclass of int in Python; floats (even 3.0) are rejected too.
    if isinstance(value, bool) or not isinstance(value, int):
        raise ProtocolError(ERROR_BAD_MESSAGE, f"'{key}' must be an integer.")
    if abs(value) > limit:
        raise ProtocolError(ERROR_BAD_MESSAGE, f"'{key}' is out of range.")
    return value


def _require_button(message: dict[str, Any]) -> str:
    button = message.get("button")
    if not isinstance(button, str) or button not in _VALID_BUTTONS:
        raise ProtocolError(ERROR_BAD_MESSAGE, "Invalid 'button'.")
    return button


def parse_auth_message(raw: Union[str, bytes]) -> AuthRequest:
    """Validate the first client message, which must be "auth"."""
    message = _decode_envelope(raw)
    if message["type"] != TYPE_AUTH:
        raise ProtocolError(ERROR_BAD_MESSAGE, "Authentication is required first.")

    method = message.get("method")
    if not isinstance(method, str) or method not in _VALID_METHODS:
        raise ProtocolError(ERROR_BAD_MESSAGE, "Unknown authentication method.")

    device_id = message.get("deviceId")
    if not isinstance(device_id, str) or not _DEVICE_ID_PATTERN.fullmatch(device_id):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Invalid 'deviceId'.")

    client_nonce = _validate_nonce(message.get("clientNonce"), "clientNonce")
    client_name = _sanitize_name(message.get("clientName"))

    proof = message.get("proof")
    if not isinstance(proof, str) or not _PROOF_PATTERN.fullmatch(proof):
        raise ProtocolError(ERROR_BAD_MESSAGE, "Invalid 'proof'.")

    return AuthRequest(
        method=method,
        device_id=device_id,
        client_nonce=client_nonce,
        client_name=client_name,
        proof=proof,
    )


def parse_command_message(raw: Union[str, bytes]) -> ClientCommand:
    """Validate a message received AFTER successful authentication."""
    message = _decode_envelope(raw)
    message_type = message["type"]

    if message_type == TYPE_MOVE:
        return MoveCommand(
            dx=_require_bounded_int(message, "dx", config.MAX_MOVE_DELTA),
            dy=_require_bounded_int(message, "dy", config.MAX_MOVE_DELTA),
        )
    if message_type == TYPE_CLICK:
        return ClickCommand(button=_require_button(message))
    if message_type == TYPE_SCROLL:
        return ScrollCommand(
            dx=_require_bounded_int(message, "dx", config.MAX_SCROLL_DELTA),
            dy=_require_bounded_int(message, "dy", config.MAX_SCROLL_DELTA),
        )
    if message_type == TYPE_BUTTON:
        button = _require_button(message)
        action = message.get("action")
        if not isinstance(action, str) or action not in _VALID_ACTIONS:
            raise ProtocolError(ERROR_BAD_MESSAGE, "Invalid 'action'.")
        return ButtonCommand(button=button, action=action)
    if message_type == TYPE_BYE:
        return ByeMessage()

    # Deliberately does not echo the received type back to the client.
    raise ProtocolError(ERROR_BAD_MESSAGE, "Unsupported message type.")


# --- Building outgoing messages ---------------------------------------------
def _dump(payload: dict[str, Any]) -> str:
    return json.dumps(payload, separators=(",", ":"))


def build_hello(server_nonce: str, host_name: str) -> str:
    return _dump(
        {"v": PROTOCOL_VERSION, "type": TYPE_HELLO, "nonce": server_nonce, "hostName": host_name}
    )


def build_auth_ok(
    session_id: str, host_proof: str, method: str, resume_ttl_seconds: int
) -> str:
    return _dump(
        {
            "v": PROTOCOL_VERSION,
            "type": TYPE_AUTH_OK,
            "sessionId": session_id,
            "method": method,
            "hostProof": host_proof,
            "resumeTtlSeconds": resume_ttl_seconds,
        }
    )


def build_error(error_code: str, message: str) -> str:
    return _dump(
        {"v": PROTOCOL_VERSION, "type": TYPE_ERROR, "code": error_code, "message": message}
    )


def build_bye(reason: str) -> str:
    return _dump({"v": PROTOCOL_VERSION, "type": TYPE_BYE, "reason": reason})


# --- Nonces, session ids, and proofs ----------------------------------------
def generate_nonce() -> str:
    """Return a fresh random nonce, base64 encoded."""
    return base64.b64encode(secrets.token_bytes(config.NONCE_BYTES)).decode("ascii")


def generate_session_id() -> str:
    return str(uuid.uuid4())


def compute_proof(
    key: bytes,
    role: str,
    method: str,
    server_nonce: str,
    client_nonce: str,
    device_id: str,
) -> str:
    """HMAC-SHA256 proof, as lowercase hex.

    For method "pair" the key is the UTF-8 pairing code; for "resume" it is
    the resume key. The nonces are used exactly as transmitted (base64 text).
    """
    message = "|".join((DOMAIN_LABEL, role, method, server_nonce, client_nonce, device_id))
    return hmac.new(key, message.encode("utf-8"), hashlib.sha256).hexdigest()


def derive_resume_key(
    pairing_code: str, server_nonce: str, client_nonce: str, device_id: str
) -> bytes:
    """Derive the 32-byte resume key both sides compute after a successful pairing.

    It is never transmitted. The phone computes the same value locally.
    """
    message = "|".join((DOMAIN_LABEL, "resume-key", server_nonce, client_nonce, device_id))
    return hmac.new(pairing_code.encode("utf-8"), message.encode("utf-8"), hashlib.sha256).digest()


def proofs_match(expected: str, received: str) -> bool:
    """Constant-time comparison of two proof strings."""
    return hmac.compare_digest(expected, received)