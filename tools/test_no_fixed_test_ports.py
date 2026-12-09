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

"""No Java test binds a fixed port (owner 2026-12-07: six Net* classes failed with PortInUseException on 18783 when another lane held it).

Every test server or cluster takes its ports from the operating system (bind port 0: ``NetNodes.PORTS`` asks for three once per JVM, a test
server uses ``server.port=0``); a number written as a port a test binds is refused here. The owner's stack ports (18480, 18791, 18792, 17480, 8765) are
never used: a fixed bind of any number is refused, theirs included. (The Python browser tests' scratch ports have their own allocator and
guard: drishti-console/tests/scratch_ports.py and test_scratch_ports.py.)"""
from __future__ import annotations

import re
from pathlib import Path

import pytest

pytestmark = pytest.mark.static

ROOT = Path(__file__).resolve().parents[1]
#: a number where a test BINDS (a URL in a string is data: an advertised address, a fixture)
BIND = [re.compile(p) for p in (
    r"server\.port[=\"',: ]+\"?[0-9]{3,5}", r"ServerSocket\(\s*[0-9]{3,5}", r"setPort\(\s*[0-9]{3,5}", r"HttpServer\.create\([^;]*[0-9]{4,5}\)",
    r"new InetSocketAddress\([^)]*,\s*[0-9]{4,5}\)", r"\.port\(\s*[0-9]{3,5}\)", r"withPort\(\s*[0-9]{3,5}", r"drishti\.net\.it\.ports",
    r"NET_IT_PORTS")]


def _java_tests():
    for p in ROOT.rglob("*.java"):
        parts = p.relative_to(ROOT).parts
        if "src" in parts and "test" in parts[parts.index("src") + 1:parts.index("src") + 2] and "target" not in parts and ".git" not in parts:
            yield p


def test_no_java_test_binds_a_fixed_port():
    bad = [f"{p.relative_to(ROOT)}:{n} {line.strip()[:100]}" for p in _java_tests() for n, line in enumerate(p.read_text(errors="replace").splitlines(), 1)
           if any(b.search(line) for b in BIND) and not re.search(r"server\.port=0\b|\(0\)", line)]
    assert not bad, "a Java test binds a fixed port (ask the OS for one: bind port 0, NetNodes.PORTS):\n" + "\n".join(bad)


def test_the_net_cluster_ports_come_from_the_operating_system():
    src = (ROOT / "kernel/drishti-server/src/test/java/com/ash/drishtiplatform/framework/server/net/NetNodes.java").read_text()
    assert "freePorts(3)" in src and "new java.net.ServerSocket(0)" in src


def test_the_drill_sets_no_cluster_ports_variable():
    """The drill passes no ports to the Net* tests: each JVM asks the operating system (the variable and the property are gone)."""
    for rel in ("tools/drill.sh", "tools/drill-i9b.env", "tools/testenv.py", "pom.xml"):
        text = (ROOT / rel).read_text()
        assert "NET_IT_PORTS" not in text and "drishti.net.it.ports" not in text and "net.it.per-fork" not in text, rel


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
