"""Tests for pairing.py, using a fake clock so nothing waits in real time."""

from __future__ import annotations

import hashlib
import hmac
import uuid
from typing import Optional

import pytest

import config
import protocol
from pairing import AuthResult, PairingManager, format_code_for_display


class FakeClock:
    def __init__(self) -> None:
        self.now = 1000.0

    def __call__(self) -> float:
        return self.now

    def advance(self, seconds: float) -> None:
        self.now += seconds


@pytest.fixture
def clock() -> FakeClock:
    return FakeClock()


@pytest.fixture
def manager(clock: FakeClock) -> PairingManager:
    return PairingManager(clock=clock)


def new_device_id() -> str:
    return str(uuid.uuid4())


def make_request(
    method: str, key: bytes, server_nonce: str, device_id: Optional[str] = None
) -> protocol.AuthRequest:
    device_id = device_id or new_device_id()
    client_nonce = protocol.generate_nonce()
    proof = protocol.compute_proof(
        key, protocol.ROLE_CLIENT, method, server_nonce, client_nonce, device_id
    )
    return protocol.AuthRequest(method, device_id, client_nonce, "Test Phone", proof)


def pair(
    manager: PairingManager, device_id: Optional[str] = None
) -> tuple[AuthResult, protocol.AuthRequest, str, bytes]:
    """Pair using the manager's current code. Returns (result, request, nonce, resume_key)."""
    server_nonce = protocol.generate_nonce()
    code = manager.code
    request = make_request(protocol.METHOD_PAIR, code.encode(), server_nonce, device_id)
    result = manager.authenticate(request, server_nonce)
    resume_key = protocol.derive_resume_key(
        code, server_nonce, request.client_nonce, request.device_id
    )
    return result, request, server_nonce, resume_key


def resume(manager: PairingManager, device_id: str, key: bytes) -> AuthResult:
    server_nonce = protocol.generate_nonce()
    request = make_request(protocol.METHOD_RESUME, key, server_nonce, device_id)
    return manager.authenticate(request, server_nonce)


def fail_once(manager: PairingManager) -> AuthResult:
    server_nonce = protocol.generate_nonce()
    request = make_request(protocol.METHOD_PAIR, b"definitely-not-the-code", server_nonce)
    return manager.authenticate(request, server_nonce)


# --- code basics ------------------------------------------------------------
def test_code_is_the_right_length_and_numeric(manager: PairingManager) -> None:
    assert len(manager.code) == config.PAIRING_CODE_LENGTH
    assert manager.code.isdigit()


def test_code_display_format() -> None:
    assert format_code_for_display("123456") == "123 456"


# --- pairing ----------------------------------------------------------------
def test_pairing_with_the_right_code_succeeds(manager: PairingManager) -> None:
    result, request, server_nonce, _ = pair(manager)
    assert result.success
    assert result.resume_ttl_seconds == int(config.TRUSTED_DEVICE_TTL_SECONDS)
    assert manager.trusted_device_count() == 1

    expected_host_proof = hmac.new(
        manager.code.encode(),
        "|".join(("LL1", "host", "pair", server_nonce, request.client_nonce, request.device_id)).encode(),
        hashlib.sha256,
    ).hexdigest()
    assert result.host_proof == expected_host_proof


def test_pairing_with_a_wrong_code_fails(manager: PairingManager) -> None:
    result = fail_once(manager)
    assert not result.success
    assert result.error_code == protocol.ERROR_AUTH_FAILED
    assert result.host_proof is None
    assert manager.trusted_device_count() == 0


def test_lockout_and_rotation_after_repeated_failures(
    manager: PairingManager, clock: FakeClock
) -> None:
    rotations: list[str] = []
    manager.on_code_changed = rotations.append

    for _ in range(config.MAX_FAILED_AUTH_ATTEMPTS):
        assert fail_once(manager).error_code == protocol.ERROR_AUTH_FAILED

    assert manager.is_locked_out()
    assert len(rotations) == 1  # the code was rotated

    # Even the correct (new) code is refused while locked out.
    result, *_ = pair(manager)
    assert result.error_code == protocol.ERROR_RATE_LIMITED

    clock.advance(config.LOCKOUT_SECONDS + 1)
    assert not manager.is_locked_out()
    result, *_ = pair(manager)
    assert result.success


def test_a_successful_pairing_resets_the_failure_count(manager: PairingManager) -> None:
    for _ in range(config.MAX_FAILED_AUTH_ATTEMPTS - 1):
        fail_once(manager)
    assert pair(manager)[0].success
    for _ in range(config.MAX_FAILED_AUTH_ATTEMPTS - 1):
        fail_once(manager)
    assert not manager.is_locked_out()


# --- code expiry ------------------------------------------------------------
def test_idle_code_expires_and_is_announced(manager: PairingManager, clock: FakeClock) -> None:
    changes: list[str] = []
    manager.on_code_changed = changes.append

    clock.advance(config.PAIRING_CODE_IDLE_TTL_SECONDS - 1)
    assert manager.refresh_if_expired() is False
    clock.advance(2)
    assert manager.refresh_if_expired() is True
    assert len(changes) == 1
    assert len(manager.code) == config.PAIRING_CODE_LENGTH


def test_code_does_not_expire_while_a_client_is_connected(
    manager: PairingManager, clock: FakeClock
) -> None:
    manager.set_session_active(True)
    clock.advance(config.PAIRING_CODE_IDLE_TTL_SECONDS * 10)
    assert manager.refresh_if_expired() is False
    assert manager.seconds_until_expiry() is None

    manager.set_session_active(False)  # the countdown restarts when the phone leaves
    assert manager.seconds_until_expiry() == config.PAIRING_CODE_IDLE_TTL_SECONDS


def test_a_broken_display_callback_does_not_break_authentication(manager: PairingManager) -> None:
    def broken(_code: str) -> None:
        raise RuntimeError("display failed")

    manager.on_code_changed = broken
    for _ in range(config.MAX_FAILED_AUTH_ATTEMPTS):
        fail_once(manager)  # triggers a rotation, which calls the broken callback
    assert manager.is_locked_out()


# --- resume -----------------------------------------------------------------
def test_resume_works_after_pairing(manager: PairingManager) -> None:
    _, request, _, resume_key = pair(manager)
    result = resume(manager, request.device_id, resume_key)
    assert result.success
    assert result.host_proof is not None


def test_resume_from_an_unknown_device_is_rejected_without_penalty(
    manager: PairingManager,
) -> None:
    for _ in range(config.MAX_FAILED_AUTH_ATTEMPTS * 4):
        result = resume(manager, new_device_id(), b"x" * 32)
        assert result.error_code == protocol.ERROR_RESUME_REJECTED
    assert not manager.is_locked_out()
    assert pair(manager)[0].success


def test_resume_with_the_wrong_key_counts_as_a_failure(manager: PairingManager) -> None:
    _, request, _, _ = pair(manager)
    for _ in range(config.MAX_FAILED_AUTH_ATTEMPTS):
        result = resume(manager, request.device_id, b"wrong-key-wrong-key-wrong-key-12")
        assert result.error_code == protocol.ERROR_AUTH_FAILED
    assert manager.is_locked_out()


def test_trust_expires_after_the_ttl(manager: PairingManager, clock: FakeClock) -> None:
    _, request, _, resume_key = pair(manager)
    clock.advance(config.TRUSTED_DEVICE_TTL_SECONDS + 1)
    result = resume(manager, request.device_id, resume_key)
    assert result.error_code == protocol.ERROR_RESUME_REJECTED
    assert manager.trusted_device_count() == 0


def test_touching_a_device_extends_its_trust(manager: PairingManager, clock: FakeClock) -> None:
    _, request, _, resume_key = pair(manager)
    clock.advance(config.TRUSTED_DEVICE_TTL_SECONDS - 100)
    manager.touch_device(request.device_id)
    clock.advance(200)  # past the TTL measured from pairing, but not from the touch
    assert resume(manager, request.device_id, resume_key).success


def test_trust_is_not_pruned_during_a_live_session(
    manager: PairingManager, clock: FakeClock
) -> None:
    _, request, _, resume_key = pair(manager)
    manager.set_session_active(True)
    clock.advance(config.TRUSTED_DEVICE_TTL_SECONDS + 10)
    assert resume(manager, request.device_id, resume_key).success


def test_the_oldest_device_is_evicted_when_the_limit_is_reached(
    manager: PairingManager, clock: FakeClock
) -> None:
    first_result, first_request, _, first_key = pair(manager)
    assert first_result.success
    for _ in range(config.MAX_TRUSTED_DEVICES):
        clock.advance(1)
        assert pair(manager)[0].success

    assert manager.trusted_device_count() == config.MAX_TRUSTED_DEVICES
    result = resume(manager, first_request.device_id, first_key)
    assert result.error_code == protocol.ERROR_RESUME_REJECTED