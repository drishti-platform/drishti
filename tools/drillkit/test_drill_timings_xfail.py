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
"""The drill's pytest plugin never lets an expected-red case pass unseen: the lane log says how many it excused, with the cause, and which ones pass now."""
import sys
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).parent))
import drill_timings as dt  # noqa: E402


class Out:
    def __init__(self):
        self.lines = []

    def write_sep(self, _c, text):
        self.lines.append(text)

    def write_line(self, text):
        self.lines.append(text)


def report(nodeid, outcome, wasxfail=None):
    r = SimpleNamespace(nodeid=nodeid, when="call", outcome=outcome, duration=0.0)
    if wasxfail is not None:
        r.wasxfail = wasxfail
    return r


def test_expected_red_cases_are_listed_with_their_cause(monkeypatch):
    monkeypatch.setattr(dt, "_xfailed", {}), monkeypatch.setattr(dt, "_xpassed", {}), monkeypatch.setattr(dt, "_CONFIG", None)
    dt.pytest_runtest_logreport(report("t/a.py::red", "skipped", "EXPECTED-RED [V14] short of keys"))
    dt.pytest_runtest_logreport(report("t/a.py::green_now", "passed", "EXPECTED-RED [V15] x"))
    dt.pytest_runtest_logreport(report("t/a.py::plain", "passed"))
    out = Out()
    dt.pytest_terminal_summary(out)
    text = "\n".join(out.lines)
    assert "1 still red, 1 now passing" in text
    assert "EXPECTED-RED  t/a.py::red  EXPECTED-RED [V14]" in text
    assert "NOW PASSING (remove the marker)  t/a.py::green_now" in text and "plain" not in text


def test_a_session_without_expected_red_prints_nothing(monkeypatch):
    monkeypatch.setattr(dt, "_xfailed", {}), monkeypatch.setattr(dt, "_xpassed", {})
    out = Out()
    dt.pytest_terminal_summary(out)
    assert out.lines == []


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
