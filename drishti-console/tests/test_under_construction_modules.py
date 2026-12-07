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

"""A module registers what it has not built in its console part (``under-construction:`` of plugin.yaml): the console adds it to the server's
registry while the module is hosted (core/under_construction.py), and refuses a part whose item has no treatment."""
from __future__ import annotations

from conftest import create_app, load_settings, CONSOLE
from core import under_construction
from module_api_fake import host, module_folder

PLUGIN = """format: 2
module: demo
title: Demo
under-construction:
  - id: demo-cube
    treatment: under-construction
    menus: [demo-cube]
    help: [demo-page]
  - id: demo-hidden
    treatment: hidden
    menus: [demo-gone]
"""


def test_a_hosted_module_adds_its_items_to_the_registry(backend, monkeypatch, tmp_path):
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = backend
    host(app, monkeypatch, tmp_path, module_folder(tmp_path, "demo", PLUGIN))
    reg = under_construction.of(app)
    assert reg.marked("demo-cube") and reg.menus == {"demo-cube": "under-construction", "demo-gone": "hidden"}
    assert reg.help_marked("demo-page") and reg.menu_hidden("demo-gone")


def test_an_item_without_a_treatment_refuses_the_part(backend, monkeypatch, tmp_path):
    app = create_app(load_settings(CONSOLE / "config"))
    parts = app.state._state["module_parts"]
    folder = module_folder(tmp_path, "demo", PLUGIN.replace("treatment: hidden", "treatment: later"))
    assert any("under-construction" in p for p in parts.check("demo", folder, {"format": 2, "under-construction": [{"id": "x", "treatment": "later"}]}))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
