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

"""A module's Help file carries its own ``knowledge:`` (What does this mean?) and ``contextual:`` (F1) maps: the console's KNOWLEDGE reads them while the
module is hosted, the Help library adds the F1 targets whose page it holds (core/modules.py help_map, core/knowledge.py KnowledgeMap)."""
from __future__ import annotations

from conftest import create_app, load_settings, CONSOLE
from core import modules
from fastapi.testclient import TestClient
from module_api_fake import host, module_folder, WEB as WEB_DIR

PLUGIN = "format: 2\nmodule: demo\ntitle: Demo\n"
HELP = """sections:
- id: demo
  title: Demo
  pages:
  - title: Demo guide
    file: guide.md
knowledge:
  demo-screen: knowledge-demo-page#term-x
contextual:
  demo-screen: module-demo-1
  demo-gone: no-such-page
hub:
  position: 2
  most-used:
  - slug: module-demo-1
    label: Demo Guide
    position: 0
"""


def _module(tmp_path):
    folder = module_folder(tmp_path, "demo", PLUGIN)
    (folder / "module.yaml").write_text("format: 1\nid: demo\nversion: 1.0.0\ntitle: demo\ndocs:\n  help: docs/help.yaml\n", encoding="utf-8")
    (folder / "docs").mkdir()
    (folder / "docs" / "guide.md").write_text("# Demo guide\n\ntext\n", encoding="utf-8")
    (folder / "docs" / "help.yaml").write_text(HELP, encoding="utf-8")
    return folder


def test_a_hosted_modules_maps_are_read_and_a_module_that_is_off_gives_none(backend, monkeypatch, tmp_path):
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = backend
    assert "demo-screen" not in modules.help_map("knowledge")
    host(app, monkeypatch, tmp_path, _module(tmp_path))
    assert modules.help_map("knowledge")["demo-screen"] == "knowledge-demo-page#term-x"
    assert modules.help_map("contextual")["demo-screen"] == "module-demo-1"
    know = app.state.templates.env.globals["KNOWLEDGE"]
    assert know.get("demo-screen") == "knowledge-demo-page#term-x"


def test_the_knowledge_map_keeps_the_consoles_own_word_and_takes_assignment(backend):
    app = create_app(load_settings(CONSOLE / "config"))
    know = app.state.templates.env.globals["KNOWLEDGE"]
    know["x-kind"] = "knowledge-world#term-gdp"
    assert know.get("x-kind") == "knowledge-world#term-gdp" and "x-kind" in know
    del know["x-kind"]
    assert know.get("x-kind") is None


def test_what_does_this_mean_holds_only_the_modules_of_the_persons_request(backend, monkeypatch, tmp_path):
    from core import menus
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = backend
    host(app, monkeypatch, tmp_path, _module(tmp_path))
    everyone = list(app.state.module_parts.snapshot.parts.values())
    assert [p.id for p in everyone] == ["demo"]
    know = app.state.templates.env.globals["knowledge_of"]
    monkeypatch.setattr(menus, "shown_parts", lambda request: [])                   # a person for whom the module is off
    assert "demo-screen" not in know(object())
    monkeypatch.setattr(menus, "shown_parts", lambda request: everyone)             # a person who has it
    assert know(object())["demo-screen"] == "knowledge-demo-page#term-x"

def _hosted_client(backend, monkeypatch, tmp_path, help_text=None):
    from core import menus
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = backend
    folder = _module(tmp_path)
    if help_text:
        (folder / "docs" / "help.yaml").write_text(help_text, encoding="utf-8")
    host(app, monkeypatch, tmp_path, folder)
    everyone = list(app.state.module_parts.snapshot.parts.values())
    return app, TestClient(app), everyone, menus


def test_the_hub_keys_place_the_modules_tile_and_add_its_most_used_pages(backend, monkeypatch, tmp_path):
    app, client, everyone, menus = _hosted_client(backend, monkeypatch, tmp_path)
    monkeypatch.setattr(menus, "shown_parts", lambda request: everyone)
    page = client.get("/help").text
    cards = page.split("data-help-modules>")[1].split("Browse everything")[0]
    assert 'href="/help/section/module-demo"' in cards                                  # the module's card under "Your modules"
    row = page.split("data-help-most>")[1].split("</div>")[0]
    assert row.index("Demo Guide") < row.index("User guide")                              # most-used: in the Most used row, at its position (0: first)


def test_a_module_the_person_does_not_have_places_nothing_and_adds_nothing(backend, monkeypatch, tmp_path):
    app, client, everyone, menus = _hosted_client(backend, monkeypatch, tmp_path)
    monkeypatch.setattr(menus, "shown_parts", lambda request: [])
    page = client.get("/help").text
    assert "Demo Guide" not in page and "hub-chip\" href=\"/help/module-demo-1" not in page
    assert modules.help_hub([]) == {} and modules.help_hub(everyone)["demo"]["position"] == 2


def test_a_position_names_a_tile_before_or_after(backend, monkeypatch, tmp_path):
    from routes.help_routes import _place
    tiles = [{"id": i} for i in ("a", "b", "m", "c")]
    doms = {"m": "mod"}
    assert [t["id"] for t in _place(tiles, {"mod": {"position": {"before": "a"}}}, doms)] == ["m", "a", "b", "c"]
    assert [t["id"] for t in _place(tiles, {"mod": {"position": {"after": "b"}}}, doms)] == ["a", "b", "m", "c"]
    assert [t["id"] for t in _place(tiles, {"mod": {"position": {"after": "gone"}}}, doms)] == ["a", "b", "c", "m"]
    assert [t["id"] for t in _place(tiles, {"mod": {"position": 0}}, doms)] == ["m", "a", "b", "c"]
    assert [t["id"] for t in _place(tiles, {"mod": {}}, doms)] == ["a", "b", "m", "c"]


def test_a_bad_hub_shape_is_refused_with_words():
    from core.module_parts import hub_problems
    assert hub_problems(None) == [] and hub_problems({"position": 3, "most-used": [{"slug": "x"}]}) == []
    assert hub_problems({"position": {"after": "x"}}) == []
    for bad in ("top", {"position": -1}, {"position": "first"}, {"position": {"before": 1}}, {"position": {"left": "a"}}, {"most-used": "x"},
                {"most-used": [{"title": "no slug"}]}, {"most-used": [{"slug": "x", "position": -1}]}, {"order": 1}):
        problems = hub_problems(bad)
        assert problems and all(p.startswith("help file hub") for p in problems), (bad, problems)


def test_a_module_with_a_bad_hub_is_not_hosted(backend, monkeypatch, tmp_path):
    from module_api_fake import module_folder
    from core.module_parts import ModuleParts, Snapshot
    folder = _module(tmp_path)
    (folder / "docs" / "help.yaml").write_text(HELP.replace("position: 2", "position: first"), encoding="utf-8")
    found, refused = {}, {}
    ModuleParts(tmp_path / "parts", WEB_DIR, 1e9)._read("demo", folder, "server", found, refused)
    assert "demo" not in found and any("help file hub position" in p for p in refused["demo"]), refused


def test_f1_holds_only_the_modules_of_the_persons_request(backend, monkeypatch, tmp_path):
    app, client, everyone, menus = _hosted_client(backend, monkeypatch, tmp_path)
    monkeypatch.setattr(menus, "shown_parts", lambda request: [])
    assert client.get("/help/context/demo-screen", follow_redirects=False).headers["location"] != "/help/module-demo-1"
    monkeypatch.setattr(menus, "shown_parts", lambda request: everyone)
    assert client.get("/help/context/demo-screen", follow_redirects=False).headers["location"] == "/help/module-demo-1"
    monkeypatch.setattr(menus, "shown_parts", lambda request: [])                     # the library is shared: nothing of the first person stayed in it
    assert client.get("/help/context/demo-screen", follow_redirects=False).headers["location"] != "/help/module-demo-1"
    lib = app.state.__dict__.get("library")
    assert "demo-screen" not in (getattr(lib, "contextual", None) or {})


def test_the_datamap_never_reads_the_whole_knowledge_set(backend, monkeypatch, tmp_path):
    import inspect
    from routes import datamap_routes
    src = inspect.getsource(datamap_routes)
    assert 'globals.get("KNOWLEDGE")' not in src and "knowledge_of" in src

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
