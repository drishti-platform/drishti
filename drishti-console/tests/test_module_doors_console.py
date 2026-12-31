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
"""S15 module doors (design D3): the console draws every module menu entry and card from the server's doors table and makes no module address
itself; a door the table holds as missing has no link and says why; a door that picks its record goes through /doors/open."""
from __future__ import annotations

import asyncio
from pathlib import Path

from core import module_parts as mp


def _parts(tmp_path: Path, doors: dict) -> mp.ModuleParts:
    parts = mp.ModuleParts(tmp_path / "cache", tmp_path / "web")
    route = mp._routes("sa_x", [{"id": "rec", "path": "/rec/{id}", "sutra": "sa_x/rec"}])
    part = mp.Part("sa_x", "1.0.0", "SA X", tmp_path, routes=route, doors=doors)
    parts.snapshot = mp.Snapshot({"sa_x": part}, {}, {}, "k")
    return parts


def test_a_link_is_the_tables_address_never_one_made_from_the_route(tmp_path):
    parts = _parts(tmp_path, {("menu", "First"): {"address": "/doors/open?module=sa_x&kind=menu&id=First", "state": "open"},
                              ("card", "Gone"): {"address": None, "state": "missing", "reason": "console/plugin.yaml: the card 'Gone' names the route x"}})
    assert parts.href({"module": "sa_x", "label": "First", "route": "rec", "params": {"id": "R-1"}}) == "/doors/open?module=sa_x&kind=menu&id=First"
    assert parts.href({"module": "sa_x", "title": "Gone", "route": "x"}) == ""
    assert "names the route x" in parts.why_not({"module": "sa_x", "title": "Gone"})


def test_an_entry_the_table_does_not_hold_has_no_link_and_says_so(tmp_path):
    parts = _parts(tmp_path, {})
    item = {"module": "sa_x", "label": "Unlisted", "route": "rec", "params": {"id": "R-1"}}
    assert parts.href(item) == ""
    assert "no such entry" in parts.why_not(item)


def test_the_table_is_read_with_the_parts_and_asked_again_when_it_was_not_answered(tmp_path):
    class Backend:
        def __init__(self):
            self.doors_asked = 0

        async def public(self, path, timeout=5.0, **who):
            if path == "/public/modules/console":
                return {"modules": [], "fingerprint": "0"}
            if path == "/public/modules/doors":
                self.doors_asked += 1
                raise RuntimeError("not yet")
            raise AssertionError(path)

    parts = mp.ModuleParts(tmp_path / "cache", tmp_path / "web", ttl=0)
    b = Backend()
    asyncio.run(parts.refresh(b, force=True))
    asyncio.run(parts.refresh(b, force=True))
    assert b.doors_asked == 2 and parts.snapshot.fingerprint.endswith("|no-doors")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
