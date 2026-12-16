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

"""Distributions and lenses in the console (docs/guides/ADMIN_GUIDE.md, the three layers of switches; docs/architecture/LENSES.md): what
exists is the distribution's (learned from the server's about answer); a lens is a workspace one person works in, kept in their settings:
it arranges (Home and its landings, the menus it names first, the placeholder) and never hides anything; the distribution's default lens
is everyone's starting workspace. Without a distribution the console is exactly the full product."""
from __future__ import annotations

import server_answers
import html
import json
import re

import pytest
from fastapi.testclient import TestClient

from conftest import CONSOLE, help_pages
from core.app import create_app
from core.auth import Identity
from core.config import load_settings

# today's top bar (the full product): every item the menus drew before editions, by link
TODAY = ["/t", "/s", "/forms", "/func", "/datamap", "/reports", "/w", "/m", "/alerts", "/build/new", "/build/pack/designer", "/build",
         "/approvals", "/what", "/help/tutorials", "/help/build-guide", "/admin/users", "/admin/roles",
         "/admin/audit", "/admin/packs", "/admin/connectors", "/admin/artifacts", "/admin/loads", "/admin/lakes", "/admin/collab",
         "/admin/embedding", "/admin/net", "/admin/health", "/admin/caches", "/help", "/help/operations-start#2-install-and-run-on-one-machine", "/about"]
FINANCE_ABOUT = {"product": "Drishti Finance", "tagline": "Companies, funds and markets",
                 "edition": {"name": "drishti.finance", "title": "Drishti Finance"}, "lenses": ["markets", "world"]}   # its default lens: markets
FULL_ABOUT = {"product": "Drishti", "edition": None, "lenses": ["world", "market", "markets"]}


def _opens_home(c) -> bool:
    """Signed in, / opens the role Home (the Risk and Trading landings are retired: ROLE_HOME_SUTRAS.md 7)."""
    return c.get("/", follow_redirects=False).headers.get("location") == "/home"


def _workspace(app, lens: str, *people: str):
    """A full instance offering the four lenses, with these people (alice by default) working in ``lens`` (their settings)."""
    server_answers.follow(app, FULL_ABOUT)
    for who in people or ("alice",):
        app.state.store.setdefault(who, {})["lens"] = lens


def _app(backend, monkeypatch, users: dict | None = None):
    """A fresh console over the stand-in server, its people told apart by a cookie (alice by default), each with their own settings."""
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = backend
    store: dict[str, dict] = {}

    async def settings(ident=None):
        return dict(store.get(ident.user if ident else "", {}))

    async def patch_settings(body, ident=None):
        mine = store.setdefault(ident.user, {})
        for k, v in body.items():
            if v is None:
                mine.pop(k, None)
            else:
                mine[k] = v
        return mine

    monkeypatch.setattr(backend, "settings", settings, raising=False)
    monkeypatch.setattr(backend, "patch_settings", patch_settings, raising=False)

    async def current(cookie, _backend):
        return Identity(user=cookie or "alice", display=(cookie or "alice").title(), desk="Risk", roles=("*",), admin=True)

    monkeypatch.setattr(app.state.auth, "current", current)
    app.state.store = store
    return app


def _client(app, user="alice"):
    c = TestClient(app)
    c.cookies.set(app.state.auth.cookie, user)
    return c


def _menu_links(html: str) -> list[str]:
    nav = html[html.index('class="tbar-menus"'):html.index('class="tbar-tools"')]
    return re.findall(r'class="mega-item[^"]*" href="([^"]+)"', nav)


def test_without_an_edition_the_console_is_the_full_product(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    server_answers.follow(app, {"product": "Drishti", "tagline": "Any data. Any domain. One grammar.", "edition": None, "lenses": []})
    c = _client(app)
    t = c.get("/t").text
    links = _menu_links(t)
    for href in TODAY:
        assert href in links, href
    assert not [h for h in links if h.startswith("/lens/")] and "data-engines-menu" not in t    # no lens offered; the Engines menu removed
    assert 'placeholder="CRV CRV-USD-OIS, CPTY north, USEQ AAPL, ECON CAN …  then &lt;GO&gt;"' in t
    assert c.get("/admin/compute").status_code == 200
    home = c.get("/?home=none").text                                                   # the product's Home (signed in, / opens /home)
    assert 'id="grammar"' in home and 'id="pipeline"' in home and "data-risk-landing" not in home
    assert app.state.settings.get("ui.product") == "Drishti"
    footer = home[home.index('class="site-footer"'):]
    assert "/help/release-notes" in footer and "competitive" not in footer   # the competitive analysis is in the Help menu, administrators only


def test_drishti_finance_starts_everyone_in_its_default_workspace_which_hides_nothing_it_has(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    assert server_answers.follow(app, FINANCE_ABOUT)
    c = _client(app)
    t = c.get("/t").text
    links = _menu_links(t)
    assert "/func" in links and "/datamap" in links and "/forms" in links
    assert "Drishti Finance" in t                                                       # the brand
    assert c.get("/", follow_redirects=False).headers["location"] == "/home"           # the default lens opens its role Home
    for path in ("/admin/compute", "/admin/users", "/admin/packs", "/datamap"):
        assert c.get(path).status_code == 200, path                                     # the lens hides nothing
    centre = help_pages(c)
    assert 'href="/help/bi-guide"' in centre and 'href="/help/knowledge-world"' in centre
    assert "competitive" not in t[t.index('class="site-footer"'):]


def test_a_lens_arranges_one_persons_workspace_and_hides_nothing(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    server_answers.follow(app, {"product": "Drishti", "edition": None, "lenses": ["world"]})
    alice, bob = _client(app, "alice"), _client(app, "bob")
    before = alice.get("/t").text
    assert "/lens/world" in _menu_links(before)                                         # the link, in Views
    assert alice.post("/lens/world", follow_redirects=False).status_code == 303
    assert app.state.store["alice"]["lens"] == "world"
    page = alice.get("/t").text                                                         # every page keeps it (a refresh too)
    assert "/lens/leave" in _menu_links(page)
    assert set(_menu_links(before)) - {"/lens/world"} <= set(_menu_links(page))        # nothing left out
    assert alice.get("/admin/compute").status_code == 200
    assert _opens_home(alice) and "data-risk-landing" not in bob.get("/").text
    said = [alice.get("/api/search", params={"in": "command", "q": "FO"}).json()["items"] for alice in (alice, bob)]
    assert said[0] == said[1]                                                            # the same commands offered
    alice.post("/lens/leave")                                                           # leaving it: the full product's Home again
    assert "lens" not in app.state.store["alice"] and "data-risk-landing" not in alice.get("/").text


def test_a_distribution_offers_its_lenses_and_leaving_one_returns_to_its_default(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    server_answers.follow(app, FINANCE_ABOUT)
    c = _client(app)
    links = _menu_links(c.get("/t").text)
    assert "/lens/world" in links and "/lens/leave" not in links                        # the default lens: nothing to leave
    assert c.post("/lens/world", follow_redirects=False).status_code == 303 and app.state.store["alice"]["lens"] == "world"
    assert "/lens/leave" in _menu_links(c.get("/t").text) and _opens_home(c)            # the World lens opens the economist's Home
    c.post("/lens/leave")
    assert _opens_home(c)                                                               # back in the distribution's starting workspace
    r = c.post("/lens/nope", follow_redirects=False)
    assert "DRS-4023" in r.headers["location"]


@pytest.mark.parametrize("key", ["ui.logo", "ui.favicon"])
def test_logo_and_icons_come_from_configuration(backend, monkeypatch, key):
    app = create_app(load_settings(CONSOLE / "config", [f"--{key}=/static/img/acme.svg"]))
    app.state.backend = backend
    app.state.editions.follow(server_answers.branded(product="Acme Markets"))      # the server's answer for a site's own distribution file
    c = TestClient(app)
    page = c.get("/").text
    if key == "ui.logo":
        assert 'class="brand-mark brand-logo" src="/static/img/acme.svg"' in page
    else:
        assert '<link rel="icon" href="/static/img/acme.svg">' in page
    m = c.get("/manifest.webmanifest").json()
    assert m["name"] == "Acme Markets" and m["icons"][0]["src"] in ("/static/img/acme.svg", "/static/img/icons/drishti_icon-192.png")


# ---- Drishti World (2.9.7): the second edition, its landings, and two lenses side by side --------------------------------------------


@pytest.mark.parametrize("lens", ["world", "market", "markets"])
def test_each_lens_arranges_and_hides_nothing(backend, monkeypatch, lens):
    """The same pages, menu items, help and words inside a lens as outside it; only the order, Home and the placeholder change."""
    app = _app(backend, monkeypatch)
    _workspace(app, lens, "alice")
    alice, bob = _client(app, "alice"), _client(app, "bob")
    mine, theirs = alice.get("/t").text, bob.get("/t").text
    assert {h for h in _menu_links(theirs) if not h.startswith("/lens/")} <= set(_menu_links(mine)), lens
    for path in ("/datamap", "/build/new", "/admin/compute", "/admin/users"):
        assert alice.get(path).status_code == bob.get(path).status_code, (lens, path)
    for typed in ("CRV <GO>", "RUPAKA <GO>", "ECON CAN <GO>", "DATAMAP <GO>"):
        a = alice.get("/go", params={"q": typed}, follow_redirects=False).headers.get("location", "")
        assert "DRS-4023" not in a, (lens, typed)
    assert set(re.findall(r'href="(/help/[^"#]+)', help_pages(alice))) == set(re.findall(r'href="(/help/[^"#]+)', help_pages(bob))), lens
    edition = app.state.editions.for_request(lens)
    said = f'placeholder="{html.escape(edition.placeholder)}"'                          # the lens's own placeholder (arranging)
    assert edition.lens and said in mine and said not in theirs


def test_two_lenses_each_person_opens_either_and_switches_between_them(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    server_answers.follow(app, {"product": "Drishti", "edition": None, "lenses": ["market", "world"]})
    alice, bob = _client(app, "alice"), _client(app, "bob")
    page = alice.get("/t").text
    links = _menu_links(page)
    assert "/lens/market" in links and "/lens/world" in links and "/lens/leave" not in links
    assert "Open Drishti Market" in page and "Open Drishti World" in page
    home = alice.get("/?home=none").text                                                # on the product's Home too
    assert 'data-lens-link="market"' in home and 'data-lens-link="world"' in home
    alice.post("/lens/market")
    assert app.state.store["alice"]["lens"] == "market"
    page = alice.get("/t").text
    assert 'data-product="Drishti"' in page and "/datamap" in _menu_links(page)                 # a lens never renames the product
    assert "Leave Drishti Market" in page and "Switch to Drishti World" in page and "Open Drishti Market" not in page
    assert _menu_links(page).index("/lens/leave") < _menu_links(page).index("/lens/world")
    assert _opens_home(alice)                                                           # the Market lens opens the market_data Home
    alice.post("/lens/world")                                                            # ... switching: no need to leave first
    assert app.state.store["alice"]["lens"] == "world"
    page = alice.get("/t").text
    assert "/datamap" in _menu_links(page) and "/forms" in _menu_links(page)                  # World hides nothing
    assert "Leave Drishti World" in page and "Switch to Drishti Market" in page
    assert _opens_home(alice)                                                           # World's landing is retired too: signed in, / opens the Home
    assert alice.get("/datamap").status_code == 200
    alice.post("/lens/market")
    assert _opens_home(alice)                                                           # back in Market: its Home
    # bob, at the same time, sees the full product with both links
    other = bob.get("/t").text
    assert 'data-product="Drishti"' in other and "/lens/market" in _menu_links(other) and "/lens/world" in _menu_links(other)
    alice.post("/lens/leave")
    assert "lens" not in app.state.store["alice"]
    back = alice.get("/t").text
    assert "/lens/market" in _menu_links(back) and "/lens/world" in _menu_links(back) and 'data-product="Drishti"' in back


# ---- Drishti Market (2.9.7): the third edition, its landings (desk, explorer, quality), and three lenses -------------------------------


@pytest.fixture
def market():
    from market_fake import MarketBackend
    yield MarketBackend()


def test_three_lenses_each_person_opens_any_and_switches_between_them(market, monkeypatch):
    app = _app(market, monkeypatch)
    server_answers.follow(app, {"product": "Drishti", "edition": None, "lenses": ["world", "market", "markets"]})
    alice = _client(app, "alice")
    page = alice.get("/t").text
    links = _menu_links(page)
    assert "/lens/world" in links and "/lens/market" in links and "/lens/markets" in links
    assert "Open Drishti World" in page and "Open Drishti Market" in page and "Open Drishti Markets" in page
    assert 'data-lens-link="market"' in alice.get("/?home=none").text
    alice.post("/lens/market")
    assert app.state.store["alice"]["lens"] == "market"
    page = alice.get("/t").text
    assert "/datamap" in _menu_links(page) and "/forms" in _menu_links(page)              # Market hides nothing
    assert "Leave Drishti Market" in page and "Switch to Drishti World" in page and "Switch to Drishti Markets" in page
    assert _opens_home(alice)                                                           # the Market landing is retired: the Home
    alice.post("/lens/world")                                                           # switching: no need to leave first
    assert _opens_home(alice)
    alice.post("/lens/markets")
    assert app.state.store["alice"]["lens"] == "markets"
    alice.post("/lens/market")
    assert _opens_home(alice)
    assert alice.get("/datamap").status_code == 200
    alice.post("/lens/leave")
    assert "lens" not in app.state.store["alice"]


# ---- The design links follow Build, the distribution's switch: a lens never turns it off, so inside one the Sutra keeps its link ------


def _provenance_html(app, lens):
    from core import edition as ed

    ed.set_lens(lens)
    try:
        p = {"id": "built", "kind": "provenance", "title": "How this view was built",
             "data": {"fields": [{"label": "Layout", "text": "Sutra irs-vanilla v3"}, {"label": "Source", "text": "trade-calypso, gen 7"}]}}
        tpl = app.state.templates.env.from_string('{% from "_macros/panels.html" import panel %}{{ panel(p, ref=ref) }}')
        return tpl.render(p=p, ref={"kind": "trade", "id": "IRS-48213"})
    finally:
        ed.set_lens(None)


def test_inside_a_lens_the_sutra_keeps_its_page_link(backend, monkeypatch):
    app = _app(backend, monkeypatch)
    server_answers.follow(app, FULL_ABOUT)
    full = _provenance_html(app, None)
    assert "data-prov-sutra" in full and "/sutra/view?sutra=irs-vanilla%403" in full                  # the full product: the Sutra page link
    for lens in ("world", "market", "markets"):
        inside = _provenance_html(app, lens)
        assert "data-prov-sutra" in inside and "/sutra/view?sutra=irs-vanilla%403" in inside, lens        # a lens hides nothing
        assert "data-prov-source" in inside, lens


# ---- people with their own roles (test_shell_model.py) ------------------------------------------------------------------------------


def test_a_distribution_names_its_domains_menu(backend, monkeypatch):
    """``menus: domain:`` of a distribution names the one top menu of its modules' domains (a Risk distribution draws 'Risk', not 'Domains')."""
    real = server_answers._recorded

    def with_domain(name):
        doc = json.loads(real(name))
        if name == "finance":
            doc["distribution"]["filter"]["menus"]["domain"] = "Risk and more"
        return json.dumps(doc)

    monkeypatch.setattr(server_answers, "_recorded", with_domain)
    app = _app(backend, monkeypatch)
    server_answers.follow(app, {"product": "Drishti Finance", "edition": {"name": "drishti.finance", "title": "Drishti Finance"}, "lenses": []})
    html = _client(app).get("/t").text
    nav = html[html.index('class="tbar-menus"'):html.index('class="tbar-tools"')]
    assert "Risk and more" in nav and ">Domains<" not in nav


def test_a_lens_gives_its_distributions_domains_menu_name_and_placeholder():
    """A lens (the Risk lens is a default one) asks the distribution it works inside: ``menus: domain:`` is not lost."""
    from core.edition import Edition
    dist = Edition("drishti.risk", {"menus": {"domain": "Risk"}})
    lens = Edition("risk", {"menus": {"top": ["views"]}}, lens=True, outer=dist)
    assert lens.domains_label == "Risk"
    assert Edition("trading", {}, lens=True, outer=None).domains_label is None


def test_a_distribution_switches_off_the_words_a_plugin_adds_unless_it_names_them(monkeypatch):
    """``commands: plugin-words: off``: a word an installed plugin registers is off, a kernel word stays, a named word is the distribution's."""
    from core import plugins
    from core.edition import Edition
    monkeypatch.setattr(plugins, "words", lambda: [plugins._Word("ZZPLUG", (), False), plugins._Word("ZZKEEP", (), False)])
    on = Edition("d", {"commands": {"plugin-words": "off", "words": {"ZZKEEP": "on"}}})
    assert on.word_on("ZZPLUG") is False and on.word_on("ZZKEEP") is True and on.word_on("PIVOT") is True
    assert Edition("d", {"commands": {}}).word_on("ZZPLUG") is True


def test_a_module_help_page_carries_its_engine():
    """``engine:`` of a module's Help page (its help file) reaches the guide, so Help greys or leaves out a page of an engine that runs nowhere."""
    import tempfile
    from pathlib import Path
    from core.module_parts import _help
    with tempfile.TemporaryDirectory() as d:
        folder = Path(d)
        (folder / "docs").mkdir()
        (folder / "docs" / "zzeng.md").write_text("# ZZ\n", encoding="utf-8")
        (folder / "help.yaml").write_text("sections:\n  - id: m\n    title: M\n    pages:\n      - {file: docs/zzeng.md, title: ZZ, engine: zzeng}\n", encoding="utf-8")
        got = _help("m", "M", folder, {"docs": {"help": "help.yaml"}})
    assert got["sections"][0]["groups"][0]["guides"][0]["engine"] == "zzeng"


def _people(app, monkeypatch, roles: dict):
    """Each person's access roles (a viewer unless named): the stand-in server masks TRADER_ID for a role without raw."""
    async def current(cookie, _backend):
        user = cookie or "alice"
        return Identity(user=user, display={"kim": "K. Moreau"}.get(user, user.title()), desk="", roles=roles.get(user, ("viewer",)),
                        admin=bool({"*", "admin"} & set(roles.get(user, ()))))

    monkeypatch.setattr(app.state.auth, "current", current)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_a_distribution_given_as_a_path_stops_the_console_once_with_words():
    import pytest
    from core.config import load_settings
    from core.edition import refuse_retired
    from conftest import CONSOLE
    for v in ("/opt/dist/finance.yaml", "C:\\dist\\finance.yaml", "finance.yml"):
        with pytest.raises(SystemExit) as e:
            refuse_retired(load_settings(CONSOLE / "config", [f"--distribution={v}"]))
        assert "file path" in str(e.value) and "server" in str(e.value)
    refuse_retired(load_settings(CONSOLE / "config", ["--distribution=finance"]))
