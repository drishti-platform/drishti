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

"""A live table's page the person may not read: said in the gate's words (403) when a menu drawn for them names it, else 404 (nothing named)."""
from types import SimpleNamespace

from core import menus
from routes import live_routes


def _request(path, parts):
    snap = SimpleNamespace(parts={p.id: p for p in parts})
    mp = SimpleNamespace(snapshot=snap, href=lambda m: m.get("href", ""))
    return SimpleNamespace(app=SimpleNamespace(state=SimpleNamespace(module_parts=mp)), url=SimpleNamespace(path=path))


def test_a_menu_entry_names_the_table_so_the_refusal_says_whose(monkeypatch):
    monkeypatch.setattr(menus, "hosted_shown", lambda request, mid: mid == "trading_systems")
    trading = SimpleNamespace(id="trading_systems", menus=({"menu": "blotter", "label": "Trade blotter", "href": "/live/trade"},))
    other = SimpleNamespace(id="hidden", menus=({"label": "Secret", "href": "/live/secret"},))
    assert live_routes._menu_label(_request("/live/trade", [trading, other]), "/live/trade") == "Trade blotter"
    assert live_routes._menu_label(_request("/live/secret", [trading, other]), "/live/secret") == ""     # its module is not drawn: nothing named
    assert live_routes._menu_label(_request("/live/x", [trading]), "/live/x") == ""


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
