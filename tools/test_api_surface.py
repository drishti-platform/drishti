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

"""tools/api_surface.py: the stability a new route gets, and a write that keeps every line and refuses a stable route gone."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import api_surface as a  # noqa: E402

pytestmark = pytest.mark.static


def test_a_new_route_s_stability():
    public, console, tests = {"/api/v1/views/{}/{}", "/api/v1/views/{}/{}/events", "/api/v1/me/pages"}, {"/api/v1/embed/jwks"}, ["/api/v1/views/irs/IRS-1"]
    assert a.stability("GET", "/api/v1/views/{kind}/{id}", public, console, tests) == "stable"          # listed, a family, called by a test
    assert a.stability("POST", "/api/v1/views/{kind}/{id}/events", public, console, tests) == "preview"  # listed, no test calls it
    assert a.stability("GET", "/api/v1/me/pages", public, console, ["/api/v1/me/pages"]) == "preview"    # not a stable family
    assert a.stability("GET", "/api/v1/embed/jwks", public, console, tests) == "console"
    assert a.stability("GET", "/api/v1/version", set(), set(), []) == "stable"
    assert a.stability("GET", "/api/v1/views/{kind}/{id}/explain", public | {"/api/v1/views/{}/{}/explain"}, console,
                       ["/api/v1/views/irs/IRS-1/explain"]) == "preview"                           # ruled not yet stable (NOT_STABLE)
    hist = {"/api/v1/history/{}/{}"}
    assert a.stability("GET", "/api/v1/history/{kind}/~", hist, console, ["/api/v1/history/trade/~"]) == "stable"   # the ~ twin of {id}
    assert a.stability("GET", "/api/v1/history/{kind}/~", hist, console, []) == "preview"                       # no test calls it


def test_write_keeps_every_line_adds_new_ones_and_refuses_a_stable_route_gone(monkeypatch):
    monkeypatch.setattr(a, "reference", lambda: (set(), set()))
    monkeypatch.setattr(a, "called_by_tests", lambda: [])
    pin = {a.key("GET", "/api/v1/a/{x}"): ("GET", "/api/v1/a/{x}", "stable"), a.key("GET", "/api/v1/old"): ("GET", "/api/v1/old", "preview")}
    text, problems = a.render(pin, [("GET", "/api/v1/a/{id}"), ("POST", "/api/v1/new")])
    assert not problems
    assert text.splitlines()[3:] == ["GET /api/v1/a/{x}  stable", "POST /api/v1/new  preview"]     # kept as written; the dropped preview line goes
    _, problems = a.render(pin, [("POST", "/api/v1/new")])
    assert problems and problems[0].startswith("REMOVED GET /api/v1/a/{x}")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
