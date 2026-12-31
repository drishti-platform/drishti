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

"""PLAY <MEASURE>, the kernel's playground word: a route declares the measures it is the playground of (playground: of plugin.yaml), a module's
older word <MEASURE>PLAY (CVAPLAY) declares its measure, and PLAY with nothing to open lists the playgrounds instead of a word search."""
from types import SimpleNamespace
from urllib.parse import unquote

from core import menus
from core import module_parts as mp
from routes import terminal_routes as t


def _part(mid, routes, missing=()):
    """A module part with its playground doors as the server's table has them: open, or missing for the measures named in ``missing``."""
    part = mp.Part(mid, "1.0.0", mid, folder=None, routes=mp._routes(mid, routes))
    doors = {("playground", m): {"module": mid, "kind": "playground", "id": m, "state": "missing" if m in missing else "open",
                                 "reason": "two modules name the playground " + m if m in missing else None} for m, _ in part.playgrounds()}
    return mp.Part(mid, "1.0.0", mid, folder=None, routes=part.routes, doors=doors)


def test_a_route_declares_its_measures_and_a_module_declaring_none_keeps_the_older_word_for_one_release():
    cva = _part("sa_cva_py", [{"id": "play", "path": "/play", "page": "p.html", "function": "CVAPLAY", "playground": ["SACVA", "cva"]}])
    old = _part("sa_ccr_py", [{"id": "capital", "path": "/capital", "page": "c.html", "function": "CCRPLAY"},
                              {"id": "ns", "path": "/ns/{id}", "sutra": "x/ns", "function": "CCRNS"}])
    assert cva.playgrounds()[0][0] == "SACVA" and [m for m, _ in cva.playgrounds()] == ["SACVA", "CVA"]
    assert [(m, r.id) for m, r in old.playgrounds()] == [("CCR", "capital")]   # no `playground:` anywhere: CCRPLAY still declares CCR (one release)
    both = _part("mix", [{"id": "a", "path": "/a", "page": "a.html", "function": "VARPLAY"}, {"id": "b", "path": "/b", "page": "b.html", "playground": "PNL"}])
    assert [m for m, _ in both.playgrounds()] == ["PNL"]                    # a module that declares `playground:` gets no inference
    assert _part("x", [{"id": "s", "path": "/s", "sutra": "x/s", "function": "XPLAY"}]).playgrounds() == []   # a Sutra route: not a playground page
    assert _part("x", [{"id": "p", "path": "/p", "page": "p.html", "function": "PLAY"}]).playgrounds() == []    # PLAY alone names no measure


def _request(parts, play_owner=None):
    state = SimpleNamespace(module_parts=SimpleNamespace(word=lambda w: play_owner))
    return SimpleNamespace(app=SimpleNamespace(state=state), state=SimpleNamespace()), parts


def test_play_measure_opens_the_playground_and_the_rest_falls_through(monkeypatch):
    parts = [_part("sa_ccr_py", [{"id": "capital", "path": "/capital", "page": "c.html", "function": "CCRPLAY", "playground": ["SACCR", "CCR"]}]),
             _part("sa_cva_py", [{"id": "play", "path": "/play", "page": "p.html", "function": "CVAPLAY", "playground": "CVA"}])]
    monkeypatch.setattr(menus, "shown_parts", lambda request: parts)
    req, _ = _request(parts)
    assert unquote(t.play_redirect(req, "PLAY SACCR").headers["location"]) == "/m/sa_ccr_py/capital"
    assert unquote(t.play_redirect(req, "play cva").headers["location"]) == "/m/sa_cva_py/play"
    assert t.play_redirect(req, "PLAY VAR DESK RATES") is None           # a module's own PLAY answers it (Banking's PLAY VAR <scope>)
    assert t.play_redirect(req, "PLAY").headers["location"] == "/playgrounds"
    owned, _ = _request(parts, play_owner=object())
    assert t.play_redirect(owned, "PLAY") is None                         # a module that owns PLAY keeps PLAY alone
    assert [g["measure"] for g in t.playgrounds(req)] == ["CCR", "CVA", "SACCR"]
    monkeypatch.setattr(menus, "shown_parts", lambda request: parts[1:])
    assert t.play_redirect(req, "PLAY SACCR") is None                     # a module not drawn for the person: not theirs


def test_play_with_a_scope_is_left_to_the_module_even_when_a_part_declares_the_measure(monkeypatch):
    parts = [_part("banking", [{"id": "var-play", "path": "/var/play", "page": "v.html", "function": "VARPLAY", "playground": ["VAR"]}])]
    monkeypatch.setattr(menus, "shown_parts", lambda request: parts)
    req, _ = _request(parts)
    assert unquote(t.play_redirect(req, "PLAY VAR").headers["location"]) == "/m/banking/var/play"
    assert t.play_redirect(req, "PLAY VAR DESK RATES") is None            # the scope stays with the module's own PLAY VAR <scope>


def test_a_measure_the_servers_table_has_missing_is_offered_by_no_module(monkeypatch):
    """One clash rule, the server's (DeclaredDoors.clashed): two modules naming SACCR leave its door missing in both; the console offers
    neither (never the first by id), and a part with no door for a measure (no table) offers nothing either."""
    parts = [_part("aa_ccr", [{"id": "c", "path": "/c", "page": "c.html", "function": "X", "playground": ["SACCR"]}], missing=("SACCR",)),
             _part("bb_ccr", [{"id": "c", "path": "/c", "page": "c.html", "function": "X", "playground": ["SACCR", "CCR"]}], missing=("SACCR",)),
             mp.Part("cc", "1.0.0", "cc", folder=None, routes=mp._routes("cc", [{"id": "p", "path": "/p", "page": "p.html", "function": "X", "playground": ["CVA"]}]))]
    monkeypatch.setattr(menus, "shown_parts", lambda request: parts)
    req, _ = _request(parts)
    assert [g["measure"] for g in t.playgrounds(req)] == ["CCR"]
    assert t.play_redirect(req, "PLAY SACCR") is None
    assert unquote(t.play_redirect(req, "PLAY CCR").headers["location"]) == "/m/bb_ccr/c"


def test_play_with_nothing_to_open_lists_the_playgrounds(client):
    r = client.get("/go", params={"q": "PLAY NOSUCH <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/playgrounds?missing=NOSUCH", r.headers["location"]
    page = client.get("/playgrounds?missing=NOSUCH")
    assert page.status_code == 200 and "data-playgrounds" in page.text and "No playground of NOSUCH" in page.text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
