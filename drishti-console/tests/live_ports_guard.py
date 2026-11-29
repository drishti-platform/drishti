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

"""Safety: a test process never connects to the owner's live stack (the nodes 18480, 18791, 18792 and the console 17480)."""
import socket

LIVE_PORTS = frozenset({18480, 18791, 18792, 17480})
_LOCAL = {"127.0.0.1", "localhost", "::1", "0.0.0.0"}


class LivePortRefused(ConnectionRefusedError):
    pass


def install():
    if getattr(socket.socket, "_drishti_live_guard", False):
        return
    connect, connect_ex = socket.socket.connect, socket.socket.connect_ex

    def check(addr):
        if isinstance(addr, tuple) and len(addr) >= 2 and addr[1] in LIVE_PORTS and str(addr[0]) in _LOCAL:
            raise LivePortRefused(f"a test must not contact the owner's live stack: {addr[0]}:{addr[1]}")

    def guarded_connect(self, addr):
        check(addr)
        return connect(self, addr)

    def guarded_connect_ex(self, addr):
        check(addr)
        return connect_ex(self, addr)

    socket.socket.connect, socket.socket.connect_ex = guarded_connect, guarded_connect_ex
    socket.socket._drishti_live_guard = True
