"""Central configuration for Lil Link Host.

Every tunable value lives here as a named constant so behaviour can be
adjusted in one place and the values stay consistent with docs/PROTOCOL.md.
"""

from typing import Final

APP_NAME: Final[str] = "Lil Link Host"
APP_VERSION: Final[str] = "0.1.0"

# --- Networking -------------------------------------------------------------
DEFAULT_PORT: Final[int] = 8765
ENDPOINT_PATH: Final[str] = "/lillink"

# --- Message limits ---------------------------------------------------------
# Largest accepted WebSocket message, in bytes. Real messages are far smaller.
MAX_MESSAGE_BYTES: Final[int] = 1024
# Size of handshake nonces, in bytes (before base64 encoding).
NONCE_BYTES: Final[int] = 16
# Longest accepted device display name, in characters.
MAX_NAME_LENGTH: Final[int] = 64
# Largest accepted |dx| or |dy| in a single "move" message.
MAX_MOVE_DELTA: Final[int] = 1000
# Maximum messages accepted per second from one authenticated client.
MAX_MESSAGES_PER_SECOND: Final[int] = 240

# --- Timing -----------------------------------------------------------------
# Client must finish authenticating within this long after connecting.
AUTH_TIMEOUT_SECONDS: Final[float] = 10.0
# WebSocket ping interval and the time allowed for the matching pong.
PING_INTERVAL_SECONDS: Final[float] = 5.0
PING_TIMEOUT_SECONDS: Final[float] = 10.0
# Time allowed for the closing handshake before the socket is dropped.
CLOSE_TIMEOUT_SECONDS: Final[float] = 2.0
# Maximum simultaneous connections that have not authenticated yet.
MAX_PENDING_CONNECTIONS: Final[int] = 4

# --- Pairing and trust ------------------------------------------------------
PAIRING_CODE_LENGTH: Final[int] = 6
# A pairing code expires after this long with no authenticated client connected.
PAIRING_CODE_IDLE_TTL_SECONDS: Final[float] = 600.0
# Failed authentication attempts allowed before lockout and code rotation.
MAX_FAILED_AUTH_ATTEMPTS: Final[int] = 5
LOCKOUT_SECONDS: Final[float] = 30.0
# How long a paired phone may resume without the code after it was last seen.
TRUSTED_DEVICE_TTL_SECONDS: Final[float] = 12 * 60 * 60
# Maximum remembered phones at once; the least recently seen is evicted.
MAX_TRUSTED_DEVICES: Final[int] = 5