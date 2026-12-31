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

"""Distributions on the console (docs/architecture/KERNEL_AND_MODULES.md): the server compiles each distribution and the console draws its
installation answer (THIN_CONSOLE_DESIGN.md 3.2, step S2; the answers recorded by the server's own code in tests/answers): the Public
Sector has no market_data command, menu or Help page; Finance has market data; the economy is in both; All matches today; the old keys
still work; two consoles over one server show two distributions. The compile itself is the server's (DistributionsTest, ConsoleAnswersServerTest)."""
from __future__ import annotations

import re

import pytest
from fastapi.testclient import TestClient

import server_answers
from conftest import CONSOLE, help_pages
from core.app import create_app
from core.edition import refuse_retired
from core.auth import Identity
from core.config import load_settings

ALL_ABOUT = {"product": "Drishti", "tagline": "Any data. Any domain. One grammar.", "edition": None, "lenses": ["world", "market"]}


def _app(backend, monkeypatch, *argv):
    """A console; one that names its own distribution (``--distribution=finance``) follows the server's answer for it (Q3)."""
    app = create_app(load_settings(CONSOLE / "config", list(argv)))
    app.state.backend = backend
    eds = app.state.editions
    if eds.own_distribution:
        own = server_answers.bootstrap(eds.own_name)
        own["distribution"]["own"] = True
        eds.follow(own)

    async def current(cookie, _backend):
        return Identity(user="alice", display="Alice", desk="Risk", roles=("*",), admin=True)

    monkeypatch.setattr(app.state.auth, "current", current)
    return app


def _client(app):
    c = TestClient(app)
    c.cookies.set(app.state.auth.cookie, "alice")
    return c


def _menu_links(html: str) -> list[str]:
    nav = html[html.index('class="tbar-menus"'):html.index('class="tbar-tools"')]
    return re.findall(r'href="([^"]+)"', nav)


def _commands(client, q: str) -> list[str]:
    return [s.get("mnemonic") for s in client.get("/api/search", params={"in": "command", "q": q}).json()["items"]]


@pytest.mark.parametrize("name,product", [("all", "Drishti"), ("public-sector", "Drishti Public Sector"), ("finance", "Drishti Finance"),
                                          ("kernel", "Drishti Kernel")])
def test_each_distribution_is_drawn_from_the_servers_answer_alone(backend, monkeypatch, name, product):
    app = _app(backend, monkeypatch)
    app.state.editions.follow(server_answers.bootstrap(name))
    d = app.state.editions.distribution
    assert d.id == f"drishti.{name}" and d.title == product and d.all is (name == "all")
    assert app.state.settings.get("ui.product") == product                # the pinned names and notices come with the answer


def test_the_public_sector_has_no_market_data_commands_menus_or_help(backend, monkeypatch):
    app = _app(backend, monkeypatch, "--distribution=public-sector")
    app.state.editions.learn(ALL_ABOUT)                           # the cluster runs Drishti All: this console stays the Public Sector
    e = app.state.editions.instance
    assert e.distribution and e.title == "Drishti Public Sector" and app.state.settings.get("ui.product") == "Drishti Public Sector"
    for c in ("CRV", "FX", "FXV", "CDS", "BND"):
        assert not e.command_shown(c), c
    for typed in ("CRV USD-SOFR", "FX EURUSD"):
        assert not e.typed_shown(typed), typed
    assert e.command_shown("ECON") and e.typed_shown("PIVOT")
    c = _client(app)
    t = c.get("/t").text
    assert '<div class="mega-title">Markets · Rates</div>' not in t and '<div class="mega-title">Economies</div>' in t
    assert "Drishti Public Sector" in t
    r = c.get("/go", params={"q": "CRV USD-SOFR <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and "DRS-4023" in r.headers["location"]
    assert "CRV" not in _commands(c, "CR")                        # the type-ahead (and the AI, which reads the same catalogue)
    assert "Drishti Public Sector Help" in c.get("/help").text


def test_finance_has_the_markets_lens_and_market_data(backend, monkeypatch):
    app = _app(backend, monkeypatch, "--distribution=finance")
    app.state.editions.learn(ALL_ABOUT)
    eds = app.state.editions
    assert set(eds.lenses) == {"markets", "world"} and eds.distribution.default_lens == "markets"
    markets = eds.for_request("markets")
    for c in ("USEQ", "FUND", "IDX", "CRV", "FX", "FXV", "CDS"):
        assert markets.command_shown(c), c
    d = eds.distribution
    assert {"external_data", "news_and_events", "market_data"} <= set(d.modules) and "banking" not in d.modules
    assert "market_data" in d.packs


def test_the_public_sector_has_no_market_data_and_the_economy_is_in_both(backend, monkeypatch):
    ps = _app(backend, monkeypatch, "--distribution=public-sector")
    e = ps.state.editions.instance
    assert e.title == "Drishti Public Sector"
    finance = _app(backend, monkeypatch, "--distribution=finance").state.editions.instance
    for c in ("CRV", "FX", "FXV", "EQ", "CDS", "BND"):
        assert not e.command_shown(c) and finance.command_shown(c), c
    for c in ("ECON", "NEWS"):
        assert e.command_shown(c) and finance.command_shown(c), c
    assert "world" in ps.state.editions.lenses and "market" not in ps.state.editions.lenses
    world = ps.state.editions.for_request("world")
    assert world.lens and world.outer is e and not world.command_shown("CRV")     # a lens answers what exists as its distribution
    start = ps.state.editions.for_request(None)
    assert start.lens and start.name == "world" and start.outer is e     # the distribution's default lens: everyone's starting workspace


def test_all_matches_today(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    app.state.editions.learn(ALL_ABOUT)
    assert not app.state.editions.instance.active and app.state.editions.distribution.all
    assert app.state.settings.get("ui.product") == "Drishti" and app.state.settings.get("ui.default_theme") == "terminal"
    assert app.state.settings.get("ui.help_title") is None
    c = _client(app)
    assert '<div class="mega-title">Markets · Rates</div>' in c.get("/t").text          # every module's menus: market data among them
    assert "<h1>How can we help? " in c.get("/help").text                              # the ask-first Help home


def test_a_retired_brand_key_stops_the_start_and_names_the_new_one(backend, monkeypatch):
    with pytest.raises(SystemExit) as stop:
        _app(backend, monkeypatch, "--distribution=finance", "--ui.product=Acme Finance")
    assert "ui.product is retired: set brand: in the distribution file" in str(stop.value)


def test_a_console_without_its_own_distribution_follows_the_servers(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    server_answers.follow(app, {"product": "Drishti Finance", "edition": {"name": "drishti.finance", "title": "Drishti Finance"}, "lenses": ["world"]})
    e = app.state.editions.instance
    assert e.distribution and e.title == "Drishti Finance" and set(app.state.editions.lenses) == {"world"}


def test_two_consoles_over_one_server_show_two_distributions(backend, monkeypatch):
    ps = _app(backend, monkeypatch, "--distribution=public-sector")
    finance = _app(backend, monkeypatch, "--distribution=finance")
    for app in (ps, finance):
        app.state.editions.learn(ALL_ABOUT)                           # one cluster, Drishti All on every kernel
    p, f = _client(ps).get("/t").text, _client(finance).get("/t").text
    assert "Drishti Public Sector" in p and "Drishti Finance" not in p
    assert "Drishti Finance" in f and "Drishti Public Sector" not in f
    rates = '<div class="mega-title">Markets · Rates</div>'
    assert rates in f and rates not in p
    assert finance.state.editions.instance.command_shown("CRV") and not ps.state.editions.instance.command_shown("CRV")


def test_the_tab_title_is_the_distributions_tagline(backend, monkeypatch):
    """The landing page's tab title names the distribution's own tagline, never the generic headline (the Public Sector: its own line)."""
    ps = _app(backend, monkeypatch, "--distribution=public-sector")
    ps.state.editions.learn(ALL_ABOUT)
    html = TestClient(ps).get("/").text
    title = re.search(r"<title>(.*?)</title>", html, re.S).group(1)
    assert title.strip() == "Drishti Public Sector — Economies, governments and their statistics. One grammar.", title


def test_admin_white_label_shows_the_distributions_side_by_side(backend, monkeypatch):
    app = _app(backend, monkeypatch, "--distribution=finance")
    page = _client(app).get("/admin/white-label")
    assert page.status_code == 200, page.text[:300]
    t = page.text
    for d in ("drishti.all", "drishti.public-sector", "drishti.finance"):
        assert f'data-distribution="{d}"' in t, d
    assert t.index('data-distribution="drishti.finance"') < t.index('data-distribution="drishti.public-sector"')   # the running one first
    assert "data-white-label-running" in t and "Drishti Finance Help" in t and "python tools/drishti.py start all --distribution finance" in t


def test_a_stack_file_runs_a_public_sector_and_a_finance_console_over_one_cluster():
    import importlib.util
    spec = importlib.util.spec_from_file_location("drishti_cluster", CONSOLE.parent / "tools" / "launch" / "clusterctl.py")
    cluster = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(cluster)
    stack = {"nodes": [{"name": "n1", "port": 18480}], "console": {"port": 17480, "servers": ["n1"], "settings": {"A": "1"}},
             "consoles": [{"name": "public", "port": 17480, "distribution": "public-sector"}, {"name": "finance", "port": 17481, "distribution": "finance"}]}
    cs = cluster.consoles(stack)
    assert [(c["process"], c["port"], c["distribution"], c["servers"]) for c in cs] == [
        ("console-public", 17480, "public-sector", ["n1"]), ("console-finance", 17481, "finance", ["n1"])]
    assert cs[1]["settings"] == {"A": "1"}
    assert [c["process"] for c in cluster.consoles({"nodes": [], "console": {"port": 17480}})] == ["console"]   # the one console, as before


def test_a_module_the_server_installs_after_the_start_joins_and_its_removal_hides_it(backend, monkeypatch):
    """The server's answer changes when a .dmod is installed or removed: the console follows it whole and works nothing out itself."""
    app = _app(backend, monkeypatch)
    eds = app.state.editions
    whole = server_answers.bootstrap("all")
    assert eds.follow(server_answers.with_modules(whole, lambda m: m != "external_data"))
    assert "external_data" not in eds.server_modules and "ECON" not in eds.known_commands()
    assert eds.follow(whole)
    assert "external_data" in eds.server_modules and "ECON" in eds.known_commands()
    assert not eds.follow(whole)                                         # the same answer: nothing changes


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
