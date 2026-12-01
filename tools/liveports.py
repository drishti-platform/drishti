# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Unauthorised copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository for the full terms.
"""Safety: a test process never connects to the owner's live stack (the nodes 18480, 18791, 18792 and the console 17480), whether it
names this machine as loopback, by its host name or by its LAN address (the stack advertises the real IP). Installed by both conftests.
A child process (a subprocess the test starts) is not covered: the tests give those a scrubbed environment (tools/testenv.py) and their
own ports. Standard library only."""
from __future__ import annotations

import socket

LIVE_PORTS = frozenset({18480, 18791, 18792, 17480})
_NAMES = {"127.0.0.1", "localhost", "::1", "0.0.0.0", "::", ""}


class LivePortRefused(ConnectionRefusedError):
    pass


def local_names() -> set[str]:
    """Every name or address this machine answers to: loopback, its host name and the addresses it resolves to, the LAN address of its default route."""
    names = set(_NAMES)
    try:
        host = socket.gethostname()
        names |= {host.lower(), socket.getfqdn().lower()}
        for info in socket.getaddrinfo(host, None):
            names.add(str(info[4][0]).lower())
    except OSError:
        pass
    try:                                        # the address a packet to the outside would leave from (UDP connect sends nothing)
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("192.0.2.1", 9))
            names.add(s.getsockname()[0])
    except OSError:
        pass
    return names


def is_local(host: object, names: set[str]) -> bool:
    h = str(host).lower().split("%")[0]
    if h.startswith("::ffff:"):
        h = h[7:]
    return h in names or h.startswith("127.")


def install() -> None:
    if getattr(socket.socket, "_drishti_live_guard", False):
        return
    names = local_names()                       # before the patch: the lookup itself connects
    connect, connect_ex = socket.socket.connect, socket.socket.connect_ex

    def check(addr) -> None:
        if isinstance(addr, tuple) and len(addr) >= 2 and addr[1] in LIVE_PORTS and is_local(addr[0], names):
            raise LivePortRefused(f"a test must not contact the owner's live stack: {addr[0]}:{addr[1]}")

    def guarded_connect(self, addr):
        check(addr)
        return connect(self, addr)

    def guarded_connect_ex(self, addr):
        check(addr)
        return connect_ex(self, addr)

    socket.socket.connect, socket.socket.connect_ex = guarded_connect, guarded_connect_ex
    socket.socket._drishti_live_guard = True
