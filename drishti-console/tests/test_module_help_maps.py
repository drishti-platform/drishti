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
from module_api_fake import host, module_folder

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

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
