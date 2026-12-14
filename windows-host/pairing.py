"""Pairing codes, authentication, and trusted devices for Lil Link Host.

Design notes:
  * The pairing code is never logged and never sent over the network; only
    HMAC proofs derived from it are exchanged.
  * After a successful "pair", both sides derive a resume key. The host keeps
    it in memory only, so restarting the host forgets every phone.
  * Everything here is synchronous and runs on the asyncio event loop thread,
    so no locking is needed.
"""

from __future__ import annotations

import logging
import secrets
import time
from dataclasses import dataclass
from typing import Callable, Optional

import config
import protocol

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class AuthResult:
    """Outcome of an authentication attempt."""

    success: bool
    error_code: Optional[str] = None
    error_message: Optional[str] = None
    host_proof: Optional[str] = None
    resume_ttl_seconds: int = 0


@dataclass
class TrustedDevice:
    """A phone that completed pairing and may resume without the code."""

    device_id: str
    client_name: str
    resume_key: bytes
    last_seen: float


def format_code_for_display(code: str) -> str:
    """Return the code split in half for readability, e.g. '123 456'."""
    half = len(code) // 2
    return f"{code[:half]} {code[half:]}"


class PairingManager:
    """Owns the current pairing code, lockout state, and trusted devices."""

    def __init__(self, clock: Callable[[], float] = time.monotonic) -> None:
        self._clock = clock
        self._code = ""
        self._idle_since = self._clock()
        self._session_active = False
        self._failed_attempts = 0
        self._locked_until = 0.0
        self._trusted: dict[str, TrustedDevice] = {}
        # Called with the new code whenever it is rotated or expires.
        self.on_code_changed: Optional[Callable[[str], None]] = None
        self._generate_new_code(notify=False)

    # --- Code lifecycle -----------------------------------------------------
    @property
    def code(self) -> str:
        return self._code

    def rotate_code(self) -> str:
        """Immediately replace the pairing code and return the new one."""
        self._generate_new_code(notify=True)
        return self._code

    def refresh_if_expired(self) -> bool:
        """Rotate the code if it sat unused past its idle lifetime.

        Returns True if the code was rotated. The code never expires while an
        authenticated client is connected.
        """
        if self._session_active:
            return False
        if self._clock() - self._idle_since < config.PAIRING_CODE_IDLE_TTL_SECONDS:
            return False
        logger.info("Pairing code expired after being idle; generating a new one.")
        self._generate_new_code(notify=True)
        return True

    def seconds_until_expiry(self) -> Optional[float]:
        """Seconds until the code expires, or None while a client is connected."""
        if self._session_active:
            return None
        remaining = config.PAIRING_CODE_IDLE_TTL_SECONDS - (self._clock() - self._idle_since)
        return max(0.0, remaining)

    def set_session_active(self, active: bool) -> None:
        """Tell the manager whether an authenticated client is connected.

        The idle-expiry countdown restarts each time the last client leaves.
        """
        self._session_active = active
        if not active:
            self._idle_since = self._clock()

    def _generate_new_code(self, notify: bool) -> None:
        length = config.PAIRING_CODE_LENGTH
        self._code = f"{secrets.randbelow(10 ** length):0{length}d}"
        self._failed_attempts = 0
        self._idle_since = self._clock()
        if notify and self.on_code_changed is not None:
            try:
                self.on_code_changed(self._code)
            except Exception:  # a broken display callback must never break auth
                logger.exception("on_code_changed callback failed.")

    # --- Lockout ------------------------------------------------------------
    def is_locked_out(self) -> bool:
        return self._clock() < self._locked_until

    def lockout_remaining_seconds(self) -> float:
        return max(0.0, self._locked_until - self._clock())

    # --- Trusted devices ----------------------------------------------------
    def trusted_device_count(self) -> int:
        return len(self._trusted)

    def touch_device(self, device_id: str) -> None:
        """Record that a trusted device was just seen (e.g. when it disconnects)."""
        device = self._trusted.get(device_id)
        if device is not None:
            device.last_seen = self._clock()

    def _prune_expired_devices(self, now: float) -> None:
        # Never prune during a live session: a long session by a device would
        # otherwise lose its trust mid-use.
        if self._session_active:
            return
        expired = [
            device_id
            for device_id, device in self._trusted.items()
            if now - device.last_seen >= config.TRUSTED_DEVICE_TTL_SECONDS
        ]
        for device_id in expired:
            del self._trusted[device_id]

    def _remember_device(
        self, device_id: str, client_name: str, resume_key: bytes, now: float
    ) -> None:
        if device_id not in self._trusted and len(self._trusted) >= config.MAX_TRUSTED_DEVICES:
            oldest = min(self._trusted.values(), key=lambda d: d.last_seen)
            del self._trusted[oldest.device_id]
        self._trusted[device_id] = TrustedDevice(device_id, client_name, resume_key, now)

    # --- Authentication -----------------------------------------------------
    def authenticate(self, request: protocol.AuthRequest, server_nonce: str) -> AuthResult:
        """Verify an auth request and return the outcome.

        On success the result carries the host proof the phone uses to verify
        this host in turn.
        """
        self.refresh_if_expired()
        now = self._clock()

        if now < self._locked_until:
            return AuthResult(
                False,
                protocol.ERROR_RATE_LIMITED,
                "Too many failed attempts. Please wait a moment and try again.",
            )

        self._prune_expired_devices(now)

        if request.method == protocol.METHOD_PAIR:
            return self._authenticate_pair(request, server_nonce, now)
        if request.method == protocol.METHOD_RESUME:
            return self._authenticate_resume(request, server_nonce, now)
        return AuthResult(False, protocol.ERROR_BAD_MESSAGE, "Unknown authentication method.")

    def _authenticate_pair(
        self, request: protocol.AuthRequest, server_nonce: str, now: float
    ) -> AuthResult:
        key = self._code.encode("utf-8")
        expected = protocol.compute_proof(
            key,
            protocol.ROLE_CLIENT,
            protocol.METHOD_PAIR,
            server_nonce,
            request.client_nonce,
            request.device_id,
        )
        if not protocol.proofs_match(expected, request.proof):
            return self._register_failure(now)

        self._failed_attempts = 0
        resume_key = protocol.derive_resume_key(
            self._code, server_nonce, request.client_nonce, request.device_id
        )
        self._remember_device(request.device_id, request.client_name, resume_key, now)
        host_proof = protocol.compute_proof(
            key,
            protocol.ROLE_HOST,
            protocol.METHOD_PAIR,
            server_nonce,
            request.client_nonce,
            request.device_id,
        )
        return AuthResult(
            True,
            host_proof=host_proof,
            resume_ttl_seconds=int(config.TRUSTED_DEVICE_TTL_SECONDS),
        )

    def _authenticate_resume(
        self, request: protocol.AuthRequest, server_nonce: str, now: float
    ) -> AuthResult:
        device = self._trusted.get(request.device_id)
        if device is None:
            # Unknown or expired device (for example after a host restart).
            # Not counted as a failed attempt: device ids are random UUIDs, so
            # guessing one is infeasible, and a phone with stale credentials
            # must not trigger a lockout.
            return AuthResult(
                False,
                protocol.ERROR_RESUME_REJECTED,
                "This device is not paired with this host. Enter the pairing code.",
            )

        expected = protocol.compute_proof(
            device.resume_key,
            protocol.ROLE_CLIENT,
            protocol.METHOD_RESUME,
            server_nonce,
            request.client_nonce,
            request.device_id,
        )
        if not protocol.proofs_match(expected, request.proof):
            return self._register_failure(now)

        device.last_seen = now
        host_proof = protocol.compute_proof(
            device.resume_key,
            protocol.ROLE_HOST,
            protocol.METHOD_RESUME,
            server_nonce,
            request.client_nonce,
            request.device_id,
        )
        return AuthResult(
            True,
            host_proof=host_proof,
            resume_ttl_seconds=int(config.TRUSTED_DEVICE_TTL_SECONDS),
        )

    def _register_failure(self, now: float) -> AuthResult:
        self._failed_attempts += 1
        logger.warning(
            "Failed authentication attempt %d of %d.",
            self._failed_attempts,
            config.MAX_FAILED_AUTH_ATTEMPTS,
        )
        if self._failed_attempts >= config.MAX_FAILED_AUTH_ATTEMPTS:
            self._locked_until = now + config.LOCKOUT_SECONDS
            self._generate_new_code(notify=True)  # also resets the failure counter
            logger.warning(
                "Too many failed attempts: locked out for %d seconds and pairing code rotated.",
                int(config.LOCKOUT_SECONDS),
            )
        return AuthResult(False, protocol.ERROR_AUTH_FAILED, "Authentication failed.")