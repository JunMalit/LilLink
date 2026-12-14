# Lil Link — Dependency Register

Last updated: 2026-12-14

## Windows host (tested on Windows 11)

| Item | Version | Role | Installed by | Notes |
|---|---|---|---|---|
| Python | 3.12.x, 64-bit | Runtime | Manual (python.org) | Exact patch version not recorded. Run `py --version` to see it. |
| websockets | 15.0.1 | WebSocket server | pip (`requirements.txt`) | Verified with the unit tests and live test client. |
| pytest | 9.2.0 | Test runner | pip (`requirements-dev.txt`) | Development only. |
| pyinstaller | 6.22.3 | Builds the .exe | pip (`requirements-dev.txt`) | Development only. |
| pyinstaller-hooks-contrib | 2026.11 | PyInstaller hooks | pip (dependency of PyInstaller, pinned for repeatable builds) | Development only. |

Everything else the host uses (ctypes, asyncio, hmac, secrets, ipaddress, json) is in Python's standard library.

To refresh these numbers: activate the virtual environment, then run
`pip freeze | Select-String -Pattern "websockets|pytest|pyinstaller"`.

## Android app (not yet created)

| Item | Version | Source | Status |
|---|---|---|---|
| Android Studio | Current stable | Manual (developer.android.com/studio) | To be installed. Must support AGP 9.1.1 or newer for API 37. |
| Android SDK Platform | 37 | Studio SDK Manager | To be installed |
| Android Gradle Plugin | From the new-project wizard (at least 9.1.1) | Gradle | To be pinned from the generated libs.versions.toml |
| Gradle | From the wizard (AGP 9.2 needs at least 9.4.1) | Gradle wrapper | To be pinned from the generated wrapper |
| Kotlin | From the wizard | Gradle | To be pinned |
| Compose BOM (stable) | To be confirmed | Gradle | Compose libraries 1.13.1, Material 3 1.5.0 as of 2026-12-02 |
| OkHttp | 5.x | Gradle | Last verified entry 5.3.1; confirm when writing Gradle files |

Rule: Gradle downloads all Android libraries automatically. None are downloaded by hand.