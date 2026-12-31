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

"""Format 2 of a module's console part: ``alias:``, query parameters in the page context and declared hooks (core/module_parts.py,
core/module_hooks.py; KERNEL_AND_MODULES.md sections 4.7, 9.4, 9.8, 9.9). One synthetic module hosted without a server
(tests/module_api_fake.py): the generic rules are the module's, no module's name is in the code under test."""
from __future__ import annotations

import time
from types import SimpleNamespace

import pytest

from core import build_registry, module_hooks, module_parts, plugins
from core.module_parts import ModuleParts, Snapshot
from module_api_fake import WEB, host, module_folder

PLUGIN = """format: 2
title: Things
routes:
  - id: item
    path: /item/{name}
    page: item.html
    function: ITEM
    alias: ["/old-item/{name}", /things-home]
    query: [lang, {tone: formal}]
  - id: deep
    path: /deep/{path...}
    page: deep.html
    alias: /deep-old/{path...}
words:
  - {word: THING, paths: [/things-home, /m/things/api/], mnemonic: true}
console-commands:
  - {word: THING, pack: things-pack, label: A thing, what: One thing, example: "THING x", kind: thing-result, needs: [THING]}
figure-explainers:
  - {kind: thing, pages: {item: ITEM}, paths: {X.Y: y}, scope: [S], date: D}
phone-pages:
  item: {tiles: [must, Headline], tree: [more, Scopes]}
connector-actions:
  - {plugin: thing-stream, label: Apply now, aria: "Apply {name}", title: Apply, url: "/m/things/api/streams/{name}/apply"}
type-ahead:
  - {pattern: '^\\s*thing(?:\\s+(.*))?$', needs: [], title: "A thing {text}", subtitle: "THING <name>", complete: "THING {text}", route: item, param: name, type: thing}
retired:
  - {kind: old-thing, to: "/m/things/item/{id}"}
build-types:
  - {id: thing-boxes, group: analysis, label: Thing boxes, icon: box, task: shape, requires: ["word:THING"], new: /m/things/item/new,
     new-label: Thing box, blurb: Boxes of things,
     list: {api: /boxes, rows: boxes, name: name, title: title, kind: Thing box, by: owner, version: version, changed: [updated], href: "/m/things/item/{ref}"}}
api:
  proxy:
    - GET /boxes
"""
ITEM = """{% extends "kernel/page.html" %}{% block content %}<p id="q">{{ params.name }}|{{ query.lang }}|{{ query.tone }}|{{ query.evil }}|{{ route.query.lang }}|{{ canonical }}</p>{% endblock %}"""
DEEP = """{% extends "kernel/page.html" %}{% block content %}<p id="d">{{ params.path }}</p>{% endblock %}"""


def _folder(tmp_path, plugin=PLUGIN, mid="things"):
    f = module_folder(tmp_path, mid, plugin)
    (f / "console" / "pages").mkdir(exist_ok=True)
    (f / "console" / "pages" / "item.html").write_text(ITEM, encoding="utf-8")
    (f / "console" / "pages" / "deep.html").write_text(DEEP, encoding="utf-8")
    return f


@pytest.fixture
def hosted(client, monkeypatch, tmp_path):
    parts = host(client.app, monkeypatch, tmp_path, _folder(tmp_path))
    parts.publish_hooks()
    yield client, parts
    plugins.declare({}, lambda mid: None)               # the registries are the process's: put back
    build_registry.REGISTRY.declare([])


def test_an_alias_answers_the_same_page_with_its_canonical_address(hosted):
    c, _ = hosted
    canon = c.get("/m/things/item/asha")
    assert canon.status_code == 200 and "asha|" in canon.text and "Link" not in canon.headers
    old = c.get("/old-item/asha")
    assert old.status_code == 200 and "asha|" in old.text
    assert old.headers["Link"] == '</m/things/item/asha>; rel="canonical"'
    assert "/m/things/item/asha" in old.text                           # the page may say it too: ``canonical``
    assert c.get("/things-home").status_code == 200                    # an alias with no variable: the page's name is empty


def test_a_module_page_links_the_grid_and_the_chart_stylesheets_itself(hosted):
    """kernel/page.html links both Elements families' sheets, so a module page links none of them."""
    c, _ = hosted
    page = c.get("/m/things/item/asha").text
    for sheet in ("drishti-grid-view/drishti_grid-view.css", "drishti-grid-view/drishti_grid-cells.css", "drishti-chart-core/drishti_chart-head.css",
                  "drishti-chart-core/drishti_chart-print.css", "drishti-chart-core/drishti_chart-tail.css"):
        assert page.count(sheet) == 1, sheet


def test_a_rest_of_path_variable_keeps_its_slashes(hosted):
    c, _ = hosted
    assert '<p id="d">a/b/c</p>' in c.get("/m/things/deep/a/b/c").text
    assert '<p id="d">x/y</p>' in c.get("/deep-old/x/y").text


def test_an_alias_never_shadows_the_consoles_own_page_and_unknown_paths_stay_404(hosted):
    c, parts = hosted
    assert c.get("/nothing-here").status_code == 404
    assert c.get("/api/nothing-here").status_code == 404
    assert c.post("/old-item/asha").status_code in (404, 405)          # a page address: GET only
    # a path the console answers itself is the console's, whatever an alias says
    assert parts.alias("/healthz") is None


def test_an_alias_goes_with_its_module(hosted, monkeypatch):
    c, parts = hosted
    assert c.get("/old-item/asha").status_code == 200
    from core import modules as _modules
    monkeypatch.setattr(_modules, "module_on", lambda mid, *a, **k: False)
    assert c.get("/old-item/asha").status_code == 404
    parts.snapshot = Snapshot({}, {}, {}, "gone")
    monkeypatch.undo()
    assert c.get("/old-item/asha").status_code == 404


def test_the_page_sees_only_the_query_parameters_its_route_declares(hosted):
    c, _ = hosted
    q = c.get("/m/things/item/asha", params={"lang": "fr", "evil": "x", "tone": "casual"}).text
    assert "asha|fr|casual||fr|" in q                                   # declared names read; evil is not seen
    assert "asha||formal||" in c.get("/m/things/item/asha").text         # absent: "" and the declared default
    assert "asha|fr|formal||fr|/m/things/item/asha" in c.get("/old-item/asha?lang=fr").text   # through an alias the same
    assert len(c.get("/m/things/item/a", params={"lang": "x" * 5000}).text.split("|")[1]) == module_parts.MAX_QUERY


@pytest.mark.parametrize("alias, why", [
    ("/admin/old", "reserved"), ("/m/x", "reserved"), ("/", "plain segments"), ("old", "plain segments"), ("/a//b", "plain segments"),
    ("/a/../b", "plain segments"), ("/a?b=1", "plain segments"), ("/a/", "plain segments"),
])
def test_a_bad_alias_refuses_the_part_with_the_reason(tmp_path, alias, why):
    plugin = f"format: 2\nroutes:\n  - {{id: a, path: /a, page: item.html, alias: '{alias}'}}\n"
    parts = ModuleParts(tmp_path / "p", WEB, 1e9)
    found, refused = {}, {}
    parts._read("things", _folder(tmp_path, plugin), "server", found, refused)
    assert "things" in refused and why in " ".join(refused["things"]), refused


def test_an_alias_another_module_holds_refuses_the_newcomer_whole(tmp_path):
    parts = ModuleParts(tmp_path / "p", WEB, 1e9)
    found, refused = {}, {}
    parts._read("things", _folder(tmp_path), "server", found, refused)
    other = "format: 2\nroutes:\n  - {id: x, path: '/x/{n}', page: item.html, alias: '/old-item/{n}'}\n  - {id: y, path: /y, page: item.html, alias: [/yy, /yy]}\n"
    parts._read("other", _folder(tmp_path, other, "other"), "server", found, refused)
    assert "things" in found and "other" not in found
    why = " ".join(refused["other"])
    assert "alias /old-item/{n} is claimed by things (route things:item)" in why and "alias /yy is declared twice" in why


def test_the_console_adds_its_own_route_names_to_the_reserved_ones(tmp_path):
    parts = ModuleParts(tmp_path / "p", WEB, 1e9)
    parts.reserved = lambda: {"myscreen"}
    found, refused = {}, {}
    plugin = "format: 2\nroutes:\n  - {id: a, path: /a, page: item.html, alias: /myscreen}\n"
    parts._read("things", _folder(tmp_path, plugin), "server", found, refused)
    assert "reserved" in " ".join(refused["things"])


def test_the_consoles_routes_are_reserved_in_the_running_app(client):
    names = client.app.state.module_parts.reserved()
    assert {"admin", "pivot", "m", "api"} <= set(names)


def test_a_bad_query_declaration_refuses_the_part(tmp_path):
    plugin = "format: 2\nroutes:\n  - {id: a, path: /a, page: item.html, query: ['a b']}\n"
    parts = ModuleParts(tmp_path / "p", WEB, 1e9)
    found, refused = {}, {}
    parts._read("things", _folder(tmp_path, plugin), "server", found, refused)
    assert "query is a list of parameter names" in " ".join(refused["things"])


# ---- the declared hooks -----------------------------------------------------------------------------------------------------------
def test_every_declared_hook_reaches_the_core_while_the_module_is_hosted_and_leaves_with_it(hosted):
    c, parts = hosted
    assert "THING" in {w.word for w in plugins.words()} and "THING" in {w.word for w in plugins.words() if w.mnemonic}
    assert ("THING", "things-pack", "A thing", "One thing", "THING x", "thing-result", ("THING",)) in plugins.console_commands()
    assert [r for r in plugins.figure_explainers() if r.get("kind") == "thing"][0]["pages"] == {"item": "ITEM"}
    assert plugins.phone_pages()["item"] == {"tiles": ("must", "Headline"), "tree": ("more", "Scopes")}
    assert plugins.connector_actions("thing-stream") == [{"label": "Apply now", "aria": "Apply {name}", "title": "Apply",
                                                         "url": "/m/things/api/streams/{name}/apply"}]
    assert plugins.connector_actions("another") == []
    assert plugins.retired_link("old-thing", "A 1") == "/m/things/item/A%201" and plugins.retired_link("none", "x") is None
    got = plugins.suggest(None, SimpleNamespace(word_on=lambda w: True), "thing  box 7")
    assert got == [{"mnemonic": "THING", "title": "A thing box 7", "subtitle": "THING <name>", "complete": "THING box 7",
                    "href": "/go?q=ITEM%20box%207%20%3CGO%3E", "type": "thing"}]      # a route line opens through the route's word (S15 F1)
    assert plugins.suggest(None, SimpleNamespace(word_on=lambda w: True), "other") is None
    assert plugins.suggest(None, SimpleNamespace(word_on=lambda w: False), "other") is None
    t = build_registry.REGISTRY.get("thing-boxes")
    assert t is not None and t.domain == "things" and t.group == "analysis" and t.requires == ("word:THING",) and t.new_label == "Thing box"
    assert "things" in build_registry.REGISTRY.domains()
    parts.snapshot = Snapshot({}, {}, {}, "removed")                   # the module removed: the next swap withdraws every declaration
    parts.publish_hooks()
    assert "THING" not in {w.word for w in plugins.words()} and "item" not in plugins.phone_pages()
    assert plugins.retired_link("old-thing", "x") is None and build_registry.REGISTRY.get("thing-boxes") is None
    assert plugins.connector_actions("thing-stream") == []


def test_a_declared_build_type_lists_its_rows_from_the_modules_own_endpoint(hosted):
    import asyncio

    c, parts = hosted
    asked = []

    class Backend:
        async def engine(self, method, path, ident, **kw):
            asked.append((method, path))
            return {"boxes": [{"name": "b1", "title": "Box one", "owner": "ann", "version": 3, "updated": 1_700_000_000},
                              {"name": "", "title": "nameless"}, {"name": "b2"}]}

    request = SimpleNamespace(app=SimpleNamespace(state=SimpleNamespace(module_parts=parts, backend=Backend())),
                              state=SimpleNamespace(identity=object()))
    items = asyncio.run(build_registry.REGISTRY.get("thing-boxes").source(request))
    assert asked == [("GET", "/things/boxes")]
    assert [(i.name, i.status, i.href, i.by, i.kind) for i in items] == [
        ("Box one", "v3", "/m/things/item/ann/b1", "ann", "Thing box"), ("b2", "saved", "/m/things/item/b2", "", "Thing box")]
    assert items[0].changed == 1_700_000_000_000
    # an endpoint the module's api.proxy does not declare is never asked
    from core.module_hooks import BuildType
    spec = BuildType("x", "data", "X", "box", list={"api": "/undeclared"})
    src = module_hooks._source("things", spec, build_registry.Item, lambda v: 0, lambda a, k: [], lambda r: None)
    asked.clear()
    assert asyncio.run(src(request)) == [] and asked == []


@pytest.mark.parametrize("key, value, why", [
    ("words", [{"word": "bad!"}], "words:"),
    ("words", [{"word": "OK", "paths": ["rel"]}], "every path starts with /"),
    ("words", "x", "words: must be a list"),
    ("console-commands", [{"word": "A"}], "needs word, pack, label, what, example and kind"),
    ("phone-pages", {"p": {"a": ["nope", "x"]}}, "phone-pages: p.a"),
    ("phone-pages", ["x"], "phone-pages: must be a map"),
    ("connector-actions", [{"plugin": "p", "label": "l", "aria": "a", "title": "t", "url": "/m/other/x"}], "under /m/things/"),
    ("type-ahead", [{"pattern": "(", "title": "t"}], "no valid pattern"),
    ("type-ahead", [{"pattern": "x", "title": "t", "route": "nope"}], "not a route of the module"),
    ("retired", [{"kind": "k", "to": "relative"}], "retired:"),
    ("build-types", [{"id": "Bad Id", "group": "data", "label": "L"}], "build-types:"),
    ("build-types", [{"id": "ok", "group": "nowhere", "label": "L"}], "build-types:"),
    ("build-types", [{"id": "ok", "group": "data", "label": "L", "list": {"api": "no-slash"}}], "list.api"),
])
def test_a_bad_hook_declaration_is_refused_with_the_reason(key, value, why):
    out = module_hooks.problems("things", {key: value}, {"item"})
    assert out and why in " ".join(out), out


def test_a_module_that_declares_no_hooks_declares_none():
    assert module_hooks.problems("things", {}, set()) == []
    h = module_hooks.parse("things", {})
    assert h.words == () and h.phone_pages == {} and h.build_types == ()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
