# Lil Link Host

The Windows half of **Lil Link**, a personal remote mouse. This program runs on
your Windows 11 laptop and lets the Lil Link Android app on your phone move the
cursor and click, over your local Wi-Fi. No cloud service or account is involved.

It can do exactly two things to your PC: **move the cursor** and **left/right
click**. It cannot type, run programs, or execute commands.

## Requirements

| To... | You need |
|---|---|
| Run the packaged `Lil Link Host.exe` | A 64-bit Windows 10/11 PC. **No Python required.** |
| Run from source / build the exe | Windows 11, Python 3.12 (64-bit) from python.org |
| Use it | A phone on the **same Wi-Fi network** as the PC |

## Quick start (development, from source)

Open the VS Code terminal (PowerShell) in the `windows-host` folder.

```powershell
# One time only: create a private Python environment and install packages
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
pip install -r requirements-dev.txt

# Every time: activate the environment (the prompt then starts with "(.venv)")
.\.venv\Scripts\Activate.ps1
python main.py
```

If PowerShell refuses to activate the environment with an "execution policy"
error, run `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned` once and retry.

`requirements.txt` lists what the host needs to run. `requirements-dev.txt`
adds the test runner and PyInstaller.

## Using it

1. Start the host. A banner shows your PC's **host address**, the **port**
   (8765 by default) and a **pairing code**.
2. In the Lil Link app, enter the host address and the pairing code (digits only).
3. The first connection uses the code. After that, the phone can **resume**
   without the code, for example after you minimize the app to answer a text
   and come back. This works for 12 hours after the phone was last connected,
   or until you restart the host.
4. Only one phone can be connected at a time.

The pairing code changes automatically after 10 minutes with no phone
connected, and after 5 wrong attempts (which also locks out new attempts for
30 seconds). A new code is printed on screen whenever it changes.

Quit with **Ctrl+C**. The phone is told the host is shutting down.

### Command-line options

| Option | Meaning |
|---|---|
| `--port 9000` | Listen on a different port (1024-65535). Default is 8765. |
| `--dry-run` | Do not move the real mouse; log the actions instead. For testing. |
| `--verbose` | Show debug messages. |
| `--stats` | Diagnostics for pointer stutter: print movement timing statistics once per second. Not needed for normal use. |
| `--version` | Print the version and exit. |

With the packaged program, pass them the same way:
`& ".\dist\Lil Link Host.exe" --dry-run`

### Network keepalive (ICMP ping)

While a phone is connected, the host sends the phone an ICMP echo request (a
"ping") once per second. This is the same traffic `ping -t <phone address>`
produces. Without it, pointer movement sometimes arrived in late bursts, which
looked like stutter. The most likely cause is the Wi-Fi link going into power
saving between mouse moves, but that was never measured; it is a workaround
that was verified by effect only.

- It needs no administrator rights and no extra packages (it uses the Windows
  `IcmpSendEcho` function).
- Replies are ignored. If the phone or router blocks ping, nothing breaks.
- It stops when the phone disconnects.
- To turn it off, set `ICMP_KEEPALIVE_INTERVAL_SECONDS` to `0.0` in `config.py`.
- `config.py` also has `KEEPALIVE_INTERVAL_SECONDS`, an earlier attempt that
  sent extra WebSocket pings. It is disabled (`0.0`) and kept only for
  experiments.

## Testing

`test_client.py` plays the part of the phone, so the host can be tested without
the Android app.

**Unit tests** (no network needed):

```powershell
pytest
```

**Live tests** use two terminals, both in `windows-host` with the environment active.

Terminal 1 (the host):

```powershell
python main.py --dry-run
```

Terminal 2, using the 6 digits from the banner without the space:

```powershell
python test_client.py all --code 123456
```

Expected result: only `PASS` lines and `RESULT: all N checks passed.`
Warnings in terminal 1 are normal, because the tests send bad messages on
purpose.

Two more scenarios are run separately:

| Command | What it does |
|---|---|
| `python test_client.py lockout --code 123456` | Sends wrong codes until locked out. **Changes the host's code**: read the new one from the host console and wait 30 seconds before testing again. |
| `python test_client.py square --code 123456` | Moves your **real cursor** in a square. Start the host *without* `--dry-run`. |

Run `python test_client.py --help` for every scenario. If the host uses a
different port, add `--uri ws://127.0.0.1:9000/lillink`.

## Building `Lil Link Host.exe`

From the `windows-host` folder:

```powershell
.\build.bat
```

This takes 1 to 3 minutes and finishes with `BUILD SUCCEEDED`. The program is
created at:

```
windows-host\dist\Lil Link Host.exe
```

The `build` folder and `Lil Link Host.spec` file are by-products and can be
deleted at any time. The `dist` folder is where your program is.

Run it:

```powershell
& ".\dist\Lil Link Host.exe"
```

You can also double-click it in File Explorer. The exe can be copied anywhere,
including to another PC; it needs nothing else installed. It takes a few
seconds to start because it unpacks itself first.

Rebuild after changing any `.py` file (the ICMP keepalive and the other recent
changes are only in the exe after a rebuild). Build only on Windows, from a
working virtual environment.

## Windows Firewall and network setup

On first run Windows may ask whether to allow the program on your network.
**Allow it on Private networks.** The packaged exe and `python.exe` are
treated as two different programs, so each asks separately.

If your phone cannot connect:

1. **Same network.** The phone must be on the same Wi-Fi as the PC. Guest
   networks and "AP isolation" / "client isolation" router settings block
   phone-to-PC connections.
2. **Private network profile.** Windows blocks incoming connections on networks
   marked *Public*. Check: Settings > Network & internet > Wi-Fi > your network >
   *Network profile type* > **Private network**.
3. **Firewall rule.** Settings > Privacy & security > Windows Security >
   Firewall & network protection > *Allow an app through firewall*. Make sure
   the program is ticked under **Private**.
4. **Correct address.** Use the *Host address* the banner shows. If several
   are listed, try the first. Virtual adapters (WSL, VPN, Hyper-V) can appear
   as extras. The address may change if your router hands out a new one, so
   check the banner each time.
5. **VPN.** Some VPNs reroute local traffic. Try with the VPN off.

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| `Port 8765 is already in use` | Another copy of the host is running. Close it, or use `--port 9000`. |
| `Could not control the mouse` in the log | Windows is blocking input: the lock screen or a UAC prompt is showing, or the target window runs as administrator. Normal windows are unaffected. |
| Pairing says "incorrect code" | The code may have changed. Read the newest one in the console. |
| Host says "locked out" | Too many wrong attempts. Wait 30 seconds and use the **new** code. |
| Pointer moves in jerky bursts | Make sure the host is a build that includes the ICMP keepalive (see above) and that `ICMP_KEEPALIVE_INTERVAL_SECONDS` is not `0.0`. |
| Pointer speed feels different from a trackpad | Windows applies its pointer acceleration ("Enhance pointer precision") to these movements. Sensitivity will be adjusted in the app, not the host. |
| Closed the console window with the X | The phone notices within about 15 seconds. Use Ctrl+C for a clean goodbye. |
| `build.bat` fails | Send the first error message and the warnings file in `build\Lil Link Host\`. |

## Security notes

- The host listens only on your private LAN addresses and on this PC itself,
  never on all network interfaces. Connections from non-private addresses and
  from web browsers are refused.
- Every phone must prove it knows the pairing code with a challenge-response
  handshake; the code itself is never sent over the network.
- After authentication, only validated `move` and `click` messages are
  accepted. Anything else disconnects the phone.
- **Limitations, by design for a personal tool on a home network:** the
  connection is not encrypted, and a 6-digit code could be guessed offline by
  someone who captured the handshake on your Wi-Fi. Do not use this on a
  network you do not trust.
- Trusted-phone records exist only in memory. Restarting the host forgets all
  phones.
- Anyone holding your unlocked phone with the app can control your PC while
  trusted.

## Files

| File | Purpose |
|---|---|
| `main.py` | Entry point: options, startup banner, shutdown. |
| `server.py` | WebSocket server, handshake, sessions, heartbeat. |
| `protocol.py` | Message formats, strict validation, HMAC proofs. |
| `pairing.py` | Pairing code, lockout, trusted phones. |
| `mouse_controller.py` | Moves and clicks the mouse (Windows `SendInput`). |
| `network_info.py` | Finds your LAN address; allows only local peers. |
| `icmp_keepalive.py` | Pings the connected phone once a second (latency workaround). |
| `cadence_stats.py` | Movement timing statistics for `--stats`. |
| `config.py` | Ports, timeouts, and limits. |
| `test_client.py` | Pretends to be the phone, for live testing. |
| `tests/` | Unit tests (run with `pytest`). |
| `build.bat` | Builds `Lil Link Host.exe`. |
| `requirements.txt`, `requirements-dev.txt` | Packages to install. |

The wire protocol is specified in `docs/PROTOCOL.md` at the project root.

## Known limitations

- IPv4 only.
- The unsigned `.exe` may trigger a Windows SmartScreen warning ("Windows
  protected your PC"; choose *More info > Run anyway*) and, occasionally, a
  false positive from antivirus software, a common issue with single-file
  PyInstaller programs.
- The ICMP keepalive's effect was verified by trying it, not by measurement.
- Console interface only for now; a designed window is planned.