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

"""A module's menus come from its manifest (console.menus) and are in the top bar only while the module is active: in the running
distribution, installed and loaded, and switched on at this site. Otherwise the menu is absent (not greyed), and it goes or comes back
live, at the next page, when the module is unloaded, removed, loaded or switched (docs/guides/ADMIN_GUIDE.md, the three layers)."""
from __future__ import annotations

from pathlib import Path

import yaml

import server_answers
from core import menus
from test_edition import _app, _client

ECONOMIES = '<div class="mega-title">Economies</div>'                       # the external_data module's column of Domains
FULL = {"product": "Drishti", "tagline": "Any data. Any domain. One grammar.", "edition": None, "lenses": []}
STOCK = ("core", "reference_data", "external_data", "news_and_events", "market_data")
ALL_ON = {**FULL, "modules": list(STOCK)}
EXTERNAL_OFF = {**FULL, "modules": [m for m in STOCK if m != "external_data"]}
KERNEL = {"product": "Drishti", "edition": {"name": "drishti.kernel", "title": "Drishti"}, "lenses": []}
CONSOLE = Path(__file__).resolve().parent.parent


def _answer(off_modules=()):
    """The person's answer as the server writes it (ModuleAdminController.mine)."""
    return {"modules": [{"id": m, "title": m, "domain": m} for m in STOCK if m not in off_modules],
            "off": [{"id": m, "title": m, "domain": m, "reason": "switched off (setting drishti.modules.%s.enabled)" % m} for m in off_modules],
            "lenses": [{"id": "world", "title": "World", "modules": ["external_data"], "functions": []}], "functions": {"off": []}}


def _console(backend, monkeypatch, about, answer):
    app = _app(backend, monkeypatch)

    async def mine(ident):
        return answer
    monkeypatch.setattr(backend, "modules", mine, raising=False)
    server_answers.follow(app, about)
    return app


def test_the_sitemap_keeps_the_kernels_pages_and_the_modules_bring_their_menus():
    kernel = {m["id"] for m in yaml.safe_load((CONSOLE / "config" / "sitemap.yaml").read_text(encoding="utf-8"))["menus"]}
    assert kernel == {"views", "domains", "create", "bi", "build", "admin", "help", "me"}
    from types import SimpleNamespace
    answer = server_answers.bootstrap("all")                                  # the modules' menus come with the server's answer
    eds = SimpleNamespace(server_modules={m["id"]: m for m in answer["modules"]}, _digest=answer["digest"])
    merged = {m["id"]: m for m in menus._spec(CONSOLE, eds)["menus"]}
    assert merged["companies"]["_module"] == "external_data" and merged["economies"]["_module"] == "external_data"
    assert merged["markets"]["_module"] == "market_data"                       # the one Markets menu, with the columns others add
    assert {c.get("_module") for c in merged["markets"]["columns"]} >= {"market_data", "external_data"}


def test_a_modules_menu_is_in_the_bar_only_while_the_module_is_active(backend, monkeypatch):
    app = _console(backend, monkeypatch, ALL_ON, _answer())
    c = _client(app)
    assert ECONOMIES in c.get("/t").text                                        # external_data on
    off = _client(_console(backend, monkeypatch, EXTERNAL_OFF, _answer(off_modules=("external_data",))))
    assert ECONOMIES not in off.get("/t").text                                  # switched off at this site: absent, not greyed
    # removed (the server's module list no longer has it), then installed again: live, at the next page
    eds = app.state.editions
    whole = eds.answer
    eds.follow(server_answers.with_modules(whole, lambda m: m != "external_data"))
    assert ECONOMIES not in c.get("/t").text
    eds.follow(whole)
    assert ECONOMIES in c.get("/t").text
    # unloaded on the server (its about answer stops listing it), then loaded again; a console part the server hosts answers for itself
    # (core/modules.module_on), so this step is the about answer's alone
    monkeypatch.setattr(app.state.editions.modules, "parts", None)
    app.state.editions.learn(EXTERNAL_OFF)
    assert ECONOMIES not in c.get("/t").text
    app.state.editions.learn(ALL_ON)
    assert ECONOMIES in c.get("/t").text


def test_a_distribution_without_the_module_has_no_menu_of_it(backend, monkeypatch):
    app = _console(backend, monkeypatch, KERNEL, _answer())
    assert app.state.editions.distribution.id == "drishti.kernel"
    page = _client(app).get("/t").text
    assert ECONOMIES not in page and '<span class="tbar-menu-l">Views</span>' in page


def test_a_module_menu_entry_the_doors_table_closes_is_drawn_disabled_with_its_reason(backend, monkeypatch):
    """The one rule, through render(): a module's menu entry to a door the person's doors table holds as not-for-you (GET /api/v1/me/console
    ``closed``, the server's TableGate) is drawn disabled with the table's words, never a live link that answers 403; another door of
    /doors/open beside it stays a link. The closed address is written with its query in another order and encoding, as the server may."""
    import copy
    import hashlib
    import json
    app = _console(backend, monkeypatch, ALL_ON, _answer())
    doc = copy.deepcopy(app.state.editions.answer)
    ext = next(m for m in doc["modules"] if m["id"] == "external_data")
    col = ext["console-menus"][0]["columns"][0]
    col["items"] = [*col["items"], {"id": "trades", "label": "Door trades", "href": "/doors/open?module=external_data&kind=menu&id=Door%20trades"},
                    {"id": "sets", "label": "Door sets", "href": "/doors/open?module=external_data&kind=menu&id=Door%20sets"}]
    doc["digest"] = hashlib.sha256(json.dumps(doc, sort_keys=True).encode()).hexdigest()[:16]
    app.state.editions.follow(doc)
    before = backend.me_console

    async def closing(ident=None, etag=None):
        status, person = await before(ident, None)
        return status, {**person, "closed": [{"address": "/doors/open?id=Door+trades&kind=menu&module=external_data", "prefix": False,
                                              "reason": "you may not open trade records: an administrator grants the kind on a role"}],
                        "stamp": "closed-table-gate"}

    monkeypatch.setattr(backend, "me_console", closing)
    page = _client(app).get("/t").text
    assert 'data-why="you may not open trade records: an administrator grants the kind on a role"' in page
    assert 'href="/doors/open?module=external_data&amp;kind=menu&amp;id=Door%20trades"' not in page, "the closed entry is not a live link"
    assert 'href="/doors/open?module=external_data&amp;kind=menu&amp;id=Door%20sets"' in page, "another door stays a link"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
