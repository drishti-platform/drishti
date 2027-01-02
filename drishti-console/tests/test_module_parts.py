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
"""A module's console part hosted by the console (KERNEL_AND_MODULES.md sections 4.7, 9 and 12), over a stand-in of the server's
module registry (tests/module_parts_fake.py, the SDK archetype as the module ``greeter``): installed, its page, menu entry, Home card, Help
and AI tool appear and its word opens its page; removed, every one goes, its paths answer 410 with the Module removed A page and saved work
that uses it says "needs module greeter"; switched off, 404; reinstalled, all of it is back. A part that carries a copy of Drishti Elements,
code, or a template reaching past ``kernel/`` is refused; the external_data module's World page is served from its own folder."""
from __future__ import annotations

import re

from fastapi.testclient import TestClient

from module_parts_fake import Registry
from core import elements_pin  # noqa: E402  (the vendored Drishti Elements)
import pytest


def _console(client, tmp_path, reg: Registry, backend, monkeypatch) -> TestClient:
    reg.install(backend, monkeypatch)
    reg.listed(client.app, monkeypatch)
    _fresh(client, tmp_path, monkeypatch)
    return client


def _fresh(client, tmp_path, monkeypatch):
    """A hosted-parts registry of this test's own, put back after it (the session's apps are reused: none may see another test's modules)."""
    from core.module_parts import ModuleParts

    old = client.app.state.module_parts
    parts = ModuleParts(tmp_path / "parts", old.web, 0.0)
    monkeypatch.setitem(client.app.state._state, "module_parts", parts)
    monkeypatch.setattr(client.app.state.editions.modules, "parts", parts)
    # the Help libraries are keyed by the hosted modules' fingerprint, not by the folder they are unpacked to: one built over an earlier test's
    # folder (same fingerprint, its own tmp_path) must not answer for this test's; a library store of its own, the session's put back after
    from core.user_cache import LRU
    monkeypatch.setitem(client.app.state._state, "libraries", LRU(8))
    return parts


def _menu_links(page: str) -> list[str]:
    return re.findall(r'class="mega-item[^"]*" href="([^"]+)"', page)


def test_a_module_page_opens_a_record_whose_id_has_a_slash(client, backend, monkeypatch, tmp_path):
    reg = Registry()
    c = _console(client, tmp_path, reg, backend, monkeypatch)
    reg.state = "active"
    zone = c.get("/m/greeter/hello/Africa%2FAbidjan")                                  # one segment, as the route's address builder writes it
    assert zone.status_code == 200 and "Hello, Africa/Abidjan" in zone.text, zone.text[:300]
    assert c.get("/m/greeter/hello/Africa/Abidjan").status_code == 404                # two segments are not the route's one


def test_install_remove_and_reinstall_take_every_surface_with_them(client, backend, monkeypatch, tmp_path):
    reg = Registry()
    c = _console(client, tmp_path, reg, backend, monkeypatch)

    async def settings(ident=None):                                                    # a saved search (FORM) over the module's kind
        return {"savedSearches": [{"name": "hellos", "path": "/form/greeter-pack/greeter-greeting?q=a"}]}
    monkeypatch.setattr(backend, "settings", settings, raising=False)

    async def form(pack, kind, ident=None, kinds_only=False):
        from core.backend import BackendError
        raise BackendError(404, "DRS-4040", "no form here")
    monkeypatch.setattr(backend, "form", form, raising=False)
    assert c.get("/m/greeter/hello/asha").status_code == 404                        # never installed: the ordinary 404
    assert "/m/greeter/hello/world" not in c.get("/t").text

    reg.state = "active"                                                               # installed
    page = c.get("/m/greeter/hello/asha")
    assert page.status_code == 200, page.text[:400]
    assert "Hello, asha" in page.text and 'name="drishti-module-page" content="greeter"' in page.text
    assert "/m/greeter/hello/world" in _menu_links(c.get("/t").text)                   # its menu entry
    assert 'data-home-card="GREETER world"' in c.get("/?home=none").text                # its Home card (the product's Home)
    assert "/help/section/module-greeter" in c.get("/help").text                       # its Help: a section
    assert "greeter: the guide" in c.get("/help/section/module-greeter").text
    go = c.get("/go?q=GREETER%20asha%20%3CGO%3E", follow_redirects=False)
    assert go.headers["location"] == "/m/greeter/hello/asha"                           # its word
    assert c.get("/m/greeter/static/1.0.0-aaaaaaaaaaaaaaaa/drishti_module.css").headers["cache-control"].endswith("immutable")
    assert c.get("/api/modules/hosted").json()["hosted"]["greeter"]["version"] == "1.0.0"
    assert c.get("/build?type=sutras").text.count("needs module greeter") == 0

    reg.state = "off"                                                                  # off: every door goes, with a 404
    gone = c.get("/m/greeter/hello/asha")
    assert gone.status_code == 404 and "switched off" in gone.text
    assert c.get("/m/greeter/static/1.0.0-aaaaaaaaaaaaaaaa/drishti_module.css").status_code == 404
    assert "/m/greeter/hello/world" not in c.get("/t").text
    assert 'data-home-card="GREETER world"' not in c.get("/?home=none").text
    assert "/help/section/module-greeter" not in c.get("/help").text
    said = c.get("/go?q=GREETER%20asha%20%3CGO%3E", follow_redirects=False).headers["location"]
    assert "needs%20module%20greeter" in said or "needs+module+greeter" in said
    build = c.get("/build?type=sutras").text                                           # the saved Sutra: kept, marked, not openable
    assert 'data-needs-module="greeter"' in build and "greetings-board" in build and "/studio?sutra=greetings-board" not in build
    assert c.get("/api/modules/hosted").json()["gone"]["greeter"]["state"] == "off"
    assert 'data-needs-module="greeter"' in c.get("/forms").text                      # the saved search: kept, marked

    reg.state = "active"                                                               # switched on again: all back
    assert c.get("/m/greeter/hello/asha").status_code == 200
    assert "/m/greeter/hello/world" in _menu_links(c.get("/t").text)
    assert "greeter: the guide" in c.get("/help/section/module-greeter").text
    assert 'data-needs-module="greeter"' not in c.get("/build?type=sutras").text


def test_a_part_carrying_elements_code_or_a_private_template_is_refused(client, backend, monkeypatch, tmp_path):
    from module_parts_fake import ROOT

    grid = (elements_pin.ROOT / "elements" / "drishti-grid-view" / "drishti_grid_view.js").read_bytes()
    reg = Registry({"console/static/drishti_greeter-grid.js": grid, "console/handler.py": b"print(1)\n",
                    "console/templates/peek.html": b'{% include "terminal/_topbar.html" %}'})
    reg.state = "active"
    c = _console(client, tmp_path, reg, backend, monkeypatch)
    assert c.get("/m/greeter/hello/asha").status_code == 404
    why = " ".join(c.get("/api/modules/hosted").json()["refused"]["greeter"])
    assert "a copy of a Drishti Elements" in why and "runs no code" in why and "reaches terminal/_topbar.html" in why


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


NO_API = """format: 2
routes:
  - {id: hello, path: "/hello/{name}", page: hello.html, function: GREETER, title: "Hello"}
"""
WITH_API = NO_API + "api:\n  proxy:\n    - GET /greeting/{name}\n"


def _api_status(c, backend, monkeypatch) -> int:
    from module_api_fake import Calls
    Calls(backend, monkeypatch)
    return c.get("/m/greeter/api/greeting/asha").status_code


def test_a_same_version_reinstall_with_new_content_is_served_fresh(client, backend, monkeypatch, tmp_path):
    reg = Registry({"console/plugin.yaml": NO_API.encode()})
    c = _console(client, tmp_path, reg, backend, monkeypatch)
    reg.state = "active"
    c.get("/t")
    cache = tmp_path / "parts" / "greeter"
    assert c.app.state.module_parts.part("greeter").api is None or not c.app.state.module_parts.part("greeter").api.proxy
    assert _api_status(c, backend, monkeypatch) == 404
    first = c.app.state.module_parts.part("greeter").asset("x.css")
    assert [d.name for d in cache.iterdir()] == ["1.0.0-" + "a" * 16] and first == "/m/greeter/static/1.0.0-" + "a" * 16 + "/x.css"
    assert c.get("/m/greeter/static/1.0.0/drishti_module.css").status_code == 404           # the bare version no longer names it
    part = c.app.state.module_parts.part("greeter")
    env = c.app.state.module_parts.env(part, c.app.state.templates.env)
    assert env.globals["module"]["tag"] == "1.0.0-" + "a" * 16 and env.globals["module"]["version"] == "1.0.0"   # a page names its library file by module.tag
    assert c.get("/m/greeter/static/1.0.0-" + "a" * 16 + "/drishti_module.css").headers["cache-control"].endswith("immutable")

    fetched = reg.fetched
    c.get("/t")
    assert reg.fetched == fetched                                                          # the same hash: no second fetch

    reg.extra, reg.chash = {"console/plugin.yaml": WITH_API.encode()}, "b" * 64           # the same version, reinstalled with an API
    c.get("/t")
    part = c.app.state.module_parts.part("greeter")
    assert part.api is not None and part.tag == "1.0.0-" + "b" * 16
    assert _api_status(c, backend, monkeypatch) == 200
    assert [d.name for d in cache.iterdir()] == ["1.0.0-" + "b" * 16]                      # the old folder is gone
    assert part.asset("x.css") != first


def test_without_a_content_hash_a_changed_listing_or_force_fetches_again(client, backend, monkeypatch, tmp_path):
    reg = Registry({"console/plugin.yaml": NO_API.encode()})
    reg.chash = None
    c = _console(client, tmp_path, reg, backend, monkeypatch)
    reg.state = "active"
    c.get("/t")
    parts = c.app.state.module_parts
    assert parts.part("greeter").tag == "1.0.0" and reg.fetched == 1
    assert c.get("/m/greeter/static/1.0.0/drishti_module.css").headers["cache-control"] == "no-cache"   # not immutable
    c.get("/t")
    assert reg.fetched == 1                                                                # nothing changed, no force
    reg.extra = {"console/plugin.yaml": WITH_API.encode()}
    import asyncio
    asyncio.run(parts.refresh(backend, force=True))
    assert reg.fetched == 2 and parts.part("greeter").api is not None                      # forced: the first copy is replaced
    reg.version = "1.0.1"                                                                  # a changed listing: fetched, the old folder goes
    c.get("/t")
    assert reg.fetched == 3
    assert [d.name for d in (tmp_path / "parts" / "greeter").iterdir()] == ["1.0.1"]


def test_module_ids_may_carry_underscores(client):
    """The module id rule (kernel ModuleIds, i9e): underscores are allowed, hyphens accepted until i9f; the console's own checks and
    its ``/m/<id>/`` routes take such an id (an unknown one is the ordinary 404, not a refusal of the path)."""
    from core import module_api

    for ok in ("energy_markets", "energy_markets", "a1"):
        assert module_api.problems(ok, {"prefix": ok}) == [], ok
    for bad in ("123", "_x", "Geo", "a" * 65):
        assert module_api.problems("m", {"prefix": bad}), bad
    assert client.get("/m/energy_markets/hello/asha").status_code == 404
    assert client.get("/m/energy_markets/static/1.0.0/x.css").status_code == 404


@pytest.mark.needs_jar
def test_the_stand_in_server_answers_a_listing_asked_in_the_consoles_name(backend, tmp_path):
    """ModuleParts asks the server as the console's service identity (``ident=``): the stand-in accepts it, so a module part can be hosted in a unit test."""
    import asyncio

    from core.module_parts import ModuleParts

    parts = ModuleParts(tmp_path / "parts", tmp_path, 0.0)
    parts.ident = lambda: "console-service"
    assert asyncio.run(backend.public("/public/modules/console", ident="console-service")) is not None
    assert asyncio.run(parts.refresh(backend, force=True)) in (True, False)      # raised TypeError (unexpected keyword ident) before


def test_the_command_bar_suggests_a_module_page_word_that_enter_opens(client, backend, monkeypatch, tmp_path):
    """A page word of an installed module (GREETER) is offered by its first letters, as Enter opens it; off or removed, it is not."""
    reg = Registry({"console/plugin.yaml": NO_API.encode()})
    c = _console(client, tmp_path, reg, backend, monkeypatch)
    reg.state = "active"
    c.get("/t")
    got = c.get("/api/search", params={"q": "GREE", "in": "command"}).json()["items"]
    hit = [s for s in got if s.get("mnemonic") == "GREETER"]
    assert hit and hit[0]["complete"] == "GREETER" and hit[0]["href"] == "/go?q=GREETER%20%3CGO%3E"    # through the word's door (S15 F1)
    typed = c.get("/api/search", params={"q": "GREETER asha", "in": "command"}).json()["items"]
    assert [s["href"] for s in typed if s.get("mnemonic") == "GREETER"] == ["/go?q=GREETER%20asha%20%3CGO%3E"]   # which opens the page:
    assert c.get("/go", params={"q": "GREETER asha"}, follow_redirects=False).headers["location"] == "/m/greeter/hello/asha"
    reg.state = "removed"
    c.get("/t")
    assert not [s for s in c.get("/api/search", params={"q": "GREE", "in": "command"}).json()["items"] if s.get("mnemonic") == "GREETER"]
