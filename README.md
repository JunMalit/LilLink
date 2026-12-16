# Lil Link

Turn an Android phone into a wireless trackpad for a Windows 11 laptop over your
local Wi-Fi. No cloud, no account, no typing of commands: pair once with a
6-digit code, then drag on the phone to move the pointer and tap to click.

**Status:** in development. Connecting, pairing, resuming and basic pointer
control work on a real phone. The visual design and the full gesture set
(scroll, right-click gesture, drag) are still to come.

## How it works

```
Android app (Kotlin, Jetpack Compose)  --  ws://<laptop-ip>:8765/lillink  -->  Windows host (Python)
    touch  ->  move / click messages                                          SendInput -> real cursor
```

- **Protocol:** JSON over WebSocket with a challenge-response handshake (HMAC-SHA256).
  The host can only move the cursor and click; it never runs commands.
  Full specification: [`docs/PROTOCOL.md`](docs/PROTOCOL.md).
- **Android app:** `android/` (Kotlin, Jetpack Compose, OkHttp).
- **Windows host:** `windows-host/` (Python 3.12, `websockets`, Win32 `SendInput`).
  See [`windows-host/README.md`](windows-host/README.md) for setup, testing and building the `.exe`.

## Security

Designed for a personal tool on a trusted home network. The connection is not
encrypted, and a 6-digit pairing code could be guessed offline by someone who
captured the handshake on the same Wi-Fi. The host accepts only private-network
and loopback peers and refuses browser connections. Details are in the host
README and the protocol document.

## Project documents

| File | Contents |
|---|---|
| `docs/PROTOCOL.md` | The authoritative message and timing contract. |
| `docs/PROJECT_STATUS.md` | Current architecture, progress, known issues, next steps. |
| `docs/DEPENDENCIES.md` | Pinned versions of everything the project depends on. |
| `docs/GLOBAL_RULES.md` | Development rules for working on this project. |