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

"""The plugin roots (``plugins.dirs``, the format-1 bridge): an application's install fills one folder and names it in this one setting;
the console loads the plugins found there as it loads its own. The fixture plugin is made in a temporary folder: nothing of a domain here."""
from __future__ import annotations

import sys

import pytest
import yaml

from conftest import CONSOLE
from core import modules

pytestmark = pytest.mark.static


@pytest.fixture
def root(tmp_path):
    """A plugin root holding one fixture plugin ``sample`` (a router module, a templates folder and a static folder)."""
    base = tmp_path / "console" / "plugins"
    plugin = base / "sample"
    (plugin / "templates").mkdir(parents=True)
    (plugin / "static").mkdir()
    (plugin / "__init__.py").write_text("", encoding="utf-8")
    (plugin / "routes.py").write_text("from fastapi import APIRouter\nrouter = APIRouter()\n", encoding="utf-8")
    (plugin / "plugin.yaml").write_text(yaml.safe_dump({"module": "sample", "title": "Sample", "routers": ["plugins.sample.routes"]}),
                                        encoding="utf-8")
    yield base
    modules.configure("")                                   # back to the shipped state: the console's own plugins/ only
    for name in [n for n in sys.modules if n == "plugins.sample" or n.startswith("plugins.sample.")]:
        del sys.modules[name]


def test_empty_as_shipped():
    assert modules.resolve_dirs("") == [] and modules.resolve_dirs(None) == [] and modules.resolve_dirs([]) == []
    shipped = yaml.safe_load((CONSOLE / "config" / "application.yaml").read_text(encoding="utf-8"))
    assert shipped["plugins"]["dirs"] in ("", None, [])


def test_an_absolute_root_loads_its_plugin(root):
    modules.configure([str(root)])
    assert [p.id for p in modules.plugins() if p.id == "sample"] == ["sample"]
    p = modules.plugin("sample")
    assert p.folder == root / "sample"
    assert modules.template_dirs()[-1] == root / "sample" / "templates" and modules.static_dirs()[-1] == root / "sample" / "static"
    import importlib
    assert importlib.import_module("plugins.sample.routes").router is not None      # the plugins package searches the root too


def test_anchored_to_the_install_folder(root, tmp_path):
    modules.configure("${drishti.home}/console/plugins", str(tmp_path))
    assert modules.plugin("sample") is not None
    assert modules.resolve_dirs("${drishti.home}/a, ${drishti.home}/b", str(tmp_path)) == [tmp_path.resolve() / "a", tmp_path.resolve() / "b"]


def test_a_relative_or_unanchored_entry_is_refused(tmp_path):
    with pytest.raises(ValueError, match="relative path"):
        modules.resolve_dirs("console/plugins")
    with pytest.raises(ValueError, match="needs drishti.home"):
        modules.resolve_dirs("${drishti.home}/x", "")


def test_a_configured_root_wins_over_the_consoles_own_folder_and_the_first_root_over_the_second(root, tmp_path):
    other = tmp_path / "other"
    (other / "sample").mkdir(parents=True)
    (other / "sample" / "plugin.yaml").write_text(yaml.safe_dump({"module": "sample", "title": "Other"}), encoding="utf-8")
    modules.configure([str(root), str(other)])
    assert modules.plugin("sample").title == "Sample"


def test_no_shipped_framework_configuration_sets_the_setting():
    """The bridge is an application's: the framework's own files never fill ``plugins.dirs`` (the guard of the bridge)."""
    bad = []
    for f in list((CONSOLE / "config").glob("*.y*ml")) + list((CONSOLE.parent / "config").rglob("*.y*ml")):
        text = f.read_text(encoding="utf-8")
        if "plugins:" not in text:                          # a file without the block (a ui-kit fragment is a template, not plain YAML)
            continue
        data = yaml.safe_load(text) or {}
        block = data.get("plugins") if isinstance(data, dict) else None
        if isinstance(block, dict) and block.get("dirs"):
            bad.append(str(f))
    assert not bad, f"plugins.dirs is set in {bad}: only an application's install sets it"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
