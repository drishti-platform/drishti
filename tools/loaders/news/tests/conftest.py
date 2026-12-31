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
"""The news tests' set-up: the folder's modules on the path and one local stand-in for both web sources."""
import pathlib
import sys

import socket

import pytest

HERE = pathlib.Path(__file__).resolve().parent
for p in (HERE, HERE.parent, HERE.parents[1] / "common", HERE.parents[3] / "modules" / "news_and_events" / "python"):
    if str(p) not in sys.path:
        sys.path.insert(0, str(p))


@pytest.fixture(scope="module")
def fake():
    import fakeweb
    f = fakeweb.FakeWeb()
    yield f
    f.close()


_CONNECT = socket.socket.connect


def _loopback_only(self, address):
    """No test leaves the machine: a connection to anything but this machine's loopback is refused (the lookup's tests replay)."""
    host = address[0] if isinstance(address, tuple) else address
    if isinstance(host, str) and host not in ("127.0.0.1", "::1", "localhost") and not host.startswith("127."):
        raise OSError(f"the news tests never use the network (asked for {host})")
    return _CONNECT(self, address)


@pytest.fixture(autouse=True)
def no_network(monkeypatch):
    monkeypatch.setattr(socket.socket, "connect", _loopback_only)
