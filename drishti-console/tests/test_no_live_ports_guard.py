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

"""Safety guard: the tests' default server URL is dead, a connection to the owner's live ports is refused, and no test config names them."""
import os
import re
import socket
from pathlib import Path

import pytest

from live_ports_guard import LIVE_PORTS, LivePortRefused

TESTS = Path(__file__).resolve().parent


def test_default_backend_is_dead():
    url = os.environ["DRISHTI_BACKEND_URL"]
    assert not any(f":{p}" in url for p in LIVE_PORTS), url


@pytest.mark.parametrize("port", sorted(LIVE_PORTS))
def test_connection_to_live_port_is_refused(port):
    with socket.socket() as s, pytest.raises(LivePortRefused):
        s.connect(("127.0.0.1", port))


def test_connection_to_live_port_by_lan_address_or_host_name_is_refused():
    import liveports
    extra = sorted(n for n in liveports.local_names() if n not in {"127.0.0.1", "localhost", "::1", "0.0.0.0", "::", ""})
    assert extra, "no LAN address or host name found: the guard cannot be checked here"
    for name in extra:
        with socket.socket(socket.AF_INET6 if ":" in name else socket.AF_INET) as s, pytest.raises(LivePortRefused):
            s.connect((name, 18480))


def test_no_test_config_names_a_live_port_on_loopback():
    """Test settings files and env values: no `127.0.0.1:<live port>` / `localhost:<live port>` (a test that must show one builds it from a name)."""
    pat = re.compile(r"(?:127\.0\.0\.1|localhost):(%s)\b" % "|".join(str(p) for p in LIVE_PORTS))
    bad = []
    for f in list(TESTS.glob("*.py")) + list(TESTS.glob("*.ini")) + list(TESTS.glob("*.yaml")) + list(TESTS.glob("fixtures/**/*.yaml")):
        if f.name in {"test_no_live_ports_guard.py", "live_ports_guard.py"}:
            continue
        for n, line in enumerate(f.read_text(errors="ignore").splitlines(), 1):
            if pat.search(line) and "FORBIDDEN" not in line and "--base" not in line:
                bad.append(f"{f.name}:{n}")
    assert not bad, bad


def test_the_browsers_refuse_the_live_ports_too():
    import select_helpers
    assert select_helpers._live_url("http://127.0.0.1:18480/x") and select_helpers._live_url("http://localhost:17480")
    assert not select_helpers._live_url("http://127.0.0.1:20000/") and not select_helpers._live_url("http://10.0.0.5:18480/")
