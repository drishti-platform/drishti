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


def test_entries_of_a_released_package_that_share_a_label_each_open_by_their_target(tmp_path):
    """As the released large_exposures_py 0.1.1: two menu entries labelled alike are keyed ``<label>@<route>`` by the server; each still opens."""
    parts = _parts(tmp_path, {("menu", "Large exposures@concentration"): {"address": "/m/sa_x/concentration", "state": "open"},
                              ("menu", "Large exposures@lex"): {"address": "/m/sa_x/lex", "state": "open"}})
    assert parts.href({"module": "sa_x", "label": "Large exposures", "route": "concentration"}) == "/m/sa_x/concentration"
    assert parts.href({"module": "sa_x", "label": "Large exposures", "route": "lex"}) == "/m/sa_x/lex"
    assert parts.href({"module": "sa_x", "label": "Large exposures", "route": "other"}) == ""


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


def test_words_admin_pages_and_hook_lines_read_the_table_never_a_route(tmp_path):
    """F1: a module's word opens only while the table has its door open; its Admin page's address is the table's; a hook's route line goes
    through the route's word (/go), never an address made from the route here."""
    from core import module_hooks
    from types import SimpleNamespace
    part = mp.Part("sa_x", "1.0.0", "SA X", tmp_path, routes=mp._routes("sa_x", [{"id": "g", "path": "/g/{id}", "page": "g.html", "function": "SAG"}]),
                   doors={("word", "SAG"): {"state": "open", "address": "/go?q=SAG%20%3CGO%3E"},
                          ("admin", "sa-tools"): {"state": "open", "address": "/m/sa_x/tools"},
                          ("admin", "sa-gone"): {"state": "missing", "address": None, "reason": "names the route none"}})
    assert part.word_open("sag") and not part.word_open("SAX")
    assert part.admin_href({"id": "sa-tools"}) == "/m/sa_x/tools" and part.admin_href({"id": "sa-gone"}) == "" and part.admin_href({"id": "nope"}) == ""
    assert mp.go_href("SAG 7") == "/go?q=SAG%207%20%3CGO%3E"
    hooks = module_hooks.parse("sa_x", {"routes": [{"id": "g", "path": "/g/{id}", "page": "g.html", "function": "SAG"}],
                                        "type-ahead": [{"pattern": "^\\s*sag(?:\\s+(.*))?$", "title": "SA {text}", "route": "g", "param": "id"}]})
    ed = SimpleNamespace(word_on=lambda w: True)
    line = module_hooks.suggest([hooks], None, ed, "sag 7", lambda m: part)
    assert line and line[0]["href"] == "/go?q=SAG%207%20%3CGO%3E"
    closed = mp.Part("sa_x", "1.0.0", "SA X", tmp_path, routes=part.routes, doors={})
    assert module_hooks.suggest([hooks], None, ed, "sag 7", lambda m: closed) is None     # no word door: no line
    wordless = mp._routes("sa_x", [{"id": "w", "path": "/w/{id}", "page": "w.html"}])
    whooks = module_hooks.parse("sa_x", {"routes": [{"id": "w", "path": "/w/{id}", "page": "w.html"}],
                                         "type-ahead": [{"pattern": "^\\s*wq(?:\\s+(.*))?$", "title": "W {text}", "route": "w", "param": "id"}]})
    hooked = mp.Part("sa_x", "1.0.0", "SA X", tmp_path, routes=wordless, doors={("hook", "w"): {"state": "open", "address": "/m/sa_x/w/{id}"}})
    line = module_hooks.suggest([whooks], None, ed, "wq box 7", lambda m: hooked)
    assert line and line[0]["href"] == "/m/sa_x/w/box%207"                # a wordless route still shows and opens: its hook door
    gone = mp.Part("sa_x", "1.0.0", "SA X", tmp_path, routes=wordless, doors={("hook", "w"): {"state": "missing", "address": None}})
    assert module_hooks.suggest([whooks], None, ed, "wq box 7", lambda m: gone) is None


def test_a_link_out_of_drishti_is_drawn_as_external_in_a_new_tab(client, monkeypatch):
    """F4: an https: door is drawn with the icon and the words "opens outside Drishti", target=_blank and rel="noopener noreferrer"."""
    from core import base_path
    from jinja2 import Environment
    env = Environment(autoescape=True)
    base_path.install(env, "")
    t = env.from_string('{% set href = h %}<a href="{{ href | u }}"{% if outside(href) %} target="_blank" rel="noopener noreferrer" data-external{% endif %}>x</a>')
    assert 'target="_blank" rel="noopener noreferrer" data-external' in t.render(h="https://example.org/g")
    assert "target" not in t.render(h="/m/sa_x/g") and not base_path.outside("http://example.org") and not base_path.outside("//example.org")
    import re as _re
    top = (Path(__file__).resolve().parents[1] / "web" / "templates" / "terminal" / "_topbar.html").read_text(encoding="utf-8")
    landing = (Path(__file__).resolve().parents[1] / "web" / "templates" / "landing.html").read_text(encoding="utf-8")
    for text in (top, landing):
        assert len(_re.findall(r'outside\(href\) %\} target="_blank" rel="noopener noreferrer"', text)) >= 1
        assert _re.search(r"opens outside \{\{ (PRODUCT|SH\.brand\.product) \}\}", text)   # the top bar reads the brand from the shell model


def test_the_page_model_carries_the_closed_addresses_for_script_drawn_links(client, backend, monkeypatch):
    """F9: links a script draws (role-Home cards, Elements widgets) follow the person's closed addresses: the page carries them as JSON and
    loads the script that disables such links as they appear."""
    before = backend.me_console

    async def closing(ident=None, etag=None):
        status, doc = await before(ident, None)
        return status, {**doc, "closed": [{"address": "/bi/", "prefix": True, "reason": "needs the bi power"}], "stamp": "closed-f9"}

    monkeypatch.setattr(backend, "me_console", closing)
    r = client.get("/")
    assert r.status_code == 200
    assert '<meta name="drishti-closed" content="[{&#34;address&#34;: &#34;/bi/&#34;' in r.text and "drishti_closed-links.js" in r.text
    assert "needs the bi power" in r.text
    js = (Path(__file__).resolve().parents[1] / "web" / "static" / "js" / "drishti_closed-links.js").read_text(encoding="utf-8")
    assert "MutationObserver" in js and 'meta[name="drishti-closed"]' in js and "link-off" in js


def test_a_missing_door_is_drawn_disabled_in_the_menu_and_the_compact_panel_never_as_an_empty_link():
    """Both drawings of the top bar's menus (the wide mega menu and the compact panel) draw a door the table holds as missing as a disabled
    item with its reason, never an ``<a href="">`` (the lane doors check found the compact panel drawing one)."""
    import re as _re
    top = (Path(__file__).resolve().parents[1] / "web" / "templates" / "terminal" / "_topbar.html").read_text(encoding="utf-8")
    loops = [m.group(0) for m in _re.finditer(r"\{% for it in col\['items'\] %\}.*?\{% endfor %\}", top, _re.S) if "href" in m.group(0)]
    assert len(loops) >= 2
    for loop in loops:
        assert "{% if not href %}" in loop and 'aria-disabled="true"' in loop and "data-door-missing" in loop, loop[:200]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_the_door_page_with_no_door_named_goes_to_the_modules_page():
    """A bare /doors/open (a bookmark, the page walk over the sitemap's in-context pages) names no door: it opens the module switcher's page, not a 404."""
    import asyncio
    from routes import doors_routes
    for args in ({}, {"module": "sa_x"}, {"module": "sa_x", "kind": "menu"}):
        r = asyncio.run(doors_routes.open_door(None, **args))
        assert r.status_code == 303 and r.headers["location"] == "/modules"
