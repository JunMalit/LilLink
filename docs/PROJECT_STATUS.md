# Lil Link — PROJECT_STATUS

Last updated: 2026-12-15 (Batch 10: M4d ViewModel, lifecycle, permission flow, minimal screens)

## Purpose
Android phone as a wireless trackpad for a Windows 11 laptop over local Wi-Fi.
Portfolio-quality project. Retro vaporwave visual style. Renamed from VaporPad to
Lil Link; Android package com.lillink.app.

## Approved decisions
- targetSdk/compileSdk 37, minSdk 26 (declare + runtime-request
  ACCESS_LOCAL_NETWORK, version-guarded; Android 17+ only)
- Android Studio for Android, VS Code for host; wizard-generated Gradle/Kotlin/AGP
  versions are the pinned baseline
- Unencrypted ws:// + challenge-response; limitation accepted (6-digit code can be
  brute-forced offline from a sniffed handshake; defer PAKE/TLS). Consequence:
  android:usesCleartextTraffic="true" (app-wide). Compensating control: HostAddressValidator
  only accepts private IPv4 / loopback.
- Console host UI for v1; single Android module; SharedPreferences; system fonts
- android:allowBackup="false" so the resume key/deviceId are not backed up.
- BACKGROUND/SCREEN-OFF = "drop and resume": app closes the socket on ON_STOP
  and auto-resumes on ON_START with no code. No foreground service. Not
  auto-resumed if the user pressed Disconnect. No keep-screen-on by default.
  Rotation does NOT drop the connection. NO auto-connect on cold start: user taps Reconnect.
- WebSocket client: OkHttp 5.3.2. JSON: Android's built-in org.json. Test-only
  org.json:json 20250517.
- v1 hosts are literal IPv4 addresses only. Link-local and CGNAT (Tailscale) not accepted,
  matching the host.
- LilLinkClient uses plain listener callbacks (no coroutines). ViewModel exposes Compose
  state (mutableStateOf), not StateFlow (no coroutines dependency needed).
- Storage: single "last paired host" slot (TrustStore) + device id (DeviceIdentityStore) behind
  a KeyValueStorage interface; real implementation SharedPreferences ("lillink_prefs").
- Phone pings host every 10 s (OkHttp pingInterval); one 10 s deadline from connect() to authOk.
- UI for now: plain MaterialTheme (wizard ui/theme files unused until M3).

## Roadmap (user-requested)
- HOST UI v2 (later batch): replace the console with a "cute" designed window in the
  Lil Link style (host address, port, pairing code, connection status, recent
  activity). Preferred approach (needs user approval when started): Tkinter with custom
  drawing (no new dependency), PyInstaller --windowed, logs inside the window,
  optional bundled retro font, optional tray icon (one extra package).
  Rejected: reskinned console; PySide6 (~100 MB growth).
  Seams: PairingManager.on_code_changed callback, server/network separated from display.
- Android versions 1.1 (pause), 1.2 (themes), 1.3 (sensitivity/haptics) as in the plan.

## Architecture
- Host: Python 3.12 asyncio + websockets 15.0.1, SendInput via ctypes, flat layout in
  windows-host/, PyInstaller one-file console EXE "dist\Lil Link Host.exe" (build.bat).
- Host binds ONLY to 127.0.0.1 + private LAN IPv4 (never 0.0.0.0), rejects
  non-loopback/private peers, refuses handshake with an Origin header or path != /lillink.
  (server.py read by Claude in Batch 10: matches the Android client's assumptions; host refreshes
  a phone's trust window when its session ends.)
- Transport: ws://<LAN-IP>:8765/lillink, JSON text frames, max 1 KiB, "v":1.
- Host CLI: --port N (1024-65535), --dry-run, --verbose, --version.
- Host never executes arbitrary commands: only move and click exist.
- Android layering: network/ (pure protocol logic + OkHttp client), storage/ (interface-backed),
  connection/ (ConnectionController = pure orchestration; ConnectionViewModel = thin Android shell),
  ui/ (Compose screens, permission helper, messages), MainActivity (lifecycle observer).

## Protocol v1
AUTHORITATIVE SPEC: docs/PROTOCOL.md (frozen; test vectors in section 12). Verified against
protocol.py, config.py and server.py. Phone must NOT send bye before authOk. Android reads
resumeTtlSeconds from authOk. Pending optional doc edits (from Batch 9): section 8 phone
ping/deadline rows; section 3.2 clientName note.
Summary: hello -> auth(pair|resume, HMAC-SHA256 proof) -> authOk(hostProof) -> move/click.

## Pairing rules
6-digit code (secrets). Expires after 600 s with no authenticated client, then
regenerated. 5 failed attempts -> 30 s lockout + code rotated. Unknown device on
resume is NOT counted as a failure. Trusted devices: memory only, 12 h since last
seen (restarted when a session ends), max 5. Console shows the code as "123 456".

## Windows host files (LilLink/windows-host/) — ALL WRITTEN
requirements.txt, requirements-dev.txt, pytest.ini, config.py, protocol.py, pairing.py,
network_info.py, mouse_controller.py, server.py, main.py, test_client.py,
tests/test_protocol.py, tests/test_pairing.py, build.bat, README.md
Docs: docs/DEPENDENCIES.md (register), docs/PROTOCOL.md (contract)
Generated (not source): .venv/, build/, dist/, "Lil Link Host.spec", __pycache__/

## Android project (LilLink/android/)
Package root: app/src/main/java/com/lillink/app/. Versions: docs/DEPENDENCIES.md.
Manifest: INTERNET, ACCESS_LOCAL_NETWORK, usesCleartextTraffic=true, allowBackup=false.

network/: ProtocolConstants, ProtocolCrypto, ProtocolMessages, HostAddressValidator,
  ClientHandshake, ConnectionFailure, ConnectionState, LilLinkClient — USER TESTED (Batches 7-9);
  HostConnection (+LilLinkClientConnection adapter), MoveCoalescer — Batch 10
storage/: KeyValueStorage, SharedPreferencesStorage, DeviceIdentityStore, TrustStore(+TrustedHost) — Batch 9, user tested
connection/ (NEW, Batch 10): ConnectionUiState (SavedHost, InputError), ConnectionController,
  ConnectionViewModel
ui/ (Batch 10): UiMessages, LocalNetworkPermission, LilLinkApp, ConnectScreen, TestPadScreen
  (ui/theme from wizard unused)
MainActivity.kt — REPLACED in Batch 10 (lifecycle observer: ON_START -> onAppStarted if
  permission held; ON_STOP -> onAppStopped unless isChangingConfigurations).
Tests: 107 JVM tests written by Claude (+ wizard ExampleUnitTest). Batches 7-9 tests user-verified (76);
  Batch 10 adds MoveCoalescerTest 9, ConnectionControllerTest 19, UiMessagesTest 2 (+FakeHostConnection).

Batch 10 verification (Claude, sandbox): logic files compiled with kotlinc 2.2.10 -Werror and 107 tests
pass (stand-in JUnit). A test caught and fixed a stale "Reconnect" offer after trust expiry.
ConnectionViewModel, LocalNetworkPermission, LilLinkApp, ConnectScreen, TestPadScreen, MainActivity were
NOT compiled (no Android/Compose libs in sandbox); only a syntax check (no syntax errors). NOT yet built
with Gradle, NOT run on a phone, NOT run end-to-end with the real host.

Next: user runs Batch 10 Test 1 (gradlew testDebugUnitTest) and Test 2 (8-row end-to-end table with the real
host). Then fix whatever it finds. After that: M3 design system (theme tokens, LilLink* theme files,
reusable components), M5 gestures (scroll, right-click, sensitivity, replacing TestPadScreen),
M6 integration polish, Host UI v2, M7 packaging (signed? release R8 check).
Theme files prefixed LilLink*. Never send anything but auth before authOk.

## Test log
- Batch 2: python -m websockets interactive client crashed on Windows (tool bug,
  WinError 6); host behavior correct.
- Batch 3: USER REPORTED ALL PASSED (pytest, test_client all/lockout/square).
- Batch 4: USER REPORTED "tests passed" (build + exe; steps not itemized). Clean-PC
  (no Python) run NOT confirmed. Console-window-close (X) behavior unverified.
- Verified versions (user pip freeze): websockets 15.0.1, pytest 9.2.0,
  pyinstaller 6.22.3, pyinstaller-hooks-contrib 2026.11.
- Batch 5/6: USER REPORTED Android Studio setup, sync/build/run on real phone passed.
- Batch 7/8/9: USER REPORTED unit tests passed (14 / 59 / 76+example).
- Batch 9 (Claude sandbox): LilLinkClient integration run vs a stand-in host built on real protocol.py:
  16/16 checks (not the real server.py).
- Batch 10: Claude-side logic tests passed; user tests pending.

## Milestones
M0 env+skeleton (done) | M1 host core (verified) | M2 SendInput (verified) |
M3 design system | M4 Android networking + connect + resume (code complete: M4a-c user-verified,
M4d written, awaiting build + first end-to-end test) | M5 gestures | M6 integration |
M7 packaging (host exe built; Android pending)

## Known issues / limitations
IPv4 only; trust lost on host restart; unencrypted transport (app-wide cleartext opt-in;
LAN-only guard in code); console-window close handled best-effort; elevated windows/lock
screen block injection; unsigned exe may trigger SmartScreen; one-file exe has a few seconds
startup; host UI console-only until Host UI v2; wizard androidx versions are old (review
later); release R8 build untested with OkHttp; Android 17 cleartext/local-network behavior
unverified until the first on-phone test; HOST_NOT_VERIFIED shows a warning message only;
placeholder pad (no scroll/sensitivity); light theme only.

## Next recommended task
1. User: Batch 10 Test 1 + Test 2, report per-row results.
2. Then fix findings, then M3 (design system) and M5 (gestures).