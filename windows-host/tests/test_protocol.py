"""Tests for protocol.py: strict validation, proofs, and message builders."""

from __future__ import annotations

import base64
import hashlib
import hmac
import json
from typing import Any

import pytest

import config
import protocol

VALID_DEVICE_ID = "123e4567-e89b-42d3-a456-426614174000"
VALID_NONCE = base64.b64encode(bytes(range(16))).decode("ascii")
VALID_PROOF = "a" * 64


def dump(payload: dict[str, Any]) -> str:
    return json.dumps(payload)


def auth_payload(**overrides: Any) -> dict[str, Any]:
    payload: dict[str, Any] = {
        "v": 1,
        "type": "auth",
        "method": "pair",
        "deviceId": VALID_DEVICE_ID,
        "clientNonce": VALID_NONCE,
        "clientName": "Test Phone",
        "proof": VALID_PROOF,
    }
    payload.update(overrides)
    return payload


# --- auth message -----------------------------------------------------------
def test_valid_auth_is_parsed() -> None:
    request = protocol.parse_auth_message(dump(auth_payload()))
    assert request.method == "pair"
    assert request.device_id == VALID_DEVICE_ID
    assert request.client_nonce == VALID_NONCE
    assert request.client_name == "Test Phone"
    assert request.proof == VALID_PROOF


@pytest.mark.parametrize(
    "overrides",
    [
        {"method": "admin"},
        {"method": 5},
        {"deviceId": VALID_DEVICE_ID.upper()},
        {"deviceId": "not-a-uuid"},
        {"clientNonce": "@@@@"},
        {"clientNonce": base64.b64encode(b"too short").decode("ascii")},
        {"proof": "A" * 64},  # uppercase hex is not allowed
        {"proof": "a" * 63},
        {"proof": 12345},
        {"clientName": 123},
    ],
)
def test_invalid_auth_fields_are_rejected(overrides: dict[str, Any]) -> None:
    with pytest.raises(protocol.ProtocolError) as error:
        protocol.parse_auth_message(dump(auth_payload(**overrides)))
    assert error.value.error_code == protocol.ERROR_BAD_MESSAGE


def test_first_message_must_be_auth() -> None:
    with pytest.raises(protocol.ProtocolError) as error:
        protocol.parse_auth_message(dump({"v": 1, "type": "move", "dx": 1, "dy": 1}))
    assert error.value.error_code == protocol.ERROR_BAD_MESSAGE


def test_client_name_is_sanitized_and_limited() -> None:
    long_name = "Phone\x00\x07  " + "x" * 200
    request = protocol.parse_auth_message(dump(auth_payload(clientName=long_name)))
    assert request.client_name.isprintable()
    assert request.client_name.startswith("Phone")
    assert len(request.client_name) <= config.MAX_NAME_LENGTH


def test_blank_client_name_gets_a_default() -> None:
    request = protocol.parse_auth_message(dump(auth_payload(clientName="   ")))
    assert request.client_name == "Unknown device"


# --- commands ---------------------------------------------------------------
def test_valid_move_is_parsed() -> None:
    command = protocol.parse_command_message(dump({"v": 1, "type": "move", "dx": 5, "dy": -7}))
    assert command == protocol.MoveCommand(5, -7)


def test_move_limits_are_inclusive() -> None:
    limit = config.MAX_MOVE_DELTA
    command = protocol.parse_command_message(dump({"v": 1, "type": "move", "dx": limit, "dy": -limit}))
    assert command == protocol.MoveCommand(limit, -limit)
    with pytest.raises(protocol.ProtocolError):
        protocol.parse_command_message(dump({"v": 1, "type": "move", "dx": limit + 1, "dy": 0}))
    with pytest.raises(protocol.ProtocolError):
        protocol.parse_command_message(dump({"v": 1, "type": "move", "dx": 0, "dy": -limit - 1}))


@pytest.mark.parametrize("button", ["left", "right"])
def test_valid_click_is_parsed(button: str) -> None:
    command = protocol.parse_command_message(dump({"v": 1, "type": "click", "button": button}))
    assert command == protocol.ClickCommand(button)


def test_valid_scroll_is_parsed() -> None:
    command = protocol.parse_command_message(dump({"v": 1, "type": "scroll", "dx": 15, "dy": -120}))
    assert command == protocol.ScrollCommand(15, -120)


def test_scroll_limits_are_inclusive() -> None:
    limit = config.MAX_SCROLL_DELTA
    command = protocol.parse_command_message(dump({"v": 1, "type": "scroll", "dx": limit, "dy": -limit}))
    assert command == protocol.ScrollCommand(limit, -limit)
    with pytest.raises(protocol.ProtocolError):
        protocol.parse_command_message(dump({"v": 1, "type": "scroll", "dx": limit + 1, "dy": 0}))
    with pytest.raises(protocol.ProtocolError):
        protocol.parse_command_message(dump({"v": 1, "type": "scroll", "dx": 0, "dy": -limit - 1}))


def test_scroll_allows_more_than_the_move_limit() -> None:
    assert config.MAX_SCROLL_DELTA > config.MAX_MOVE_DELTA
    value = config.MAX_MOVE_DELTA + 1
    command = protocol.parse_command_message(dump({"v": 1, "type": "scroll", "dx": 0, "dy": value}))
    assert command == protocol.ScrollCommand(0, value)


@pytest.mark.parametrize("button", ["left", "right"])
@pytest.mark.parametrize("action", ["down", "up"])
def test_valid_button_is_parsed(button: str, action: str) -> None:
    command = protocol.parse_command_message(
        dump({"v": 1, "type": "button", "button": button, "action": action})
    )
    assert command == protocol.ButtonCommand(button, action)


def test_bye_is_parsed() -> None:
    assert isinstance(
        protocol.parse_command_message(dump({"v": 1, "type": "bye"})), protocol.ByeMessage
    )


@pytest.mark.parametrize(
    "payload",
    [
        {"v": 1, "type": "move", "dx": 1.5, "dy": 0},
        {"v": 1, "type": "move", "dx": 1.0, "dy": 0},
        {"v": 1, "type": "move", "dx": "5", "dy": 0},
        {"v": 1, "type": "move", "dx": True, "dy": 0},
        {"v": 1, "type": "move", "dx": None, "dy": 0},
        {"v": 1, "type": "move", "dx": 1},
        {"v": 1, "type": "move", "dx": 10**6, "dy": 0},
        {"v": 1, "type": "click", "button": "middle"},
        {"v": 1, "type": "click", "button": 1},
        {"v": 1, "type": "click"},
        {"v": 1, "type": "scroll", "dx": 1.5, "dy": 0},
        {"v": 1, "type": "scroll", "dx": 1.0, "dy": 0},
        {"v": 1, "type": "scroll", "dx": True, "dy": 0},
        {"v": 1, "type": "scroll", "dx": "5", "dy": 0},
        {"v": 1, "type": "scroll", "dx": 0},
        {"v": 1, "type": "scroll", "dx": 0, "dy": 10**6},
        {"v": 1, "type": "button", "button": "left"},
        {"v": 1, "type": "button", "action": "down"},
        {"v": 1, "type": "button", "button": "middle", "action": "down"},
        {"v": 1, "type": "button", "button": "left", "action": "toggle"},
        {"v": 1, "type": "button", "button": "left", "action": 1},
        {"v": 1, "type": "button", "button": 1, "action": "down"},
        {"v": 1, "type": "shell", "cmd": "echo hello"},
        {"v": 1},
        {"type": "move", "dx": 1, "dy": 1},
        {"v": True, "type": "move", "dx": 1, "dy": 1},
        {"v": 1, "type": 5},
    ],
)
def test_invalid_commands_are_rejected(payload: dict[str, Any]) -> None:
    with pytest.raises(protocol.ProtocolError) as error:
        protocol.parse_command_message(dump(payload))
    assert error.value.error_code == protocol.ERROR_BAD_MESSAGE
    assert error.value.close_code == protocol.CLOSE_PROTOCOL_ERROR


def test_wrong_protocol_version_has_its_own_error_code() -> None:
    with pytest.raises(protocol.ProtocolError) as error:
        protocol.parse_command_message(dump({"v": 2, "type": "move", "dx": 1, "dy": 1}))
    assert error.value.error_code == protocol.ERROR_UNSUPPORTED_VERSION


@pytest.mark.parametrize("raw", ["not json", "[]", '"text"', "42", "null", "[" * 500 + "]" * 500])
def test_non_object_json_is_rejected(raw: str) -> None:
    with pytest.raises(protocol.ProtocolError) as error:
        protocol.parse_command_message(raw)
    assert error.value.error_code == protocol.ERROR_BAD_MESSAGE


def test_binary_frames_are_rejected() -> None:
    with pytest.raises(protocol.ProtocolError) as error:
        protocol.parse_command_message(b'{"v":1,"type":"bye"}')
    assert error.value.error_code == protocol.ERROR_BAD_MESSAGE


def test_oversized_messages_are_rejected() -> None:
    with pytest.raises(protocol.ProtocolError) as error:
        protocol.parse_command_message("x" * (config.MAX_MESSAGE_BYTES + 1))
    assert error.value.error_code == protocol.ERROR_BAD_MESSAGE


# --- proofs and keys --------------------------------------------------------
def test_proof_matches_an_independent_calculation() -> None:
    expected = hmac.new(
        b"123456", b"LL1|client|pair|SERVERNONCE|CLIENTNONCE|DEVICE", hashlib.sha256
    ).hexdigest()
    actual = protocol.compute_proof(
        b"123456", protocol.ROLE_CLIENT, protocol.METHOD_PAIR, "SERVERNONCE", "CLIENTNONCE", "DEVICE"
    )
    assert actual == expected


def test_proofs_are_separated_by_role_and_method() -> None:
    args = (b"key", "SN", "CN", "DEVICE")
    client_pair = protocol.compute_proof(args[0], "client", "pair", *args[1:])
    host_pair = protocol.compute_proof(args[0], "host", "pair", *args[1:])
    client_resume = protocol.compute_proof(args[0], "client", "resume", *args[1:])
    assert len({client_pair, host_pair, client_resume}) == 3


def test_resume_key_matches_an_independent_calculation() -> None:
    expected = hmac.new(
        b"123456", b"LL1|resume-key|SN|CN|DEVICE", hashlib.sha256
    ).digest()
    actual = protocol.derive_resume_key("123456", "SN", "CN", "DEVICE")
    assert actual == expected
    assert len(actual) == 32


def test_proofs_match_is_exact() -> None:
    assert protocol.proofs_match("abc", "abc")
    assert not protocol.proofs_match("abc", "abd")
    assert not protocol.proofs_match("abc", "abcd")


def test_nonces_are_random_and_correctly_sized() -> None:
    first, second = protocol.generate_nonce(), protocol.generate_nonce()
    assert first != second
    assert len(base64.b64decode(first, validate=True)) == config.NONCE_BYTES


# --- outgoing messages ------------------------------------------------------
def test_builders_produce_the_documented_shapes() -> None:
    hello = json.loads(protocol.build_hello(VALID_NONCE, "MY-PC"))
    assert hello == {"v": 1, "type": "hello", "nonce": VALID_NONCE, "hostName": "MY-PC"}

    auth_ok = json.loads(protocol.build_auth_ok("session-1", VALID_PROOF, "pair", 43200))
    assert auth_ok == {
        "v": 1,
        "type": "authOk",
        "sessionId": "session-1",
        "method": "pair",
        "hostProof": VALID_PROOF,
        "resumeTtlSeconds": 43200,
    }

    error = json.loads(protocol.build_error("BUSY", "Another phone is connected."))
    assert error == {"v": 1, "type": "error", "code": "BUSY", "message": "Another phone is connected."}

    bye = json.loads(protocol.build_bye("host_shutdown"))
    assert bye == {"v": 1, "type": "bye", "reason": "host_shutdown"}