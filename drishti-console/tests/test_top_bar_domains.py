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

"""The top bar: Views, Domains, Create, Admin, Help (mock-up docs/lenses/mockups/navigation, option A with Domains). Domains holds a column
for each menu the active modules bring, from their manifests alone; with one domain active it is named after it (External Data). Create holds every
designer and the BI tools. Nothing is listed in the console's code, and each item still follows the person's role."""
from __future__ import annotations

import re
import tempfile
from pathlib import Path

import pytest
import yaml

from conftest import CONSOLE
from core.auth import Identity
from core.menus import spec_of
import server_answers
from core.module_parts import ModuleParts
from module_parts_fake import Registry
from test_distributions import _app, _client


def _menus(html: str) -> list[str]:
    nav = html[html.index('class="tbar-menus"'):html.index('class="tbar-tools"')]
    return re.findall(r'<span class="tbar-menu-l">([^<]+)</span>', nav)


def _panel(html: str, label: str) -> str:
    nav = html[html.index('class="tbar-menus"'):html.index('class="tbar-tools"')]
    start = nav.index(f'<span class="tbar-menu-l">{label}</span>')
    end = nav.find('<div class="dropdown tbar-menu"', start)   # a subject menu also says data-subject (the phone's lens menu)
    return nav[start:end if end > 0 else len(nav)]


def _titles(html: str, label: str) -> list[str]:
    return re.findall(r'<div class="mega-title">([^<]+)<', _panel(html, label))


def _bar(backend, monkeypatch, *argv, served: dict | None = None):
    app = _app(backend, monkeypatch, *argv)
    if served is not None:                         # the console takes the installation's answer from its server (the commands it draws by)
        server_answers.serve(app, served)
    return _client(app).get("/t").text


def test_all_has_domains_and_create_and_every_domains_column_is_from_a_manifest(backend, monkeypatch):
    page = _bar(backend, monkeypatch, served=server_answers.bootstrap("all"))
    assert _menus(page) == ["Views", "Domains", "Create", "Admin", "Help"]
    cols = _titles(page, "Domains")
    for c in ("Economies", "Markets · Rates", "Markets · Foreign exchange"):
        assert c in cols, c
    assert len(cols) == len(set(cols))                                         # a menu two modules add to is one column
    assert "Companies" in cols              # its packs (US equities, funds, GLEIF) are on by default (owner 2026-11-28: every pack on)


def test_companies_leave_domains_when_their_packs_are_off(backend, monkeypatch):
    doc = server_answers.bootstrap("all")                       # a server where an administrator switched the US equities, funds and GLEIF packs off
    for need in doc["commands"].values():
        if need["pack"] in ("us-equities", "funds", "gleif"):
            need["loaded"] = False
    cols = _titles(_bar(backend, monkeypatch, served=doc), "Domains")
    assert "Companies" not in cols, cols


def test_one_domain_shows_its_name_and_not_domains(backend, monkeypatch):
    from test_edition import _client as _person
    from test_module_menus import ALL_ON, STOCK, _answer, _console
    only = _answer(off_modules=tuple(m for m in STOCK if m not in ("core", "external_data")))   # the person's lens (World) uses one module's domain
    page = _person(_console(backend, monkeypatch, ALL_ON, only)).get("/t").text
    assert _menus(page) == ["Views", "External Data", "Create", "Admin", "Help"]
    assert "Economies" in _titles(page, "External Data")


def test_finance_holds_its_modules_columns(backend, monkeypatch):
    page = _bar(backend, monkeypatch, "--distribution=finance")
    assert _menus(page) == ["Views", "Domains", "Create", "Admin", "Help"]
    cols = " ".join(_titles(page, "Domains"))
    assert "Economies" in cols and "Companies" in cols and "Rates" in cols


def test_create_holds_the_designers_and_bi_and_the_old_menus_are_gone(backend, monkeypatch):
    page = _bar(backend, monkeypatch)
    assert "BI" not in _menus(page) and "Build" not in _menus(page)
    panel = _panel(page, "Create")
    for href in ("/build/pack/designer", "/build/connector/designer", "/build/new"):
        assert f'href="{href}"' in panel, href
    create = next(m for m in spec_of(CONSOLE, server_answers.installed())["menus"] if m["id"] == "create")
    assert create["gather"] == ["bi", "build"]                                  # BI's items follow the person's BI powers (none in the stand-in)


def test_a_person_who_is_not_an_administrator_sees_no_admin_menu(backend, monkeypatch):
    app = _app(backend, monkeypatch, "--distribution=public-sector")

    async def trader(cookie, _backend):
        return Identity(user="tom", display="Tom", desk="Rates", roles=("trader",))
    monkeypatch.setattr(app.state.auth, "current", trader)
    page = _client(app).get("/t").text
    assert "Admin" not in _menus(page) and "Create" in _menus(page)
    assert 'href="/admin/users"' not in page and 'href="/admin/bi"' not in page


def test_the_old_per_module_top_menus_are_not_drawn_beside_domains(backend, monkeypatch):
    for argv in ((), ("--distribution=public-sector",), ("--distribution=finance",)):
        page = _bar(backend, monkeypatch, *argv)
        assert not {"Blotter", "Positions", "Counterparties", "Curves", "Companies", "Economies", "BI", "Build"} & set(_menus(page)), argv


@pytest.mark.parametrize("name", ["all", "finance", "public-sector", "kernel"])
def test_every_distribution_names_only_menus_the_sitemap_has(name):
    have = {m["id"] for m in spec_of(CONSOLE, server_answers.installed())["menus"]}
    d = yaml.safe_load((CONSOLE.parent / "config" / "distributions" / f"drishti.{name}.yaml").read_text(encoding="utf-8"))
    for mid in (d.get("menus") or {}).get("top") or []:
        assert mid in have, (name, mid)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
