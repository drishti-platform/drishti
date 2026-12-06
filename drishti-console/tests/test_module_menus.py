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

ECONOMIES = '<div class="mega-title">Economies</div>'                       # the external-data module's column of Domains
FULL = {"product": "Drishti", "tagline": "Any data. Any domain. One grammar.", "edition": None, "lenses": []}
STOCK = ("core", "reference-data", "external-data", "news-and-events", "market-data")
ALL_ON = {**FULL, "modules": list(STOCK)}
EXTERNAL_OFF = {**FULL, "modules": [m for m in STOCK if m != "external-data"]}
KERNEL = {"product": "Drishti", "edition": {"name": "drishti.kernel", "title": "Drishti"}, "lenses": []}
CONSOLE = Path(__file__).resolve().parent.parent


def _answer(off_modules=()):
    """The person's answer as the server writes it (ModuleAdminController.mine)."""
    return {"modules": [{"id": m, "title": m, "domain": m} for m in STOCK if m not in off_modules],
            "off": [{"id": m, "title": m, "domain": m, "reason": "switched off (setting drishti.modules.%s.enabled)" % m} for m in off_modules],
            "lenses": [{"id": "world", "title": "World", "modules": ["external-data"], "functions": []}], "functions": {"off": []}}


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
    assert merged["companies"]["_module"] == "external-data" and merged["economies"]["_module"] == "external-data"
    assert merged["markets"]["_module"] == "market-data"                       # the one Markets menu, with the columns others add
    assert {c.get("_module") for c in merged["markets"]["columns"]} >= {"market-data", "external-data"}


def test_a_modules_menu_is_in_the_bar_only_while_the_module_is_active(backend, monkeypatch):
    app = _console(backend, monkeypatch, ALL_ON, _answer())
    c = _client(app)
    assert ECONOMIES in c.get("/t").text                                        # external-data on
    off = _client(_console(backend, monkeypatch, EXTERNAL_OFF, _answer(off_modules=("external-data",))))
    assert ECONOMIES not in off.get("/t").text                                  # switched off at this site: absent, not greyed
    # removed (the server's module list no longer has it), then installed again: live, at the next page
    eds = app.state.editions
    whole = eds.answer
    eds.follow(server_answers.with_modules(whole, lambda m: m != "external-data"))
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


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
