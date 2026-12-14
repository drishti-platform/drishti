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

"""One list of themes, guarded. The ids and labels come from Drishti Elements' ``drishti-themes.json`` (generated from its token sheet) and
are read from the pinned tree by the console (core/themes.py), by the server (a jar resource) and by the tests; none writes its own.
This guard fails when a hand-written list of theme names (four or more theme ids quoted on one line) reappears in source, and checks
that the console, the server and the swatches agree with the list."""
import json
import re
from pathlib import Path

import pytest

from core import elements_pin, shell_model, themes

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it

REPO = Path(__file__).resolve().parents[2]
# IGNORE pattern: the folders this walk skips (a tool's environment folder among them), not an environment of ours
SKIP_DIRS = {".git", "node_modules", "target", "vendor", "render", "docs", "__pycache__", "fixtures", "shadow", "data", "lib", ".venv"}
SUFFIXES = {".py", ".js", ".java", ".html", ".yaml", ".yml"}
SELF = Path(__file__).resolve()


def _ids():
    raw = json.loads((elements_pin.ROOT / "themes" / "drishti-themes.json").read_text(encoding="utf-8"))
    return [t["id"] for t in raw["themes"]]


def test_the_console_menu_and_every_reader_use_the_one_list():
    ids = _ids()
    assert list(themes.IDS) == ids and [i for i, _ in shell_model.THEMES] == ids
    assert {"simple", "simple-dark"} <= set(ids) and themes.DEFAULT == "terminal"
    default = re.search(r"default_theme:\s*(\S+)", (REPO / "drishti-console" / "config" / "application.yaml").read_text(encoding="utf-8")).group(1)
    assert default == "terminal"                       # Simple is not the default


def test_every_theme_has_its_console_swatch_and_flat_gradient_rule():
    css = (REPO / "drishti-console" / "web" / "static" / "css" / "drishti_theme.css").read_text(encoding="utf-8")
    for t in _ids():
        assert f".swatch-{t} " in css, t
    grad = (REPO / "drishti-console" / "web" / "static" / "css" / "drishti_gradients.css").read_text(encoding="utf-8")
    assert ':root[data-theme^="simple"] { --g-page: 0%' in grad


def test_no_hand_written_list_of_theme_names_in_source():
    ids = set(_ids())
    quoted = re.compile(r"""["']([a-z]+(?:-[a-z]+)?)["']""")
    found = []
    for path in REPO.rglob("*"):
        if path.suffix not in SUFFIXES or not path.is_file() or path.resolve() == SELF or SKIP_DIRS & set(path.relative_to(REPO).parts):
            continue
        for n, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            if len({m for m in quoted.findall(line) if m in ids}) >= 4:
                found.append(f"{path.relative_to(REPO)}:{n}")
    assert not found, "a list of theme names written by hand (read Elements' drishti-themes.json instead): " + ", ".join(found)


def test_only_elements_writes_the_theme():
    """Drishti Elements (Drishti.theme, and its drishti-theme-boot.js before first paint) is the ONE place that puts a theme in force. No console
    page, script or route writes data-theme: no setAttribute('data-theme', ...), no dataset.theme =, no template that renders data-theme=. The
    server passes the person's preference as data-user-theme and the default as data-default-theme; Elements decides. (The vendored Elements trees
    are Elements; tests that drive a page into a theme are not hosts.)"""
    write = re.compile(r"""setAttribute\(\s*['"]data-theme['"]|dataset\.theme\s*=[^=]""")
    rendered = re.compile(r"""\bdata-theme\s*=\s*["'{]""")                                   # a template that renders the attribute
    # IGNORE pattern: the folders this walk skips (a tool's environment folder among them), not an environment of ours
    skip = {".git", "node_modules", "__pycache__", "vendor", "render", "elements", "tests", "snapshots", "fixtures", ".venv", "build", "docs", "data"}
    found = []
    for path in (REPO / "drishti-console").rglob("*"):
        if path.suffix not in {".js", ".html", ".py"} or not path.is_file() or skip & set(path.relative_to(REPO / "drishti-console").parts):
            continue
        for n, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            if write.search(line) or (path.suffix == ".html" and rendered.search(line)):
                found.append(f"{path.relative_to(REPO)}:{n}")
    assert not found, "the theme is Elements' (Drishti.theme.set, drishti-theme-boot.js): " + ", ".join(found)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
