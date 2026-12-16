# Lil Link — Dependency Register

Last updated: 2026-12-16

## Windows host (tested on Windows 11)

| Item | Version | Role | Installed by | Notes |
|---|---|---|---|---|
| Python | 3.12.x, 64-bit | Runtime | Manual (python.org) | Exact patch version not recorded. Run `py --version` to see it. |
| websockets | 15.0.1 | WebSocket server | pip (`requirements.txt`) | Verified with the unit tests and live test client. |
| pytest | 9.2.0 | Test runner | pip (`requirements-dev.txt`) | Development only. |
| pyinstaller | 6.22.3 | Builds the .exe | pip (`requirements-dev.txt`) | Development only. |
| pyinstaller-hooks-contrib | 2026.11 | PyInstaller hooks | pip (dependency of PyInstaller, pinned for repeatable builds) | Development only. |

Everything else the host uses (ctypes, asyncio, hmac, secrets, ipaddress, json, threading) is in
Python's standard library.

Windows system APIs called through ctypes (nothing to install): `user32.SendInput` (mouse input) and
`iphlpapi.IcmpSendEcho` (the ICMP keepalive). Neither needs administrator rights.

To refresh these numbers: activate the virtual environment, then run
`pip freeze | Select-String -Pattern "websockets|pytest|pyinstaller"`.

## Android (pinned Batch 6, from Android Studio 2026.2.3 wizard baseline)

| Item | Version | Source |
|---|---|---|
| Android Studio | 2026.2.3 | system install |
| Android Gradle Plugin | 9.5.3 | gradle/libs.versions.toml |
| Gradle wrapper | 9.6.0 | gradle/wrapper/gradle-wrapper.properties |
| Kotlin | 2.2.10 | gradle/libs.versions.toml |
| Compose BOM | 2026.02.01 | gradle/libs.versions.toml |
| androidx core-ktx | 1.10.1 | wizard baseline |
| androidx activity-compose | 1.8.0 | wizard baseline |
| androidx lifecycle (runtime-ktx, runtime-compose, viewmodel-compose) | 2.6.1 | wizard baseline |
| OkHttp | 5.3.2 | added Batch 6 (stable, 2025-11-18) |
| JUnit | 4.13.2 | wizard baseline |
| compileSdk / targetSdk / minSdk | 37 / 37 / 26 | app/build.gradle.kts |
| org.json:json (TEST ONLY, never in the APK) | 20250517 | added Batch 8, for JVM unit tests of JSON code; release verified to exist on GitHub, Gradle resolution confirmed by user's sync |

All Android dependencies are downloaded automatically by Gradle. Nothing is installed by hand.
Not yet reviewed: whether newer stable androidx versions are worth adopting.

### Android permissions (declared in AndroidManifest.xml; not libraries)

| Permission | Why |
|---|---|
| `INTERNET` | Open the WebSocket to the laptop. |
| `ACCESS_LOCAL_NETWORK` | Required to reach LAN devices on Android 17+; requested at runtime, version-guarded. |
| `WAKE_LOCK` | Required by `WifiLock.acquire()` in `WifiLatencyLock`, which holds a low-latency Wi-Fi lock only while connected. |

Also declared: `usesCleartextTraffic="true"` (the transport is plain `ws://`; see PROJECT_STATUS.md)
and `allowBackup="false"`.