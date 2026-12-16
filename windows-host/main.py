"""Lil Link Host: entry point.

Run from the windows-host folder:
    python main.py             normal use
    python main.py --dry-run   log actions instead of moving the real mouse
"""

from __future__ import annotations

import argparse
import asyncio
import errno
import logging
import signal
import socket
import sys
from typing import Final

import config
import network_info
from mouse_controller import MouseControllerError, create_mouse_controller
from pairing import PairingManager, format_code_for_display
from server import LilLinkServer

logger = logging.getLogger("lillink.main")

LOOPBACK_ADDRESS: Final[str] = "127.0.0.1"
# How often the pairing code is checked for idle expiry.
EXPIRY_CHECK_INTERVAL_SECONDS: Final[float] = 5.0


# --- Command line -----------------------------------------------------------
def _port_number(value: str) -> int:
    try:
        port = int(value)
    except ValueError:
        raise argparse.ArgumentTypeError("port must be a whole number") from None
    if not 1024 <= port <= 65535:
        raise argparse.ArgumentTypeError("port must be between 1024 and 65535")
    return port


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="Lil Link Host",
        description="Lets the Lil Link Android app control this PC's mouse over your local Wi-Fi.",
    )
    parser.add_argument(
        "--port",
        type=_port_number,
        default=config.DEFAULT_PORT,
        help=f"TCP port to listen on (default: {config.DEFAULT_PORT})",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="do not move the real mouse; log the actions instead (for testing)",
    )
    parser.add_argument("--verbose", action="store_true", help="show debug messages")
    parser.add_argument(
        "--stats",
        action="store_true",
        help="print movement timing statistics once per second (for diagnosing stutter)",
    )
    parser.add_argument(
        "--version", action="version", version=f"{config.APP_NAME} {config.APP_VERSION}"
    )
    return parser


# --- Console and logging ----------------------------------------------------
def _configure_console() -> None:
    """Make the console tolerant of unusual characters (e.g. in device names)."""
    for stream in (sys.stdout, sys.stderr):
        reconfigure = getattr(stream, "reconfigure", None)
        if reconfigure is not None:
            reconfigure(errors="replace")

    if sys.platform == "win32":
        try:
            import ctypes

            ctypes.windll.kernel32.SetConsoleTitleW(config.APP_NAME)
        except (OSError, AttributeError):
            pass  # cosmetic only


def _configure_logging(verbose: bool) -> None:
    logging.basicConfig(
        level=logging.DEBUG if verbose else logging.INFO,
        format="%(asctime)s %(levelname)-7s %(message)s",
        datefmt="%H:%M:%S",
    )
    # The websockets library is noisy at INFO level; our own messages cover it.
    logging.getLogger("websockets").setLevel(logging.INFO if verbose else logging.WARNING)


def _announce_new_code(code: str) -> None:
    """Called by PairingManager whenever the pairing code changes."""
    print()
    print(f"  NEW PAIRING CODE: {format_code_for_display(code)}")
    print()


def _print_banner(
    addresses: list[str], port: int, pairing: PairingManager, dry_run: bool
) -> None:
    rule = "=" * 62
    print(rule)
    print(f"  {config.APP_NAME} {config.APP_VERSION}")
    print(rule)
    if dry_run:
        print("  DRY RUN: the real mouse will NOT be moved.")
        print()
    if addresses:
        print("  Enter these in the Lil Link app on your phone:")
        print()
        for address in addresses:
            print(f"    Host address : {address}")
    else:
        print("  WARNING: no private network address was found.")
        print("  Connect this PC to Wi-Fi or Ethernet, then restart the host.")
        print("  Only this PC can connect right now (for testing).")
        print()
    print(f"    Port         : {port}")
    print(f"    Pairing code : {format_code_for_display(pairing.code)}   (type the digits only)")
    print()
    minutes = int(config.PAIRING_CODE_IDLE_TTL_SECONDS // 60)
    print(f"  The code changes after {minutes} minutes with no phone connected.")
    print("  Your phone must be on the same Wi-Fi network as this PC.")
    print("  If it cannot connect, allow this program through Windows Firewall")
    print("  for PRIVATE networks, and make sure your Wi-Fi is set to Private.")
    print()
    print("  Press Ctrl+C to quit.")
    print(rule)
    print()


def _describe_start_failure(exc: OSError, port: int) -> str:
    if exc.errno in (errno.EADDRINUSE, 10048):
        return (
            f"Port {port} is already in use. Another copy of Lil Link Host may be "
            f"running. Close it, or start this one with --port <number>."
        )
    if exc.errno in (errno.EACCES, 10013):
        return (
            f"Windows refused access to port {port}. Try a different port "
            f"with --port <number>."
        )
    return f"Could not start the server: {exc}"


def _safe_host_name() -> str:
    name = "".join(ch for ch in socket.gethostname() if ch.isprintable()).strip()
    return name[: config.MAX_NAME_LENGTH] or "Windows PC"


# --- Run loop ---------------------------------------------------------------
async def _watch_code_expiry(pairing: PairingManager) -> None:
    while True:
        await asyncio.sleep(EXPIRY_CHECK_INTERVAL_SECONDS)
        pairing.refresh_if_expired()  # announces the new code if it rotated


def _install_shutdown_handler(loop: asyncio.AbstractEventLoop, stop_event: asyncio.Event) -> None:
    """Best effort: also stop cleanly on Ctrl+Break / console window close.

    Ctrl+C is handled by asyncio.run() itself. SIGBREAK exists only on Windows.
    """
    sigbreak = getattr(signal, "SIGBREAK", None)
    if sigbreak is None:
        return

    def _on_signal(signum: int, frame: object) -> None:
        loop.call_soon_threadsafe(stop_event.set)

    try:
        signal.signal(sigbreak, _on_signal)
    except (ValueError, OSError):
        logger.debug("Could not install the SIGBREAK handler.")


async def _run(args: argparse.Namespace) -> int:
    private_addresses = network_info.get_private_ipv4_addresses()
    bind_addresses = [LOOPBACK_ADDRESS, *private_addresses]

    try:
        mouse = create_mouse_controller(dry_run=args.dry_run)
    except MouseControllerError as exc:
        print(f"ERROR: {exc}")
        return 1

    pairing = PairingManager()
    pairing.on_code_changed = _announce_new_code

    server = LilLinkServer(
        pairing, mouse, bind_addresses, args.port, _safe_host_name(), show_stats=args.stats
    )
    try:
        await server.start()
    except OSError as exc:
        print(f"ERROR: {_describe_start_failure(exc, args.port)}")
        return 1

    shown_addresses = list(private_addresses)
    if args.dry_run or not private_addresses:
        shown_addresses.append(f"{LOOPBACK_ADDRESS}  (this PC only, for testing)")
    _print_banner(shown_addresses, args.port, pairing, args.dry_run)

    stop_event = asyncio.Event()
    _install_shutdown_handler(asyncio.get_running_loop(), stop_event)
    watcher = asyncio.create_task(_watch_code_expiry(pairing))
    try:
        await stop_event.wait()
    finally:
        watcher.cancel()
        print("Shutting down...")
        await server.stop()
    print("Lil Link Host stopped.")
    return 0


def _pause_if_packaged() -> None:
    """Keep the console open after an error when running as a packaged .exe."""
    if getattr(sys, "frozen", False) and sys.stdin is not None and sys.stdin.isatty():
        try:
            input("Press Enter to close this window...")
        except (EOFError, KeyboardInterrupt):
            pass


def main() -> int:
    args = _build_parser().parse_args()
    _configure_console()
    _configure_logging(args.verbose)
    try:
        exit_code = asyncio.run(_run(args))
    except KeyboardInterrupt:
        # asyncio.run() cancels the main task on Ctrl+C; cleanup in _run has
        # already completed by the time we get here.
        print("Lil Link Host stopped.")
        return 0
    if exit_code != 0:
        _pause_if_packaged()
    return exit_code


if __name__ == "__main__":
    sys.exit(main())