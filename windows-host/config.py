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
# Largest accepted |dx| or |dy| in a single "scroll" message (120 = one mouse-wheel notch).
MAX_SCROLL_DELTA: Final[int] = 1200

# --- Mouse movement ---------------------------------------------------------
# Acceleration exponent for pointer movement. Makes fast swipes travel farther,
# like a trackpad. 1.0 = linear (1:1). Values above 1.0 add acceleration (e.g.
# 1.4 is a moderate curve). Set to 0, False, or 1 to disable acceleration.
MOUSE_ACCELERATION: float = 1.4
# Overall pointer speed multiplier, applied after acceleration. 1.0 = unchanged,
# 0.25 = quarter speed, 2.0 = double speed. Set to 0 or False to disable (treated as 1.0).
MOUSE_SPEED: float = 0.25
# A mouse button the phone pressed with a "button" message is released by the host if it has
# been held this long (safety net against a stuck button). Tracked per session.
MAX_BUTTON_HOLD_SECONDS: Final[float] = 60.0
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
# While a phone is connected, the host sends a tiny WebSocket ping this often. The traffic keeps
# the PC's Wi-Fi adapter (and the router's buffering for it) from dozing between mouse moves,
# which otherwise delivers moves in late bursts. Set to 0 to disable.
KEEPALIVE_INTERVAL_SECONDS: float = 0.0
# While a phone is connected, ping its address (ICMP) this often. 0 disables.
ICMP_KEEPALIVE_INTERVAL_SECONDS: float = 1.0