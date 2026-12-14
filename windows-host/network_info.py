"""Local network helpers for Lil Link Host.

Only IPv4 is supported. Addresses are filtered so the host is only ever bound
to, and only ever accepts connections from, private or loopback addresses.
"""

from __future__ import annotations

import ipaddress
import logging
import socket
from typing import Optional

logger = logging.getLogger(__name__)

# RFC 5737 TEST-NET-1: a reserved address that is never routed. Connecting a
# UDP socket to it sends no packets; it only makes the OS choose the network
# interface it would use for outbound traffic, revealing our primary LAN IP.
_ROUTE_PROBE_ADDRESS = "192.0.2.1"
_ROUTE_PROBE_PORT = 9


def _parse_ipv4(address: str) -> Optional[ipaddress.IPv4Address]:
    """Parse an address string to IPv4, or return None if it is not IPv4."""
    try:
        parsed = ipaddress.ip_address(address.split("%", 1)[0])
    except ValueError:
        return None
    if isinstance(parsed, ipaddress.IPv6Address) and parsed.ipv4_mapped is not None:
        return parsed.ipv4_mapped
    return parsed if isinstance(parsed, ipaddress.IPv4Address) else None


def is_usable_lan_ipv4(address: str) -> bool:
    """True for a private, non-loopback, non-link-local IPv4 address."""
    ip = _parse_ipv4(address)
    return (
        ip is not None
        and ip.is_private
        and not ip.is_loopback
        and not ip.is_link_local
        and not ip.is_unspecified
    )


def is_allowed_peer(address: str) -> bool:
    """True if a connecting peer is on loopback or a private network.

    Used by the server to refuse any connection that does not originate from
    the local network, as defence in depth on top of the bind addresses.
    """
    ip = _parse_ipv4(address)
    return ip is not None and not ip.is_unspecified and (ip.is_loopback or ip.is_private)


def get_primary_ipv4() -> Optional[str]:
    """Return the IPv4 address of the interface used for outbound traffic."""
    probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        probe.connect((_ROUTE_PROBE_ADDRESS, _ROUTE_PROBE_PORT))
        address = probe.getsockname()[0]
    except OSError as exc:
        logger.debug("Could not determine primary IPv4 address: %s", exc)
        return None
    finally:
        probe.close()
    return address if is_usable_lan_ipv4(address) else None


def get_private_ipv4_addresses() -> list[str]:
    """Return all usable private LAN IPv4 addresses, primary address first."""
    primary = get_primary_ipv4()
    others: set[str] = set()
    try:
        infos = socket.getaddrinfo(socket.gethostname(), None, family=socket.AF_INET)
    except OSError as exc:
        logger.debug("Could not enumerate host addresses: %s", exc)
        infos = []
    for info in infos:
        address = str(info[4][0])
        if is_usable_lan_ipv4(address):
            others.add(address)

    ordered: list[str] = []
    if primary is not None:
        ordered.append(primary)
        others.discard(primary)
    ordered.extend(sorted(others))
    return ordered