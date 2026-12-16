# Lil Link Protocol v1

Status: v1, frozen for the M4 core (hello/auth/move/click). The `scroll` and `button`
messages were added in Batch 12a (section 3.8, 3.9) without changing `v`. Authoritative
contract between the Android app and the Windows host. Any change to a message, field, code or timing value must be made
here first, then in both implementations.

Key words MUST, MUST NOT, SHOULD and MAY are used in their usual RFC 2119 sense.

---

## 1. Transport

| Item | Value |
|---|---|
| Protocol | WebSocket (RFC 6455), unencrypted `ws://` |
| URL | `ws://<host-LAN-IPv4>:<port>/lillink` |
| Default port | 8765 (host option `--port`, 1024-65535) |
| Frames | JSON text frames only (UTF-8). Binary frames are a protocol error. |
| Max frame size | 1024 bytes (1 KiB) |
| Protocol version | `"v": 1` in every message |
| Address family | IPv4 only |

The Android client enables TCP_NODELAY on its TCP socket so small interactive
movement frames are not delayed by Nagle's algorithm. This does not change the
message format or the movement-rate limit.

Host restrictions:

- The host binds only to 127.0.0.1 and private LAN IPv4 addresses, never 0.0.0.0.
- The host rejects peers whose address is not loopback or private.
- The host refuses the WebSocket handshake if an `Origin` header is present
  (browser clients) or if the request path is not `/lillink`. The Android client
  MUST NOT send an `Origin` header.

Known limitation (accepted): the transport is not encrypted. The 6-digit pairing
code can be brute-forced offline by someone who captures a pairing handshake on
the same network. Mitigation (PAKE or TLS) is deferred.

---

## 2. Common message rules

- Every message is a JSON object with `"v"` (integer, must equal 1) and `"type"`
  (string).
- Field names are case-sensitive camelCase.
- Unknown fields in a message MAY be ignored by the receiver. Unknown `type`
  values, missing required fields, wrong field types, invalid JSON, or oversized
  frames are protocol errors (see section 8).
- Integers MUST be JSON integers. Floats and booleans are not accepted where an
  integer is required (`true` is not `1`, `3.0` is not `3`).
- The host never executes arbitrary commands. The only input messages that exist
  are `move`, `click`, `scroll` and `button`.

### Identifiers and encodings

| Name | Format |
|---|---|
| `deviceId` | Lowercase hyphenated UUID (e.g. `123e4567-e89b-12d3-a456-426614174000`), generated once by the phone and stored app-private. |
| `nonce`, `clientNonce` | Standard base64 (with padding) of 16 random bytes from a cryptographically secure generator. Used as the transmitted text string inside HMAC inputs, not decoded. |
| `proof`, `hostProof` | Lowercase hexadecimal HMAC-SHA256 output (64 characters). |
| Pairing code | 6 decimal digits. Shown by the host as `123 456`; the phone MUST strip all whitespace before use. |
| `sessionId` | Opaque string chosen by the host. |

---

## 3. Message reference

### 3.1 `hello` (host -> phone)

Sent by the host immediately after the WebSocket opens. It is the first frame the
phone receives.

```json
{"v":1,"type":"hello","nonce":"<base64 16 bytes>","hostName":"MY-LAPTOP"}
```

| Field | Type | Notes |
|---|---|---|
| `nonce` | string | The server nonce for this connection. |
| `hostName` | string | Display name for the UI. Untrusted text; display only. |

### 3.2 `auth` (phone -> host)

The phone's first message after `hello`.

```json
{"v":1,"type":"auth","method":"pair","deviceId":"<uuid>","clientNonce":"<base64>","clientName":"Pixel 8","proof":"<hex>"}
```

| Field | Type | Notes |
|---|---|---|
| `method` | `"pair"` or `"resume"` | `pair` = prove knowledge of the pairing code. `resume` = prove knowledge of the stored resume key. |
| `deviceId` | string | See section 2. |
| `clientNonce` | string | Fresh random value for this connection. |
| `clientName` | string | Display name for the host log. Untrusted. The host strips non-printable characters and truncates to 64 characters. |
| `proof` | string | See section 4. |

### 3.3 `authOk` (host -> phone)

```json
{"v":1,"type":"authOk","sessionId":"<opaque>","method":"pair","hostProof":"<hex>","resumeTtlSeconds":43200}
```

| Field | Type | Notes |
|---|---|---|
| `sessionId` | string | Opaque. |
| `method` | string | Echo of the method that succeeded. |
| `hostProof` | string | The host's proof. The phone MUST verify it (section 4). If verification fails, the phone MUST close the connection and show an authentication error. |
| `resumeTtlSeconds` | integer | How long (since last seen) the host will accept `resume` for this device. 43200 in v1. |

After a successful `pair`, both sides derive the resume key (section 4.3). The phone
stores it app-private and uses it for `resume`.

### 3.4 `error` (host -> phone)

```json
{"v":1,"type":"error","code":"AUTH_FAILED","message":"Authentication failed"}
```

`code` is one of the codes in section 7. `message` is human-readable, may change
between versions, and MUST NOT be parsed by the phone. Switch on `code` only.
After most errors the host closes the connection (section 7).

### 3.5 `bye` (either direction)

```json
{"v":1,"type":"bye","reason":"user_disconnect"}
```

`reason` is optional (string). The sender closes the WebSocket right after
sending. Reasons used in v1: `host_shutdown` (host -> phone, followed by close
code 1001), `user_disconnect` and `app_stopped` (phone -> host).

### 3.6 `move` (phone -> host, authenticated only)

```json
{"v":1,"type":"move","dx":12,"dy":-5}
```

| Field | Type | Constraints |
|---|---|---|
| `dx`, `dy` | integer | JSON integer (not float, not boolean). `abs(value) <= 1000`. Relative mouse movement in pixels. |

### 3.7 `click` (phone -> host, authenticated only)

```json
{"v":1,"type":"click","button":"left"}
```

| Field | Type | Constraints |
|---|---|---|
| `button` | string | `"left"` or `"right"`. |

### 3.8 `scroll` (phone -> host, authenticated only)

```json
{"v":1,"type":"scroll","dx":0,"dy":120}
```

| Field | Type | Constraints |
|---|---|---|
| `dx`, `dy` | integer | JSON integer (not float, not boolean). `abs(value) <= 1200`. |

- Units: 120 equals one mouse-wheel notch (Windows' `WHEEL_DELTA`). The phone MAY send finer
  values such as 15 for smooth scrolling; applications that support high-resolution scrolling
  use them.
- Sign: positive `dy` means the wheel rolled away from the user (the page scrolls up).
  Positive `dx` means scroll right. The host applies the values unchanged, so "natural
  scrolling" is a phone-side choice, never a protocol matter.
- Host: `SendInput` with `MOUSEEVENTF_WHEEL` (vertical) and `MOUSEEVENTF_HWHEEL`
  (horizontal). A zero axis is skipped, and a message with both axes 0 does nothing.
- The phone SHOULD coalesce scroll deltas (sum them) and send at most about 60 per second.

### 3.9 `button` (phone -> host, authenticated only)

```json
{"v":1,"type":"button","button":"left","action":"down"}
```

| Field | Type | Constraints |
|---|---|---|
| `button` | string | `"left"` or `"right"`. |
| `action` | string | `"down"` (press and hold) or `"up"` (release). |

Used for click-and-drag. The existing `click` message is unchanged and remains the way to
send a plain tap. Stuck-button safety rules (the host enforces them):

- The host tracks which buttons the phone holds, per session.
- A `down` for a button that is already held is ignored. An `up` for a button that is not
  held is ignored. Neither is an error.
- A `click` for a button that is currently held is ignored (it would corrupt the drag).
- Every held button is released when the session ends for any reason: `bye`, error, rate
  limit, timeout, replaced session, host shutdown, or a lost connection.
- A button held longer than 60 seconds (`config.MAX_BUTTON_HOLD_SECONDS`) is released by the
  host while the session continues.
- The phone MUST send `up` for every `down` it sent (on finger lift, cancel, or app stop).

Move, click, scroll and button messages produce no reply on success.

---

## 4. Authentication

### 4.1 Sequence

```
Phone                                         Host
  |------ WebSocket upgrade /lillink ------->|   (no Origin header)
  |<----------- hello {nonce} ---------------|
  |-- auth {method, deviceId, clientNonce,   |
  |         clientName, proof} ------------->|
  |                                          |   host verifies proof
  |<-- authOk {sessionId, hostProof, ...} ---|   or error + close 4001
  |   phone verifies hostProof               |
  |============ move / click ===============>|
```

The phone MUST NOT send any message other than `auth` before it has received and
verified `authOk`. To abandon a connection before `authOk`, close the socket
(code 1000) without sending `bye`: the host treats any pre-auth message other
than `auth` as `BAD_MESSAGE`.

### 4.2 Proof computation

```
proof = lowercase_hex( HMAC-SHA256( key, message ) )
message = "LL1|<role>|<method>|<serverNonce>|<clientNonce>|<deviceId>"
```

- `<role>` is `client` for the phone's `proof` and `host` for the host's `hostProof`.
- `<method>` is `pair` or `resume`.
- `<serverNonce>` is the `nonce` from `hello`; `<clientNonce>` is from `auth`;
  both exactly as transmitted (the base64 text).
- `<deviceId>` is the lowercase UUID string from `auth`.
- `key` for `pair`: the 6-digit pairing code as UTF-8 bytes (spaces removed).
- `key` for `resume`: the 32-byte resume key.
- The separator is a literal `|`. The message is encoded as UTF-8.
- Proof comparison on the host uses a constant-time comparison.

### 4.3 Resume key derivation

After a successful `pair`, both sides compute:

```
resumeKey = HMAC-SHA256( key = pairing code (UTF-8),
                         message = "LL1|resume-key|<serverNonce>|<clientNonce>|<deviceId>" )
```

The result is 32 raw bytes. It is never transmitted. The phone stores it
app-private (SharedPreferences in v1). The host keeps it in memory only.

### 4.4 Trust lifetime

- The host remembers trusted devices in memory only: at most 5, each valid for
  12 hours since last seen. Restarting the host forgets all of them.
- A `resume` from an unknown or expired device gets `RESUME_REJECTED`. The phone
  then discards its stored resume key and asks the user for the pairing code.
  This case is NOT counted as a failed attempt for lockout purposes.

---

## 5. Pairing code rules (host side)

- 6 digits from a cryptographically secure generator.
- Expires after 600 s with no authenticated client, then is regenerated (checked
  every 5 s and on each auth attempt).
- 5 failed `pair`/`resume` proofs trigger a 30 s lockout and a code rotation.
  During lockout the host answers `RATE_LIMITED` and closes with 4004.
- The code, proofs and keys are never logged.

---

## 6. Session management

- One active session at a time.
- A valid `resume` from the same `deviceId` replaces a stale active session; the
  old connection is closed with 4003.
- Any other connection while a session is active receives `BUSY` and is closed
  with 4003.
- At most 4 simultaneous unauthenticated connections; extras are refused.
- Auth must complete within 10 s of the connection opening, otherwise
  `AUTH_TIMEOUT` and close 4001.
- The host accepts at most 240 messages per second per session. Exceeding this is
  a protocol/rate violation and the session is closed.
- The 240 messages per second limit covers every message type together (move, click, scroll
  and button).
- The phone SHOULD coalesce movement (sum `dx`/`dy`; keep each value within +/-1000) and
  SHOULD stay well under the host's limit of 240 messages per second. The Android app polls
  for new movement at about 120 Hz and sends only when at least one whole pixel has built
  up, so its rate follows the touch sample rate (typically 60 to 120 messages per second
  while dragging). Clicks and other messages count toward the same limit.

### Background behavior ("drop and resume")

- The Android app closes the socket (sending `bye` with reason `app_stopped`,
  then close 1000) when the activity stops (minimize or screen off).
- On return to foreground, the app reconnects with `method:"resume"` and needs no
  code, unless the user pressed Disconnect, in which case it does not reconnect
  automatically.
- There is no automatic reconnect on connection loss. Only resume-on-foreground
  exists in v1.

---

## 7. Errors and close codes

### 7.1 Error codes (`error.code`)

| Code | Meaning | Host closes with |
|---|---|---|
| `AUTH_FAILED` | Proof did not verify. | 4001 |
| `RESUME_REJECTED` | Resume for an unknown or expired device; ask the user for the code. | 4001 |
| `AUTH_TIMEOUT` | Auth not completed within 10 s. | 4001 |
| `BAD_MESSAGE` | Invalid JSON, wrong types, unknown `type`, bad values, message before auth, oversized or binary frame. | 4002 |
| `UNSUPPORTED_VERSION` | `v` is not 1. | 4002 |
| `BUSY` | Another session is active. | 4003 |
| `RATE_LIMITED` | Lockout in effect or message rate exceeded. | 4004 |

### 7.2 WebSocket close codes

| Code | Meaning |
|---|---|
| 1000 | Normal closure |
| 1001 | Host shutting down (preceded by `bye` with `reason:"host_shutdown"`) |
| 1011 | Keepalive timeout |
| 4001 | Authentication failed, timed out or rejected |
| 4002 | Protocol error |
| 4003 | Busy, or session replaced by a newer one |
| 4004 | Rate limited or locked out |

### 7.3 Suggested Android reaction

| Event | Phone behavior |
|---|---|
| `AUTH_FAILED` | Show "wrong code", return to code entry. |
| `RESUME_REJECTED` | Delete stored resume key, show code entry. |
| `BUSY` | Show "host is in use by another device". |
| `RATE_LIMITED` | Show "too many attempts, wait 30 seconds". |
| `UNSUPPORTED_VERSION` / `BAD_MESSAGE` | Show a generic error (indicates a bug or version mismatch). |
| 1001 or bye `host_shutdown` | Show "host closed", go to disconnected state. |
| 1011 or network failure | Go to disconnected state. No auto-reconnect. |
| `hostProof` mismatch | Close, show "could not verify the host". |

---

## 8. Heartbeat and timeouts

| Item | Value |
|---|---|
| Heartbeat mechanism | WebSocket protocol-level ping/pong. No application-level heartbeat message exists. |
| Host ping interval | 5 s |
| Host ICMP keepalive | Every 1 s while a session is active, the host sends an ICMP echo ("ping") to the phone's IPv4 address. This is a latency workaround outside the WebSocket protocol: it keeps the Wi-Fi path from dozing between mouse moves. Replies are ignored and need not arrive. The phone does nothing for it. (`config.ICMP_KEEPALIVE_INTERVAL_SECONDS`) |
| Host extra WebSocket ping | Not used in v1: `config.KEEPALIVE_INTERVAL_SECONDS` is 0 (disabled). |
| Pong timeout | 10 s, then the host closes with 1011 |
| Phone connect timeout | 5 s |
| Auth deadline | 10 s from connection open |
| Phone ping interval | 10 s (the phone's WebSocket library pings the host; a missing pong fails the connection) |
| Phone overall deadline | 10 s from starting to connect until `authOk` is verified (covers opening the socket and authenticating) |

The phone's WebSocket library answers host pings automatically. The phone MAY
also send its own pings; the host does not require them.

---

## 9. Validation summary (host)

The host rejects with `BAD_MESSAGE` (close 4002) any frame that: exceeds 1 KiB, is
binary, is not valid JSON, is not a JSON object, lacks `v`/`type`, has an unknown
`type`, has missing or wrongly typed fields, has `dx`/`dy` that are not integers
or exceed the limit for their type (+/-1000 for `move`, +/-1200 for `scroll`), has a `button`
other than `left`/`right`, has a `button` message `action` other than `down`/`up`, or arrives
before the connection is authenticated.

---

## 10. Example exchange (values shortened)

```
H->P  {"v":1,"type":"hello","nonce":"q1w2e3r4t5y6u7i8o9p0aA==","hostName":"MY-LAPTOP"}
P->H  {"v":1,"type":"auth","method":"pair","deviceId":"123e4567-e89b-12d3-a456-426614174000",
       "clientNonce":"Zm9vYmFyYmF6cXV4MTIzNA==","clientName":"Pixel 8","proof":"3f9a...c1"}
H->P  {"v":1,"type":"authOk","sessionId":"s-91c2","method":"pair","hostProof":"b07e...42","resumeTtlSeconds":43200}
P->H  {"v":1,"type":"move","dx":8,"dy":-3}
P->H  {"v":1,"type":"click","button":"left"}
P->H  {"v":1,"type":"scroll","dx":0,"dy":-120}
P->H  {"v":1,"type":"button","button":"left","action":"down"}
P->H  {"v":1,"type":"move","dx":20,"dy":4}
P->H  {"v":1,"type":"button","button":"left","action":"up"}
P->H  {"v":1,"type":"bye","reason":"app_stopped"}   then close 1000
```

Resume failure:

```
H->P  {"v":1,"type":"error","code":"RESUME_REJECTED","message":"Unknown device"}   then close 4001
```

---

## 11. Versioning and change control

- `v` is the protocol major version. v1 is frozen as of this document.
- Backward-compatible additions (new optional fields, new message types the other
  side may ignore) do not change `v`, but MUST be documented here before use.
- There is no capability negotiation. An older host receiving `scroll` or `button` answers
  `BAD_MESSAGE` and closes the session, so the host program must be rebuilt (`build.bat`)
  and the host and phone updated together.
- Additions since the freeze: `scroll` and `button` (Batch 12a).
- Breaking changes require `v: 2` and `UNSUPPORTED_VERSION` handling on both sides.
- Reference implementations: host `windows-host/protocol.py` and
  `windows-host/test_client.py` (independent re-implementation used for testing).
  Android will live under `android/app/src/main/java/com/lillink/app/network/`.
- Test vectors for unit-testing either implementation are in section 12.


---

## 12. Test vectors

Generated by running the host's `compute_proof` and `derive_resume_key`
(windows-host/protocol.py) with the fixed inputs below. Any implementation
must reproduce these values exactly.

Inputs:

| Name | Value |
|---|---|
| pairing code | `123456` |
| deviceId | `123e4567-e89b-12d3-a456-426614174000` |

Vector A: pairing (`method: "pair"`)

| Name | Value |
|---|---|
| serverNonce (bytes 0..15) | `AAECAwQFBgcICQoLDA0ODw==` |
| clientNonce (bytes 16..31) | `EBESExQVFhcYGRobHB0eHw==` |
| client proof | `2521eeed25b9b2e9ad8a9b10eda6db41e05375496de850fc21a2847ed7323caa` |
| host proof | `8e90773a81de437bb45043fece5f69973b629109dd21336e107151b1e9f32f5f` |
| resumeKey (hex, 32 bytes) | `f0fa599403dad590992aba06e9ba68b64d70432da08116ae0b438c078b1a5d89` |

Vector B: resume (`method: "resume"`, key = the resumeKey from vector A)

| Name | Value |
|---|---|
| serverNonce (bytes 32..47) | `ICEiIyQlJicoKSorLC0uLw==` |
| clientNonce (bytes 48..63) | `MDEyMzQ1Njc4OTo7PD0+Pw==` |
| client proof | `c935262e3accdcc2c1c9bfe811e768e616e9acb7caf2db7b97041b777ea2f1be` |
| host proof | `eca5796d529a3c8a5c32cc42d1dc551b156abfbbfd74eea7156b39bc78b5df8e` |

For vector B, the HMAC key is the 32 raw bytes of the resumeKey, not its hex text.